package fi.vladi.rentpdf.billing

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.billingclient.api.Purchase
import org.json.JSONObject
import java.security.KeyStore
import java.security.PublicKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class CachedPremium(val purchase: Purchase, val checked: PremiumPolicy.Time)

internal class PremiumCache(private val context: Context, private val publicKey: PublicKey,
    storageName: String = "premium_store_private", private val alias: String = "rentpdf-premium-cache-v1") {
    private val preferences = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)

    fun time() = PremiumPolicy.Time(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1))

    fun valid(purchase: Purchase): Boolean = purchase.purchaseState == Purchase.PurchaseState.PURCHASED && !purchase.isSuspended &&
        PremiumPolicy.PRODUCT_ID in purchase.products && purchase.packageName == context.packageName &&
        purchase.purchaseToken.isNotBlank() &&
        PremiumPolicy.verify(publicKey, purchase.originalJson, purchase.signature)

    fun load(): CachedPremium? {
        val result = runCatching {
            val raw = preferences.getString("proof", null) ?: return null
            val bytes = Base64.getDecoder().decode(raw)
            require(bytes.size in 29..(64 * 1024))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            val obj = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
            val proof = CachedPremium(Purchase(obj.getString("json"), obj.getString("signature")),
                PremiumPolicy.Time(obj.getLong("wall"), obj.getLong("elapsed"), obj.getInt("boot")))
            proof.takeIf { valid(it.purchase) && PremiumPolicy.usable(it.checked, time()) }
        }.getOrNull()
        if (result == null) clear()
        return result
    }

    fun store(proof: CachedPremium) {
        try {
            require(valid(proof.purchase))
            val obj = JSONObject().put("json", proof.purchase.originalJson).put("signature", proof.purchase.signature)
                .put("wall", proof.checked.wall).put("elapsed", proof.checked.elapsed).put("boot", proof.checked.boot)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            require(cipher.iv.size == 12)
            val bytes = cipher.iv + cipher.doFinal(obj.toString().toByteArray(Charsets.UTF_8))
            check(preferences.edit().putString("proof", Base64.getEncoder().encodeToString(bytes)).commit())
        } catch (_: Exception) {
            clear() // Still allow the current verified session; do not retain stale cached proof.
        }
    }

    fun clear() { runCatching { preferences.edit().remove("proof").commit() } }

    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }
}
