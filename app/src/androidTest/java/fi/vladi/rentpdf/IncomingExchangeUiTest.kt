package fi.vladi.rentpdf

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.ExchangeStore
import fi.vladi.rentpdf.media.PhotoStore
import fi.vladi.rentpdf.ui.ExchangeScreen
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class IncomingExchangeUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun activeDocumentDoesNotChangeUntilIncomingFileIsExplicitlyOpened() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val photos = PhotoStore(ctx)
        val store = ExchangeStore(ctx)
        val root = File(ctx.cacheDir, "incoming-ui-" + newId())
        val remote = ExchangeStore(ctx, root) { testDevice("incoming-ui:$it") }
        val suffix = newId().take(6)
        val activeTitle = "Open report $suffix"
        val receivedTitle = "Received report $suffix"
        fun report(title: String): InspectionDetails {
            val p = Property(name = title, address = "Example address", owner = "Owner", tenant = "Tenant")
            val i = Inspection(propertyId = p.id, kind = CheckKind.MOVE_IN.name,
                propertyName = p.name, address = p.address, owner = p.owner, tenant = p.tenant)
            return InspectionDetails(i, emptyList(), emptyList(), emptyList())
        }
        val local = store.create(report(activeTitle), null, photos)
        val remoteSlot = remote.create(report(receivedTitle), null, photos)
        val received = remote.shareCopy(remoteSlot, "received.rentpdf")
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", received)
        val incoming = mutableStateOf<Uri?>(null)
        val l = Labels(localizedContext(ctx, "en"))
        val repo = Repository(RentDatabase.get(ctx))
        try {
            ui.setContent {
                MaterialTheme {
                    ExchangeScreen(l, repo, photos, Settings(),
                        sourceId = null, incomingUri = incoming.value,
                        consumed = { if (incoming.value == it) incoming.value = null })
                }
            }
            ui.waitUntil(20000) {
                ui.onAllNodesWithText(activeTitle).fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText(activeTitle).performClick()
            ui.waitUntil(20000) {
                ui.onAllNodesWithText(l.s(R.string.verify_document)).fetchSemanticsNodes().isNotEmpty()
            }
            ui.runOnIdle { incoming.value = uri }
            ui.onNodeWithText(l.s(R.string.exchange_open_received)).assertExists()
            ui.onNodeWithText(activeTitle).assertExists()
            assertFalse(store.list().any { it.title == receivedTitle })
            // Cancel leaves the open document intact; resending remains possible.
            ui.onNodeWithText(l.s(R.string.cancel)).performClick()
            ui.onNodeWithText(activeTitle).assertExists()
            ui.runOnIdle { assertNull(incoming.value); incoming.value = uri }
            ui.onNodeWithText(l.s(R.string.exchange_import)).performClick()
            ui.waitUntil(20000) {
                ui.onAllNodesWithText(receivedTitle).fetchSemanticsNodes().isNotEmpty()
            }
            ui.waitUntil(20000) { incoming.value == null }
            assertTrue(store.list().any { it.title == receivedTitle })
            ui.onNodeWithText(activeTitle).assertDoesNotExist()
        } finally {
            store.list().filter { it.title == receivedTitle || it.slot == local }
                .forEach { store.saved(it.slot).delete() }
            received.parentFile?.deleteRecursively()
            root.deleteRecursively()
        }
    }
}
