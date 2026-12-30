package fi.vladi.rentpdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.*
import fi.vladi.rentpdf.media.*
import fi.vladi.rentpdf.pdf.PdfOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/** The artifact contains fictional fixture data only. CI also inspects the actual PDF text. */
@RunWith(AndroidJUnit4::class)
class SignedPdfIntegrityTest{
    @Test fun renderSignedComparisonWithBothSnapshotsAndEvidence()=runBlocking<Unit>{
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val root=File(ctx.cacheDir,"pdf-integrity-"+newId()).apply{mkdirs()}
        val s=instrumentation.context.assets.open("v3-tenant-invitation.rentpdf").use{Container.extract(it,root)}
        try{
            s.revise()
            val current=s.document.getJSONObject("inspection")
            val room=current.getJSONArray("rooms").getJSONObject(0)
            val item=room.getJSONArray("items").getJSONObject(0)
            room.put("name","OLDROOMALPHA")
            item.put("name","OLDITEMALPHA").put("comment","OLDCOMMENTALPHA")
            val key=HandoverRecord(inspectionId=current.id("id"),category="KEY",label="OLDKEYALPHA",issued="2",note="OLDKEYNOTE")
            s.putRecord(key)
            val baseline=current.copyJson()
            baseline.put("id",newId()).put("observedDate","2026-01-02")
            val oldRoom=baseline.getJSONArray("rooms").getJSONObject(0)
            oldRoom.put("id",newId())
            val oldItem=oldRoom.getJSONArray("items").getJSONObject(0)
            oldItem.put("id",newId())
            oldItem.getJSONArray("photos").getJSONObject(0).put("id",newId())
            baseline.getJSONArray("records").getJSONObject(0).put("id",newId())
            baseline.getJSONArray("rooms").put(obj("id" to newId(),"sourceId" to newId(),"kind" to "STORAGE","name" to "OLDEMPTYROOM","items" to arr(emptyList<Any>())))

            current.put("kind","MOVE_OUT").put("observedDate","2027-01-02")
            room.put("name","NEWROOMOMEGA")
            item.put("name","NEWITEMOMEGA").put("comment","NEWCOMMENTOMEGA").put("condition","DAMAGED")
            current.getJSONArray("records").getJSONObject(0).put("label","NEWKEYOMEGA").put("note","NEWKEYNOTE")
            current.getJSONArray("rooms").put(obj("id" to newId(),"sourceId" to newId(),"kind" to "GARAGE","name" to "NEWEMPTYROOM","items" to arr(emptyList<Any>())))
            s.document.put("baseline",baseline)
            s.rehash()
            val photo=s.current.rooms.first().items.first().photos.single()
            s.annotatePhoto(photo.id,listOf(PhotoMark(MarkKind.RECTANGLE,MarkColor.entries.first(),listOf(MarkPoint(1000,1000),MarkPoint(9000,9000)),"")))
            // Historical unlinked annotation is supported by the wire format too.
            val bmp=Bitmap.createBitmap(72,48,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.CYAN)}
            val bytes=ByteArrayOutputStream()
            try{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,bytes))}finally{bmp.recycle()}
            val digest=Canonical.hash(bytes.toByteArray())
            val path="annotations/$digest.img"
            s.file(path).apply{parentFile!!.mkdirs();writeBytes(bytes.toByteArray())}
            s.document.getJSONArray("annotations").put(obj("path" to path,"sha256" to digest))
            s.rehash()
            s.addAttachment("ATTACHMENTALPHA.txt","text/plain","Synthetic evidence".byteInputStream())
            s.prepare()
            val ink=listOf(listOf(Point(.1f,.2f),Point(.8f,.8f)))
            s.parties.forEachIndexed{i,p->s.useDevice(testDevice("signed-pdf-$i"));s.sign(p.id("id"),ink,true)}
            val signedHash=s.hash
            val signedDecisions=Canonical.encode(s.decisions)
            val originalBytes=s.file(photo.original).readBytes()
            val pdf=finalPdf(ctx,s,PdfOptions("en","fi","A4",4))
            try{
                PdfRenderer(ParcelFileDescriptor.open(pdf,ParcelFileDescriptor.MODE_READ_ONLY)).use{r->
                    assertTrue(r.pageCount>=5)
                    for(index in 0 until r.pageCount)r.openPage(index).use{page->
                        assertEquals(595,page.width);assertEquals(842,page.height)
                    }
                }
                assertEquals(signedHash,s.contentHash())
                assertArrayEquals(signedDecisions,Canonical.encode(s.decisions))
                assertArrayEquals(originalBytes,s.file(photo.original).readBytes())
                assertEquals("RentPDF_Example 1_2027-01-02.pdf",pdf.name)
                val sample=pdf.readBytes()
                require(sample.size<=512*1024)
                val chunks=android.util.Base64.encodeToString(sample,android.util.Base64.NO_WRAP).chunked(2500)
                android.util.Log.i("RentPDF-QA","SAMPLE_BEGIN ${chunks.size} ${Canonical.hash(sample)}")
                chunks.forEachIndexed{index,chunk->android.util.Log.i("RentPDF-QA","SAMPLE_PART $index $chunk");Thread.sleep(4)}
                android.util.Log.i("RentPDF-QA","SAMPLE_END")
            }finally{pdf.parentFile?.deleteRecursively()}
        }finally{s.close()}
    }
}
