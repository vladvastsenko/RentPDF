package fi.vladi.rentpdf.billing

import fi.vladi.rentpdf.data.Entitlement
import fi.vladi.rentpdf.data.Plan
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal object PremiumPolicy {
    const val PRODUCT_ID = "rentpdf_premium"
    const val TRIAL_DAYS = 7
    const val OFFLINE_DAYS = 7
    private const val OFFLINE_MS = OFFLINE_DAYS * 24L * 60 * 60 * 1000
    private const val CLOCK_SKEW_MS = 60_000L

    data class Time(val wall: Long, val elapsed: Long, val boot: Int)

    /** No offline trial. A cached grant expires after the last successful online
     * store query; wall-clock rollback and monotonic rollback fail closed. */
    fun usable(checked: Time, now: Time): Boolean {
        if (checked.wall <= 0 || checked.elapsed < 0 || now.wall < checked.wall || now.elapsed < 0) return false
        val wallAge = now.wall - checked.wall
        if (wallAge >= OFFLINE_MS) return false
        if (checked.boot == now.boot) {
            val age = now.elapsed - checked.elapsed
            if (age < 0 || age >= OFFLINE_MS || age - wallAge > CLOCK_SKEW_MS ||
                (checked.boot < 0 && wallAge - age > CLOCK_SKEW_MS)) return false
        } else if (checked.boot < 0 || now.boot < 0 || now.boot < checked.boot) {
            // Cannot establish continuity after an ambiguous boot.
            return false
        }
        return true
    }

    fun publicKey(encoded: String): PublicKey? = runCatching {
        require(encoded.isNotBlank())
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }.getOrNull()

    fun verify(key: PublicKey, json: String, signature: String): Boolean = runCatching {
        Signature.getInstance("SHA1withRSA").apply {
            initVerify(key)
            update(json.toByteArray(Charsets.UTF_8))
        }.verify(Base64.getDecoder().decode(signature))
    }.getOrDefault(false)

    /** UI grants are derived from store proof, not data restored from RentPDF. */
    fun entitlement(active: Boolean) = Entitlement(if (active) Plan.PREMIUM else Plan.FREE)
}

enum class PremiumPeriod(val basePlan: String, val billingPeriod: String) {
    MONTH("monthly", "P1M"), YEAR("yearly", "P1Y")
}
data class PremiumOffer(val id: String, val period: PremiumPeriod, val price: String, val trialDays: Int)
enum class PremiumStatus { DISABLED, CHECKING, READY, ACTIVE, PENDING, UNAVAILABLE, OFFLINE }
data class PremiumUiState(
    val entitlement: Entitlement,
    val status: PremiumStatus = PremiumStatus.DISABLED,
    val offers: List<PremiumOffer> = emptyList(),
    val refreshing: Boolean = false,
    val purchasing: Boolean = false,
    val enabled: Boolean = false,
    val purchaseError: Boolean = false
) {
    val canBuy get() = enabled && status == PremiumStatus.READY && !refreshing && !purchasing &&
        !entitlement.premium && offers.isNotEmpty()
}

/** A portable offer description; no SDK or token is used in the view or data model. */
internal data class OfferPhase(val period: String, val priceMicros: Long, val formattedPrice: String,
    val recurring: Boolean, val cycles: Int)

internal fun displayOffer(id: String, plan: PremiumPeriod, phases: List<OfferPhase>): PremiumOffer? {
    val recurring = phases.lastOrNull() ?: return null
    if (!recurring.recurring || recurring.period != plan.billingPeriod ||
        recurring.priceMicros <= 0 || recurring.formattedPrice.isBlank()) return null
    val trial = when {
        phases.size == 1 -> 0
        phases.size == 2 && phases[0].priceMicros == 0L && !phases[0].recurring &&
            phases[0].cycles == 1 && phases[0].period in setOf("P7D", "P1W") -> PremiumPolicy.TRIAL_DAYS
        else -> return null // Do not misrepresent other introductory or prepaid phases.
    }
    return PremiumOffer(id, plan, recurring.formattedPrice, trial)
}
