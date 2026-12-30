package fi.vladi.rentpdf

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.IntentCompat

/** Holds URI references only; document contents are validated by ExchangeStore on import. */
internal class IncomingExchangeQueue {
    companion object {
        const val MAX_PENDING = 32
        private const val MAX_URI_LENGTH = 4096
        private fun valid(uri: Uri): Boolean =
            uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
                uri.toString().length <= MAX_URI_LENGTH
    }

    private val pending = mutableStateListOf<Uri>()
    val first: Uri? get() = pending.firstOrNull()

    /**
     * Reject a malformed or overflowing batch as a whole. A duplicate pending
     * reference is harmless; a previously consumed reference may be sent again.
     */
    fun enqueue(uris: List<Uri>): Boolean {
        if (uris.size > MAX_PENDING || uris.any { !valid(it) }) return false
        val additions = uris.distinct().filterNot { it in pending }
        if (pending.size + additions.size > MAX_PENDING) return false
        pending.addAll(additions)
        return true
    }

    fun consume(uri: Uri) { pending.remove(uri) }

    fun save(): ArrayList<String> = ArrayList(pending.map(Uri::toString))

    fun restore(values: List<String>): Boolean {
        if (values.size > MAX_PENDING || values.any { it.length > MAX_URI_LENGTH }) return false
        return enqueue(values.map(Uri::parse))
    }

    /** Untrusted Intent extras can have the wrong type or fail unparcelling. */
    fun receive(intent: Intent?): Boolean {
        if (intent == null) return true
        return try {
            val uris: List<*> = when (intent.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                Intent.ACTION_SEND -> {
                    val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    if (stream != null) listOf(stream) else clipUris(intent)
                }
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                        ?: clipUris(intent)
                else -> return true
            }
            if (uris.isEmpty() || uris.size > MAX_PENDING || uris.any { it !is Uri }) false
            else enqueue(uris.filterIsInstance<Uri>())
        } catch (_: Exception) {
            false
        }
    }

    private fun clipUris(intent: Intent): List<Uri?> {
        val clip = intent.clipData ?: return emptyList()
        if (clip.itemCount > MAX_PENDING) return emptyList()
        return (0 until clip.itemCount).map { clip.getItemAt(it).uri }
    }
}
