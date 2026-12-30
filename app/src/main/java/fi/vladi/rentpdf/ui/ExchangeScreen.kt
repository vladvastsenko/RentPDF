@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package fi.vladi.rentpdf.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.FileProvider
import fi.vladi.rentpdf.R
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.*
import fi.vladi.rentpdf.media.PhotoStore
import fi.vladi.rentpdf.media.MarkRenderer
import fi.vladi.rentpdf.pdf.PdfOptions
import fi.vladi.rentpdf.pdf.forEntitlement
import fi.vladi.rentpdf.pdf.ReportFiles
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File

fun Labels.partyRole(p:JSONObject)=when(PartyRole.valueOf(p.text("role"))){
    PartyRole.OWNER->s(R.string.exchange_landlord);PartyRole.TENANT->s(R.string.tenant)
    PartyRole.REPRESENTATIVE->s(R.string.exchange_representative);PartyRole.INSPECTOR->s(R.string.exchange_inspector)
    PartyRole.WITNESS->s(R.string.exchange_witness);PartyRole.CUSTOM->p.text("customRole")
}
private fun Labels.roleName(role:PartyRole)=partyRole(obj("role" to role.name,"customRole" to s(R.string.exchange_custom)))
private fun Labels.statusName(status:DocumentStatus)=s(when(status){
    DocumentStatus.DRAFT->R.string.draft;DocumentStatus.READY->R.string.exchange_ready;DocumentStatus.WAITING->R.string.exchange_waiting
    DocumentStatus.PARTIAL->R.string.exchange_partial;DocumentStatus.SIGNED->R.string.exchange_signed;DocumentStatus.REJECTED->R.string.exchange_rejected
    DocumentStatus.ANNULLED->R.string.exchange_annulled;DocumentStatus.ARCHIVED->R.string.exchange_archived
})
internal fun Labels.exchangeName(s:PortableSession,target:String?=null,encrypted:Boolean=false):String{
    fun safe(value:String,maxBytes:Int):String{
        val clean=value.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]+"""),"_").replace(Regex("""\s+""")," ").trim(' ','.','_')
        var result=clean
        while(result.toByteArray(Charsets.UTF_8).size>maxBytes)result=result.dropLast(if(result.last().isLowSurrogate())2 else 1)
        return result.trimEnd(' ','.','_')
    }
    val decision=if(s.status==DocumentStatus.REJECTED)
        s.localDecision?.takeIf{it.text("decision")=="REJECT"}?:s.signed.filter{it.text("decision")=="REJECT"}.singleOrNull()
    else s.localDecision?:s.signed.singleOrNull()
    val destination=target?:s.pendingRecipient
    val party=destination?.let(s::party)?:decision?.let{s.party(it.id("participantId"))}
    val state=when{
        destination!=null->this.s(R.string.exchange_for_signing)
        s.closed||s.allSigned||s.status==DocumentStatus.REJECTED->statusName(s.status)
        decision!=null->this.s(if(decision.text("decision")=="SIGN")R.string.exchange_copy_signed else R.string.exchange_rejected)
        else->statusName(s.status)
    }
    val address=s.current.inspection.address.ifBlank{s.title}
    // A name is a delivery convenience, not document/participant identity.
    // Short opaque codes distinguish same-name properties and multiple same-role signers.
    val documentCode=Canonical.hash(s.id.toByteArray(Charsets.UTF_8)).take(8)
    val partyCode=party?.let{Canonical.hash(it.id("id").toByteArray(Charsets.UTF_8)).take(8)}
    val role=party?.let{if(encrypted)roleName(PartyRole.valueOf(it.text("role")))else partyRole(it)}
    // Password protection would be misleading if the basename leaked names/addresses.
    return listOfNotNull("RentPDF",if(encrypted)null else safe(address,42),safe(state,30),s.leaseReference?.let{safe(kind(it.kind),16)},
        role?.let{safe(it,28)},if(encrypted)null else party?.let{safe(it.text("name"),32)},
        documentCode,partyCode,"r"+s.revision,if(encrypted)safe(this.s(R.string.exchange_password),20)else null
    ).filter{it.isNotBlank()}.joinToString("_")+".rentpdf"
}
private fun Labels.leaseHeader(name:String,address:String,owner:String,tenant:String)=listOf(
    s(R.string.properties) to name,s(R.string.address) to address,s(R.string.owner) to owner,s(R.string.tenant) to tenant)

@Composable fun ExchangeScreen(l:Labels,repo:Repository,photos:PhotoStore,settings:Settings,sourceId:String?,incomingUri:Uri?=null,entitlement:Entitlement=PrototypeEntitlements.current(),consumed:(Uri)->Unit={},leaseMode:Boolean=false,properties:List<Property> = emptyList(),onPlans:()->Unit={},accessAllowed:Boolean=true,onBusyChange:(Boolean)->Unit={}){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    val store=remember{ExchangeStore(ctx.applicationContext)}
    var listing by remember{mutableStateOf(emptyList<StoredDocument>())}
    var slot by rememberSaveable{mutableStateOf<String?>(null)}
    var createdSource by rememberSaveable{mutableStateOf(false)}
    var session by remember{mutableStateOf<PortableSession?>(null)}
    var conflict by remember{mutableStateOf<ImportResult.Conflict?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var integrity by remember{mutableStateOf<Boolean?>(null)}
    var stamp by remember{mutableIntStateOf(0)}
    var pdf by remember{mutableStateOf<File?>(null)}
    var incomingPdf by remember{mutableStateOf<File?>(null)}
    var passwordUri by rememberSaveable{mutableStateOf<Uri?>(null)}
    var conflictUri by rememberSaveable{mutableStateOf<Uri?>(null)}
    val latestConsumed by rememberUpdatedState(consumed)
    val latestBusyChange by rememberUpdatedState(onBusyChange)
    fun consume(uri:Uri){latestConsumed(uri)}
    var encryptDialog by remember{mutableStateOf(false)}
    var exportTarget by remember{mutableStateOf<String?>(null)}
    var exportChoice by remember{mutableStateOf<Pair<String,String?>?>(null)}
    var pendingExport by rememberSaveable{mutableStateOf<String?>(null)}
    var pendingExportSlot by rememberSaveable{mutableStateOf<String?>(null)}
    var pendingSaveUri by rememberSaveable{mutableStateOf<Uri?>(null)}
    val inspections by remember(repo){repo.dao.inspections()}.collectAsState(initial=emptyList())
    var chooseProperty by rememberSaveable{mutableStateOf(false)}
    var newLeaseProperty by rememberSaveable(stateSaver=NullablePropertySaver){mutableStateOf<Property?>(null)}
    var editingLeaseKey by rememberSaveable{mutableStateOf<String?>(null)}
    val leaseEditors=rememberSaveableStateHolder()
    var photoFor by rememberSaveable{mutableStateOf<String?>(null)}
    var recordPhotoFor by rememberSaveable{mutableStateOf(false)}
    var capturePath by rememberSaveable{mutableStateOf("")}
    var options by remember{mutableStateOf(PdfOptions(language=settings.pdfLanguage,second=settings.pdfSecondLanguage,
        paper=settings.pdfProfile.paper,photosPerPage=settings.pdfProfile.photosPerPage,profile=settings.pdfProfile))}
    fun closeCurrent(){session?.close();session=null;slot=null;pdf=null;incomingPdf=null}
    fun runWork(block:suspend ()->Unit){
        if(busy||!accessAllowed)return
        busy=true;latestBusyChange(true);error=false
        scope.launch{
            try{block()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}
            finally{busy=false;latestBusyChange(false)}
        }
    }
    suspend fun refresh(){listing=withContext(Dispatchers.IO){store.list()}}
    suspend fun open(id:String){
        var opened:PortableSession?=null
        try{
            withContext(Dispatchers.IO){opened=store.open(id)}
            closeCurrent();slot=id;session=opened;opened=null;integrity=true;stamp++
        }finally{opened?.close()}
    }
    fun mutate(material:Boolean=true,onSuccess:()->Unit={},block:(PortableSession)->Unit){
        val id=slot?:return;val old=session;val grant=entitlement
        runWork{
            // Work on a validated private copy. Publish only after successful atomic save.
            var next:PortableSession?=null
            try{
                withContext(Dispatchers.IO){val s=store.open(id);next=s;check(!material||grant.permits(Feature.DOCUMENT_CREATION));block(s);store.save(id,s)}
                old?.close();session=next;next=null;integrity=true;stamp++;pdf=null;incomingPdf=null;onSuccess();refresh()
            }catch(e:Exception){
                // Reopen the current state if the review or saved copy went stale.
                if(e is StaleSavedCopy||e is ReviewChanged){open(id);refresh()}
                throw e
            }finally{next?.close()}
        }
    }
    suspend fun openAttachment(s:PortableSession,a:JSONObject){
        val file=withContext(Dispatchers.IO){store.attachmentCopy(s,a)}
        val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",file)
        val type=a.optString("mimeType").takeIf{it.matches(Regex("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+"))}?: "application/octet-stream"
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).apply{
            setDataAndType(uri,type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData=android.content.ClipData.newRawUri(file.name,uri)
        },l.s(R.string.documents)))
    }
    fun importUri(uri:Uri,password:String?=null){
        runWork{
            var result:ImportResult?=null
            try{
                withContext(Dispatchers.IO){result=requireNotNull(ctx.contentResolver.openInputStream(uri)).use{store.import(it,password)}}
                when(val imported=result){
                    is ImportResult.Accepted->{open(imported.slot);refresh();consume(uri)}
                    is ImportResult.Conflict->{conflict?.incoming?.close();conflict=imported;conflictUri=uri;result=null}
                    null->throw IllegalStateException("Missing import result")
                }
            }catch(_:PasswordRequired){passwordUri=uri}
            catch(_:javax.crypto.AEADBadTagException){passwordUri=uri;error=true}
            catch(e:CancellationException){throw e}
            catch(e:Exception){consume(uri);throw e}
            finally{(result as? ImportResult.Conflict)?.incoming?.close()}
        }
    }
    val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let{importUri(it)}}
    fun pendingFile(path:String?):File?=runCatching{
        val f=File(requireNotNull(path)).canonicalFile
        val root=File(ctx.cacheDir,"exchange-out").canonicalFile
        f.takeIf{it.extension=="rentpdf"&&it.parentFile?.parentFile==root&&isUuid(it.parentFile!!.name)}
    }.getOrNull()
    val exportLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Container.MIME)){uri->
        if(uri==null){
            pendingFile(pendingExport)?.parentFile?.deleteRecursively()
            pendingExport=null;pendingExportSlot=null;pendingSaveUri=null
        }else pendingSaveUri=uri
    }
    fun export(mode:String,target:String?=null,password:String?=null){
        val id=slot?:return
        if(session==null||pendingExport!=null)return
        runWork{
            val frozen=withContext(Dispatchers.IO){
                store.shareCopy(id,target,password){copy,destination->l.exchangeName(copy,destination,password!=null)}
            }
            if(mode=="save"){
                pendingExport=frozen.path;pendingExportSlot=id
                try{exportLauncher.launch(frozen.name)}
                catch(t:Throwable){pendingExport=null;pendingExportSlot=null;frozen.parentFile?.deleteRecursively();throw t}
            }else{
                try{
                    val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",frozen)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type=Container.MIME;putExtra(Intent.EXTRA_STREAM,uri);putExtra(Intent.EXTRA_SUBJECT,frozen.nameWithoutExtension);clipData=android.content.ClipData.newRawUri(frozen.name,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)},l.s(R.string.share)))
                }catch(t:Throwable){frozen.parentFile?.deleteRecursively();throw t}
                // The chooser only confirms handoff, not receipt by the participant.
                withContext(Dispatchers.IO){store.markShared(id)}
                open(id);refresh()
            }
        }
    }
    val photoLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val item=photoFor;val record=recordPhotoFor;photoFor=null;recordPhotoFor=false
        if(uri!=null&&item!=null)mutate{s->requireNotNull(ctx.contentResolver.openInputStream(uri)).use{if(record)s.addRecordPhoto(item,it)else s.addPhoto(item,it)}}
    }
    val cameraLauncher=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->
        val item=photoFor;val record=recordPhotoFor;val path=capturePath
        photoFor=null;recordPhotoFor=false;capturePath=""
        if(path.isNotBlank()){
            val f=File(path)
            if(ok&&item!=null&&f.length()>0&&slot!=null&&!busy)mutate{s->
                try{f.inputStream().use{if(record)s.addRecordPhoto(item,it)else s.addPhoto(item,it)}}finally{f.delete()}
            }else f.delete()
        }
    }
    fun capture(id:String,record:Boolean){
        try{
            photoFor=id;recordPhotoFor=record
            val f=photos.cameraFile();capturePath=f.path;cameraLauncher.launch(photos.cameraUri(f))
        }catch(_:Exception){if(capturePath.isNotEmpty())File(capturePath).delete();capturePath="";photoFor=null;recordPhotoFor=false;error=true}
    }
    @Composable fun AddPhotos(id:String,record:Boolean){
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(enabled=!busy,onClick={capture(id,record)},modifier=Modifier.weight(1f)){Text(l.s(R.string.camera))}
            OutlinedButton(enabled=!busy,onClick={recordPhotoFor=record;photoFor=id;photoLauncher.launch(arrayOf("image/*"))},modifier=Modifier.weight(1f)){Text(l.s(R.string.gallery))}
        }
    }
    val attachmentLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)mutate{s->
            val name=ctx.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst())c.getString(0) else null}?.take(255)?.ifBlank{"Attachment"}?:"Attachment"
            val mime=ctx.contentResolver.getType(uri)?:"application/octet-stream"
            requireNotNull(ctx.contentResolver.openInputStream(uri)).use{s.addAttachment(name,mime,it)}
        }
    }
    LaunchedEffect(accessAllowed){
        if(!accessAllowed)return@LaunchedEffect
        runWork{
            refresh()
            if(slot!=null&&session==null){open(requireNotNull(slot))}
            else if(sourceId!=null&&!createdSource&&session==null&&entitlement.permits(Feature.DOCUMENT_CREATION)){
                val created=MediaTransactions.snapshot{
                    val after=requireNotNull(repo.dao.load(sourceId))
                    val before=after.inspection.baselineId?.let{repo.dao.load(it)}
                    withContext(Dispatchers.IO){store.create(after,before,photos,entitlement)}
                }
                open(created);createdSource=true;refresh()
            }
        }
    }
    val locked=LocalProtectionLocked.current
    // A result may arrive while Activity recreation is reopening the saved slot.
    // Wait for that work (and any biometric unlock) instead of dropping the result.
    LaunchedEffect(pendingSaveUri,busy,locked,accessAllowed){
        val destination=pendingSaveUri
        if(destination!=null&&!busy&&!locked&&accessAllowed){
            val file=pendingFile(pendingExport)
            val id=pendingExportSlot
            pendingSaveUri=null;pendingExport=null;pendingExportSlot=null
            runWork{
                try{
                    requireNotNull(file);requireNotNull(id)
                    withContext(Dispatchers.IO){
                        VerifiedFileDelivery.writeNew(file,
                            {requireNotNull(ctx.contentResolver.openInputStream(destination))},
                            {requireNotNull(ctx.contentResolver.openOutputStream(destination,"w"))})
                        store.markShared(id)
                    }
                    if(slot==id)open(id)
                    refresh()
                }finally{withContext(NonCancellable+Dispatchers.IO){file?.parentFile?.deleteRecursively()}}
            }
        }
    }
    // Restore a staged conflict after Activity recreation. Never persist its password.
    LaunchedEffect(conflictUri,conflict,busy,passwordUri,locked,accessAllowed){
        val retry=conflictUri
        if(retry!=null&&conflict==null&&!busy&&passwordUri==null&&!locked&&accessAllowed){
            conflictUri=null
            importUri(retry)
        }
    }
    // With an active document, retain new arrivals until the user explicitly imports them.
    // In particular, a new intent must not discard a signature or editor modal.
    LaunchedEffect(incomingUri,busy,passwordUri,conflict,conflictUri,session,locked,chooseProperty,newLeaseProperty,accessAllowed){
        if(accessAllowed&&incomingUri!=null&&!busy&&!locked&&session==null&&passwordUri==null&&conflict==null&&
            conflictUri==null&&!chooseProperty&&newLeaseProperty==null)importUri(incomingUri)
    }
    DisposableEffect(Unit){onDispose{session?.close();conflict?.incoming?.close()}}
    BackHandler(enabled=busy||session!=null){if(!busy)closeCurrent()}
    fun dismissConflict(){conflict?.incoming?.close();conflict=null;conflictUri?.let(::consume);conflictUri=null}
    if(!locked)conflict?.let{c->
        AlertDialog(onDismissRequest={if(!busy)dismissConflict()},title={Text(l.s(R.string.exchange_conflict))},
            text={Text(l.s(R.string.exchange_conflict_note)+"\n"+c.existing.joinToString("\n"){l.s(R.string.revision_number,it.revision)+" · "+it.hash.take(12)})},
            confirmButton={TextButton(enabled=!busy,onClick={runWork{
                // Detach the staged conflict so disposal cannot delete files during the save.
                val uri=conflictUri;conflict=null;conflictUri=null
                try{val id=withContext(Dispatchers.IO){store.keep(c.incoming)};open(id);refresh();uri?.let(::consume)}
                finally{c.incoming.close()}
            }}){Text(l.s(R.string.exchange_keep_both))}},
            dismissButton={TextButton(enabled=!busy,onClick=::dismissConflict){Text(l.s(R.string.cancel))}})
    }
    if(!locked)passwordUri?.let{uri->PasswordDialog(l,false,{passwordUri=null;consume(uri)}){password->passwordUri=null;importUri(uri,password)}}
    if(!locked&&encryptDialog)PasswordDialog(l,true,{encryptDialog=false;exportTarget=null}){password->
        encryptDialog=false;val target=exportTarget;exportTarget=null;export("share",target,password)
    }
    if(!locked)exportChoice?.let{(mode,target)->
        AlertDialog(onDismissRequest={exportChoice=null},title={Text(l.s(R.string.exchange_send_to))},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                TextButton(onClick={
                    exportChoice=null
                    if(mode=="encrypted"){exportTarget=target;encryptDialog=true}else export(mode,target)
                },modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_copy))}
                session?.takeIf{it.devicePolicy&&it.ready&&!it.closed&&it.status!=DocumentStatus.REJECTED}?.let{d->
                    d.parties.filter{d.decision(it.id("id"))==null}.forEach{p->
                        TextButton(onClick={
                            exportChoice=null
                            if(mode=="encrypted"){exportTarget=p.id("id");encryptDialog=true}else export(mode,p.id("id"))
                        },modifier=Modifier.fillMaxWidth()){Text(l.partyRole(p)+" · "+p.text("name"))}
                    }
                }
            }
        },confirmButton={},dismissButton={TextButton(onClick={exportChoice=null}){Text(l.s(R.string.cancel))}})
    }
    if(!locked&&chooseProperty)LeasePropertyPicker(l,properties,{chooseProperty=false}){p->chooseProperty=false;error=false;newLeaseProperty=p}
    if(!locked)newLeaseProperty?.let{p->
        val key="new-lease:"+p.id
        leaseEditors.SaveableStateProvider(key){
            fun close(){newLeaseProperty=null;leaseEditors.removeState(key)}
            LeaseEditor(l,LeaseTerms.from(p),::close,entitlement.permits(Feature.LEASE_BUILDER),busy,
                l.leaseHeader(p.name,p.address,p.owner,p.tenant),error){terms->
                runWork{
                    val id=withContext(Dispatchers.IO){store.createLease(p,terms,entitlement,photos)}
                    close();open(id);refresh()
                }
            }
        }
    }
    // Outside key(stamp): reopening the same revision after rotation must
    // restore its unsaved text, but a different revision must never inherit it.
    val editSession=session
    val currentEditKey=editSession?.let{s->slot?.let{"edit-lease:$it:${s.hash}"}}
    LaunchedEffect(currentEditKey,busy){
        if(!busy&&currentEditKey!=null&&editingLeaseKey!=null&&editingLeaseKey!=currentEditKey){
            editingLeaseKey?.let(leaseEditors::removeState);editingLeaseKey=null
        }
    }
    if(!locked&&editSession!=null&&currentEditKey!=null&&editingLeaseKey==currentEditKey){
        editSession.lease?.let{terms->
            leaseEditors.SaveableStateProvider(currentEditKey){
                val i=editSession.current.inspection
                fun close(){editingLeaseKey=null;leaseEditors.removeState(currentEditKey)}
                LeaseEditor(l,terms,::close,editSession.editable&&entitlement.permits(Feature.LEASE_BUILDER),busy,
                    l.leaseHeader(i.propertyName,i.address,i.owner,i.tenant),error){value->
                    mutate(onSuccess=::close){copy->
                        if(copy.hash!=editSession.hash)throw StaleSavedCopy()
                        copy.putLease(value,entitlement)
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()){
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error)Text(l.s(R.string.exchange_error),color=MaterialTheme.colorScheme.error)
        val s=session
        if(!locked&&incomingUri!=null&&s!=null&&!busy&&passwordUri==null&&conflict==null&&conflictUri==null){
            Card(Modifier.fillMaxWidth()){
                Column(Modifier.padding(12.dp)){
                    Text(l.s(R.string.exchange_open_received))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        TextButton(onClick={importUri(incomingUri)}){Text(l.s(R.string.exchange_import))}
                        TextButton(onClick={consume(incomingUri)}){Text(l.s(R.string.cancel))}
                    }
                }
            }
        }
        if(s==null){
            if(leaseMode){
                if(entitlement.permits(Feature.LEASE_BUILDER)){
                    Button(enabled=!busy&&properties.any{it.address.isNotBlank()},onClick={chooseProperty=true},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.lease_new))}
                    if(properties.none{it.address.isNotBlank()})Text(l.s(R.string.lease_property_required),style=MaterialTheme.typography.bodySmall)
                }else OutlinedButton(onClick=onPlans,modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.lease_new)+" · "+l.s(R.string.premium))}
            }
            Button(enabled=!busy,onClick={importLauncher.launch(arrayOf(Container.MIME,"application/zip","application/octet-stream","*/*"))},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_import))}
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=12.dp)){
                item{Text(l.s(if(leaseMode)R.string.lease_neutral else R.string.exchange_intro),style=MaterialTheme.typography.bodyMedium)}
                items(listing.filter{!leaseMode||it.isLease||it.leaseReference!=null},key={it.slot}){d->Card(enabled=!busy,onClick={runWork{open(d.slot)}},modifier=Modifier.fillMaxWidth()){
                    Column(Modifier.padding(12.dp)){Text(d.title,style=MaterialTheme.typography.titleMedium);if(d.isLease)Text(l.s(R.string.lease_agreement));d.leaseReference?.let{Text(l.s(R.string.lease_appendix)+" · "+l.kind(it.kind))};Text(l.s(R.string.revision_number,d.revision));if(d.partyNames.isNotEmpty())Text(d.partyNames.joinToString(" · "),style=MaterialTheme.typography.bodySmall)}
                }}
            }
        }else key(stamp){
            var adding by remember{mutableStateOf(false)}
            var reviewing by remember{mutableStateOf<String?>(null)}
            var signing by remember{mutableStateOf<ReviewStamp?>(null)}
            var rejecting by remember{mutableStateOf<ReviewStamp?>(null)}
            // Preserve only attachment handoff progress for this exact session/party.
            // Returning from an external viewer can trigger biometric relock.
            // The acknowledgement and any drawn signature must be entered again.
            val openedAttachments=remember(s,reviewing){mutableStateListOf<Int>()}
            LaunchedEffect(locked){if(locked){signing=null;rejecting=null}}
            var editing by remember{mutableStateOf<Item?>(null)}
            var editingRecord by remember{mutableStateOf<HandoverRecord?>(null)}
            var editingPhoto by remember{mutableStateOf<Photo?>(null)}
            var confirmation by remember{mutableStateOf<String?>(null)}
            var roomAction by remember{mutableStateOf<Pair<String,InspectionRoom?>?>(null)}
            var addingItem by remember{mutableStateOf<String?>(null)}
            var removal by remember{mutableStateOf<Pair<Int,(PortableSession)->Unit>?>(null)}
            val current=s.current
            val lease=s.lease
            val reference=s.leaseReference
            var chooseAppendix by remember{mutableStateOf(false)}
            val eligible=inspections.filter{i->i.completedAt!=null&&i.propertyId==current.inspection.propertyId&&
                i.address==current.inspection.address&&i.owner==current.inspection.owner&&i.tenant==current.inspection.tenant&&i.kind in setOf(CheckKind.MOVE_IN.name,CheckKind.MOVE_OUT.name)}
            val mayEdit=s.editable&&entitlement.permits(Feature.DOCUMENT_CREATION)
            val signedCount=s.signed.count{it.text("decision")=="SIGN"}
            val baseline=s.baseline
            val reports=remember{File(s.stage,"reports").listFiles().orEmpty().filter{it.extension=="pdf"}}
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=12.dp)){
                item{
                    TextButton(enabled=!busy,onClick={closeCurrent()}){Text(l.s(R.string.back))}
                    if(lease!=null)Text(l.s(R.string.lease_agreement),style=MaterialTheme.typography.titleLarge)
                    reference?.let{ref->
                        Text(l.s(R.string.lease_appendix)+" · "+l.kind(ref.kind),style=MaterialTheme.typography.titleLarge)
                        Text(l.s(R.string.lease_agreement)+" · "+l.s(R.string.revision_number,ref.agreementRevision))
                        Text("ID: "+ref.agreementId,style=MaterialTheme.typography.labelSmall)
                        Text(l.s(R.string.document_checksum)+": "+ref.agreementSha256,style=MaterialTheme.typography.labelSmall)
                        if(!s.leaseParentAvailable)Text(l.s(R.string.lease_parent_missing),color=MaterialTheme.colorScheme.error)
                    }
                    Text(s.title,style=MaterialTheme.typography.headlineSmall)
                    Text(l.statusName(s.status),color=MaterialTheme.colorScheme.primary)
                    Text(l.s(R.string.revision_number,s.revision)+" · "+l.s(R.string.exchange_progress,signedCount,s.parties.size))
                    Text("ID: "+s.id,style=MaterialTheme.typography.labelSmall)
                    Text(l.s(R.string.document_checksum)+": "+s.hash,style=MaterialTheme.typography.labelSmall)
                    Text(l.s(R.string.exchange_disclaimer),style=MaterialTheme.typography.bodySmall)
                    TextButton(enabled=!busy,onClick={runWork{
                        integrity=try{withContext(Dispatchers.IO){store.open(requireNotNull(slot)).close()};true}catch(e:CancellationException){throw e}catch(_:Exception){false}
                    }}){Text(l.s(R.string.verify_document))}
                    integrity?.let{Text(l.s(if(it)R.string.document_integrity_ok else R.string.document_integrity_failed),color=if(it)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)}
                }
                if(lease!=null)item{
                    l.leaseHeader(current.inspection.propertyName,current.inspection.address,current.inspection.owner,current.inspection.tenant).filter{it.second.isNotBlank()}.forEach{(field,value)->Text(field,style=MaterialTheme.typography.labelMedium);Text(value)}
                    l.leaseLines(lease).forEach{(field,value)->Text(field,style=MaterialTheme.typography.labelMedium);Text(value);Spacer(Modifier.height(6.dp))}
                    if(mayEdit)OutlinedButton(enabled=!busy,onClick={error=false;editingLeaseKey=currentEditKey},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.edit))}
                }
                if(lease!=null){
                    item{
                        Text(l.s(R.string.lease_appendix),style=MaterialTheme.typography.titleLarge)
                        if(s.allSigned&&s.status!=DocumentStatus.ANNULLED&&entitlement.permits(Feature.LEASE_BUILDER)){
                            OutlinedButton(enabled=!busy,onClick={chooseAppendix=true},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.lease_add_appendix))}
                        }
                    }
                    items(listing.filter{it.leaseReference?.matches(s.id,s.revision,s.hash)==true},key={"appendix-"+it.slot}){d->
                        Card(enabled=!busy,onClick={runWork{open(d.slot)}},modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(12.dp)){
                                Text(l.kind(requireNotNull(d.leaseReference).kind),style=MaterialTheme.typography.titleMedium)
                                Text(l.s(R.string.revision_number,d.revision))
                                Text(d.partyNames.joinToString(" · "),style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item{
                    Text(l.s(R.string.exchange_participants),style=MaterialTheme.typography.titleLarge)
                    Text(l.s(R.string.exchange_device_rule),style=MaterialTheme.typography.bodySmall)
                    if(s.ready&&!s.devicePolicy&&!s.allSigned)Text(l.s(R.string.exchange_legacy_revision),color=MaterialTheme.colorScheme.error)
                    s.recipient?.let{target->Text(l.s(R.string.exchange_for_signing)+": "+l.partyRole(s.party(target))+" · "+s.party(target).text("name"),style=MaterialTheme.typography.titleSmall)}
                    s.localParticipantId?.let{pid->s.parties.firstOrNull{it.id("id")==pid}?.let{Text(l.s(R.string.exchange_this_device)+": "+l.partyRole(it)+" · "+it.text("name"),style=MaterialTheme.typography.bodyMedium)}}
                }
                items(s.parties,key={it.id("id")}){p->
                    val pid=p.id("id");val decision=s.decision(pid)
                    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                        Text(p.text("name")+" · "+l.partyRole(p),style=MaterialTheme.typography.titleMedium)
                        Text(when(decision?.text("decision")){"SIGN"->l.s(R.string.exchange_copy_signed)+" "+p.text("name");"REJECT"->l.s(R.string.exchange_rejected);else->l.s(R.string.exchange_waiting)})
                        decision?.let{d->Text(d.text("at"));if(d.text("decision")=="SIGN"){Text(l.s(R.string.exchange_ack));PortableImage(l,s.file(d.text("path")),100)}else Text(d.text("reason"))}
                        if(mayEdit&&reference==null)TextButton(enabled=!busy,onClick={mutate{it.removeParty(pid)}}){Text(l.s(R.string.delete))}
                        if(s.canDecide(pid)){
                            Row{Button(enabled=!busy&&integrity==true,onClick={reviewing=pid}){Text(l.s(R.string.sign))};TextButton(enabled=!busy&&integrity==true,onClick={runCatching{s.reviewStamp(pid)}.onSuccess{rejecting=it}.onFailure{error=true}}){Text(l.s(R.string.exchange_reject))}}
                        }
                        if(s.devicePolicy&&s.ready&&!s.closed&&s.status!=DocumentStatus.REJECTED&&decision==null){
                            OutlinedButton(enabled=!busy,onClick={export("share",pid)},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_send_to))}
                        }
                    }}
                }
                if(mayEdit&&reference==null)item{
                    OutlinedButton(enabled=!busy,onClick={adding=true},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_add_party))}
                }
                if(s.editable)item{
                    if(!mayEdit)Text(l.s(R.string.premium),style=MaterialTheme.typography.bodySmall)
                    Button(enabled=!busy&&mayEdit&&s.canPrepare,onClick={confirmation="ready"},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_ready))}
                    if(lease!=null&&!s.canPrepare)Text(l.s(R.string.lease_required),style=MaterialTheme.typography.bodySmall)
                }
                item{
                    OutlinedButton(enabled=!busy,onClick={exportChoice="share" to null},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_share))}
                    OutlinedButton(enabled=!busy,onClick={exportChoice="encrypted" to null},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_encrypted))}
                    OutlinedButton(enabled=!busy,onClick={exportChoice="save" to null},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.save)+" .rentpdf")}
                    OutlinedButton(enabled=!busy,onClick={importLauncher.launch(arrayOf("*/*"))},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.exchange_import))}
                    if(!s.editable&&entitlement.permits(Feature.DOCUMENT_CREATION))TextButton(enabled=!busy,onClick={confirmation="revision"}){Text(l.s(R.string.new_revision))}
                    if(!s.closed&&entitlement.permits(Feature.DOCUMENT_CREATION))Row{
                        TextButton(enabled=!busy,onClick={confirmation="ANNULLED"}){Text(l.s(R.string.exchange_annulled))}
                        TextButton(enabled=!busy,onClick={confirmation="ARCHIVED"}){Text(l.s(R.string.exchange_archived))}
                    }
                }
                item{
                    Text(l.s(R.string.pdf_report),style=MaterialTheme.typography.titleLarge)
                    if(s.allSigned&&s.status!=DocumentStatus.ANNULLED){
                        ExchangeChoice(l.s(R.string.pdf_language),listOf("system")+supportedLanguages,options.language,{languageName(l,it)}){options=options.copy(language=it);pdf=null}
                        if(entitlement.permits(Feature.BILINGUAL_PDF,current.inspection.propertyId))
                            ExchangeChoice(l.s(R.string.second_language),listOf("")+supportedLanguages,options.second,{languageName(l,it)}){options=options.copy(second=it);pdf=null}
                        ExchangeChoice(l.s(R.string.paper),listOf("A4","A3"),options.paper,{it}){options=options.copy(paper=it);pdf=null}
                        ExchangeChoice(l.s(R.string.photos_per_page),listOf("2","4","6","9","12"),options.photosPerPage.toString(),{it}){options=options.copy(photosPerPage=it.toInt());pdf=null}
                        if(baseline!=null&&options.photosPerPage==9)Text(l.s(R.string.pdf_photo_pairs_note),style=MaterialTheme.typography.bodySmall)
                        Button(enabled=!busy,onClick={runWork{
                            val id=requireNotNull(slot)
                            val f=withContext(Dispatchers.IO){
                                val copy=store.open(id)
                                try{
                                    val result=finalPdf(ctx,copy,options.forEntitlement(entitlement,current.inspection.propertyId,signed=true))
                                    try{store.save(id,copy)}catch(t:Throwable){result.parentFile?.deleteRecursively();throw t}
                                    result
                                }finally{copy.close()}
                            }
                            open(id);pdf=f
                        }},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.generate_pdf))}
                    }
                    if(reports.isNotEmpty())Text(l.s(R.string.exchange_enclosed_pdf),style=MaterialTheme.typography.bodySmall)
                    reports.forEach{f->TextButton(enabled=!busy,onClick={runWork{
                        incomingPdf=withContext(Dispatchers.IO){ReportFiles.copyReceived(File(ctx.filesDir,"reports"),current.inspection.copy(observedDate=current.inspection.portableDate()),f)}
                    }}){Text(ReportFiles.name(current.inspection.copy(observedDate=current.inspection.portableDate())))}}
                    (pdf?:incomingPdf)?.let{PdfViewer(l,it)}
                }
                item{
                    Text(l.s(R.string.documents),style=MaterialTheme.typography.titleLarge)
                    s.document.getJSONArray("attachments").objects().forEachIndexed{index,a->
                        Text(a.optString("name",a.text("path")))
                        OutlinedButton(enabled=!busy,onClick={runWork{
                            openAttachment(s,a)
                        }}){Text(l.s(R.string.documents))}
                        if(mayEdit)TextButton(enabled=!busy,onClick={removal=R.string.document_delete to {draft:PortableSession->draft.removeAttachment(index)}}){Text(l.s(R.string.delete))}
                    }
                    if(mayEdit)OutlinedButton(enabled=!busy,onClick={attachmentLauncher.launch(arrayOf("*/*"))},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.documents)+" +")}
                    s.document.getJSONArray("annotations").objects().filterNot{it.has("photoId")}.forEach{a->PortableImage(l,s.file(a.text("path")),200)}
                }
                if(lease==null){
                item{Text(l.s(R.string.exchange_content),style=MaterialTheme.typography.titleLarge);Text(current.inspection.address);Text(l.kind(current.inspection.kind))
                    val date=current.inspection.portableDate()
                    if(mayEdit)DateField(l,R.string.inspection_date,date,enabled=!busy,allowClear=false){value->mutate{it.setInspectionDate(value)}}
                    else Text(l.s(R.string.inspection_date)+": "+l.dateOnly(date))
                }
                if(mayEdit)item{OutlinedButton(enabled=!busy,onClick={roomAction="add" to null},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.add_room))}}
                current.rooms.forEach{r->
                    item{
                        Text(l.room(r.room.kind,r.room.name),style=MaterialTheme.typography.titleMedium)
                        if(mayEdit){
                            Row{
                                TextButton(enabled=!busy,onClick={roomAction="rename" to r.room},modifier=Modifier.weight(1f)){Text(l.s(R.string.edit))}
                                TextButton(enabled=!busy,onClick={roomAction="copy" to r.room},modifier=Modifier.weight(1f)){Text(l.s(R.string.copy))}
                                TextButton(enabled=!busy,onClick={removal=R.string.delete_draft_room to {draft:PortableSession->draft.removeRoom(r.room.id)}},modifier=Modifier.weight(1f)){Text(l.s(R.string.delete))}
                            }
                        }
                    }
                    items(r.items,key={it.item.id}){entry->
                        Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                            Text(l.element(entry.item)+" · "+l.condition(entry.item.condition),modifier=if(mayEdit)Modifier.fillMaxWidth().clickable(enabled=!busy){editing=entry.item}.padding(vertical=8.dp)else Modifier)
                            listOf(entry.item.comment,entry.item.damageSize,entry.item.repairCost,l.dateOnly(entry.item.repairDue),entry.item.repairStatus).filter{it.isNotBlank()}.forEach{Text(it)}
                            if(entry.item.needsRepair)Text(l.s(R.string.repair_needed))
                            entry.photos.forEach{p->PortablePhoto(l,s,p,200)
                                if(mayEdit)Row{
                                    TextButton(enabled=!busy,onClick={editingPhoto=p},modifier=Modifier.weight(1f)){Text(l.s(R.string.mark_edit))}
                                    TextButton(enabled=!busy,onClick={removal=R.string.delete_photo_warning to {draft:PortableSession->draft.removePhoto(entry.item.id,p.id)}},modifier=Modifier.weight(1f)){Text(l.s(R.string.delete_photo))}
                                }
                            }
                            if(mayEdit){
                                Row{
                                    TextButton(enabled=!busy,onClick={editing=entry.item},modifier=Modifier.weight(1f)){Text(l.s(R.string.edit))}
                                    TextButton(enabled=!busy,onClick={removal=R.string.delete_element to {draft:PortableSession->draft.removeItem(entry.item.id)}},modifier=Modifier.weight(1f)){Text(l.s(R.string.delete))}
                                }
                                AddPhotos(entry.item.id,false)
                            }
                        }}
                    }
                    if(mayEdit)item{OutlinedButton(enabled=!busy,onClick={addingItem=r.room.id},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.add_element))}}
                }
                item{Text(l.s(R.string.handover),style=MaterialTheme.typography.titleLarge)}
                RecordKind.entries.forEach{category->
                item{
                    Text(l.recordKind(category.name),style=MaterialTheme.typography.titleMedium)
                    if(mayEdit)OutlinedButton(enabled=!busy,onClick={editingRecord=HandoverRecord(inspectionId=current.inspection.id,category=category.name,label="",recordDate=DateOnly.today().toString())},modifier=Modifier.fillMaxWidth()){Text(l.s(R.string.add_record))}
                }
                items(current.records.filter{it.category==category.name},key={it.id}){r->
                    Text(r.label,style=MaterialTheme.typography.titleMedium);l.recordLines(r).forEach{(k,v)->Text("$k: $v")}
                    current.photosFor(r.id).forEach{p->
                        PortablePhoto(l,s,p,200)
                        if(mayEdit)TextButton(enabled=!busy,onClick={removal=R.string.delete_photo_warning to {draft:PortableSession->draft.removePhoto(r.id,p.id,true)}}){Text(l.s(R.string.delete_photo))}
                    }
                    if(mayEdit){
                        Row{
                            TextButton(enabled=!busy,onClick={editingRecord=r},modifier=Modifier.weight(1f)){Text(l.s(R.string.edit))}
                            TextButton(enabled=!busy,onClick={removal=R.string.delete_record_warning to {draft:PortableSession->draft.removeRecord(r.id)}},modifier=Modifier.weight(1f)){Text(l.s(R.string.delete))}
                        }
                        AddPhotos(r.id,true)
                    }
                }
                }
                baseline?.let{old->
                    item{Text(l.s(R.string.comparison),style=MaterialTheme.typography.titleLarge);RecordComparison(l,old,current){p->PortablePhoto(l,s,p,130)}}
                    items(compare(old,current)){r->
                        Text(l.room(r.room.kind,r.room.name)+" · "+l.element((r.after?:r.before)!!.item)+" · "+l.change(r.change))
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Column(Modifier.weight(1f)){Text(l.s(R.string.before));r.before?.let{Text(l.condition(it.item.condition));Text(it.item.comment);it.photos.forEach{p->PortablePhoto(l,s,p,130)}}}
                            Column(Modifier.weight(1f)){Text(l.s(R.string.after));r.after?.let{Text(l.condition(it.item.condition));Text(it.item.comment);it.photos.forEach{p->PortablePhoto(l,s,p,130)}}}
                        }
                    }
                }
                }
            }
            if(!locked&&chooseAppendix)AlertDialog(
                onDismissRequest={chooseAppendix=false},title={Text(l.s(R.string.lease_add_appendix))},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    if(eligible.isEmpty())Text(l.s(R.string.lease_no_completed))
                    eligible.forEach{i->
                        TextButton(enabled=!busy,onClick={
                            chooseAppendix=false
                            runWork{
                                val agreement=requireNotNull(slot)
                                val id=withContext(Dispatchers.IO){
                                    MediaTransactions.snapshot{
                                        val after=requireNotNull(repo.dao.load(i.id))
                                        store.createLeaseAppendix(agreement,after,photos,entitlement)
                                    }
                                }
                                open(id);refresh()
                            }
                        },modifier=Modifier.fillMaxWidth()){
                            Text(l.kind(i.kind)+" · "+l.dateOnly(i.portableDate()))
                        }
                    }
                }},confirmButton={TextButton(onClick={chooseAppendix=false}){Text(l.s(R.string.cancel))}})
            if(mayEdit)editingRecord?.let{r->RecordDialog(l,r,photos,r.valueCurrency,{editingRecord=null}){value->editingRecord=null;mutate{it.putRecord(value)}}}
            if(mayEdit)editingPhoto?.let{p->PhotoEditor(l,s.file(p.original),p.marks,{editingPhoto=null}){marks->editingPhoto=null;mutate{it.annotatePhoto(p.id,marks)}}}
            if(adding)PartyDialog(l,{adding=false},mayEdit){name,role,custom->adding=false;mutate{it.addParty(name,role,custom)}}
            if(!locked)reviewing?.let{id->SigningReviewDialog(l,s,id,{reviewing=null},openedAttachments,{a->openAttachment(s,a)}){stamp->
                reviewing=null;signing=stamp
            }}
            if(!locked)signing?.let{review->SigningDialog(l,s.party(review.participantId),{signing=null}){strokes->
                signing=null;mutate(material=false){it.requireReview(review);it.sign(review.participantId,strokes,true)}
            }}
            if(!locked)rejecting?.let{review->
                var reason by remember{mutableStateOf("")}
                AlertDialog(onDismissRequest={rejecting=null},title={Text(l.s(R.string.exchange_reject))},text={OutlinedTextField(reason,{reason=it.take(10000)},label={Text(l.s(R.string.comment))})},
                    confirmButton={TextButton(enabled=reason.isNotBlank(),onClick={rejecting=null;mutate(material=false){it.requireReview(review);it.reject(review.participantId,reason)}}){Text(l.s(R.string.confirm))}},dismissButton={TextButton(onClick={rejecting=null}){Text(l.s(R.string.cancel))}})
            }
            if(mayEdit)editing?.let{item->PortableItemDialog(l,item,{editing=null}){value->editing=null;mutate{it.editItem(value)}}}
            if(mayEdit)roomAction?.let{(action,room)->DraftRoomDialog(l,action,room,{roomAction=null}){kind,name->
                roomAction=null
                mutate{session->when(action){"rename"->session.renameRoom(requireNotNull(room).id,name);"copy"->session.copyRoom(requireNotNull(room).id,name);else->session.addRoom(kind,name)}}
            }}
            if(mayEdit)addingItem?.let{roomId->
                var kind by remember{mutableStateOf(ElementKind.OTHER.name)}
                var name by remember{mutableStateOf("")}
                AlertDialog(onDismissRequest={addingItem=null},title={Text(l.s(R.string.add_element))},text={Column{
                    Choice(l.s(R.string.element),ElementKind.entries.map{it.name},kind,{l.element(Item(roomId=roomId,logicalId=it,kind=it))}){kind=it}
                    OutlinedTextField(name,{name=it.take(300)},label={Text(l.s(R.string.custom_name))},modifier=Modifier.fillMaxWidth())
                }},confirmButton={TextButton(enabled=kind!=ElementKind.OTHER.name||name.isNotBlank(),onClick={addingItem=null;mutate{it.addItem(roomId,ElementKind.valueOf(kind),name)}}){Text(l.s(R.string.save))}},
                    dismissButton={TextButton(onClick={addingItem=null}){Text(l.s(R.string.cancel))}})
            }
            if(mayEdit)removal?.let{(msg,action)->AlertDialog(onDismissRequest={removal=null},text={Text(l.s(msg))},
                confirmButton={TextButton(enabled=mayEdit,onClick={removal=null;mutate(block=action)}){Text(l.s(R.string.delete))}},
                dismissButton={TextButton(onClick={removal=null}){Text(l.s(R.string.cancel))}})}
            confirmation?.let{action->
                AlertDialog(onDismissRequest={confirmation=null},text={Text(l.s(if(action=="ready")R.string.exchange_lock else if(action=="revision")R.string.revision_warning else R.string.exchange_confirm_status))},
                    confirmButton={TextButton(enabled=entitlement.permits(Feature.DOCUMENT_CREATION),onClick={
                        confirmation=null
                        when(action){"ready"->mutate{it.prepare()};"revision"->runWork{open(withContext(Dispatchers.IO){store.newRevision(requireNotNull(slot),entitlement)});refresh()};else->mutate{it.setLifecycle(action)}}
                    }){Text(l.s(R.string.confirm))}},dismissButton={TextButton(onClick={confirmation=null}){Text(l.s(R.string.cancel))}})
            }
        }
    }
}
@Composable internal fun DraftRoomDialog(l:Labels,action:String,room:InspectionRoom?,close:()->Unit,save:(RoomKind,String)->Unit){
    var kind by rememberSaveable{mutableStateOf(room?.kind?:RoomKind.ENTRY.name)}
    var name by rememberSaveable{mutableStateOf(room?.name.orEmpty())}
    AlertDialog(onDismissRequest=close,title={Text(l.s(when(action){"rename"->R.string.edit;"copy"->R.string.copy;else->R.string.add_room}))},text={Column{
        if(action=="add")Choice(l.s(R.string.room_type),RoomKind.entries.map{it.name},kind,{l.room(it,"")}){kind=it}
        OutlinedTextField(name,{name=it.take(300)},label={Text(l.s(R.string.custom_name))},modifier=Modifier.fillMaxWidth())
        if(action=="copy")Text(l.s(R.string.copy_room_layout),style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(onClick={save(RoomKind.valueOf(kind),name)}){Text(l.s(R.string.save))}},dismissButton={TextButton(onClick=close){Text(l.s(R.string.cancel))}})
}
@Composable private fun PortableItemDialog(l:Labels,initial:Item,close:()->Unit,save:(Item)->Unit){
    var value by remember(initial.id){mutableStateOf(initial)}
    @Composable fun field(label:Int,text:String,max:Int=100000,change:(String)->Unit){
        OutlinedTextField(text,{change(it.take(max))},label={Text(l.s(label))},modifier=Modifier.fillMaxWidth())
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnClickOutside=false)){
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(l.element(initial),style=MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    field(R.string.custom_name,value.name,300){value=value.copy(name=it)}
                    Choice(l.s(R.string.condition),Condition.entries.map{it.name},value.condition,l::condition){value=value.copy(condition=it)}
                    field(R.string.comment,value.comment){value=value.copy(comment=it)}
                    field(R.string.damage_size,value.damageSize){value=value.copy(damageSize=it)}
                    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(value.needsRepair,{value=value.copy(needsRepair=it)});Text(l.s(R.string.repair_needed))}
                    field(R.string.repair_cost,value.repairCost){value=value.copy(repairCost=it)}
                    DateField(l,R.string.repair_due,value.repairDue){value=value.copy(repairDue=it)}
                    field(R.string.repair_status,value.repairStatus){value=value.copy(repairStatus=it)}
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick=close,modifier=Modifier.weight(1f)){Text(l.s(R.string.cancel))}
                    Button(onClick={save(value)},modifier=Modifier.weight(1f)){Text(l.s(R.string.save))}
                }
            }
        }
    }
}
@Composable internal fun PortablePhoto(l:Labels,s:PortableSession,p:Photo,height:Int){
    var zoom by remember(p.id){mutableStateOf(false)}
    Box(Modifier.clickable{zoom=true}){PortableImage(l,s.file(p.annotation?:p.original),height)}
    if(p.annotation!=null)Text(l.s(R.string.mark_annotated),style=MaterialTheme.typography.labelSmall)
    if(zoom)PhotoZoom(l,s.file(p.original),p.annotation?.let(s::file)){zoom=false}
}
@Composable internal fun PortableImage(l:Labels,file:File,height:Int){
    var failed by remember(file){mutableStateOf(false)}
    val bitmap by produceState<Bitmap?>(null,file){
        try{value=withContext(Dispatchers.IO){MarkRenderer.oriented(file,1200)}}
        catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
    }
    if(failed)Text(l.s(R.string.exchange_review_failed),color=MaterialTheme.colorScheme.error)
    else bitmap?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxWidth().height(height.dp))}
        ?:Box(Modifier.fillMaxWidth().height(height.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}
}
@Composable private fun ExchangeChoice(label:String,values:List<String>,selected:String,display:(String)->String,choose:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    Box{OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(label+": "+display(selected))};DropdownMenu(open,{open=false}){values.forEach{v->DropdownMenuItem(text={Text(display(v))},onClick={choose(v);open=false})}}}
}
@Composable private fun PartyDialog(l:Labels,dismiss:()->Unit,saveAllowed:Boolean=true,save:(String,PartyRole,String)->Unit){
    var name by remember{mutableStateOf("")};var role by remember{mutableStateOf(PartyRole.OWNER)};var custom by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=dismiss,title={Text(l.s(R.string.exchange_add_party))},text={Column{
        OutlinedTextField(name,{name=it},label={Text(l.s(R.string.name))})
        ExchangeChoice(l.s(R.string.role),PartyRole.entries.map{it.name},role.name,{l.roleName(PartyRole.valueOf(it))}){role=PartyRole.valueOf(it)}
        if(role==PartyRole.CUSTOM)OutlinedTextField(custom,{custom=it},label={Text(l.s(R.string.role))})
    }},confirmButton={TextButton(enabled=saveAllowed&&name.isNotBlank()&&(role!=PartyRole.CUSTOM||custom.isNotBlank()),onClick={save(name,role,custom)}){Text(l.s(R.string.save))}},dismissButton={TextButton(onClick=dismiss){Text(l.s(R.string.cancel))}})
}
@Composable private fun SigningDialog(l:Labels,p:JSONObject,dismiss:()->Unit,save:(List<List<Point>>)->Unit){
    var ack by remember{mutableStateOf(false)};var strokes by remember{mutableStateOf<List<List<Point>>>(emptyList())}
    var active by remember{mutableStateOf<List<Point>>(emptyList())}
    AlertDialog(onDismissRequest=dismiss,title={Text(p.text("name")+" · "+l.partyRole(p))},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            Text(l.s(R.string.exchange_disclaimer))
            Row{Checkbox(ack,{ack=it});Text(l.s(R.string.exchange_ack),Modifier.padding(top=12.dp))}
            Text(l.s(R.string.draw_signature))
            SignatureInk(strokes+listOf(active),Modifier.fillMaxWidth().height(150.dp).pointerInput(Unit){
                fun point(p:Offset)=Point((p.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f),(p.y/size.height.coerceAtLeast(1)).coerceIn(0f,1f))
                detectDragGestures(onDragStart={active=listOf(point(it))},onDragEnd={if(active.size>=2)strokes=strokes+listOf(active);active=emptyList()},onDragCancel={active=emptyList()}){change,_->change.consume();active=active+point(change.position)}
            })
            TextButton(onClick={strokes=emptyList();active=emptyList()}){Text(l.s(R.string.clear_signature))}
        }
    },confirmButton={TextButton(enabled=ack&&strokes.isNotEmpty(),onClick={save(strokes)}){Text(l.s(R.string.sign))}},dismissButton={TextButton(onClick=dismiss){Text(l.s(R.string.cancel))}})
}

@Composable private fun PasswordDialog(l:Labels,creating:Boolean,dismiss:()->Unit,submit:(String)->Unit){
    var password by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=dismiss,title={Text(l.s(if(creating)R.string.exchange_encrypted else R.string.exchange_password))},
        text={Column{Text(l.s(R.string.exchange_password_hint));OutlinedTextField(password,{password=it},label={Text(l.s(R.string.exchange_password))},visualTransformation=PasswordVisualTransformation(),singleLine=true)}},
        confirmButton={TextButton(enabled=password.length >= (if(creating)8 else 1),onClick={submit(password)}){Text(l.s(R.string.confirm))}},
        dismissButton={TextButton(onClick=dismiss){Text(l.s(R.string.cancel))}})
}
