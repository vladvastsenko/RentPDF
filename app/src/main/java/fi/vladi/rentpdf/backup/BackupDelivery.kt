package fi.vladi.rentpdf.backup

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** An encrypted archive is complete before a provider is touched. Read back the
 * destination rather than trusting that a successful provider close saved every byte. */
internal object BackupDelivery {
    fun pendingFile(directory:File,name:String):File? {
        if(!name.endsWith(".rentbackup"))return null
        val id=name.removeSuffix(".rentbackup")
        if(runCatching{UUID.fromString(id).toString()}.getOrNull()!=id)return null
        return runCatching{File(directory,name).takeIf{it.canonicalFile.parentFile==directory.canonicalFile}}.getOrNull()
    }

    fun writeNew(source:File,read:()->InputStream,write:()->OutputStream)=
        fi.vladi.rentpdf.data.VerifiedFileDelivery.writeNew(source,read,write)
}
