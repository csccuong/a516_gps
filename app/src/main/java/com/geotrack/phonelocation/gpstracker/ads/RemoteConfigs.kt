package com.geotrack.phonelocation.gpstracker.ads

import com.cscmobi.libraryads.commons.remote.CSCKonfigModel
import com.cscmobi.libraryads.commons.remote.konfig
import com.geotrack.phonelocation.gpstracker.BuildConfig
import com.geotrack.phonelocation.gpstracker.data.model.AppFeatureConfig

object RemoteConfigs : CSCKonfigModel {
    // Registered before ValueRemoteConfigModule so local defaults stay enabled
    // until Firebase Remote Config publishes server-side overrides.
    val check_organic_user by konfig("check_organic_user", !BuildConfig.DEBUG)
    val ad_full_capping_time by konfig("ad_full_capping_time", 15_000)
    val native_full_high_inter_splash by konfig("native_full_high_inter_splash", false)
    val native_full_inter_splash by konfig("native_full_inter_splash", false)
    val native_onboarding_1 by konfig("native_onboarding_1", true)
    val native_onboarding_4 by konfig("native_onboarding_4", true)
    val native_onboarding_full_1_2 by konfig("native_onboarding_full_1_2", true)
    val native_onboarding_full_3_4 by konfig("native_onboarding_full_3_4", true)
    val native_home by konfig("native_home", true)
    val native_collapse by konfig("native_collapse", true)
    val native_banner by konfig("native_banner", true)
    val native_all by konfig("native_all", true)
    val native_item by konfig("native_item", true)
    val inter_maps_high by konfig("inter_maps_high", true)
    val inter_maps by konfig("inter_maps", true)
    val inter_all by konfig("inter_all", true)
    val inter_home by konfig("inter_home", true)
    val inter_tab by konfig("inter_tab", true)
    val inter_back by konfig("inter_back", true)
    val banner_all by konfig("banner_all", true)
    val adjustAppToken by konfig("adjustAppToken", "")

    /**
     * Single JSON object parameter grouping all non-ad feature limits & IAP flow settings.
     * Parameter key on Firebase Remote Config: `app_config`
     */
    val app_config by konfig(AppFeatureConfig.REMOTE_KEY, AppFeatureConfig.DEFAULT_JSON)

    @Volatile
    private var cachedRawJson: String? = null

    @Volatile
    private var cachedFeatureConfig: AppFeatureConfig = AppFeatureConfig.DEFAULT

    fun featureConfig(): AppFeatureConfig {
        val raw = runCatching { app_config }.getOrNull() ?: return AppFeatureConfig.DEFAULT
        if (raw == cachedRawJson) return cachedFeatureConfig
        val parsed = AppFeatureConfig.fromJson(raw)
        cachedRawJson = raw
        cachedFeatureConfig = parsed
        return parsed
    }
}
