package fi.vladi.rentpdf

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.ManualContent
import fi.vladi.rentpdf.ui.supportedLanguages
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

    @Test fun manualAndDisclaimerOpenLocallyAndWebsiteLinksFollowLanguage(){
        val russian=labels("ru")
        val english=labels("en")
        val current=mutableStateOf(russian)
        val opened=AtomicReference<String?>()
        ui.setContent { MaterialTheme { Column { SettingsHelp(current.value){opened.set(it)} } } }
        ui.onNodeWithTag("open-manual").assertTextContains(russian.s(R.string.help_manual)).performClick()
        assertNull(opened.get())
        ui.onNodeWithTag("manual-usage-disclaimer").assertIsDisplayed()
        ui.onNodeWithTag("manual-step-10").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("open-manual-site").performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/ru/",opened.get())
        ui.onNodeWithTag("close-manual").performClick()
        ui.onNodeWithTag("manual-body").assertDoesNotExist()
        opened.set(null)
        ui.onNodeWithTag("open-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertTextEquals(russian.s(R.string.help_disclaimer_body))
        assertNull(opened.get())
        ui.onNodeWithTag("open-disclaimer-site").performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/ru/#usage-disclaimer",opened.get())
        ui.onNodeWithTag("close-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertDoesNotExist()
        ui.runOnIdle{current.value=english}
        opened.set(null)
        ui.onNodeWithTag("open-manual").assertTextContains(english.s(R.string.help_manual)).performClick()
        assertNull(opened.get())
        ui.onNodeWithTag("manual-step-1").assertTextEquals(ManualContent.load(english.context,"en")[1].title)
        ui.onNodeWithTag("open-manual-site").performClick()
        assertEquals("https://vladi.fi/rentpdf/manual/en/",opened.get())
        ui.onNodeWithTag("close-manual").performClick()
    }

    @Test fun allSupportedLanguagesHaveTheEntireManualInTheApk(){
        val context=labels("en").context
        val english=ManualContent.load(context,"en")
        assertEquals(11,english.size)
        supportedLanguages.forEach{language->
            val content=ManualContent.load(context,language)
            assertEquals(language,11,content.size)
            assertTrue(language,content.all{it.title.isNotBlank()&&it.body.isNotBlank()})
            if(language!="en")assertNotEquals(language,english,content)
        }
        assertEquals(english,ManualContent.load(context,"xx"))
        assertEquals(ManualContent.load(context,"nb"),ManualContent.load(context,"no-NO"))
        assertTrue(ManualContent.load(context,"ru-RU")[3].body.contains("свободная линия, стрелка, круг/овал"))
    }

    @Test fun unavailableBrowserShowsErrorButLocalDisclaimerStillWorks(){
        val l=labels("en")
        ui.setContent { MaterialTheme { Column { SettingsHelp(l){throw IllegalArgumentException("No handler")} } } }
        ui.onNodeWithTag("open-manual").performClick()
        ui.onNodeWithTag("manual-body").assertIsDisplayed()
        ui.onNodeWithTag("open-manual-site").performClick()
        ui.onNodeWithText(l.s(R.string.help_link_failed)).assertExists()
        ui.onNodeWithTag("manual-step-10").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("close-manual").performClick()
        ui.onNodeWithTag("open-disclaimer").performClick()
        ui.onNodeWithTag("disclaimer-body").assertTextEquals(l.s(R.string.help_disclaimer_body))
        ui.onNodeWithTag("open-disclaimer-site").performClick()
        ui.onNodeWithText(l.s(R.string.help_link_failed)).assertExists()
        ui.onNodeWithTag("close-disclaimer").performClick()
        ui.onNodeWithTag("open-disclaimer").assertIsEnabled()
    }
}
