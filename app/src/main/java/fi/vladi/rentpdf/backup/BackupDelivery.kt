package fi.vladi.rentpdf.backup

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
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

    /** Do not truncate a pre-existing, non-empty document if a picker/provider
     * unexpectedly returns it. Providers must allow reading the new file to verify it. */
    fun writeNew(source:File,read:()->InputStream,write:()->OutputStream){
        require(source.isFile&&source.length()>0)
        val expectedLength=source.length()
        check(read().use{it.read()==-1}){"Backup destination is not empty"}
        val expected=MessageDigest.getInstance("SHA-256")
        val copied=write().use{out->
            DigestInputStream(source.inputStream(),expected).use{input->input.copyTo(out,65536)}
        }
        check(copied==expectedLength){"Incomplete backup source"}
        val actual=MessageDigest.getInstance("SHA-256")
        val buffer=ByteArray(65536)
        var readBytes=0L
        read().use{input->
            while(true){
                val n=input.read(buffer)
                if(n<0)break
                if(n==0)continue
                readBytes+=n
                check(readBytes<=expectedLength){"Unexpected backup length"}
                actual.update(buffer,0,n)
            }
        }
        check(readBytes==expectedLength&&MessageDigest.isEqual(expected.digest(),actual.digest())){"Backup read-back verification failed"}
    }
}
