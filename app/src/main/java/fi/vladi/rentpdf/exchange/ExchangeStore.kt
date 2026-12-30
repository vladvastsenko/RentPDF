package fi.vladi.rentpdf.exchange

import android.content.Context
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.media.PhotoStore
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class StoredDocument(val slot:String,val title:String,val documentId:String,val revision:Int,val hash:String,val isLease:Boolean=false,val partyNames:List<String> = emptyList(),val recipientId:String?=null,val leaseReference:LeaseReference?=null)
sealed interface ImportResult{
    data class Accepted(val slot:String):ImportResult
    data class Conflict(val incoming:PortableSession,val existing:List<StoredDocument>):ImportResult
}
class ExchangeStore internal constructor(context:Context,directory:File,private val deviceFor:(String)->SigningDevice){
    constructor(context:Context):this(context,File(context.filesDir,"exchange"),DeviceBindings(context)::forDocument)
    private val dir=directory.apply{if(!isDirectory)mkdirs();check(isDirectory){"Storage directory unavailable"}}
    private val cache=File(context.cacheDir,"exchange-stage").apply{if(!isDirectory)mkdirs();check(isDirectory){"Storage directory unavailable"}}
    private val outgoing=File(context.cacheDir,"exchange-out").apply{if(!isDirectory)mkdirs();check(isDirectory){"Storage directory unavailable"}}
    // All stores in this app process serialize their import/commit operations.
    private companion object{val commitLock=Any()}
    // System choosers may read asynchronously. Share a frozen copy, not a mutable saved slot.
    fun markShared(slot:String):Unit=synchronized(commitLock){
        val s=open(slot)
        try{if(!s.closed&&s.ready&&!s.manifest.getBoolean("sent")){s.shared();save(slot,s)}}finally{s.close()}
    }
    /** Each export is an immutable new cache file, with a friendly basename. */
    fun shareCopy(slot:String,name:String,recipient:String?=null,password:String?=null):File=
        shareCopy(slot,recipient,password){_,_->name}

    /** Name and bytes originate from the same validated snapshot, not an earlier screen state. */
    internal fun shareCopy(slot:String,recipient:String?,password:String?,nameFor:(PortableSession,String?)->String):File{
        val s=open(slot)
        try{
            val target=recipient?:s.pendingRecipient
            val name=nameFor(s,target)
            require(name.endsWith(".rentpdf")&&name==File(name).name&&name.toByteArray(Charsets.UTF_8).size<=200)
            s.directTo(target)
            if(!s.closed&&s.ready)s.shared()
            val folder=File(outgoing,newId()).apply{check(mkdir())}
            val out=File(folder,name)
            try{
                if(password==null)out.outputStream().use{Container.write(s,it)}
                else{
                    val plain=File(folder,"temporary.zip")
                    try{plain.outputStream().use{Container.write(s,it)}
                        require(plain.length()<=Envelope.ENCRYPTED_LIMIT)
                        plain.inputStream().use{input->out.outputStream().use{Envelope.encrypt(input,it,password)}}
                    }finally{plain.delete()}
                }
                return out
            }catch(t:Throwable){folder.deleteRecursively();throw t}
        }finally{s.close()}
    }
    fun attachmentCopy(session:PortableSession,a:JSONObject):File{
        val suffix=if(a.optString("mimeType")=="application/pdf")".pdf" else ".bin"
        val name=fi.vladi.rentpdf.documents.DocumentNames.safe(a.optString("name","").ifBlank{"Attachment"+suffix})
        val folder=File(outgoing,newId()).apply{check(mkdir())}
        return try{
            session.file(a.text("path")).copyTo(File(folder,name))
        }catch(t:Throwable){folder.deleteRecursively();throw t}
    }
    private fun stage()=File(cache,newId()).apply{check(mkdir())}
    fun saved(slot:String):File{require(isUuid(slot));return File(dir,"$slot.rentpdf")}
    fun list():List<StoredDocument> = dir.listFiles().orEmpty().filter{it.extension=="rentpdf"&&isUuid(it.nameWithoutExtension)}.mapNotNull{f->
        runCatching{ZipFile(f).use{zip->
            val entry=zip.getEntry("manifest.json");require(entry.size in 2..Canonical.MAX_JSON)
            val m=JSONObject(zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use{it.readText()})
            fun read(name:String):JSONObject{
                val e=zip.getEntry(name);require(e.size in 2..Canonical.MAX_JSON)
                return JSONObject(zip.getInputStream(e).bufferedReader(Charsets.UTF_8).use{it.readText()})
            }
            val people=read("participants.json").getJSONArray("participants").objects()
            val decisions=read("signatures.json").getJSONArray("decisions").objects()
            val recipient=m.nullString("recipientId")
            val relevant=people.filter{p->p.id("id")==recipient||decisions.any{it.id("participantId")==p.id("id")}}.ifEmpty{people}
            StoredDocument(f.nameWithoutExtension,m.text("title"),m.id("documentId"),m.getInt("revision"),sha(m.text("contentSha256")),m.optString("documentType")=="LEASE",relevant.map{it.text("name")},recipient,if(m.getInt("formatVersion")==4)LeaseReference.decode(read("document.json").getJSONObject("leaseReference"))else null)
        }}.getOrNull()
    }.sortedWith(compareByDescending<StoredDocument>{saved(it.slot).lastModified()}.thenBy{it.slot})
    fun open(slot:String):PortableSession{
        // Compute the version from the exact bytes that were parsed, even if another
        // store atomically replaces the path while this descriptor is open.
        val digest=MessageDigest.getInstance("SHA-256")
        val s=DigestInputStream(saved(slot).inputStream(),digest).use{Container.extract(it,stage())}
        s.savedCopyVersion=SavedCopyVersion(slot,digest.digest().joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')})
        val attached=attach(s)
        try{
            attached.leaseReference?.let{ref->
                var found=false
                var annulled=false
                list().filter{it.isLease&&ref.matches(it.documentId,it.revision,it.hash)}.forEach{entry->
                    runCatching{
                        val parent=saved(entry.slot).inputStream().use{Container.extract(it,stage())}
                        try{
                            if(ref.matches(parent.id,parent.revision,parent.hash)&&parent.status==DocumentStatus.ANNULLED)annulled=true
                            if(ref.verifies(parent,attached))found=true
                        }finally{parent.close()}
                    }
                }
                attached.leaseParentVerified=found&&!annulled
            }
            return attached
        }catch(t:Throwable){attached.close();throw t}
    }
    private fun attach(s:PortableSession,recover:Boolean=true):PortableSession{
        try{
            val binding=deviceFor(s.id)
            s.useDevice(binding)
            // Recover the role after local data loss, but never accept a decision
            // bearing our own tag for a different already-reserved participant.
            s.localDecision?.let{
                val participant=it.id("participantId")
                check(binding.participant().let{bound->bound==null||bound==participant}){"Local device participant conflict"}
                // Staged imports are not yet accepted. Do not claim a role just
                // because the user viewed and then cancelled a conflict dialog.
                if(recover)binding.claim(participant)
            }
            return s
        }catch(t:Throwable){s.close();throw t}
    }
    fun save(slot:String,s:PortableSession):Unit=synchronized(commitLock){
        val dest=saved(slot);val tmp=File.createTempFile("write-",".tmp",dir)
        try{
            val base=s.savedCopyVersion
            if(dest.exists()){
                if(base==null||base.slot!=slot||Canonical.hash(dest)!=base.archiveHash)throw StaleSavedCopy()
            }else if(base?.slot==slot)throw StaleSavedCopy()
            tmp.outputStream().use{Container.write(s,it)}
            // Sync the completed ZIP before atomic replacement; never truncate the existing copy.
            java.io.RandomAccessFile(tmp,"rw").use{it.fd.sync()}
            val newHash=Canonical.hash(tmp)
            Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            s.savedCopyVersion=SavedCopyVersion(slot,newHash)
        }finally{tmp.delete()}
    }
    fun create(after:InspectionDetails,before:InspectionDetails?,photos:PhotoStore,entitlement:Entitlement=PrototypeEntitlements.current()):String{
        check(entitlement.permits(Feature.DOCUMENT_CREATION))
        return createDocument(after,before,photos,null)
    }
    fun createLease(property:Property,terms:LeaseTerms,entitlement:Entitlement,photos:PhotoStore):String{
        check(entitlement.permits(Feature.LEASE_BUILDER));require(terms.valid()&&property.address.isNotBlank())
        val i=Inspection(propertyId=property.id,kind=CheckKind.CUSTOM.name,propertyName=property.name,address=property.address,owner=property.owner,tenant=property.tenant,observedDate=DateOnly.today().toString())
        return createDocument(InspectionDetails(i,emptyList(),emptyList(),emptyList()),null,photos,terms)
    }
    /** The agreement stays untouched; its exact signed revision is frozen into the new appendix. */
    fun createLeaseAppendix(agreementSlot:String,after:InspectionDetails,photos:PhotoStore,entitlement:Entitlement):String=synchronized(commitLock){
        check(entitlement.permits(Feature.LEASE_BUILDER)&&entitlement.permits(Feature.HANDOVER))
        val parent=open(agreementSlot)
        try{
            check(parent.lease!=null&&parent.allSigned&&parent.status!=DocumentStatus.ANNULLED)
            val base=parent.current.inspection;val i=after.inspection
            val ref=LeaseReference(parent.id,parent.revision,parent.hash,i.kind)
            require(i.completedAt!=null&&i.propertyId==base.propertyId&&i.address==base.address&&i.owner==base.owner&&i.tenant==base.tenant)
            require(after.rooms.isNotEmpty()||after.records.isNotEmpty())
            // Preserve the signed property title. Never relabel a different tenant or owner.
            val frozen=after.copy(inspection=i.copy(propertyName=base.propertyName,owner=base.owner,tenant=base.tenant))
            createDocument(frozen,null,photos,null,ref,JSONObject(parent.participants.toString()))
        }finally{parent.close()}
    }
    private fun createDocument(after:InspectionDetails,before:InspectionDetails?,photos:PhotoStore,lease:LeaseTerms?,reference:LeaseReference?=null,linkedParticipants:JSONObject?=null):String {
        val root=stage()
        try{
            val m=obj("formatVersion" to (if(reference!=null)4 else 3),"documentId" to newId(),"revision" to 1,"contentSha256" to "",
                "createdAt" to nowIso(),"title" to after.inspection.propertyName,"ready" to false,"sent" to false,"lifecycle" to "ACTIVE")
            val annotations=mutableListOf<JSONObject>()
            val current=Snapshot.encode(after,photos,root,annotations)
            val baseline=before?.let{Snapshot.encode(it,photos,root,annotations)}
            val document=obj("inspection" to current,"baseline" to baseline,
                "attachments" to arr(emptyList<Any>()),"annotations" to arr(annotations),
                "history" to arr(listOf(obj("id" to newId(),"at" to nowIso(),"action" to "CREATE","parentSha256" to null))),
                "signingPolicy" to "ONE_DEVICE_PER_PARTICIPANT")
            lease?.let{document.put("leaseAgreement",it.json())}
            reference?.let{document.put("leaseReference",it.json())}
            val people=mutableListOf<JSONObject>()
            val i=after.inspection
            if(i.owner.isNotBlank())people.add(obj("id" to newId(),"name" to i.owner,"role" to "OWNER","customRole" to ""))
            if(i.tenant.isNotBlank())people.add(obj("id" to newId(),"name" to i.tenant,"role" to "TENANT","customRole" to ""))
            val s=PortableSession(root,m,document,linkedParticipants?:obj("participants" to arr(people)),obj("decisions" to arr(emptyList<Any>())))
            val slot=newId();save(slot,s);return slot
        }finally{root.deleteRecursively()}
    }
    fun import(input:InputStream,password:String?=null):ImportResult{
        val temp=File.createTempFile("decoded-",".zip", cache)
        val incoming=try{Envelope.decode(input,password,temp).use{attach(Container.extract(it,stage()),recover=false)}}finally{temp.delete()}
        try{return synchronized(commitLock){
            val same=list().filter{it.documentId==incoming.id}
            if(same.isEmpty())return@synchronized ImportResult.Accepted(keep(incoming))
            // A reimport must add to the exact matching copy, never silently replace a sibling.
            val matching=same.filter{it.revision==incoming.revision&&it.hash==incoming.hash}
            // If explicitly kept siblings exist, a directed invitation may
            // match exactly one addressed sibling; an unaddressed return is ambiguous.
            val addressed=incoming.pendingRecipient?.let{target->matching.filter{it.recipientId==target}}.orEmpty()
            val candidate=matching.singleOrNull()?:addressed.singleOrNull()
            if(candidate!=null){
                val local=open(candidate.slot)
                try{
                    try{local.merge(incoming)}catch(_:ExchangeConflict){return@synchronized ImportResult.Conflict(incoming,same)}
                    save(candidate.slot,local);incoming.close();return@synchronized ImportResult.Accepted(candidate.slot)
                }finally{local.close()}
            }
            ImportResult.Conflict(incoming,same)
        }}catch(e:Throwable){incoming.close();throw e}
    }
    fun keep(s:PortableSession):String{
        val slot=newId()
        try{save(slot,s);return slot}finally{s.close()}
    }
    fun newRevision(slot:String,entitlement:Entitlement=PrototypeEntitlements.current()):String{
        val s=open(slot)
        try{
            check(entitlement.permits(Feature.DOCUMENT_CREATION))
            s.revise();return keep(s)
        }finally{s.close()}
    }
}
