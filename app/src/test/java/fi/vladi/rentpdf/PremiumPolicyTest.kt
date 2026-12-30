package fi.vladi.rentpdf

import fi.vladi.rentpdf.billing.*
import fi.vladi.rentpdf.data.Feature
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class PremiumPolicyTest {
    private val t=PremiumPolicy.Time(1_800_000_000_000L,10_000L,22)
    private val day=24*60*60*1000L
    @Test fun offlineExpiresAndCannotBeExtendedByClockRollback() {
        assertTrue(PremiumPolicy.usable(t,t.copy(wall=t.wall+6*day,elapsed=t.elapsed+6*day)))
        assertFalse(PremiumPolicy.usable(t,t.copy(wall=t.wall+7*day,elapsed=t.elapsed+7*day)))
        assertFalse(PremiumPolicy.usable(t,t.copy(wall=t.wall-1,elapsed=t.elapsed+day)))
        assertFalse(PremiumPolicy.usable(t,t.copy(wall=t.wall+day,elapsed=t.elapsed+6*day)))
        assertFalse(PremiumPolicy.usable(t,t.copy(wall=t.wall+day,elapsed=1)))
        assertTrue(PremiumPolicy.usable(t,t.copy(wall=t.wall+day,elapsed=1,boot=23)))
        assertFalse(PremiumPolicy.usable(t,t.copy(wall=t.wall+7*day,elapsed=1,boot=23)))
    }

    @Test fun unknownBootCanOnlyUseConsistentClock() {
        val unknown=t.copy(boot=-1)
        assertTrue(PremiumPolicy.usable(unknown,unknown.copy(wall=t.wall+day,elapsed=t.elapsed+day)))
        assertFalse(PremiumPolicy.usable(unknown,unknown.copy(wall=t.wall+day,elapsed=3)))
        assertFalse(PremiumPolicy.usable(t,unknown))
    }

    @Test fun signatureRequiresExactSignedBytesAndTheConfiguredKey() {
        val generator=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}
        val pair=generator.generateKeyPair()
        val key=PremiumPolicy.publicKey(Base64.getEncoder().encodeToString(pair.public.encoded))!!
        val json="""{"productId":"rentpdf_premium","purchaseState":0,"purchaseToken":"synthetic"}"""
        val signature=Base64.getEncoder().encodeToString(Signature.getInstance("SHA1withRSA").apply{
            initSign(pair.private);update(json.toByteArray(Charsets.UTF_8))
        }.sign())
        assertTrue(PremiumPolicy.verify(key,json,signature))
        assertFalse(PremiumPolicy.verify(key,json+" ",signature))
        assertFalse(PremiumPolicy.verify(generator.generateKeyPair().public,json,signature))
        assertFalse(PremiumPolicy.verify(key,json,"not a signature"))
        assertNull(PremiumPolicy.publicKey(""))
        assertNull(PremiumPolicy.publicKey("not-a-key"))
    }

    @Test fun onlyActualEligibleTrialAndRecurringPricesAreAdvertised() {
        val normal=OfferPhase("P1M",2990000,"£2.49",true,0)
        val trial=OfferPhase("P7D",0,"£0.00",false,1)
        assertEquals(PremiumOffer("monthly",PremiumPeriod.MONTH,"£2.49",0),displayOffer("monthly",PremiumPeriod.MONTH,listOf(normal)))
        assertEquals(PremiumOffer("monthly",PremiumPeriod.MONTH,"£2.49",7),displayOffer("monthly",PremiumPeriod.MONTH,listOf(trial,normal)))
        assertEquals(7,displayOffer("monthly",PremiumPeriod.MONTH,listOf(trial.copy(period="P1W"),normal))!!.trialDays)
        assertNull(displayOffer("monthly",PremiumPeriod.MONTH,listOf(trial.copy(period="P3D"),normal)))
        assertNull(displayOffer("monthly",PremiumPeriod.MONTH,listOf(trial.copy(priceMicros=1),normal)))
        assertNull(displayOffer("monthly",PremiumPeriod.MONTH,listOf(trial.copy(cycles=2),normal)))
        assertNull(displayOffer("yearly",PremiumPeriod.YEAR,listOf(normal)))
        assertNull(displayOffer("monthly",PremiumPeriod.MONTH,listOf(normal.copy(recurring=false))))
        assertNull(displayOffer("monthly",PremiumPeriod.MONTH,listOf(normal.copy(priceMicros=0))))
    }

    @Test fun checkoutCannotRunForPendingActiveOrUnverifiedOwners() {
        val free=PremiumPolicy.entitlement(false)
        val premium=PremiumPolicy.entitlement(true)
        assertTrue(free.permits(Feature.SIGNING))
        assertFalse(free.permits(Feature.LEASE_BUILDER))
        assertTrue(premium.permits(Feature.LEASE_BUILDER))
        val ready=PremiumUiState(free,PremiumStatus.READY,listOf(PremiumOffer("monthly",PremiumPeriod.MONTH,"€2.99",0)),enabled=true)
        assertTrue(ready.canBuy)
        assertFalse(ready.copy(status=PremiumStatus.PENDING).canBuy)
        assertFalse(ready.copy(entitlement=premium).canBuy)
        assertFalse(ready.copy(refreshing=true).canBuy)
        assertFalse(ready.copy(purchasing=true).canBuy)
        assertFalse(ready.copy(enabled=false).canBuy)
        assertFalse(ready.copy(offers=emptyList()).canBuy)
    }
}
