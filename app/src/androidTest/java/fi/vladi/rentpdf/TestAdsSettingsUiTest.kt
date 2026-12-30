package fi.vladi.rentpdf

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestAdsSettingsUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun demoAdsOptInIsLocalAndOffInitially(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val prefs=context.getSharedPreferences("debug_test_ads",Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try{
            val labels=Labels(localizedContext(context,"en"))
            ui.setContent{MaterialTheme{TestAdsSettings(labels)}}
            ui.onNodeWithTag("test-ads-switch").assertIsOff().performClick().assertIsOn()
            assertTrue(prefs.getBoolean("enabled",false))
            ui.onNodeWithTag("test-ads-switch").performClick().assertIsOff()
            assertFalse(prefs.getBoolean("enabled",true))
        }finally{prefs.edit().clear().commit()}
    }
}
