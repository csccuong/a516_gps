package com.geotrack.phonelocation.gpstracker.billing

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

enum class MarketTier {
    TIER_1,
    GLOBAL
}

enum class PlanPeriod {

    WEEKLY,
    MONTHLY
}

enum class PaywallMode {
    /**
     * Shown immediately after onboarding: strictly displays 2 standard plans (Weekly & Monthly),
     * direct payment (no free trial).
     */
    POST_ONBOARDING,

    /**
     * Opened from inside the app (PRO badge, Setting banner, or Feature Gates):
     * automatically upgrades Monthly plan to the 20% OFF SKU during the first 24h after install.
     */
    IN_APP
}

data class SubscriptionPlanSpec(
    val productId: String,
    val period: PlanPeriod,
    val tier: MarketTier,
    val isSale20: Boolean,
    val badgeText: String?,
    val fallbackPriceUsd: String,
    val fallbackPerWeekLabel: String,
    val fallbackOriginalMonthlyUsd: String? = null,
    val savingPercentVsWeekly: Int = 0
)

/**
 * Pure Kotlin IAP catalog with the 3 unified regional-priced SKUs:
 * - `gps_weekly_sub`   ($1.99 / week fallback; Play Console regional pricing: Tier 1 $4.99/week)
 * - `gps_monthly_sub`  ($5.00 / month, $1.25 / week, Best Value; Tier 1 $13.00/month)
 * - `gps_monthly_sale` ($4.00 / month, $1 / week, Save 20% — first 24h; Tier 1 $10.40/month)
 *
 * All subscriptions are direct payment with NO free trial.
 */
object IapCatalog {

    const val PRODUCT_WEEKLY_GLOBAL = "gps_weekly_sub"
    const val PRODUCT_MONTHLY_GLOBAL = "gps_monthly_sub"
    const val PRODUCT_MONTHLY_SALE_GLOBAL = "gps_monthly_sale"

    const val SALE_WINDOW_DURATION_MS: Long = 24L * 60L * 60L * 1000L // 24 hours

    val ALL_PRODUCT_IDS: List<String> = listOf(
        PRODUCT_WEEKLY_GLOBAL,
        PRODUCT_MONTHLY_GLOBAL,
        PRODUCT_MONTHLY_SALE_GLOBAL
    )

    val ALL_PRODUCT_ID_SET: Set<String> = ALL_PRODUCT_IDS.toSet()

    /**
     * Tier 1 countries: US, UK, Canada, Australia, New Zealand, and Western / Northern Europe.
     */
    val TIER_1_COUNTRY_CODES: Set<String> = setOf(
        "US", "GB", "UK", "CA", "AU", "NZ",
        "DE", "FR", "NL", "BE", "LU", "CH", "AT", "IE",
        "NO", "SE", "DK", "FI", "IS",
        "IT", "ES", "PT", "LI", "MC", "AD"
    )

    val WEEKLY_GLOBAL = SubscriptionPlanSpec(
        productId = PRODUCT_WEEKLY_GLOBAL,
        period = PlanPeriod.WEEKLY,
        tier = MarketTier.GLOBAL,
        isSale20 = false,
        badgeText = null,
        fallbackPriceUsd = "$1.99",
        fallbackPerWeekLabel = "$1.99 / week"
    )

    val MONTHLY_GLOBAL = SubscriptionPlanSpec(
        productId = PRODUCT_MONTHLY_GLOBAL,
        period = PlanPeriod.MONTHLY,
        tier = MarketTier.GLOBAL,
        isSale20 = false,
        badgeText = "Best Value",
        fallbackPriceUsd = "$5.00",
        fallbackPerWeekLabel = "$1.25 / week",
        savingPercentVsWeekly = 37
    )

    val MONTHLY_SALE_GLOBAL = SubscriptionPlanSpec(
        productId = PRODUCT_MONTHLY_SALE_GLOBAL,
        period = PlanPeriod.MONTHLY,
        tier = MarketTier.GLOBAL,
        isSale20 = true,
        badgeText = "Save 20%",
        fallbackPriceUsd = "$4.00",
        fallbackPerWeekLabel = "$1 / week",
        fallbackOriginalMonthlyUsd = "$5.00",
        savingPercentVsWeekly = 50
    )

    val ALL_SPECS: List<SubscriptionPlanSpec> = listOf(
        WEEKLY_GLOBAL,
        MONTHLY_GLOBAL,
        MONTHLY_SALE_GLOBAL
    )

    fun resolveTier(countryCode: String?): MarketTier {
        val normalized = countryCode?.trim()?.uppercase(Locale.US).orEmpty()
        return if (normalized in TIER_1_COUNTRY_CODES) MarketTier.TIER_1 else MarketTier.GLOBAL
    }

    fun is24hSaleActive(
        firstInstallAtMs: Long,
        isPro: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        saleWindowDurationMs: Long = SALE_WINDOW_DURATION_MS
    ): Boolean {
        if (isPro || firstInstallAtMs <= 0L || saleWindowDurationMs <= 0L) return false
        val elapsed = nowMs - firstInstallAtMs
        return elapsed in 0L until saleWindowDurationMs
    }

    fun saleRemainingMs(
        firstInstallAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        saleWindowDurationMs: Long = SALE_WINDOW_DURATION_MS
    ): Long {
        if (firstInstallAtMs <= 0L || saleWindowDurationMs <= 0L) return 0L
        return (firstInstallAtMs + saleWindowDurationMs - nowMs).coerceAtLeast(0L)
    }

    fun splitCountdown(remainingMs: Long): Triple<Long, Long, Long> {
        val totalSec = remainingMs.coerceAtLeast(0L) / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return Triple(hours, minutes, seconds)
    }

    fun formatCountdown(remainingMs: Long): String {
        val (hours, minutes, seconds) = splitCountdown(remainingMs)
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    @Suppress("UNUSED_PARAMETER")
    fun weeklyPlanFor(tier: MarketTier): SubscriptionPlanSpec = WEEKLY_GLOBAL

    @Suppress("UNUSED_PARAMETER")
    fun standardMonthlyPlanFor(tier: MarketTier): SubscriptionPlanSpec = MONTHLY_GLOBAL

    @Suppress("UNUSED_PARAMETER")
    fun saleMonthlyPlanFor(tier: MarketTier): SubscriptionPlanSpec = MONTHLY_SALE_GLOBAL

    /**
     * Resolves the exact 2 plans (Monthly + Weekly) to display on the Paywall:
     * - `POST_ONBOARDING`: strictly returns standard Monthly (`Best Value`) + Weekly (no 24h sale).
     * - `IN_APP`: returns Monthly Sale (`Save 20%`) + Weekly while within the first 24h window,
     *   reverting to standard Monthly (`Best Value`) + Weekly after 24h expires.
     */
    fun resolvePaywallPlans(
        tier: MarketTier,
        mode: PaywallMode,
        is24hSaleActive: Boolean
    ): Pair<SubscriptionPlanSpec, SubscriptionPlanSpec> {
        val weekly = weeklyPlanFor(tier)
        val monthly = if (mode == PaywallMode.IN_APP && is24hSaleActive) {
            saleMonthlyPlanFor(tier)
        } else {
            standardMonthlyPlanFor(tier)
        }
        return monthly to weekly
    }

    fun isKnownSubscriptionProduct(productId: String): Boolean {
        return productId in ALL_PRODUCT_ID_SET
    }

    fun planSpecById(productId: String?): SubscriptionPlanSpec? {
        if (productId.isNullOrBlank()) return null
        return when (productId) {
            PRODUCT_WEEKLY_GLOBAL -> WEEKLY_GLOBAL
            PRODUCT_MONTHLY_GLOBAL -> MONTHLY_GLOBAL
            PRODUCT_MONTHLY_SALE_GLOBAL -> MONTHLY_SALE_GLOBAL
            else -> null
        }
    }

    /**
     * Formats an approximate per-week equivalent from a monthly Billing price (price / 4).
     */
    fun formatApproxPerWeek(
        monthlyPriceMicros: Long,
        currencyCode: String,
        locale: Locale = Locale.getDefault()
    ): String? {
        if (monthlyPriceMicros <= 0L || currencyCode.isBlank()) return null
        return runCatching {
            val formatter = NumberFormat.getCurrencyInstance(locale)
            formatter.currency = Currency.getInstance(currencyCode)
            val weeklyAmount = (monthlyPriceMicros / 4.0) / 1_000_000.0
            "~ ${formatter.format(weeklyAmount)} / week"
        }.getOrNull()
    }
}
