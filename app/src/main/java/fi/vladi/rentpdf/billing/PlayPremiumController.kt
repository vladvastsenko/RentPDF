package fi.vladi.rentpdf.billing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.android.billingclient.api.*
import fi.vladi.rentpdf.BuildConfig
import fi.vladi.rentpdf.data.PrototypeEntitlements
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.resume

/**
 * Android-specific store adapter. Only Play's current purchased subscriptions
 * with a valid signed receipt can grant access. No Play identifiers are passed
 * to the exchange, PDF, backup, or room database.
 */
class PlayPremiumController(context: Context) {
    private val ctx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val key = PremiumPolicy.publicKey(BuildConfig.BILLING_PUBLIC_KEY)
    private val cache = if (!BuildConfig.DEVELOPER_PREMIUM && key != null) PremiumCache(ctx, key) else null
    private val mutable = MutableStateFlow(PremiumUiState(PrototypeEntitlements.current(),
        enabled = cache != null))
    val state = mutable.asStateFlow()
    private var proof: CachedPremium? = null
    private var loaded = false
    private var job: Job? = null
    private var rerun = false
    private var closed = false
    private data class Launch(val details: ProductDetails, val token: String)
    private val launches = mutableMapOf<String, Launch>()
    private val client = cache?.let {
        BillingClient.newBuilder(ctx).setListener { result, _ ->
            scope.launch {
                if (closed) return@launch
                mutable.value = mutable.value.copy(purchasing = false,
                    purchaseError = result.responseCode !in setOf(BillingClient.BillingResponseCode.OK,
                        BillingClient.BillingResponseCode.USER_CANCELED, BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED))
                // Never unlock based on a UI result or a callback alone. Re-query
                // owned subscriptions (also handles cancellation and already owned).
                refresh()
            }
        }.enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection().build()
    }

    private fun online(): Boolean = runCatching {
        val manager = ctx.getSystemService(ConnectivityManager::class.java)
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    fun refresh() {
        val store = cache ?: return
        val billing = client ?: return
        if (closed) return
        if (job?.isActive == true) { rerun = true; return }
        job = scope.launch {
            try {
                if (!loaded) {
                    proof = withContext(Dispatchers.IO) { store.load() }
                    loaded = true
                }
                applyCached()
                mutable.value = mutable.value.copy(refreshing = true, status = PremiumStatus.CHECKING, offers = emptyList())
                launches.clear()
                // An offline query can be served from Play's cache. Never extend
                // the offline lease when the device has no validated network.
                if (!online() || !withTimeout(20_000L) { connect(billing) }) {
                    offline(); return@launch
                }
                val (result, purchases) = withTimeout(20_000L) { owned(billing) }
                if (result.responseCode != BillingClient.BillingResponseCode.OK || !online()) {
                    offline(); return@launch
                }
                val candidates = purchases.filter { PremiumPolicy.PRODUCT_ID in it.products }
                val valid = candidates.filter(store::valid)
                if (valid.isNotEmpty()) {
                    val checked = CachedPremium(valid.first(), store.time())
                    proof = checked
                    withContext(Dispatchers.IO) { store.store(checked) }
                    mutable.value = mutable.value.copy(entitlement = PremiumPolicy.entitlement(true),
                        status = PremiumStatus.ACTIVE, offers = emptyList(), purchaseError = false)
                    for (purchase in valid.filterNot { it.isAcknowledged }) {
                        // Only verified PURCHASED subscriptions are acknowledged.
                        billing.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken).build()) { _ -> }
                    }
                    return@launch
                }
                // A successful online query without a valid active purchase is
                // authoritative for this client. Never keep a refunded grant.
                proof = null
                withContext(Dispatchers.IO) { store.clear() }
                mutable.value = mutable.value.copy(entitlement = PremiumPolicy.entitlement(false))
                if (candidates.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
                    mutable.value = mutable.value.copy(status = PremiumStatus.PENDING); return@launch
                }
                if (candidates.isNotEmpty()) {
                    // Unexpected/invalid receipt. Do not offer a duplicate purchase.
                    mutable.value = mutable.value.copy(status = PremiumStatus.UNAVAILABLE); return@launch
                }
                val (catalogResult, products) = withTimeout(20_000L) { details(billing) }
                if (catalogResult.responseCode != BillingClient.BillingResponseCode.OK || !online()) {
                    offline(); return@launch
                }
                val options = ArrayList<PremiumOffer>()
                val product = products.firstOrNull { it.productId == PremiumPolicy.PRODUCT_ID &&
                    it.productType == BillingClient.ProductType.SUBS }
                if (product != null) for (period in PremiumPeriod.entries) {
                    val eligible = product.subscriptionOfferDetails.orEmpty().filter { it.basePlanId == period.basePlan }
                        .mapNotNull { offer ->
                            val phases = offer.pricingPhases.pricingPhaseList.map { phase ->
                                OfferPhase(phase.billingPeriod, phase.priceAmountMicros, phase.formattedPrice,
                                    phase.recurrenceMode == ProductDetails.RecurrenceMode.INFINITE_RECURRING,
                                    phase.billingCycleCount)
                            }
                            displayOffer(period.basePlan, period, phases)?.let { it to offer.offerToken }
                        }.sortedByDescending { it.first.trialDays }
                    eligible.firstOrNull()?.let { (option, token) ->
                        launches[option.id] = Launch(product, token)
                        options.add(option)
                    }
                }
                mutable.value = mutable.value.copy(offers = options,
                    status = if (options.isEmpty()) PremiumStatus.UNAVAILABLE else PremiumStatus.READY)
            } catch (_: TimeoutCancellationException) {
                offline()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                offline()
            } finally {
                mutable.value = mutable.value.copy(refreshing = false, purchasing = false)
                job = null
                if (rerun && !closed) { rerun = false; refresh() }
            }
        }
    }

    /** Manual restore is a fresh ownership query and clears any previous checkout error. */
    fun restore() {
        mutable.value = mutable.value.copy(purchaseError = false)
        refresh()
    }

    /** Re-check cached expiration even during a lengthy foreground session. */
    fun tick() {
        if (cache == null || !loaded || closed) return
        applyCached()
    }

    private fun applyCached() {
        val store = cache ?: return
        val active = proof?.let { PremiumPolicy.usable(it.checked, store.time()) } == true
        if (!active && proof != null) { proof = null; store.clear() }
        if (mutable.value.entitlement.premium != active) {
            mutable.value = mutable.value.copy(entitlement = PremiumPolicy.entitlement(active),
                status = PremiumStatus.OFFLINE)
        }
    }

    private fun offline() {
        launches.clear()
        applyCached()
        mutable.value = mutable.value.copy(status = PremiumStatus.OFFLINE, offers = emptyList())
    }

    fun buy(activity: Activity, id: String) {
        val billing = client ?: return
        val launch = launches[id] ?: return
        if (!mutable.value.canBuy || activity.isFinishing) return
        if (!online() || !billing.isReady) { refresh(); return }
        mutable.value = mutable.value.copy(purchasing = true, purchaseError = false)
        val result = runCatching {
            val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(launch.details)
                .setOfferToken(launch.token).build()
            billing.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
        }.getOrNull()
        if (result?.responseCode != BillingClient.BillingResponseCode.OK) {
            mutable.value = mutable.value.copy(purchasing = false, purchaseError = result?.responseCode != BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED)
            refresh()
        }
    }

    fun manage(activity: Activity) {
        if (cache == null) return
        val uri = Uri.parse("https://play.google.com/store/account/subscriptions").buildUpon()
            .appendQueryParameter("sku", PremiumPolicy.PRODUCT_ID).appendQueryParameter("package", ctx.packageName).build()
        if (runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.isFailure)
            mutable.value = mutable.value.copy(purchaseError = true)
    }

    fun close() {
        closed = true
        scope.cancel()
        client?.endConnection()
    }

    private suspend fun connect(client: BillingClient): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { continuation ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (continuation.isActive) continuation.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }
                override fun onBillingServiceDisconnected() {
                    if (continuation.isActive) continuation.resume(false)
                }
            })
        }
    }

    private suspend fun owned(client: BillingClient): Pair<BillingResult, List<Purchase>> =
        suspendCancellableCoroutine { continuation ->
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).includeSuspendedSubscriptions(true).build()) { result, purchases ->
                if (continuation.isActive) continuation.resume(result to purchases)
            }
        }

    private suspend fun details(client: BillingClient): Pair<BillingResult, List<ProductDetails>> =
        suspendCancellableCoroutine { continuation ->
            val item = QueryProductDetailsParams.Product.newBuilder().setProductId(PremiumPolicy.PRODUCT_ID)
                .setProductType(BillingClient.ProductType.SUBS).build()
            client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(item)).build()) { result, products ->
                if (continuation.isActive) continuation.resume(result to products.productDetailsList)
            }
        }
}
