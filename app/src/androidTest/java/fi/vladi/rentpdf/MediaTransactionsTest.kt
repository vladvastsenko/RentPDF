package fi.vladi.rentpdf

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.backup.BackupStore
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.documents.DocumentStore
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaTransactionsTest {
    @Test fun cancelledScreenCannotRemoveCommittedFileAndBackupWaitsForImport()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val source=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val destination=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val root=File(ctx.cacheDir,"test-media-transactions-"+newId()).apply{check(mkdirs())}
        val a=File(root,"source").apply{check(mkdirs())}
        val b=File(root,"destination").apply{check(mkdirs())}
        val store=DocumentStore(object:ContextWrapper(ctx){override fun getFilesDir()=a})
        val bytes="Synthetic PDF evidence".toByteArray()
        val staged=CompletableDeferred<ImportedDocument>()
        val rowCommitted=CompletableDeferred<Unit>()
        val allowFinish=CompletableDeferred<Unit>()
        try{
            val p=Property(name="Apartment")
            source.dao().saveProperty(p)
            val operation=launch(Dispatchers.Default){
                MediaTransactions.stageAndCommit(
                    stage={store.importStream(bytes.inputStream(),"evidence.pdf","application/pdf",p.id).also{staged.complete(it)}},
                    commit={doc->
                        source.dao().insertDocument(doc)
                        rowCommitted.complete(Unit)
                        allowFinish.await()
                    },
                    rollback=store::discard
                )
            }
            try{
                withTimeout(10000){rowCommitted.await()}
                val doc=withTimeout(10000){staged.await()}
                assertTrue(store.verify(doc))
                // A snapshot must wait even if the row is already committed:
                // the operation is still completing its file lifecycle.
                val observed=async(start=CoroutineStart.UNDISPATCHED){
                    MediaTransactions.snapshot{source.dao().documents().first().single()}
                }
                assertFalse(observed.isCompleted)
                operation.cancel()
                allowFinish.complete(Unit)
                withTimeout(10000){operation.join()}
                assertTrue(operation.isCancelled)
                assertEquals(doc,withTimeout(10000){observed.await()})
                assertTrue(store.verify(doc))

                val out=ByteArrayOutputStream()
                BackupStore(ctx,source,a).export(out,"synthetic-password")
                BackupStore(ctx,destination,b).restore(out.toByteArray().inputStream(),"synthetic-password")
                assertEquals(doc,destination.dao().documents().first().single())
                assertArrayEquals(bytes,File(b,"documents/${doc.id}/${doc.name}").readBytes())
            }finally{
                allowFinish.complete(Unit)
                operation.cancelAndJoin()
            }
        }finally{source.close();destination.close();root.deleteRecursively()}
    }

    @Test fun failedForeignKeyCommitRemovesOnlyNewStagedFile()=runBlocking{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(ctx,RentDatabase::class.java).build()
        val root=File(ctx.cacheDir,"test-media-rollback-"+newId()).apply{check(mkdirs())}
        val store=DocumentStore(object:ContextWrapper(ctx){override fun getFilesDir()=root})
        try{
            val p=Property(name="Existing apartment")
            db.dao().saveProperty(p)
            val existing=store.importStream("old".byteInputStream(),"existing.pdf","application/pdf",p.id)
            db.dao().insertDocument(existing)
            var rejected:ImportedDocument?=null
            val result=runCatching{
                MediaTransactions.stageAndCommit(
                    stage={store.importStream("new".byteInputStream(),"rejected.pdf","application/pdf",newId()).also{rejected=it}},
                    commit=db.dao()::insertDocument,
                    rollback=store::discard
                )
            }
            assertTrue(result.isFailure)
            assertFalse(store.file(requireNotNull(rejected)).exists())
            assertEquals(listOf(existing),db.dao().documents().first())
            assertTrue(store.verify(existing))
        }finally{db.close();root.deleteRecursively()}
    }
}
