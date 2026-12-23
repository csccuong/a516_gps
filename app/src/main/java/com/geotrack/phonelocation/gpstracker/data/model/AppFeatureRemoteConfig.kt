package com.geotrack.phonelocation.gpstracker.data.model

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

/**
 * JSON payload for the single non-ad Remote Config object key (`app_config`).
 *
 * Example Firebase Remote Config value for `app_config`:
 * ```json
 * {
 *   "free_limits": {
 *     "max_circles": 1,
 *     "max_members_per_circle": 2,
 *     "manual_refresh_per_day": 3,
 *     "quick_locate_per_day": 1,
 *     "lock_member_search": true,
 *     "lock_premium_map_types": true,
 *     "auto_sync_interval_minutes": 15,
 *     "sharing_session_hours": 3
 *   },
 *   "iap": {
 *     "show_post_onboarding_paywall": true,
 *     "show_welcome_sale_popup": true,
 *     "sale_window_hours": 24
 *   }
 * }
 * ```
 */
data class AppFeatureRemoteConfigDto(
    @SerializedName("free_limits")
    val freeLimits: FreeLimitsDto? = null,
    @SerializedName("iap")
    val iap: IapFlowDto? = null
)

data class FreeLimitsDto(
    @SerializedName("max_circles")
    val maxCircles: Int? = null,
    @SerializedName("max_members_per_circle")
    val maxMembersPerCircle: Int? = null,
    @SerializedName("manual_refresh_per_day")
    val manualRefreshPerDay: Int? = null,
    @SerializedName("quick_locate_per_day")
    val quickLocatePerDay: Int? = null,
    @SerializedName("lock_member_search")
    val lockMemberSearch: Boolean? = null,
    @SerializedName("lock_premium_map_types")
    val lockPremiumMapTypes: Boolean? = null,
    @SerializedName("auto_sync_interval_minutes")
    val autoSyncIntervalMinutes: Int? = null,
    @SerializedName("sharing_session_hours")
    val sharingSessionHours: Int? = null
)

data class IapFlowDto(
    @SerializedName("show_post_onboarding_paywall")
    val showPostOnboardingPaywall: Boolean? = null,
    @SerializedName("show_welcome_sale_popup")
    val showWelcomeSalePopup: Boolean? = null,
    @SerializedName("sale_window_hours")
    val saleWindowHours: Int? = null
)

/**
 * Validated, clamped runtime configuration resolved from Remote Config JSON `app_config`.
 */
data class AppFeatureConfig(
    val maxCircles: Int = DEFAULT_MAX_CIRCLES,
    val maxMembersPerCircle: Int = DEFAULT_MAX_MEMBERS_PER_CIRCLE,
    val manualRefreshPerDay: Int = DEFAULT_MANUAL_REFRESH_PER_DAY,
    val quickLocatePerDay: Int = DEFAULT_QUICK_LOCATE_PER_DAY,
    val lockMemberSearch: Boolean = DEFAULT_LOCK_MEMBER_SEARCH,
    val lockPremiumMapTypes: Boolean = DEFAULT_LOCK_PREMIUM_MAP_TYPES,
    val autoSyncIntervalMinutes: Int = DEFAULT_AUTO_SYNC_INTERVAL_MINUTES,
    val sharingSessionHours: Int = DEFAULT_SHARING_SESSION_HOURS,
    val showPostOnboardingPaywall: Boolean = DEFAULT_SHOW_POST_ONBOARDING_PAYWALL,
    val showWelcomeSalePopup: Boolean = DEFAULT_SHOW_WELCOME_SALE_POPUP,
    val saleWindowHours: Int = DEFAULT_SALE_WINDOW_HOURS
) {
    val autoSyncIntervalMs: Long get() = autoSyncIntervalMinutes * 60_000L
    val sharingSessionDurationMs: Long get() = sharingSessionHours * 3_600_000L
    val saleWindowDurationMs: Long get() = saleWindowHours * 3_600_000L

    companion object {
        const val REMOTE_KEY = "app_config"

        const val DEFAULT_MAX_CIRCLES = 1
        const val DEFAULT_MAX_MEMBERS_PER_CIRCLE = 2
        const val DEFAULT_MANUAL_REFRESH_PER_DAY = 3
        const val DEFAULT_QUICK_LOCATE_PER_DAY = 1
        const val DEFAULT_LOCK_MEMBER_SEARCH = true
        const val DEFAULT_LOCK_PREMIUM_MAP_TYPES = true
        const val DEFAULT_AUTO_SYNC_INTERVAL_MINUTES = 15
        const val DEFAULT_SHARING_SESSION_HOURS = 3
        const val DEFAULT_SHOW_POST_ONBOARDING_PAYWALL = true
        const val DEFAULT_SHOW_WELCOME_SALE_POPUP = true
        const val DEFAULT_SALE_WINDOW_HOURS = 24

        val DEFAULT = AppFeatureConfig()

        const val DEFAULT_JSON = """{"free_limits":{"max_circles":1,"max_members_per_circle":2,"manual_refresh_per_day":3,"quick_locate_per_day":1,"lock_member_search":true,"lock_premium_map_types":true,"auto_sync_interval_minutes":15,"sharing_session_hours":3},"iap":{"show_post_onboarding_paywall":true,"show_welcome_sale_popup":true,"sale_window_hours":24}}"""

        private val gson = Gson()

        fun fromJson(rawJson: String?): AppFeatureConfig {
            if (rawJson.isNullOrBlank()) return DEFAULT
            return runCatching {
                val dto = gson.fromJson(rawJson, AppFeatureRemoteConfigDto::class.java) ?: return DEFAULT
                val fl = dto.freeLimits
                val ip = dto.iap
                AppFeatureConfig(
                    maxCircles = (fl?.maxCircles ?: DEFAULT_MAX_CIRCLES).coerceIn(1, 50),
                    maxMembersPerCircle = (fl?.maxMembersPerCircle ?: DEFAULT_MAX_MEMBERS_PER_CIRCLE).coerceIn(2, 100),
                    manualRefreshPerDay = (fl?.manualRefreshPerDay ?: DEFAULT_MANUAL_REFRESH_PER_DAY).coerceIn(0, 500),
                    quickLocatePerDay = (fl?.quickLocatePerDay ?: DEFAULT_QUICK_LOCATE_PER_DAY).coerceIn(0, 500),
                    lockMemberSearch = fl?.lockMemberSearch ?: DEFAULT_LOCK_MEMBER_SEARCH,
                    lockPremiumMapTypes = fl?.lockPremiumMapTypes ?: DEFAULT_LOCK_PREMIUM_MAP_TYPES,
                    autoSyncIntervalMinutes = (fl?.autoSyncIntervalMinutes ?: DEFAULT_AUTO_SYNC_INTERVAL_MINUTES).coerceIn(1, 240),
                    sharingSessionHours = (fl?.sharingSessionHours ?: DEFAULT_SHARING_SESSION_HOURS).coerceIn(1, 24),
                    showPostOnboardingPaywall = ip?.showPostOnboardingPaywall ?: DEFAULT_SHOW_POST_ONBOARDING_PAYWALL,
                    showWelcomeSalePopup = ip?.showWelcomeSalePopup ?: DEFAULT_SHOW_WELCOME_SALE_POPUP,
                    saleWindowHours = (ip?.saleWindowHours ?: DEFAULT_SALE_WINDOW_HOURS).coerceIn(0, 168)
                )
            }.getOrDefault(DEFAULT)
        }
    }
}
