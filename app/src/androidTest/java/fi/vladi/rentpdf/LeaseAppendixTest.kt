package fi.vladi.rentpdf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.*
import fi.vladi.rentpdf.media.PhotoStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LeaseAppendixTest{
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val ctx=instrumentation.targetContext
    private fun store(root:File,tag:String):ExchangeStore{
        val devices=mutableMapOf<String,SigningDevice>()
        return ExchangeStore(ctx,root){id->devices.getOrPut(id){testDevice("$tag:$id")}}
    }
    private fun fixture(store:ExchangeStore,name:String)=instrumentation.context.assets.open(name).use{
        (store.import(it) as ImportResult.Accepted).slot
    }
    private inline fun <T> PortableSession.useSession(block:(PortableSession)->T):T=try{block(this)}finally{close()}

    @Test fun independentlyGeneratedV4RequiresExactSignedParent(){
        val root=File(ctx.cacheDir,"appendix-vector-"+newId())
        try{
            val s=store(root,"vector")
            val child=fixture(s,"v4-linked-handover.rentpdf")
            val expected=instrumentation.context.assets.open("v4-canonical-payload.sha256").bufferedReader().use{it.readText().trim()}
            s.open(child).useSession{c->
                assertEquals(expected,c.hash)
                assertFalse(c.leaseParentAvailable)
                assertFalse(c.canDecide(c.parties.first().id("id")))
            }
            val parent=fixture(s,"v3-lease-signed.rentpdf")
            s.open(child).useSession{c->
                assertTrue(c.leaseParentAvailable)
                assertTrue(c.canDecide(c.parties.first().id("id")))
            }
            s.open(parent).useSession{p->p.setLifecycle("ANNULLED");s.save(parent,p)}
            s.open(child).useSession{c->assertFalse(c.leaseParentAvailable);assertFalse(c.canDecide(c.parties.first().id("id")))}
        }finally{root.deleteRecursively()}
    }

    @Test fun premiumCreationFreezeParentAndSignOnSeparateInstallations(){
        val root=File(ctx.cacheDir,"appendix-"+newId())
        try{
            val owner=store(File(root,"owner"),"owner")
            val tenant=store(File(root,"tenant"),"tenant")
            val parent=fixture(owner,"v3-lease-signed.rentpdf")
            val parentBytes=owner.saved(parent).readBytes()
            val i=owner.open(parent).useSession{it.current.inspection.copy(id=newId(),kind=CheckKind.MOVE_IN.name,
                observedDate="2027-01-03",completedAt=System.currentTimeMillis())}
            val details=InspectionDetails(i,emptyList(),listOf(HandoverRecord(inspectionId=i.id,category="KEY",label="Keys",issued="2")),emptyList())
            assertThrows(IllegalStateException::class.java){
                owner.createLeaseAppendix(parent,details,PhotoStore(ctx),Entitlement(Plan.FREE))
            }
            assertThrows(IllegalArgumentException::class.java){
                owner.createLeaseAppendix(parent,details.copy(inspection=i.copy(tenant="Other tenant")),PhotoStore(ctx),Entitlement(Plan.PREMIUM))
            }
            val child=owner.createLeaseAppendix(parent,details,PhotoStore(ctx),Entitlement(Plan.PREMIUM))
            val people=owner.open(child).useSession{c->
                assertTrue(c.leaseParentAvailable)
                assertEquals(4,c.manifest.getInt("formatVersion"))
                assertThrows(IllegalStateException::class.java){c.addParty("Other",PartyRole.OWNER,"")}
                c.prepare()
                val ids=c.parties.map{it.id("id")}
                c.sign(ids[0],listOf(listOf(Point(.1f,.2f),Point(.8f,.8f))),true)
                assertFalse(c.canDecide(ids[1]))
                owner.save(child,c);ids
            }
            val t=(tenant.import(owner.saved(child).inputStream().use{it.readBytes()}.inputStream()) as ImportResult.Accepted).slot
            tenant.open(t).useSession{c->assertFalse(c.canDecide(people[1]))}
            fixture(tenant,"v3-lease-signed.rentpdf")
            tenant.open(t).useSession{c->
                assertTrue(c.canDecide(people[1]))
                c.sign(people[1],listOf(listOf(Point(.2f,.2f),Point(.7f,.8f))),true)
                tenant.save(t,c)
            }
            val result=tenant.saved(t).inputStream().use{owner.import(it)} as ImportResult.Accepted
            assertEquals(child,result.slot)
            owner.open(child).useSession{c->assertTrue(c.allSigned)}
            assertArrayEquals(parentBytes,owner.saved(parent).readBytes())
            val revision=owner.newRevision(child,Entitlement(Plan.PREMIUM))
            owner.open(revision).useSession{c->
                assertEquals(4,c.manifest.getInt("formatVersion"))
                assertTrue(c.signed.isEmpty())
                assertTrue(c.leaseParentAvailable)
            }
            owner.open(child).useSession{c->assertTrue(c.allSigned)}
        }finally{root.deleteRecursively()}
    }
}
