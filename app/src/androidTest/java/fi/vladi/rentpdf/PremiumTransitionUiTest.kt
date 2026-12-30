package fi.vladi.rentpdf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.NewCheck
import fi.vladi.rentpdf.ui.TemplateEditor
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PremiumTransitionUiTest {
    @get:Rule val ui=createComposeRule()
    private fun labels()=Labels(localizedContext(InstrumentationRegistry.getInstrumentation().targetContext,"en"))
    private fun template()=InspectionTemplate(name="Original",layout=TemplateCodec.encode(listOf(
        TemplateRoom(kind=RoomKind.KITCHEN.name,elements=listOf(TemplateElement(kind="FLOOR")))
    )))

    @Test fun expiredTemplateEditorRetainsUnsavedValuesUntilRestored(){
        val seed=template()
        val allowed=mutableStateOf(true)
        val saved=AtomicReference<InspectionTemplate?>()
        val l=labels()
        ui.setContent { MaterialTheme {
            TemplateEditor(l,seed,"",false,allowed.value,{},{}){saved.set(it)}
        } }
        ui.onNodeWithTag("template-name").performTextReplacement("Unsaved kitchen")
        ui.onNodeWithTag("template-editor").performScrollToNode(hasTestTag("template-save"))
        ui.onNodeWithTag("template-save").assertIsEnabled()
        ui.runOnIdle{allowed.value=false}
        ui.onNodeWithTag("template-editor").performScrollToNode(hasTestTag("template-save"))
        ui.onNodeWithTag("template-save").assertIsNotEnabled()
        assertNull(saved.get())
        ui.runOnIdle{allowed.value=true}
        ui.onNodeWithTag("template-editor").performScrollToNode(hasTestTag("template-name"))
        ui.onNodeWithTag("template-name").assertTextContains("Unsaved kitchen")
        ui.onNodeWithTag("template-editor").performScrollToNode(hasTestTag("template-save"))
        ui.onNodeWithTag("template-save").assertIsEnabled().performClick()
        assertEquals("Unsaved kitchen",saved.get()?.name)
    }

    @Test fun expiredSelectionCannotSilentlySwitchPropertyOrTemplate(){
        val first=Property(name="First")
        val second=Property(name="Second")
        val tpl=template()
        val allowed=mutableStateOf(true)
        val saved=AtomicReference<Pair<String,String?>?>()
        val l=labels()
        ui.setContent { MaterialTheme{
            NewCheck(l,if(allowed.value) listOf(first,second) else listOf(first),true,false,
                emptyList(),second.id,false,if(allowed.value) listOf(tpl) else emptyList(),allowed.value,{},{}){
                    property,_,_,_,template->saved.set(property to template)
                }
        } }
        ui.onNodeWithTag("select-template").performScrollTo().performClick()
        ui.onNodeWithTag("select-template-"+tpl.id).performClick()
        ui.onNodeWithTag("start-inspection").performScrollTo().assertIsEnabled()
        ui.runOnIdle{allowed.value=false}
        ui.onNodeWithTag("start-inspection").performScrollTo().assertIsNotEnabled()
        assertNull(saved.get())
        ui.runOnIdle{allowed.value=true}
        ui.onNodeWithTag("start-inspection").performScrollTo().assertIsEnabled().performClick()
        assertEquals(second.id to tpl.id,saved.get())
    }
}
