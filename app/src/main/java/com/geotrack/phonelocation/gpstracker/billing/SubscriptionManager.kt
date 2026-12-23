package com.geotrack.phonelocation.gpstracker.billing

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.telephony.TelephonyManager
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.cscmobi.libraryads.commons.sharepreference.CSCSPFHolder
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

data class PlanDisplayInfo(
    val spec: SubscriptionPlanSpec,
    val formattedPrice: String,
    val perWeekLabel: String,
    val originalMonthlyPrice: String? = null,
    val isLiveBillingPrice: Boolean = false
)

data class SubscriptionState(
    val isPro: Boolean = false,
    val isBillingReady: Boolean = false,
    val marketTier: MarketTier = MarketTier.GLOBAL,
    val countryCode: String = "",
    val firstInstallAtMs: Long = 0L,
    val is24hSaleActive: Boolean = false,
    val saleRemainingMs: Long = 0L,
    val activeProductId: String? = null,
    val plans: Map<String, PlanDisplayInfo> = emptyMap()
) {
    fun planInfo(spec: SubscriptionPlanSpec): PlanDisplayInfo {
        return plans[spec.productId] ?: PlanDisplayInfo(
            spec = spec,
            formattedPrice = spec.fallbackPriceUsd,
            perWeekLabel = spec.fallbackPerWeekLabel,
            originalMonthlyPrice = spec.fallbackOriginalMonthlyUsd,
            isLiveBillingPrice = false
        )
    }
}

/**
 * Manages Google Play Billing 9.x subscriptions for all 6 SKUs (Tier 1 & Global, Weekly / Monthly / 24h Sale -20%),
 * detects Play Store billing country via `getBillingConfigAsync` (with SIM/Locale fallback),
 * tracks the 24h first-install discount window, syncs `is_app_pro` with library-gma, and notifies listeners.
 */
object SubscriptionManager {

    private const val TAG = "SubscriptionManager"
    private const val PREF_NAME = "gpstracker_subscription_prefs"
    private const val KEY_IS_PRO = "is_pro_cached"
    private const val KEY_ACTIVE_PRODUCT_ID = "active_product_id"
    private const val KEY_FIRST_INSTALL_AT_MS = "first_install_at_ms"
    private const val KEY_POST_ONBOARDING_SHOWN = "post_onboarding_paywall_shown"
    private const val KEY_BILLING_COUNTRY = "billing_country_code"

    private var appContext: Context? = null
    private var billingClient: BillingClient? = null
    private val productDetailsMap = ConcurrentHashMap<String, ProductDetails>()
    private val proStatusChangeListeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    private val _state = MutableStateFlow(SubscriptionState())
    val state: StateFlow<SubscriptionState> = _state.asStateFlow()

    val isPro: Boolean get() = _state.value.isPro

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            handlePurchases(purchases)
        } else if (billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            Log.d(TAG, "User canceled billing flow")
        } else {
            Log.w(TAG, "Billing error: ${billingResult.responseCode} - ${billingResult.debugMessage}")
        }
    }

    fun setProStatusChangeListener(listener: (Boolean) -> Unit) {
        proStatusChangeListeners.add(listener)
    }

    fun addProStatusChangeListener(listener: (Boolean) -> Unit) {
        proStatusChangeListeners.add(listener)
    }

    fun retryConnectionIfNeeded() {
        val client = billingClient ?: return
        if (!client.isReady) {
            runCatching { startConnection(client) }
        } else if (productDetailsMap.size < IapCatalog.ALL_PRODUCT_IDS.size) {
            queryAllSubscriptionProducts()
            refreshPurchases()
        }
    }

    fun initialize(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx

        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val firstInstallAt = p.getLong(KEY_FIRST_INSTALL_AT_MS, 0L).let { existing ->
            if (existing > 0L) existing else {
                p.edit().putLong(KEY_FIRST_INSTALL_AT_MS, now).apply()
                now
            }
        }

        val cachedPro = p.getBoolean(KEY_IS_PRO, false)
        val cachedCountry = resolveFallbackCountryCode(ctx)
        val resolvedTier = IapCatalog.resolveTier(cachedCountry)
        val saleWindowMs = RemoteConfigs.featureConfig().saleWindowDurationMs
        val saleActive = IapCatalog.is24hSaleActive(firstInstallAt, cachedPro, now, saleWindowMs)

        _state.value = SubscriptionState(
            isPro = cachedPro,
            isBillingReady = false,
            marketTier = resolvedTier,
            countryCode = cachedCountry,
            firstInstallAtMs = firstInstallAt,
            is24hSaleActive = saleActive,
            saleRemainingMs = IapCatalog.saleRemainingMs(firstInstallAt, now, saleWindowMs),
            activeProductId = p.getString(KEY_ACTIVE_PRODUCT_ID, null),
            plans = buildDefaultPlanMap()
        )
        syncCscProFlag(cachedPro)

        runCatching {
            val client = BillingClient.newBuilder(ctx)
                .setListener(purchasesUpdatedListener)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .enablePrepaidPlans()
                        .build()
                )
                .build()
            billingClient = client
            startConnection(client)
        }.onFailure {
            Log.e(TAG, "Failed to initialize BillingClient", it)
        }
    }

    fun hasShownPostOnboardingPaywall(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_POST_ONBOARDING_SHOWN, false)
    }

    fun markPostOnboardingPaywallShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_POST_ONBOARDING_SHOWN, true).apply()
    }

    fun is24hSaleActiveNow(): Boolean {
        val current = _state.value
        val now = System.currentTimeMillis()
        val saleWindowMs = RemoteConfigs.featureConfig().saleWindowDurationMs
        val active = IapCatalog.is24hSaleActive(current.firstInstallAtMs, current.isPro, now, saleWindowMs)
        val remaining = IapCatalog.saleRemainingMs(current.firstInstallAtMs, now, saleWindowMs)
        if (active != current.is24hSaleActive || kotlin.math.abs(remaining - current.saleRemainingMs) >= 1000L) {
            _state.value = current.copy(is24hSaleActive = active, saleRemainingMs = remaining)
        }
        return active
    }

    fun getSaleRemainingMs(): Long {
        val current = _state.value
        val saleWindowMs = RemoteConfigs.featureConfig().saleWindowDurationMs
        return IapCatalog.saleRemainingMs(current.firstInstallAtMs, System.currentTimeMillis(), saleWindowMs)
    }

    private fun startConnection(client: BillingClient) {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.value = _state.value.copy(isBillingReady = true)
                    queryBillingCountry(client)
                    queryAllSubscriptionProducts()
                    refreshPurchases()
                } else {
                    _state.value = _state.value.copy(isBillingReady = false)
                }
            }

            override fun onBillingServiceDisconnected() {
                _state.value = _state.value.copy(isBillingReady = false)
            }
        })
    }

    private fun queryBillingCountry(client: BillingClient) {
        val ctx = appContext ?: return
        runCatching {
            val params = GetBillingConfigParams.newBuilder().build()
            client.getBillingConfigAsync(params) { billingResult, billingConfig ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && billingConfig != null) {
                    val country = billingConfig.countryCode.trim().uppercase(Locale.US)
                    if (country.isNotBlank()) {
                        prefs(ctx).edit().putString(KEY_BILLING_COUNTRY, country).apply()
                        val effectiveTier = IapCatalog.resolveTier(country)
                        _state.value = _state.value.copy(
                            countryCode = country,
                            marketTier = effectiveTier
                        )
                    }
                }
            }
        }.onFailure {
            Log.w(TAG, "getBillingConfigAsync unavailable, using SIM/Locale fallback", it)
        }
    }

    fun queryAllSubscriptionProducts() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val products = IapCatalog.ALL_PRODUCT_IDS.map { productId ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        client.queryProductDetailsAsync(params) { result, queryResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val updatedMap = _state.value.plans.toMutableMap()
                queryResult.productDetailsList.forEach { details ->
                    productDetailsMap[details.productId] = details
                }

                // Populate live localized prices for all 3 regional-priced SKUs
                IapCatalog.ALL_SPECS.forEach { spec ->
                    val details = productDetailsMap[spec.productId]
                    val phase = selectDirectPaymentOffer(details)
                        ?.pricingPhases
                        ?.pricingPhaseList
                        ?.lastOrNull()
                    if (phase != null) {
                        val formatted = phase.formattedPrice
                        val perWeek = if (spec.period == PlanPeriod.WEEKLY) {
                            "$formatted / week"
                        } else {
                            IapCatalog.formatApproxPerWeek(phase.priceAmountMicros, phase.priceCurrencyCode)
                                ?: spec.fallbackPerWeekLabel
                        }
                        val originalMonthly = if (spec.isSale20) {
                            val stdId = IapCatalog.standardMonthlyPlanFor(spec.tier).productId
                            val stdPhase = selectDirectPaymentOffer(productDetailsMap[stdId])
                                ?.pricingPhases
                                ?.pricingPhaseList
                                ?.lastOrNull()
                            stdPhase?.formattedPrice ?: spec.fallbackOriginalMonthlyUsd
                        } else {
                            null
                        }
                        updatedMap[spec.productId] = PlanDisplayInfo(
                            spec = spec,
                            formattedPrice = formatted,
                            perWeekLabel = perWeek,
                            originalMonthlyPrice = originalMonthly,
                            isLiveBillingPrice = true
                        )
                    }
                }

                _state.value = _state.value.copy(plans = updatedMap)
            }
        }
    }

    fun refreshPurchases(onComplete: ((Boolean) -> Unit)? = null) {
        val client = billingClient
        if (client == null || !client.isReady) {
            onComplete?.invoke(_state.value.isPro)
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(purchases)
                onComplete?.invoke(_state.value.isPro)
            } else {
                onComplete?.invoke(_state.value.isPro)
            }
        }
    }

    /**
     * Launches Google Play Billing flow directly (no free trial) for the chosen subscription Product ID.
     */
    fun launchPurchase(
        activity: Activity,
        productId: String,
        onUnavailable: () -> Unit
    ) {
        val client = billingClient
        val details = productDetailsMap[productId]
        if (client == null || !client.isReady || details == null) {
            onUnavailable()
            return
        }

        // Prefer base plan / direct payment offer (no free trial phase)
        val chosenOffer = selectDirectPaymentOffer(details)
        val offerToken = chosenOffer?.offerToken
        if (offerToken.isNullOrBlank()) {
            onUnavailable()
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offerToken)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        client.launchBillingFlow(activity, flowParams)
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun handlePurchases(purchases: List<Purchase>) {
        val activePurchase = purchases.firstOrNull { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                purchase.products.any { IapCatalog.isKnownSubscriptionProduct(it) }
        }

        if (activePurchase != null) {
            if (!activePurchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(activePurchase.purchaseToken)
                    .build()
                billingClient?.acknowledgePurchase(ackParams) { ackResult ->
                    Log.d(TAG, "Acknowledge result: ${ackResult.responseCode}")
                }
            }
            val matchedSku = activePurchase.products.firstOrNull { IapCatalog.isKnownSubscriptionProduct(it) }
            applyProStatus(true, activeProductId = matchedSku)
        } else {
            applyProStatus(false, activeProductId = null)
        }
    }

    private fun applyProStatus(
        isProNow: Boolean,
        activeProductId: String?
    ) {
        val ctx = appContext
        if (ctx != null) {
            prefs(ctx).edit()
                .putBoolean(KEY_IS_PRO, isProNow)
                .putString(KEY_ACTIVE_PRODUCT_ID, activeProductId)
                .apply()
        }
        val current = _state.value
        val previous = current.isPro
        val now = System.currentTimeMillis()
        val saleWindowMs = RemoteConfigs.featureConfig().saleWindowDurationMs
        _state.value = current.copy(
            isPro = isProNow,
            activeProductId = activeProductId,
            is24hSaleActive = IapCatalog.is24hSaleActive(current.firstInstallAtMs, isProNow, now, saleWindowMs),
            saleRemainingMs = IapCatalog.saleRemainingMs(current.firstInstallAtMs, now, saleWindowMs)
        )
        syncCscProFlag(isProNow)
        if (isProNow) {
            AdsManager.disableAOA()
        } else {
            AdsManager.enableAOA()
        }
        if (previous != isProNow) {
            proStatusChangeListeners.forEach { listener ->
                runCatching { listener.invoke(isProNow) }
            }
        }
    }

    private fun selectDirectPaymentOffer(details: ProductDetails?): ProductDetails.SubscriptionOfferDetails? {
        val offers = details?.subscriptionOfferDetails.orEmpty()
        if (offers.isEmpty()) return null
        return offers.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.none { it.priceAmountMicros == 0L }
        } ?: offers.firstOrNull()
    }

    private fun syncCscProFlag(isProNow: Boolean) {
        runCatching {
            CSCSPFHolder.get().is_app_pro = isProNow
        }
    }

    private fun resolveFallbackCountryCode(context: Context): String {
        val cached = prefs(context).getString(KEY_BILLING_COUNTRY, "").orEmpty()
        if (cached.isNotBlank()) return cached.uppercase(Locale.US)

        val telephonyCountry = runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val sim = tm?.simCountryIso?.trim().orEmpty()
            val net = tm?.networkCountryIso?.trim().orEmpty()
            sim.ifBlank { net }
        }.getOrNull().orEmpty()
        if (telephonyCountry.isNotBlank()) return telephonyCountry.uppercase(Locale.US)

        return Locale.getDefault().country.trim().uppercase(Locale.US)
    }

    private fun buildDefaultPlanMap(): Map<String, PlanDisplayInfo> {
        return IapCatalog.ALL_SPECS.associate { spec ->
            spec.productId to PlanDisplayInfo(
                spec = spec,
                formattedPrice = spec.fallbackPriceUsd,
                perWeekLabel = spec.fallbackPerWeekLabel,
                originalMonthlyPrice = spec.fallbackOriginalMonthlyUsd,
                isLiveBillingPrice = false
            )
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }
}
