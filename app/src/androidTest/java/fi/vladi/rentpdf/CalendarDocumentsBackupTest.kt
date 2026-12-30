package fi.vladi.rentpdf

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.backup.*
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.documents.DocumentStore
import fi.vladi.rentpdf.exchange.Canonical
import fi.vladi.rentpdf.media.*
import java.io.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarDocumentsBackupTest {
    @Test fun independentlyEncryptedV4BackupRestoresWithoutAndroidDatabase()=runBlocking{
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val root=File(ctx.cacheDir,"test-independent-backup-"+newId()).apply{mkdirs()}
        try{
            val vector=instrumentation.context.assets.open("rentback-v4-vector.json").bufferedReader(Charsets.UTF_8).use{org.json.JSONObject(it.readText())}
            val encrypted=android.util.Base64.decode(vector.getString("encryptedBase64"),android.util.Base64.DEFAULT)
            val pass=vector.getString("password")
            val clear=ByteArrayOutputStream()
            BackupCipher.decrypt(encrypted.inputStream(),clear,pass)
            assertEquals(vector.getString("plainSha256"),Canonical.hash(clear.toByteArray()))
            val restore=BackupStore(ctx,dest,root)
            assertTrue(runCatching{restore.restore(encrypted.copyOf(encrypted.size-20).inputStream(),pass)}.isFailure)
            assertTrue(dest.dao().properties().first().isEmpty())
            assertEquals(2,restore.restore(encrypted.inputStream(),pass).inserted)
            assertEquals("Synthetic apartment – ÄΩ",dest.dao().property(vector.getString("propertyId"))!!.name)
            assertEquals("Synthetic entry",dest.dao().inspectionTemplate(vector.getString("templateId"))!!.name)
            assertEquals(0,restore.restore(encrypted.inputStream(),pass).inserted)
        }finally{dest.close();root.deleteRecursively()}
    }
    @Test fun backupRoundTripAndConflictAreNonDestructive()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val a=File(ctx.cacheDir,"test-backup-"+newId()).apply{mkdirs()}
        val b=File(ctx.cacheDir,"test-restore-"+newId()).apply{mkdirs()}
        try{
            val repo=Repository(source)
            val p=Property(name="Apartment",leaseStart="2026-12-25")
            repo.dao.saveProperty(p)
            val check=repo.start(p.id,CheckKind.MOVE_IN,null)
            val room=repo.addInspectionRoom(check,RoomKind.KITCHEN,"Kitchen")
            val item=repo.dao.load(check)!!.rooms.single().items.first().item
            repo.update(item.copy(comment="Existing evidence",condition="GOOD"))
            val photoId=newId()
            val photoDir=File(a,"photos").apply{mkdirs()}
            fun image(name:String,format:android.graphics.Bitmap.CompressFormat):File{
                val bitmap=android.graphics.Bitmap.createBitmap(64,48,android.graphics.Bitmap.Config.ARGB_8888)
                try{
                    bitmap.eraseColor(android.graphics.Color.LTGRAY)
                    return File(photoDir,name).apply{outputStream().use{assertTrue(bitmap.compress(format,90,it))}}
                }finally{bitmap.recycle()}
            }
            val original=image("$photoId-original.img",android.graphics.Bitmap.CompressFormat.PNG)
            val preview=image("$photoId-preview.jpg",android.graphics.Bitmap.CompressFormat.JPEG)
            val marks=listOf(PhotoMark(MarkKind.ARROW,MarkColor.RED,listOf(MarkPoint(1000,1000),MarkPoint(8000,8000))))
            val annotation=File(photoDir,"$photoId-annotation.png")
            MarkRenderer.render(original,marks,annotation)
            val photo=Photo(id=photoId,itemId=item.id,original=original.name,preview=preview.name,sha256=Canonical.hash(original),
                annotation=annotation.name,annotationSha256=Canonical.hash(annotation),marks=MarkCodec.encode(marks).toString())
            repo.addPhoto(photo)
            val record=HandoverRecord(inspectionId=check,category=RecordKind.INVENTORY.name,label="Washing machine",
                inventoryKind=InventoryKind.APPLIANCES.name,serialNumber="SAMPLE-123",estimatedValue="250",valueCurrency="EUR")
            repo.saveRecord(record)
            val recordPhotoId=newId()
            val recordOriginal=image("$recordPhotoId-original.img",android.graphics.Bitmap.CompressFormat.PNG)
            val recordPreview=image("$recordPhotoId-preview.jpg",android.graphics.Bitmap.CompressFormat.JPEG)
            val recordPhoto=Photo(id=recordPhotoId,itemId=record.id,original=recordOriginal.name,preview=recordPreview.name,sha256=Canonical.hash(recordOriginal))
            repo.addRecordPhoto(recordPhoto)
            val signature=Signature(inspectionId=check,name="Synthetic signer",role="Tenant",
                strokes=SignatureCodec.encode(listOf(listOf(Point(0f,0f),Point(1f,1f)))))
            repo.dao.insertSignature(signature)
            repo.finish(check)
            val e=CalendarEvent(propertyId=p.id,kind="MAINTENANCE",title="Service",date="2026-12-25")
            repo.dao.saveEvent(e)
            fun pdf(file:File,title:String):File{
                val doc=android.graphics.pdf.PdfDocument()
                try{
                    val page=doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(300,400,1).create())
                    page.canvas.drawText(title,30f,40f,android.graphics.Paint())
                    doc.finishPage(page)
                    file.outputStream().use{doc.writeTo(it)}
                    return file
                }finally{doc.close()}
            }
            val documentId=newId()
            val document=pdf(File(File(File(a,"documents"),documentId).apply{mkdirs()},"Lease.pdf"),"Sample lease")
            repo.dao.insertDocument(ImportedDocument(id=documentId,propertyId=p.id,name=document.name,mime="application/pdf",size=document.length(),sha256=Canonical.hash(document)))
            val report=pdf(File(File(File(a,"reports"),newId()).apply{mkdirs()},"Report.pdf"),"Sample inspection")
            File(report.parentFile,"property.id").writeText(p.id)
            val staged=BackupStore(ctx,source,a).stageExport(File(a,"staged"),"backup-password")
            val delivered=File(a,"export.rentbackup").apply{createNewFile()}
            BackupDelivery.writeNew(staged,{delivered.inputStream()},{delivered.outputStream()})
            val bytes=delivered.readBytes()
            assertArrayEquals(staged.readBytes(),bytes)
            staged.delete()
            val restore=BackupStore(ctx,dest,b)
            assertTrue(runCatching{restore.restore(bytes.inputStream(),"wrong-password")}.isFailure)
            assertTrue(dest.dao().properties().first().isEmpty())
            val result=restore.restore(bytes.inputStream(),"backup-password")
            assertTrue(result.inserted>0);assertEquals(8,result.files)
            assertEquals("Existing evidence",dest.dao().load(check)!!.rooms.single().items.first{it.item.id==item.id}.item.comment)
            assertEquals(e,dest.dao().events().first().single())
            assertEquals(documentId,dest.dao().documents().first().single().id)
            assertEquals(Canonical.hash(original),Canonical.hash(File(File(b,"photos"),original.name)))
            val restoredPdf=File(b,"documents/$documentId/Lease.pdf")
            assertEquals(Canonical.hash(document),Canonical.hash(restoredPdf))
            android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(restoredPdf,android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use{
                assertEquals(1,it.pageCount)
            }
            assertEquals(Canonical.hash(report),Canonical.hash(File(b,"reports/${report.parentFile!!.name}/Report.pdf")))
            assertEquals(Canonical.hash(annotation),Canonical.hash(File(b,"photos/${annotation.name}")))
            assertEquals(photo,dest.dao().photo(photo.id))
            val restoredAnnotation=requireNotNull(android.graphics.BitmapFactory.decodeFile(File(b,"photos/${annotation.name}").path))
            try{assertEquals(64,restoredAnnotation.width);assertEquals(48,restoredAnnotation.height)}finally{restoredAnnotation.recycle()}
            assertEquals(record,dest.dao().record(record.id))
            assertEquals(RecordPhoto.from(check,recordPhoto),dest.dao().recordPhoto(recordPhoto.id))
            assertEquals(Canonical.hash(recordOriginal),Canonical.hash(File(b,"photos/${recordOriginal.name}")))
            assertEquals(signature,dest.dao().signature(signature.id))
            assertNotNull(dest.dao().inspection(check)!!.completedAt)
            val repeated=restore.restore(bytes.inputStream(),"backup-password");assertEquals(0,repeated.inserted);assertEquals(0,repeated.files)
            dest.dao().saveProperty(p.copy(name="Different existing name"))
            assertTrue(runCatching{restore.restore(bytes.inputStream(),"backup-password")}.exceptionOrNull() is BackupConflict)
            assertEquals("Different existing name",dest.dao().property(p.id)!!.name)
            assertEquals(e,dest.dao().events().first().single())
        }finally{source.close();dest.close();a.deleteRecursively();b.deleteRecursively()}
    }
    @Test fun corruptedNestedExchangeFailsBeforeRestoreAndValidSignedCopyRemainsExact()=runBlocking{
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val a=File(ctx.cacheDir,"test-nested-"+newId()).apply{mkdirs()}
        val b=File(ctx.cacheDir,"test-nested-"+newId()).apply{mkdirs()}
        try{
            val p=Property(name="Synthetic apartment")
            source.dao().saveProperty(p)
            val slot=newId()
            val nested=File(File(a,"exchange").apply{mkdirs()},"$slot.rentpdf")
            val good=instrumentation.context.assets.open("v3-lease-signed.rentpdf").use{it.readBytes()}
            nested.writeBytes(good.copyOf(good.size/2))
            val broken=ByteArrayOutputStream()
            assertTrue(runCatching{BackupStore(ctx,source,a).export(broken,"backup-password")}.isFailure)
            assertEquals(0,broken.size())
            val pending=File(a,"staged")
            assertTrue(runCatching{BackupStore(ctx,source,a).stageExport(pending,"backup-password")}.isFailure)
            assertTrue(pending.listFiles().orEmpty().isEmpty())
            nested.writeBytes(good)
            val out=ByteArrayOutputStream()
            BackupStore(ctx,source,a).export(out,"backup-password")
            // Rebuild an authenticated synthetic older backup with an invalid
            // nested document but matching outer size and digest.
            val clear=ByteArrayOutputStream()
            BackupCipher.decrypt(out.toByteArray().inputStream(),clear,"backup-password")
            val files=linkedMapOf<String,ByteArray>()
            java.util.zip.ZipInputStream(clear.toByteArray().inputStream()).use{zip->
                while(true){val e=zip.nextEntry?:break;files[e.name]=zip.readBytes();zip.closeEntry()}
            }
            val corrupt=good.copyOf(good.size/2)
            files["files/exchange/$slot.rentpdf"]=corrupt
            val manifest=org.json.JSONObject(files.getValue("manifest.json").toString(Charsets.UTF_8))
            val entries=manifest.getJSONArray("files")
            for(i in 0 until entries.length())entries.getJSONObject(i).let{entry->
                if(entry.getString("path")=="exchange/$slot.rentpdf")
                    entry.put("size",corrupt.size).put("sha256",Canonical.hash(corrupt))
            }
            files["manifest.json"]=manifest.toString().toByteArray(Charsets.UTF_8)
            val invalidZip=ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(invalidZip).use{zip->files.forEach{(n,v)->
                zip.putNextEntry(java.util.zip.ZipEntry(n));zip.write(v);zip.closeEntry()
            }}
            BackupCipher.encrypt(invalidZip.toByteArray().inputStream(),broken,"backup-password")
            val restore=BackupStore(ctx,dest,b)
            assertTrue(runCatching{restore.restore(broken.toByteArray().inputStream(),"backup-password")}.isFailure)
            assertTrue(dest.dao().properties().first().isEmpty())
            assertFalse(File(b,"exchange/$slot.rentpdf").exists())
            val result=restore.restore(out.toByteArray().inputStream(),"backup-password")
            assertEquals(1,result.files)
            assertEquals(p,dest.dao().property(p.id))
            assertArrayEquals(good,File(b,"exchange/$slot.rentpdf").readBytes())
            assertEquals(0,restore.restore(out.toByteArray().inputStream(),"backup-password").files)
        }finally{source.close();dest.close();a.deleteRecursively();b.deleteRecursively()}
    }
    @Test fun versionThreeIncludesOnlyReferencedLogoAndPresentation()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val a=File(ctx.cacheDir,"test-profile-"+newId()).apply{mkdirs()}
        val b=File(ctx.cacheDir,"test-profile-"+newId()).apply{mkdirs()}
        try{
            val logo=newId()+".png"
            val folder=File(a,"pdf-profile").apply{mkdirs()}
            val bitmap=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888)
            try{File(folder,logo).outputStream().use{assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}}finally{bitmap.recycle()}
            val unused=newId()+".png";File(folder,unused).writeText("unused")
            val profile=BackupPresentation.from(Settings("Vlad","dark","ru","fi","en",remindersEnabled=true,pdfProfile=PdfProfile(preparedBy="Inspector",logo=logo,photosPerPage=6)))
            val out=ByteArrayOutputStream()
            BackupStore(ctx,source,a).export(out,"backup-password",profile)
            val result=BackupStore(ctx,dest,b).restore(out.toByteArray().inputStream(),"backup-password")
            assertEquals(profile,result.presentation);assertEquals(1,result.files)
            assertEquals(Canonical.hash(File(folder,logo)),Canonical.hash(File(b,"pdf-profile/$logo")))
            assertFalse(File(b,"pdf-profile/$unused").exists())
            val badProfile=profile.json().put("device_auth",true)
            assertTrue(runCatching{BackupPresentation.parse(badProfile)}.isFailure)
            val unsafe=profile.json().apply{getJSONObject("profile").put("logo","../private.png")}
            assertTrue(runCatching{BackupPresentation.parse(unsafe)}.isFailure)
        }finally{source.close();dest.close();a.deleteRecursively();b.deleteRecursively()}
    }
    @Test fun versionFourRestoresTemplatesAndSnapshotMarker()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val a=File(ctx.cacheDir,"test-templates-"+newId()).apply{mkdirs()}
        val b=File(ctx.cacheDir,"test-templates-"+newId()).apply{mkdirs()}
        try{
            val repo=Repository(source);val p=Property(name="Example");repo.dao.saveProperty(p)
            val t=InspectionTemplate(name="Entry",layout=TemplateCodec.encode(listOf(TemplateRoom.standard(RoomKind.ENTRY))))
            repo.saveTemplate(t,Entitlement(Plan.PREMIUM))
            val id=repo.start(p.id,CheckKind.MOVE_IN,null,entitlement=Entitlement(Plan.PREMIUM),templateId=t.id)
            val out=ByteArrayOutputStream();BackupStore(ctx,source,a).export(out,"backup-password")
            val restore=BackupStore(ctx,dest,b)
            val result=restore.restore(out.toByteArray().inputStream(),"backup-password")
            assertTrue(result.inserted>0)
            assertEquals(t,dest.dao().inspectionTemplate(t.id))
            assertEquals(t.id,dest.dao().inspection(id)!!.layoutTemplateId)
            assertEquals(0,restore.restore(out.toByteArray().inputStream(),"backup-password").inserted)
            val invalid=t.copy(layout=t.layout.replace("ENTRY","NOT_A_ROOM"))
            assertTrue(runCatching{TemplateCodec.validate(invalid)}.isFailure)
        }finally{source.close();dest.close();a.deleteRecursively();b.deleteRecursively()}
    }
    @Test fun propertyPhotoOriginalIsValidatedAndSurvivesEncryptedBackup()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val a=File(ctx.cacheDir,"test-property-photo-"+newId()).apply{mkdirs()}
        val b=File(ctx.cacheDir,"test-property-photo-"+newId()).apply{mkdirs()}
        val store=DocumentStore(ctx)
        var imported:ImportedDocument?=null
        try{
            val p=Property(name="Apartment");val other=Property(name="Other")
            source.dao().saveProperty(p);source.dao().saveProperty(other)
            val bitmap=android.graphics.Bitmap.createBitmap(64,48,android.graphics.Bitmap.Config.ARGB_8888)
            val output=ByteArrayOutputStream()
            try{assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output))}finally{bitmap.recycle()}
            val bytes=output.toByteArray()
            val photo=store.importPropertyPhoto(bytes.inputStream(),"Interior.png",p.id);imported=photo
            assertEquals("image/png",photo.mime)
            assertArrayEquals(bytes,store.file(photo).readBytes())
            assertTrue(store.verify(photo))
            assertTrue(runCatching{store.importPropertyPhoto("not an image".byteInputStream(),"Fake.jpg",p.id)}.isFailure)
            source.dao().insertDocument(photo)
            assertEquals(photo,source.dao().propertyPhotos(p.id).first().single())
            assertTrue(source.dao().propertyPhotos(other.id).first().isEmpty())
            val asset=File(a,"documents/${photo.id}/${photo.name}")
            asset.parentFile!!.mkdirs();store.file(photo).copyTo(asset)
            val encrypted=ByteArrayOutputStream();BackupStore(ctx,source,a).export(encrypted,"backup-password")
            BackupStore(ctx,dest,b).restore(encrypted.toByteArray().inputStream(),"backup-password")
            val restored=dest.dao().propertyPhotos(p.id).first().single()
            assertEquals(photo,restored)
            assertArrayEquals(bytes,File(b,"documents/${photo.id}/${photo.name}").readBytes())
            store.file(photo).appendText("changed")
            assertFalse(store.verify(photo))
        }finally{imported?.let(store::discard);source.close();dest.close();a.deleteRecursively();b.deleteRecursively()}
    }
    @Test fun folderBackupRequiresPersistedWritePermission(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val folder=BackupFolder(ctx.contentResolver)
        val local=android.net.Uri.parse("file:///data")
        val missing=android.net.Uri.parse("content://fi.vladi.nonexistent/tree/folder")
        val file=File.createTempFile("test-folder-", ".rentbackup",ctx.cacheDir)
        try{
            file.writeText("encrypted backup fixture")
            assertFalse(folder.hasWriteAccess(local))
            assertFalse(folder.hasWriteAccess(missing))
            assertTrue(runCatching{folder.save(missing,file)}.isFailure)
            assertTrue(runCatching{folder.save(local,file)}.isFailure)
        }finally{file.delete()}
    }
    @Test fun documentImportCopiesAndHashesWithoutOverwriting(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val store=DocumentStore(ctx)
        val bytes="lease document".toByteArray()
        val a=store.importStream(bytes.inputStream(),"../Contract.pdf","application/pdf",null)
        val b=store.importStream("other".byteInputStream(),"../Contract.pdf","application/pdf",null)
        try{
            assertEquals(a.name,b.name);assertNotEquals(store.file(a),store.file(b))
            assertEquals(Canonical.hash(bytes),a.sha256);assertArrayEquals(bytes,store.file(a).readBytes())
            assertTrue(runCatching{store.importStream(ByteArrayInputStream(byteArrayOf()),"Empty.pdf","application/pdf",null)}.isFailure)
        }finally{store.discard(a);store.discard(b)}
    }
}
