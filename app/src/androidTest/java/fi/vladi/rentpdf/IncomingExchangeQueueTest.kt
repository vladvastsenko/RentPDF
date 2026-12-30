package fi.vladi.rentpdf

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IncomingExchangeQueueTest {
    private fun file(id: Int) = Uri.parse("content://example.files/return-$id.rentpdf")

    @Test fun viewShareAndMultipleArriveInOrder() {
        val queue = IncomingExchangeQueue()
        assertTrue(queue.receive(Intent(Intent.ACTION_VIEW).setData(file(1))))
        assertTrue(queue.receive(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, file(2))))
        val clip = ClipData.newRawUri("Return", file(3))
        clip.addItem(ClipData.Item(file(4)))
        assertTrue(queue.receive(Intent(Intent.ACTION_SEND_MULTIPLE).apply { clipData = clip }))
        assertTrue(queue.receive(Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(file(5), file(6)))))
        assertEquals((1..6).map { file(it).toString() }, queue.save())
        assertEquals(file(1), queue.first)
    }

    @Test fun exactConsumptionSurvivesRecreationAndNeverDropsAnotherFile() {
        val queue = IncomingExchangeQueue()
        assertTrue(queue.enqueue(listOf(file(1), file(2), file(1))))
        val restored = IncomingExchangeQueue()
        assertTrue(restored.restore(queue.save()))
        assertTrue(restored.enqueue(listOf(file(3))))
        restored.consume(file(2)) // e.g. a manually imported item
        restored.consume(file(2)) // stale callback must not remove the next item
        assertEquals(file(1), restored.first)
        restored.consume(file(1))
        assertEquals(file(3), restored.first)
        assertTrue(restored.enqueue(listOf(file(1)))) // legitimate re-send
        assertEquals(listOf(file(3).toString(), file(1).toString()), restored.save())
    }

    @Test fun untrustedExtrasAndSchemesDoNotCrashOrChangeQueue() {
        val queue = IncomingExchangeQueue()
        assertTrue(queue.enqueue(listOf(file(1))))
        assertTrue(queue.receive(Intent(Intent.ACTION_MAIN)))
        assertFalse(queue.receive(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, "not a URI")))
        assertFalse(queue.receive(Intent(Intent.ACTION_VIEW).setData(Uri.parse("file:///private/report"))))
        assertFalse(queue.receive(Intent(Intent.ACTION_VIEW).setData(Uri.parse("https://example.invalid/report"))))
        assertFalse(queue.receive(Intent(Intent.ACTION_VIEW).setData(Uri.parse("content:/missing-authority"))))
        assertFalse(queue.receive(Intent(Intent.ACTION_VIEW)
            .setData(Uri.parse("content://example.files/" + "a".repeat(4096)))))
        assertFalse(queue.receive(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(
            Intent.EXTRA_STREAM, arrayListOf(file(2), Uri.parse("file:///tmp/no")))))
        assertFalse(queue.restore(listOf(file(2).toString(), "https://example.invalid")))
        assertEquals(listOf(file(1).toString()), queue.save())
    }

    @Test fun limitIsAtomicAndDuplicateAtCapacityIsHarmless() {
        val queue = IncomingExchangeQueue()
        val limit = IncomingExchangeQueue.MAX_PENDING
        val files = (1..limit).map(::file)
        assertTrue(queue.enqueue(files))
        assertTrue(queue.enqueue(listOf(file(1))))
        assertFalse(queue.enqueue(listOf(file(1), file(limit + 1))))
        assertFalse(queue.restore((1..limit+1).map { file(it).toString() }))
        assertEquals(files.map(Uri::toString), queue.save())
        queue.consume(file(1))
        assertTrue(queue.enqueue(listOf(file(limit + 1))))
        assertEquals(file(2), queue.first)
    }

    @Test fun singleShareClipFallbackWorksWithoutStreamExtra() {
        val queue = IncomingExchangeQueue()
        val clip = ClipData.newRawUri("Return", file(1))
        assertTrue(queue.receive(Intent(Intent.ACTION_SEND).apply { clipData = clip }))
        assertEquals(file(1), queue.first)
        assertFalse(queue.receive(Intent(Intent.ACTION_SEND).apply {
            clipData = ClipData.newPlainText("Not a document", "text")
        }))
        assertEquals(listOf(file(1).toString()), queue.save())
    }
}
