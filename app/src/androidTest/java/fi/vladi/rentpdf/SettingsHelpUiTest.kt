package fi.vladi.rentpdf

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.SettingsHelp
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SettingsHelpUiTest {
    @get:Rule val ui=createComposeRule()
    private fun labels(language:String)=Labels(localizedContext(InstrumentationRegistry.getInstrumentation().targetContext,language))

    @Test fun linksFollowInterfaceLanguageAndDisclaimerIsReadableWithoutOpeningBrowser(){
        val russian=labels("ru")
        val english=labels("en")
        val current=mutableStateOf(russian)
        val opened=AtomicReference<String?>()
        ui.setContent { MaterialTheme { Column { SettingsHelp(current.value){opened.set(it)} } } }
        ui.onNodeWithTag("open-manual").assertTextContains(russian.s(R.string.help_manual)).performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/ru/",opened.get())
        opened.set(null)
        ui.onNodeWithTag("open-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertTextEquals(russian.s(R.string.help_disclaimer_body))
        assertNull(opened.get())
        ui.onNodeWithTag("open-disclaimer-site").performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/ru/#usage-disclaimer",opened.get())
        ui.onNodeWithTag("close-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertDoesNotExist()
        ui.runOnIdle{current.value=english}
        ui.onNodeWithTag("open-manual").assertTextContains(english.s(R.string.help_manual)).performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/en/",opened.get())
    }

    @Test fun unavailableBrowserShowsErrorButLocalDisclaimerStillWorks(){
        val l=labels("en")
        ui.setContent { MaterialTheme { Column { SettingsHelp(l){throw IllegalArgumentException("No handler")} } } }
        ui.onNodeWithTag("open-manual").performClick()
        ui.onNodeWithText(l.s(R.string.help_link_failed)).assertExists()
        ui.onNodeWithTag("open-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertTextEquals(l.s(R.string.help_disclaimer_body))
        ui.onNodeWithTag("open-disclaimer-site").performClick()
        ui.onNodeWithText(l.s(R.string.help_link_failed)).assertExists()
        ui.onNodeWithTag("close-disclaimer").performClick()
        ui.onNodeWithTag("open-disclaimer").assertIsEnabled()
    }
}
