package fi.vladi.rentpdf

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.rentpdf.billing.*
import fi.vladi.rentpdf.ui.Labels
import fi.vladi.rentpdf.ui.PlansScreen
import fi.vladi.rentpdf.ui.localizedContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PremiumPlansUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun onlyStoreOffersAreShownAndPendingDoesNotOfferCheckout(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val l=Labels(localizedContext(context,"en"))
        val offer=PremiumOffer("monthly",PremiumPeriod.MONTH,"£2.49",7)
        val state=mutableStateOf(PremiumUiState(PremiumPolicy.entitlement(false),PremiumStatus.READY,
            listOf(offer),enabled=true))
        val selected=AtomicReference<String?>()
        val restores=AtomicInteger()
        ui.setContent{
            MaterialTheme {
                PlansScreen(l,state.value,{restores.incrementAndGet()},{selected.set(it)},{})
            }
        }
        val monthly=ui.onNodeWithTag("premium-monthly")
        monthly.performScrollTo().assertIsEnabled().assertTextContains("£2.49",substring=true)
        ui.onNodeWithText(l.s(R.string.plan_trial,7)).assertExists()
        ui.onNodeWithTag("premium-yearly").assertDoesNotExist()
        monthly.performClick()
        assertEquals("monthly",selected.get())
        ui.runOnIdle{state.value=state.value.copy(status=PremiumStatus.PENDING,offers=emptyList())}
        monthly.assertDoesNotExist()
        ui.onNodeWithText(l.s(R.string.billing_pending)).assertExists()
        ui.onNodeWithTag("premium-restore").performScrollTo().performClick()
        assertEquals(1,restores.get())
        ui.runOnIdle{state.value=state.value.copy(status=PremiumStatus.ACTIVE,entitlement=PremiumPolicy.entitlement(true))}
        monthly.assertDoesNotExist()
        ui.onNodeWithText(l.s(R.string.plan_trial,7)).assertDoesNotExist()
        ui.onNodeWithText(l.s(R.string.plan_sign_free)).assertExists()
    }
}
