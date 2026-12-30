package fi.vladi.rentpdf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.newId
import fi.vladi.rentpdf.exchange.*
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.SigningReviewDialog
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SigningReviewUiTest{
    @get:Rule val ui=createComposeRule()
    @Test fun reviewRequiresAttachmentAcknowledgementBeforeSignaturePad(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val s=instrumentation.context.assets.open("v3-tenant-invitation.rentpdf").use{
            Container.extract(it,File(ctx.cacheDir,"review-ui-"+newId()).apply{mkdirs()})
        }
        try{
            val tenant=s.parties[1].id("id")
            s.revise()
            s.addAttachment("Evidence.txt","text/plain","Synthetic evidence".byteInputStream())
            s.prepare();s.directTo(tenant);s.useDevice(testDevice("review-ui"))
            val opened=AtomicInteger()
            val receipt=AtomicReference<ReviewStamp?>()
            val l=Labels(localizedContext(ctx,"en"))
            ui.setContent{
                MaterialTheme{
                    SigningReviewDialog(l,s,tenant,{},remember{mutableStateListOf<Int>()}, {opened.incrementAndGet()}, {receipt.set(it)})
                }
            }
            ui.onNodeWithTag("signing-review").assertExists()
            val content=ui.onNodeWithTag("signing-review-content")
            content.performScrollToNode(hasTestTag("signing-review-next"))
            ui.onNodeWithTag("signing-review-next").assertIsNotEnabled()
            content.performScrollToNode(hasText("Evidence.txt"))
            ui.onNodeWithText("Evidence.txt").performClick()
            content.performScrollToNode(hasTestTag("signing-review-attachments"))
            ui.waitUntil(10000){ui.onAllNodes(hasTestTag("signing-review-attachments") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("signing-review-attachments").performClick()
            content.performScrollToNode(hasTestTag("signing-review-next"))
            ui.waitUntil(20000){ui.onAllNodes(hasTestTag("signing-review-next") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("signing-review-next").performClick()
            assertEquals(1,opened.get())
            assertEquals(s.reviewStamp(tenant),receipt.get())
            assertTrue(s.signed.isEmpty())
        }finally{s.close()}
    }
}
