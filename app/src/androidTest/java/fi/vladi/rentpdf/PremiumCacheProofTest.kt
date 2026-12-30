package fi.vladi.rentpdf

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.billingclient.api.Purchase
import fi.vladi.rentpdf.billing.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.util.Base64
import java.util.UUID

/** Uses synthetic receipts and a separate test-only Keystore/cache namespace.
 * No Play account, merchant key, real purchase, or production storage is touched. */
@RunWith(AndroidJUnit4::class)
class PremiumCacheProofTest {
    @Test fun onlyMatchingCompletedSignedProofSurvivesEncryptedCache() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val namespace="premium-qa-"+UUID.randomUUID()
        val pair=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
        val cache=PremiumCache(ctx,pair.public,namespace,namespace)
        val prefs=ctx.getSharedPreferences(namespace,Context.MODE_PRIVATE)
        val token="synthetic-purchase-"+UUID.randomUUID()
        fun json(pkg:String=ctx.packageName,product:String=PremiumPolicy.PRODUCT_ID,
                 state:Int=0,purchaseToken:String=token,renewing:Boolean=true)=JSONObject()
            .put("packageName",pkg).put("productId",product).put("productIds",JSONArray().put(product))
            .put("purchaseToken",purchaseToken).put("purchaseState",state).put("acknowledged",true)
            .put("autoRenewing",renewing).put("purchaseTime",System.currentTimeMillis()).toString()
        fun sign(raw:String)=Base64.getEncoder().encodeToString(Signature.getInstance("SHA1withRSA").apply{
            initSign(pair.private);update(raw.toByteArray(Charsets.UTF_8))
        }.sign())
        fun receipt(raw:String)=Purchase(raw,sign(raw))
        try {
            assertNull(cache.load())
            val raw=json()
            val valid=receipt(raw)
            assertEquals(Purchase.PurchaseState.PURCHASED,valid.purchaseState)
            assertTrue(cache.valid(valid))
            assertTrue(cache.valid(receipt(json(renewing=false)))) // cancelled renewal is not expired ownership
            assertFalse(cache.valid(receipt(json(pkg="fi.example.other"))))
            assertFalse(cache.valid(receipt(json(product="other_product"))))
            assertFalse(cache.valid(receipt(json(purchaseToken=""))))
            val pending=receipt(json(state=4))
            assertEquals(Purchase.PurchaseState.PENDING,pending.purchaseState)
            assertFalse(cache.valid(pending))
            assertFalse(cache.valid(Purchase(raw+" ",sign(raw))))
            assertFalse(cache.valid(Purchase(raw,"not-a-signature")))

            cache.store(CachedPremium(valid,cache.time()))
            val saved=prefs.getString("proof",null)
            assertNotNull(saved)
            assertFalse(saved!!.contains(token))
            val reopened=PremiumCache(ctx,pair.public,namespace,namespace).load()
            assertNotNull(reopened)
            assertEquals(token,reopened!!.purchase.purchaseToken)
            assertEquals(raw,reopened.purchase.originalJson)

            // Modifying the encrypted blob must fail closed, not grant Premium.
            val bytes=Base64.getDecoder().decode(saved)
            bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte()
            assertTrue(prefs.edit().putString("proof",Base64.getEncoder().encodeToString(bytes)).commit())
            assertNull(cache.load())
            assertFalse(prefs.contains("proof"))

            // A signed but expired cached grant never becomes active again.
            val old=cache.time().let{it.copy(wall=it.wall-8L*24*60*60*1000)}
            cache.store(CachedPremium(valid,old))
            assertNull(cache.load())
            assertFalse(prefs.contains("proof"))

            cache.store(CachedPremium(valid,cache.time()))
            assertNotNull(cache.load())
            cache.clear()
            assertNull(cache.load())
        } finally {
            cache.clear()
            ctx.deleteSharedPreferences(namespace)
            runCatching { KeyStore.getInstance("AndroidKeyStore").apply{load(null)}.deleteEntry(namespace) }
        }
    }
}
