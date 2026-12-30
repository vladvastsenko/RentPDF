package fi.vladi.rentpdf.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Media consists of a physical file and a Room row. A screen's coroutine may be
 * cancelled by rotation, folding or navigation at any suspension point.
 * Once the operation has acquired the gate, finish its commit or rollback on IO
 * before letting the UI coroutine observe cancellation. A queued operation is
 * still cancellable. Backups share the gate to avoid capturing half a mutation.
 */
internal object MediaTransactions {
    private val gate=Mutex()

    suspend fun <T> snapshot(block:suspend ()->T):T=gate.withLock{block()}

    suspend fun <T> mutate(block:suspend ()->T):T=gate.withLock{
        withContext(NonCancellable+Dispatchers.IO){block()}
    }

    /**
     * Only delete newly staged files when committing the row genuinely failed.
     * Cleanup after a successful commit is separate: it must never roll back
     * media that the database already references.
     */
    suspend fun <T,R> stageAndCommit(
        stage:suspend ()->T,
        commit:suspend (T)->R,
        rollback:(T)->Unit,
        afterCommit:(R)->Unit={}
    ):R=mutate{
        val value=stage()
        val saved=try{commit(value)}catch(t:Throwable){
            try{rollback(value)}catch(cleanup:Throwable){if(cleanup!==t)t.addSuppressed(cleanup)}
            throw t
        }
        afterCommit(saved)
        saved
    }
}
