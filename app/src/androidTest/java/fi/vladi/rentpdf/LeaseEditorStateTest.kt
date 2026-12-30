package fi.vladi.rentpdf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.exchange.LeaseTerms
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.LeaseEditor
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class LeaseEditorStateTest{
    @get:Rule val ui=createComposeRule()
    @Test fun guidedClauseAddsOnlyUserAgreedText(){
        val l=Labels(localizedContext(InstrumentationRegistry.getInstrumentation().targetContext,"en"))
        val saved=AtomicReference<LeaseTerms?>()
        ui.setContent { MaterialTheme { LeaseEditor(l,LeaseTerms(start="2027-01-01",rent="750",terms="Existing"),{}){saved.set(it)} } }
        ui.onNodeWithTag("lease-add-clause").performScrollTo().performClick()
        ui.onNodeWithTag("lease-clause-confirm").assertIsNotEnabled()
        ui.onNodeWithTag("lease-clause-value").performTextInput("As agreed separately")
        ui.onNodeWithTag("lease-clause-confirm").assertIsEnabled().performClick()
        ui.onNodeWithTag("lease-terms").performScrollTo().assertTextContains("Existing",substring=true)
        ui.onNodeWithTag("lease-terms").assertTextContains("Rent adjustments: As agreed separately",substring=true)
    }

    @Test fun restoredEditorKeepsInvalidAndUnsavedTermsUntilGrantReturns(){
        val tester=StateRestorationTester(ui)
        val l=Labels(localizedContext(InstrumentationRegistry.getInstrumentation().targetContext,"en"))
        val initial=LeaseTerms(start="2027-01-01",rent="750",terms="Original")
        val allowed=mutableStateOf(true)
        val saved=AtomicReference<LeaseTerms?>()
        tester.setContent{MaterialTheme{LeaseEditor(l,initial,{ },allowed.value){saved.set(it)}}}
        ui.onNodeWithTag("lease-rent").performScrollTo().performTextReplacement("invalid")
        ui.onNodeWithTag("lease-terms").performScrollTo().performTextReplacement("Unsaved terms")
        ui.onNodeWithTag("lease-save").assertIsNotEnabled()
        tester.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("lease-terms").performScrollTo().assertTextContains("Unsaved terms")
        ui.onNodeWithTag("lease-rent").performScrollTo().assertTextContains("invalid")
            .performTextReplacement("890")
        ui.runOnIdle{allowed.value=false}
        ui.onNodeWithTag("lease-save").assertIsNotEnabled()
        assertNull(saved.get())
        ui.runOnIdle{allowed.value=true}
        ui.onNodeWithTag("lease-save").assertIsEnabled().let{node->
            if(!node.isDisplayed())node.performScrollTo()
            node.performClick()
        }
        assertEquals("890",saved.get()?.rent)
        assertEquals("Unsaved terms",saved.get()?.terms)
    }
}
