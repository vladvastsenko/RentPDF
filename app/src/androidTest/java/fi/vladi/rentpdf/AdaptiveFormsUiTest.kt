package fi.vladi.rentpdf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.Entitlement
import fi.vladi.rentpdf.data.Plan
import fi.vladi.rentpdf.data.Property
import fi.vladi.rentpdf.data.Settings
import fi.vladi.rentpdf.ui.AdaptiveFormActions
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.PropertyDialog
import fi.vladi.rentpdf.ui.SettingsScreen
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class AdaptiveFormsUiTest {
    @get:Rule val ui=createComposeRule()
    private fun labels()=Labels(localizedContext(InstrumentationRegistry.getInstrumentation().targetContext,"en"))

    @Test fun propertyDraftSurvivesRecreationAndRemainsSubjectToCurrentGrant(){
        val tester=StateRestorationTester(ui)
        val original=Property(name="Apartment",address="Original address",owner="Owner",deposit="750")
        val allowed=mutableStateOf(true)
        val result=AtomicReference<Property?>()
        val l=labels()
        tester.setContent{MaterialTheme{PropertyDialog(l,original,{},allowed.value){result.set(it)}}}
        ui.onNodeWithTag("property-name").performScrollTo().performTextReplacement("Updated apartment")
        ui.onNodeWithTag("property-address").performScrollTo().performTextReplacement("New address")
        tester.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("property-name").performScrollTo().assertTextContains("Updated apartment")
        ui.onNodeWithTag("property-address").performScrollTo().assertTextContains("New address")
        ui.runOnIdle{allowed.value=false}
        ui.onNodeWithTag("save-property").assertIsNotEnabled()
        assertNull(result.get())
        ui.runOnIdle{allowed.value=true}
        ui.onNodeWithTag("save-property").assertIsEnabled().performClick()
        assertEquals(original.copy(name="Updated apartment",address="New address"),result.get())
    }

    @Test fun settingsDraftKeepsIntentionallyClearedNameAndUsesLatestUntouchedValues(){
        val tester=StateRestorationTester(ui)
        val settings=mutableStateOf(Settings(name="Previous name",language="en",activePropertyId="old"))
        val result=AtomicReference<Settings?>()
        val l=labels()
        tester.setContent{MaterialTheme{SettingsScreen(l,settings.value,Entitlement(Plan.PREMIUM),null,{},{}){result.set(it)}}}
        ui.onNodeWithTag("settings-name").performTextClearance()
        // A recreated Activity can initially expose defaults until the repository emits its value.
        ui.runOnIdle{settings.value=Settings()}
        tester.emulateSavedInstanceStateRestore()
        val latest=Settings(name="Previous name",theme="dark",language="en",pdfLanguage="fi",activePropertyId="new",remindersEnabled=true)
        ui.runOnIdle{settings.value=latest}
        ui.onNodeWithTag("settings-save").performScrollTo().performClick()
        assertEquals(latest.copy(name=""),result.get())
    }

    @Test fun actionsStackForNarrowWidthOrLargeFontsAndStaySideBySideWhenSpaceAllows(){
        val width=mutableStateOf(420.dp)
        val font=mutableStateOf(1f)
        ui.setContent{
            // Use a controlled density so the same constraints work on both CI emulator profiles.
            CompositionLocalProvider(LocalDensity provides Density(1f,font.value)){
                MaterialTheme{
                    Box(Modifier.width(width.value)){
                        AdaptiveFormActions(
                            secondary={m->OutlinedButton({},modifier=m.testTag("cancel")){Text("Cancel")}},
                            primary={m->Button({},modifier=m.testTag("save")){Text("Save")}}
                        )
                    }
                }
            }
        }
        fun top(tag:String)=ui.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        assertEquals(top("cancel"),top("save"),1f)
        ui.runOnIdle{width.value=300.dp}
        assertTrue(top("save")>top("cancel"))
        ui.runOnIdle{width.value=420.dp;font.value=1.5f}
        assertTrue(top("save")>top("cancel"))
    }
}
