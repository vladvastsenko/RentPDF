package fi.vladi.rentpdf

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.*
import fi.vladi.rentpdf.media.PhotoStore
import fi.vladi.rentpdf.pdf.PdfOptions
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.exchangeName
import fi.vladi.rentpdf.ui.localizedContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Uses the real ZIP/archive saver and importer with independent local stores/bindings.
 * Simulates installations on one emulator; does not certify physical Android/iOS interoperability. */
@RunWith(AndroidJUnit4::class)
class MultiParticipantExchangeTest{
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val ctx=instrumentation.targetContext
    private val ink=listOf(listOf(Point(.1f,.2f),Point(.8f,.8f)))
    private val labels=Labels(localizedContext(ctx,"en"))
    private class Installation(val root:File,val name:String){
        private val devices=mutableMapOf<String,SigningDevice>()
        fun store(ctx:android.content.Context)=ExchangeStore(ctx,root){doc->
            synchronized(devices){devices.getOrPut(doc){testDevice("$name:$doc")}}
        }
    }
    private fun fixtures(name:String)=instrumentation.context.assets.open(name).use{it.readBytes()}
    private inline fun <T> PortableSession.useSession(block:(PortableSession)->T):T=try{block(this)}finally{close()}
    private fun ExchangeStore.accept(raw:ByteArray,password:String?=null)=(import(raw.inputStream(),password) as ImportResult.Accepted).slot
    private fun ExchangeStore.export(slot:String,target:String?=null,password:String?=null):Pair<String,ByteArray>{
        val name=open(slot).useSession{labels.exchangeName(it,target,password!=null)}
        val file=shareCopy(slot,name,target,password)
        try{return file.name to file.readBytes()}finally{file.parentFile!!.deleteRecursively()}
    }
    private fun ExchangeStore.decide(slot:String,target:String,reason:String?=null){
        open(slot).useSession{s->
            val stamp=s.reviewStamp(target)
            s.requireReview(stamp)
            if(reason==null)s.sign(target,ink,true)else s.reject(target,reason)
            save(slot,s)
        }
    }

    @Test fun encryptedParallelReturnsMergeAcrossThreeIndependentInstallations()=runBlocking{
        val root=File(ctx.cacheDir,"multi-"+newId()).apply{mkdirs()}
        val owner=Installation(File(root,"owner"),"owner")
        val tenant=Installation(File(root,"tenant"),"tenant")
        val witness=Installation(File(root,"witness"),"witness")
        try{
            val a=owner.store(ctx)
            val p=Property(name="Apartment test",address="Example road 8",owner="Owner",tenant="Tenant")
            val i=Inspection(propertyId=p.id,kind=CheckKind.MOVE_IN.name,propertyName=p.name,address=p.address,owner=p.owner,tenant=p.tenant,observedDate="2027-01-03")
            val slot=a.create(InspectionDetails(i,emptyList(),emptyList(),emptyList()),null,PhotoStore(ctx))
            val ids=a.open(slot).useSession{s->
                s.addParty("Witness",PartyRole.WITNESS,"")
                s.addAttachment("Evidence.txt","text/plain","Synthetic evidence".byteInputStream())
                s.prepare();a.save(slot,s)
                s.parties.map{it.id("id")}
            }
            a.decide(slot,ids[0])
            val hash=a.open(slot).useSession{it.hash}
            val password="Synthetic-ÄΩ-12345"
            val tenantInvite=a.export(slot,ids[1],password)
            val witnessInvite=a.export(slot,ids[2])
            assertNotEquals(tenantInvite.first,witnessInvite.first)
            assertFalse(tenantInvite.first.contains(p.address))
            val b=tenant.store(ctx);val c=witness.store(ctx)
            assertThrows(PasswordRequired::class.java){b.accept(tenantInvite.second)}
            assertTrue(b.list().isEmpty())
            val bslot=b.accept(tenantInvite.second,password)
            val cslot=c.accept(witnessInvite.second)
            b.open(bslot).useSession{s->
                assertEquals(ids[1],s.recipient)
                assertFalse(s.canDecide(ids[0]));assertFalse(s.canDecide(ids[2]))
                assertTrue(s.canDecide(ids[1]))
                val aFile=s.document.getJSONArray("attachments").getJSONObject(0)
                assertEquals("Synthetic evidence",s.file(aFile.text("path")).readText())
            }
            assertEquals(ids[1],b.open(bslot).useSession{it.pendingRecipient})
            // An ordinary copy of an unsigned invitation retains its named recipient.
            val forwarded=b.export(bslot)
            assertTrue(forwarded.first.contains("Tenant",ignoreCase=true))
            val staged=File(root,"forwarded").apply{mkdirs()}
            Container.extract(forwarded.second.inputStream(),staged).useSession{s->assertEquals(ids[1],s.recipient)}
            b.decide(bslot,ids[1]);c.decide(cslot,ids[2])
            tenant.store(ctx).open(bslot).useSession{s->
                assertEquals(ids[1],s.localParticipantId)
                assertFalse(s.canDecide(ids[2]))
            }
            val bReturn=b.export(bslot).second
            val cReturn=c.export(cslot).second
            val stale=a.open(slot)
            try{
                assertEquals(slot,a.accept(cReturn))
                assertEquals(slot,owner.store(ctx).accept(bReturn))
                assertThrows(StaleSavedCopy::class.java){a.save(slot,stale)}
                // Repeated import must not create additional slots or duplicate decisions.
                assertEquals(slot,a.accept(bReturn))
                assertEquals(slot,a.accept(cReturn))
            }finally{stale.close()}
            assertEquals(1,a.list().size)
            a.open(slot).useSession{s->
                assertEquals(hash,s.hash);assertEquals(DocumentStatus.SIGNED,s.status)
                assertEquals(3,s.signed.map{it.text("deviceTag")}.distinct().size)
                assertEquals(ids.toSet(),s.signed.map{it.id("participantId")}.toSet())
                s.signed.forEach{d->assertEquals(d.text("sha256"),Canonical.hash(s.file(d.text("path"))))}
                val pdf=finalPdf(ctx,s,PdfOptions("en","fi"))
                try{
                    PdfRenderer(ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY)).use{assertTrue(it.pageCount>=2)}
                    a.save(slot,s)
                }finally{pdf.parentFile?.deleteRecursively()}
            }
            val completed=a.export(slot)
            assertTrue(completed.first.contains("Signed by all",ignoreCase=true))
            val final=completed.second
            assertEquals(bslot,b.accept(final));assertEquals(cslot,c.accept(final))
            b.open(bslot).useSession{assertTrue(it.allSigned)}
            c.open(cslot).useSession{assertTrue(it.allSigned)}
            val revision=a.newRevision(slot)
            a.open(revision).useSession{s->assertTrue(s.signed.isEmpty());assertNotEquals(hash,s.hash)}
            a.open(slot).useSession{assertTrue(it.allSigned)}
        }finally{root.deleteRecursively()}
    }

    @Test fun addressedInvitationsNeverSilentlySwitchAnUnboundRole(){
        val root=File(ctx.cacheDir,"route-"+newId()).apply{mkdirs()}
        try{
            val a=Installation(File(root,"first"),"first").store(ctx)
            val generic=fixtures("v3-owner-signed.rentpdf")
            val tenant=fixtures("v3-tenant-invitation.rentpdf")
            val slot=a.accept(generic)
            val ids=a.open(slot).useSession{it.parties.map{p->p.id("id")}}
            assertEquals(slot,a.accept(tenant))
            a.open(slot).useSession{s->
                assertEquals(ids[1],s.recipient)
                assertFalse(s.canDecide(ids[2]))
                assertTrue(s.canDecide(ids[1]))
            }
            val witness=ByteArrayOutputStream()
            a.open(slot).useSession{s->s.directTo(ids[2]);Container.write(s,witness)}
            val before=a.saved(slot).readBytes()
            val conflict=a.import(witness.toByteArray().inputStream()) as ImportResult.Conflict
            assertArrayEquals(before,a.saved(slot).readBytes())
            val other=a.keep(conflict.incoming)
            assertNotEquals(slot,other)
            assertEquals(2,a.list().size)
            // A targeted repeat updates its own sibling, not the other role's invitation.
            assertEquals(other,a.accept(witness.toByteArray()))
            assertEquals(slot,a.accept(tenant))
            a.open(other).useSession{assertEquals(ids[2],it.recipient);assertTrue(it.canDecide(ids[2]))}
            a.decide(slot,ids[1])
            a.open(other).useSession{assertFalse(it.canDecide(ids[2]))}
            val ambiguous=a.import(generic.inputStream()) as ImportResult.Conflict
            ambiguous.incoming.close()
            assertEquals(2,a.list().size)
        }finally{root.deleteRecursively()}
    }

    @Test fun concurrentImportsAndStaleDraftCannotLoseReceivedDecisions(){
        val root=File(ctx.cacheDir,"concurrent-"+newId()).apply{mkdirs()}
        val pool=Executors.newFixedThreadPool(2)
        try{
            val device=Installation(File(root,"store"),"merge")
            val start=CountDownLatch(1)
            val first=fixtures("v3-owner-signed.rentpdf")
            val other=fixtures("v3-tenant-signed.rentpdf")
            val slots=listOf(first,other).map{raw->pool.submit<String>{
                check(start.await(30,TimeUnit.SECONDS)){"Concurrent import start timed out"}
                device.store(ctx).accept(raw)
            }}
            start.countDown()
            val ids=slots.map{it.get(60,TimeUnit.SECONDS)}
            assertEquals(ids[0],ids[1])
            val store=device.store(ctx)
            assertEquals(1,store.list().size)
            store.open(ids[0]).useSession{s->assertEquals(2,s.signed.size)}
            val before=store.saved(ids[0]).readBytes()
            val sameDevice=store.import(fixtures("v3-same-device-conflict.rentpdf").inputStream()) as ImportResult.Conflict
            sameDevice.incoming.close()
            assertArrayEquals(before,store.saved(ids[0]).readBytes())
        }finally{pool.shutdownNow();root.deleteRecursively()}
    }

    @Test fun cancelledConflictDoesNotReserveAnUnboundInstallation(){
        val root=File(ctx.cacheDir,"cancel-route-"+newId()).apply{mkdirs()}
        try{
            val a=Installation(File(root,"a"),"A").store(ctx)
            val slot=a.accept(fixtures("v3-owner-signed.rentpdf"))
            val incoming=ByteArrayOutputStream()
            a.open(slot).useSession{s->
                assertNull(s.localParticipantId)
                s.revise();s.prepare()
                // Simulate recovery of a previously exported decision with the same
                // device tag. Its local reservation must not be made on preview.
                s.useDevice(testDevice("A:"+s.id))
                s.sign(s.parties[1].id("id"),ink,true)
                Container.write(s,incoming)
            }
            val conflict=a.import(incoming.toByteArray().inputStream()) as ImportResult.Conflict
            conflict.incoming.close()
            a.open(slot).useSession{s->
                assertNull(s.localParticipantId)
                assertTrue(s.canDecide(s.parties[2].id("id")))
                assertEquals(1,s.signed.size)
            }
        }finally{root.deleteRecursively()}
    }

    @Test fun rejectionReturnsWithoutDiscardingOtherSignatures(){
        val root=File(ctx.cacheDir,"reject-"+newId()).apply{mkdirs()}
        try{
            val a=Installation(File(root,"a"),"A").store(ctx)
            val b=Installation(File(root,"b"),"B").store(ctx)
            val slot=a.accept(fixtures("v3-owner-signed.rentpdf"))
            val signed=a.open(slot).useSession{it.signed.single().id("participantId")}
            val tenant=a.open(slot).useSession{it.parties[1].id("id")}
            val bslot=b.accept(a.export(slot,tenant).second)
            b.decide(bslot,tenant,"Synthetic refusal")
            val result=b.export(bslot).second
            assertEquals(slot,a.accept(result))
            a.open(slot).useSession{s->
                assertEquals(DocumentStatus.REJECTED,s.status)
                assertFalse(s.allSigned)
                assertEquals("SIGN",s.decision(signed)!!.text("decision"))
                assertEquals("Synthetic refusal",s.decision(tenant)!!.text("reason"))
                assertTrue(s.parties.none{s.canDecide(it.id("id"))})
            }
            assertEquals(slot,a.accept(result))
            val name=a.export(slot).first
            assertTrue(name.contains("Rejected",ignoreCase=true))
            assertTrue(name.contains("Tenant",ignoreCase=true))
            val next=a.newRevision(slot)
            a.open(next).useSession{assertTrue(it.signed.isEmpty())}
            a.open(slot).useSession{assertEquals(DocumentStatus.REJECTED,it.status)}
        }finally{root.deleteRecursively()}
    }
    @Test fun leaseAcrossIndependentInstallationsPreservesAllTermsInFinalPdf()=runBlocking<Unit>{
        val root=File(ctx.cacheDir,"lease-multi-"+newId()).apply{mkdirs()}
        val a=Installation(File(root,"landlord"),"landlord").store(ctx)
        val b=Installation(File(root,"tenant"),"tenant").store(ctx)
        val free=Entitlement(Plan.FREE);val premium=Entitlement(Plan.PREMIUM)
        try{
            val p=Property(name="Synthetic lease",address="LEASEADDRESSALPHA 12",owner="LANDLORDALPHA",tenant="TENANTOMEGA")
            val body=(1..120).joinToString("\n"){i->"CLAUSE"+i.toString().padStart(3,'0')+"MARK — Synthetic content agreed by both fictional parties."}
            val terms=LeaseTerms(propertyType="APARTMENTALPHA",area="45 m2",ownerContact="OWNERCONTACTALPHA",tenantContact="TENANTCONTACTOMEGA",
                start="2027-01-01",end="2027-12-31",rent="875.50",currency="EUR",deposit="1200.00",
                payment="PAYMENTALPHA",utilities="UTILITYOMEGA",termination="TERMINATIONALPHA",terms=body)
            assertThrows(IllegalStateException::class.java){a.createLease(p,terms,free,PhotoStore(ctx))}
            val slot=a.createLease(p,terms,premium,PhotoStore(ctx))
            val ids=a.open(slot).useSession{s->
                s.addAttachment("LEASEATTACHMENT.txt","text/plain","Synthetic evidence".byteInputStream())
                s.prepare();a.save(slot,s)
                s.parties.map{it.id("id")}
            }
            a.decide(slot,ids[0])
            val hash=a.open(slot).useSession{s->assertFalse(s.canDecide(ids[1]));s.hash}
            val password="LeaseSynthetic-ÄΩ-12345"
            val invite=a.export(slot,ids[1],password)
            assertFalse(invite.first.contains(p.address));assertFalse(invite.first.contains(p.tenant))
            assertThrows(PasswordRequired::class.java){b.accept(invite.second)}
            assertTrue(runCatching{b.accept(invite.second,"wrong-password")}.isFailure)
            assertTrue(b.list().isEmpty())
            val recipient=b.accept(invite.second,password)
            b.open(recipient).useSession{s->
                assertEquals(terms,s.lease);assertEquals(hash,s.hash)
                assertFalse(s.canDecide(ids[0]));assertTrue(s.canDecide(ids[1]))
                assertThrows(IllegalStateException::class.java){s.putLease(terms.copy(rent="999"),free)}
                assertEquals("Synthetic evidence",s.file(s.document.getJSONArray("attachments").getJSONObject(0).text("path")).readText())
            }
            assertTrue(free.permits(Feature.SIGNING))
            b.decide(recipient,ids[1])
            val returned=b.export(recipient).second
            assertEquals(slot,a.accept(returned));assertEquals(slot,a.accept(returned))
            a.open(slot).useSession{s->
                assertTrue(s.allSigned);assertEquals(terms,s.lease);assertEquals(hash,s.contentHash())
                assertEquals(2,s.signed.map{it.text("deviceTag")}.distinct().size)
                val decisions=Canonical.encode(s.decisions)
                val pdf=finalPdf(ctx,s,PdfOptions("en","fi","A4",4))
                try{
                    PdfRenderer(ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY)).use{assertTrue(it.pageCount>=3)}
                    assertArrayEquals(decisions,Canonical.encode(s.decisions));assertEquals(hash,s.contentHash())
                    a.save(slot,s)
                    // Synthetic fixture only; CI extracts and checks the actual multi-page PDF.
                    val sample=pdf.readBytes();require(sample.size<=1024*1024)
                    val chunks=android.util.Base64.encodeToString(sample,android.util.Base64.NO_WRAP).chunked(2500)
                    android.util.Log.i("RentPDF-QA","SAMPLE_BEGIN ${chunks.size} ${Canonical.hash(sample)}")
                    chunks.forEachIndexed{index,chunk->android.util.Log.i("RentPDF-QA","SAMPLE_PART $index $chunk");Thread.sleep(4)}
                    android.util.Log.i("RentPDF-QA","SAMPLE_END")
                }finally{pdf.parentFile?.deleteRecursively()}
            }
            assertEquals(recipient,b.accept(a.export(slot).second))
            b.open(recipient).useSession{assertTrue(it.allSigned);assertEquals(terms,it.lease)}
            assertThrows(IllegalStateException::class.java){a.newRevision(slot,free)}
            val revision=a.newRevision(slot,premium)
            a.open(revision).useSession{s->assertTrue(s.signed.isEmpty());assertEquals(terms,s.lease);assertNotEquals(hash,s.hash)}
            a.open(slot).useSession{s->assertTrue(s.allSigned);assertEquals(hash,s.hash)}
        }finally{root.deleteRecursively()}
    }

}
