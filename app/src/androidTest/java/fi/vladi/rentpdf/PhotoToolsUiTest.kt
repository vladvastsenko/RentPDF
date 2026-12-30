package fi.vladi.rentpdf

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.media.MarkKind
import fi.vladi.rentpdf.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PhotoToolsUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun freehandIsFirstAndSelectedByDefault(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val file=File.createTempFile("photo-tools",".png",context.cacheDir)
        try{
            val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
            try{file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}}finally{bitmap.recycle()}
            val l=Labels(localizedContext(context,"ru"))
            ui.setContent{MaterialTheme{PhotoEditor(l,file,"[]",{}, {})}}
            assertEquals(listOf(MarkKind.PEN,MarkKind.ARROW,MarkKind.ELLIPSE,MarkKind.RECTANGLE,MarkKind.TEXT),PhotoToolOrder)
            val pen=ui.onNodeWithTag("photo-tool-PEN").assertIsSelected().assertIsDisplayed()
            val arrow=ui.onNodeWithTag("photo-tool-ARROW").assertIsNotSelected()
            assertTrue(pen.fetchSemanticsNode().boundsInRoot.left<arrow.fetchSemanticsNode().boundsInRoot.left)
            arrow.performClick().assertIsSelected()
            pen.assertIsNotSelected()
        }finally{file.delete()}
    }
}
