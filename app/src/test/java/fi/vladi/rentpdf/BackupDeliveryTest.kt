package fi.vladi.rentpdf

import fi.vladi.rentpdf.backup.BackupDelivery
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class BackupDeliveryTest {
    @get:Rule val folder=TemporaryFolder()

    @Test fun completeDeliveryIsVerifiedAndExistingDestinationIsNeverOpenedForWriting(){
        val source=folder.newFile("source.rentbackup").apply{writeBytes(ByteArray(100_000){(it%251).toByte()})}
        val target=folder.newFile("target.rentbackup")
        BackupDelivery.writeNew(source,{target.inputStream()},{target.outputStream()})
        assertArrayEquals(source.readBytes(),target.readBytes())
        val old=target.readBytes()
        var opened=false
        assertTrue(runCatching{BackupDelivery.writeNew(source,{target.inputStream()},{opened=true;target.outputStream()})}.isFailure)
        assertFalse(opened)
        assertArrayEquals(old,target.readBytes())
    }

    @Test fun providerThatTruncatesOrChangesTheOutputCannotReportSuccess(){
        val source=folder.newFile("source.rentbackup").apply{writeBytes(ByteArray(100_000){(it%251).toByte()})}
        val transforms=listOf<(ByteArray)->ByteArray>(
            {it.copyOf(it.size-10)},
            {it.copyOf().apply{this[10]=(this[10].toInt() xor 1).toByte()}},
            {it+byteArrayOf(42)}
        )
        transforms.forEach{transform->
            var delivered=byteArrayOf()
            assertTrue(runCatching {
                BackupDelivery.writeNew(source,{delivered.inputStream()},{
                    object:ByteArrayOutputStream(){
                        override fun close(){delivered=transform(toByteArray());super.close()}
                    }
                })
            }.isFailure)
            assertFalse(source.readBytes().contentEquals(delivered))
        }
    }

    @Test fun unreadableProviderFailsWithoutOpeningExistingDocumentForWrite(){
        val source=folder.newFile("source.rentbackup").apply{writeText("encrypted example")}
        var opened=false
        assertTrue(runCatching{
            BackupDelivery.writeNew(source,{throw java.io.IOException("No read permission")},{opened=true;ByteArrayOutputStream()})
        }.isFailure)
        assertFalse(opened)
    }

    @Test fun pendingFileNameCanOnlyIdentifyAnEncryptedCacheFile(){
        val name=UUID.randomUUID().toString()+".rentbackup"
        assertEquals(File(folder.root,name),BackupDelivery.pendingFile(folder.root,name))
        listOf("", "../"+name, "/tmp/"+name, "plain.zip", "abc.rentbackup").forEach{
            assertNull(BackupDelivery.pendingFile(folder.root,it))
        }
    }
}
