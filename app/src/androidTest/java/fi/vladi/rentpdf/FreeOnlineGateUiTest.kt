package fi.vladi.rentpdf

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.ui.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FreeOnlineGateUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun freeRequiresInternetButOfflineManualAndDraftArePreserved(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val l=Labels(localizedContext(context,"en"))
        val blocked=mutableStateOf(true)
        ui.setContent { MaterialTheme {
            FreeOnlineGate(l,blocked.value){
                var draft by remember{mutableStateOf("initial")}
                OutlinedTextField(draft,{draft=it},modifier=Modifier.testTag("work-draft"))
            }
        } }
        ui.onNodeWithTag("free-offline-gate").assertIsDisplayed()
        ui.onNodeWithTag("work-draft").assertDoesNotExist()
        ui.onNodeWithTag("open-manual").performScrollTo().performClick()
        ui.onNodeWithTag("manual-body").assertIsDisplayed()
        ui.onNodeWithTag("close-manual").performClick()
        ui.runOnIdle{blocked.value=false}
        ui.onNodeWithTag("free-offline-gate").assertDoesNotExist()
        ui.onNodeWithTag("work-draft").performTextReplacement("unsaved inspection")
        ui.runOnIdle{blocked.value=true}
        ui.onNodeWithTag("free-offline-gate").assertIsDisplayed()
        ui.runOnIdle{blocked.value=false}
        ui.onNodeWithTag("work-draft").assertTextContains("unsaved inspection")
    }
}
