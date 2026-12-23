package com.geotrack.phonelocation.gpstracker.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import com.cscmobi.libraryads.ads.banner_ads.CSCBanner
import com.cscmobi.libraryads.ads.inter_ads.CSCInter
import com.cscmobi.libraryads.ads.native_ads.CSCNativeManager
import com.cscmobi.libraryads.ads.native_ads.callback.INativeAdCallback
import com.cscmobi.libraryads.ads.open_ads.CSCOpenAds
import com.cscmobi.libraryads.ads.utils.StatusShowAd
import com.cscmobi.libraryads.commons.remote.ValueRemoteConfigModule
import com.cscmobi.libraryads.commons.sharepreference.CSCSPFHolder
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager

object AdsManager {
    private const val TAG = "AdsManager"
    private const val DEFAULT_INTER_COOLDOWN_MS = 15_000L

    private var openAdsInstance: CSCOpenAds? = null

    /**
     * True while using Google's official test AdMob App ID (`ca-app-pub-3940256099942544~...`).
     * Test ads report `valueMicros = 0`, which causes library-gma's Adjust revenue hook
     * to mark `is_organic = true` and suppress full/home ads during QA.
     */
    @Volatile
    var isTestAdsMode: Boolean = false

    @Volatile
    private var lastInterClosedAtMs: Long = 0L

    @Volatile
    private var isInterShowingOrLoading: Boolean = false

    @JvmStatic
    fun interCappingMs(): Long = runCatching {
        RemoteConfigs.ad_full_capping_time.toLong().coerceAtLeast(0L)
    }.getOrDefault(DEFAULT_INTER_COOLDOWN_MS)

    @JvmStatic
    fun isProUser(): Boolean {
        if (SubscriptionManager.isPro) return true
        return runCatching { CSCSPFHolder.get().is_app_pro }.getOrDefault(false)
    }

    @JvmStatic
    fun canShowInterNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (isProUser()) return false
        if (!isFullAdsEnabled()) return false
        if (isInterShowingOrLoading) return false
        val last = lastInterClosedAtMs
        if (last == 0L) return true
        return nowMs - last >= interCappingMs()
    }

    @JvmStatic
    fun registerOpenAds(openAds: CSCOpenAds?) {
        this.openAdsInstance = openAds
    }

    @JvmStatic
    fun disableAOA() {
        try {
            openAdsInstance?.disableShowAOA()
        } catch (e: Exception) {
            Log.e(TAG, "Error disabling AOA", e)
        }
    }

    @JvmStatic
    fun enableAOA() {
        if (isProUser()) {
            disableAOA()
            return
        }
        try {
            openAdsInstance?.enableShowAOA()
        } catch (e: Exception) {
            Log.e(TAG, "Error enabling AOA", e)
        }
    }

    @JvmStatic
    fun isOrganicUser(): Boolean {
        if (isTestAdsMode) return false
        val shouldCheck = runCatching {
            RemoteConfigs.check_organic_user && ValueRemoteConfigModule.check_organic_user
        }.getOrDefault(true)
        if (!shouldCheck) return false

        return runCatching {
            CSCSPFHolder.get().is_organic
        }.getOrDefault(false)
    }

    @JvmStatic
    fun isFullAdsEnabled(): Boolean = !isProUser() && !isOrganicUser()

    @JvmStatic
    @JvmOverloads
    fun showBanner(
        activity: Activity,
        container: ViewGroup?,
        adUnitId: String = activity.getString(R.string.banner_all),
        isEnabled: Boolean = true,
        isCollapsible: Boolean = false,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        if (container == null) return
        if (isProUser() || !isEnabled || adUnitId.isBlank() || activity.isFinishing || activity.isDestroyed) {
            container.visibility = View.GONE
            onFailed?.invoke()
            return
        }

        try {
            val frameLayout = resolveFrameLayout(activity, container, R.id.flBannerContainer)
            container.visibility = View.VISIBLE
            val bannerType = if (isCollapsible) {
                CSCBanner.TypeAds.BANNER_COLLAPSIBLE_BOTTOM
            } else {
                CSCBanner.TypeAds.BANNER_ADAPTIVE
            }
            CSCBanner.requestBanner(
                activity = activity,
                id = adUnitId,
                typeAds = bannerType,
                adFrame = frameLayout,
                canShowAd = isEnabled,
                onResult = { adView ->
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        if (adView != null) {
                            container.visibility = View.VISIBLE
                            onLoaded?.invoke()
                        } else {
                            container.visibility = View.GONE
                            onFailed?.invoke()
                        }
                    }
                },
                onShown = {
                    Log.d(TAG, "Banner impression recorded")
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting banner", e)
            container.visibility = View.GONE
            onFailed?.invoke()
        }
    }

    @JvmStatic
    fun destroyBanner(activity: Activity) {
        try {
            CSCBanner.destroyBannerAds(activity)
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying banner ad", e)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showNativeHome(
        activity: Activity,
        container: ViewGroup?,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        loadAndShowNative(
            activity = activity,
            container = container,
            placementKey = "native_home",
            adUnitIdRes = R.string.native_home,
            layoutRes = R.layout.layout_native_banner,
            isEnabled = RemoteConfigs.native_home,
            requireFullAds = true,
            onLoaded = onLoaded,
            onFailed = onFailed
        )
    }

    @JvmStatic
    fun showNativeHomeJava(
        activity: Activity,
        container: ViewGroup?,
        onLoaded: Runnable?,
        onFailed: Runnable?
    ) {
        showNativeHome(
            activity = activity,
            container = container,
            onLoaded = { onLoaded?.run() },
            onFailed = { onFailed?.run() }
        )
    }

    @JvmStatic
    @JvmOverloads
    fun showNativeAllFixed(
        activity: Activity,
        container: ViewGroup?,
        screenTag: String,
        @StringRes adUnitIdRes: Int = R.string.native_all,
        @LayoutRes layoutRes: Int = R.layout.layout_native_media,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        loadAndShowNative(
            activity = activity,
            container = container,
            placementKey = "native_$screenTag",
            adUnitIdRes = adUnitIdRes,
            layoutRes = layoutRes,
            isEnabled = RemoteConfigs.native_all,
            requireFullAds = true,
            onLoaded = onLoaded,
            onFailed = onFailed
        )
    }

    @JvmStatic
    fun showNativeJava(
        activity: Activity,
        container: ViewGroup?,
        placementKey: String,
        @StringRes adUnitIdRes: Int,
        @LayoutRes layoutRes: Int,
        onLoaded: Runnable?,
        onFailed: Runnable?
    ) {
        loadAndShowNative(
            activity = activity,
            container = container,
            placementKey = placementKey,
            adUnitIdRes = adUnitIdRes,
            layoutRes = layoutRes,
            isEnabled = RemoteConfigs.native_all,
            requireFullAds = true,
            onLoaded = { onLoaded?.run() },
            onFailed = { onFailed?.run() }
        )
    }

    @JvmStatic
    @JvmOverloads
    fun showBannerAll(
        activity: Activity,
        container: ViewGroup?,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        showBanner(
            activity = activity,
            container = container,
            adUnitId = activity.getString(R.string.banner_all),
            isEnabled = RemoteConfigs.banner_all && isFullAdsEnabled(),
            isCollapsible = false,
            onLoaded = onLoaded,
            onFailed = onFailed
        )
    }

    @JvmStatic
    @JvmOverloads
    fun showNativeBanner(
        activity: Activity,
        container: ViewGroup?,
        placementKey: String = "native_banner",
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        loadAndShowNative(
            activity = activity,
            container = container,
            placementKey = placementKey,
            adUnitIdRes = R.string.native_banner,
            layoutRes = R.layout.layout_native_banner,
            isEnabled = RemoteConfigs.native_banner,
            requireFullAds = true,
            onLoaded = onLoaded,
            onFailed = onFailed
        )
    }

    /**
     * Shows expanded native media (`native_all` / `native_collapse`) with a top-right collapse button.
     * Tapping collapse replaces it with the small `native_banner` slot.
     * If `native_collapse` is disabled or fails to load, falls back directly to `native_banner`.
     */
    @JvmStatic
    fun showNativeCollapse(
        activity: Activity,
        container: ViewGroup?,
        screenTag: String
    ) {
        if (container == null) return
        if (isProUser() || !isFullAdsEnabled() || activity.isFinishing || activity.isDestroyed) {
            container.visibility = View.GONE
            return
        }

        val collapseEnabled = RemoteConfigs.native_collapse
        val bannerEnabled = RemoteConfigs.native_banner
        val collapseId = activity.getString(R.string.native_all)
        val bannerId = activity.getString(R.string.native_banner)

        if (!collapseEnabled || collapseId.isBlank()) {
            if (bannerEnabled && bannerId.isNotBlank()) {
                showNativeBanner(
                    activity = activity,
                    container = container,
                    placementKey = "native_banner_$screenTag"
                )
            } else {
                container.visibility = View.GONE
            }
            return
        }

        val wrapper = LayoutInflater.from(activity)
            .inflate(R.layout.layout_native_collapse_wrapper, container, false)
        val flExpanded = wrapper.findViewById<FrameLayout>(R.id.flCollapseExpanded)
        val btnCollapse = wrapper.findViewById<View>(R.id.btnCollapseNative)
        val flBanner = wrapper.findViewById<FrameLayout>(R.id.flCollapseBanner)

        container.removeAllViews()
        container.addView(wrapper)
        container.visibility = View.VISIBLE

        btnCollapse.setOnClickListener {
            flExpanded.visibility = View.GONE
            btnCollapse.visibility = View.GONE
            if (RemoteConfigs.native_banner && bannerId.isNotBlank()) {
                flBanner.visibility = View.VISIBLE
                showNativeBanner(
                    activity = activity,
                    container = flBanner,
                    placementKey = "native_banner_collapsed_$screenTag",
                    onFailed = { container.visibility = View.GONE }
                )
            } else {
                container.visibility = View.GONE
            }
        }

        loadAndShowNative(
            activity = activity,
            container = flExpanded,
            placementKey = "native_collapse_$screenTag",
            adUnitId = collapseId,
            layoutRes = R.layout.layout_native_media,
            isEnabled = true,
            onLoaded = {
                btnCollapse.visibility = View.VISIBLE
            },
            onFailed = {
                btnCollapse.visibility = View.GONE
                flExpanded.visibility = View.GONE
                if (RemoteConfigs.native_banner && bannerId.isNotBlank()) {
                    flBanner.visibility = View.VISIBLE
                    showNativeBanner(
                        activity = activity,
                        container = flBanner,
                        placementKey = "native_banner_fallback_$screenTag",
                        onFailed = { container.visibility = View.GONE }
                    )
                } else {
                    container.visibility = View.GONE
                }
            }
        )
    }

    @JvmStatic
    fun showInterMaps(activity: Activity, onNext: () -> Unit) {
        if (!canShowInterNow() || activity.isFinishing || activity.isDestroyed) {
            onNext()
            return
        }
        val highId = activity.getString(R.string.inter_maps_high)
        val allId = activity.getString(R.string.inter_maps)
        val highEnabled = RemoteConfigs.inter_maps_high && highId.isNotBlank()
        val allEnabled = RemoteConfigs.inter_maps && allId.isNotBlank()

        if (!highEnabled && !allEnabled) {
            onNext()
            return
        }

        val orderedIds = buildList {
            if (highEnabled) add(highId)
            if (allEnabled) add(allId)
        }
        loadAndShowInterWaterfall(
            activity = activity,
            adUnitIds = orderedIds,
            perFloorTimeoutMs = if (orderedIds.size > 1) 4_500L else 6_000L,
            onNext = onNext
        )
    }

    @JvmStatic
    fun showInterAll(activity: Activity, onNext: () -> Unit) {
        showCappedInter(
            activity = activity,
            adUnitId = activity.getString(R.string.inter_all),
            isEnabled = RemoteConfigs.inter_all,
            onNext = onNext
        )
    }

    @JvmStatic
    fun showInterHome(activity: Activity, onNext: () -> Unit) {
        showInterAll(activity, onNext)
    }

    @JvmStatic
    fun showInterHomeJava(activity: Activity, onNext: Runnable) {
        showInterHome(activity) { onNext.run() }
    }

    @JvmStatic
    fun showInterTab(activity: Activity, @StringRes adUnitIdRes: Int = R.string.inter_item, onNext: () -> Unit) {
        val adUnitId = activity.getString(adUnitIdRes).ifBlank { activity.getString(R.string.inter_all) }
        showCappedInter(
            activity = activity,
            adUnitId = adUnitId,
            isEnabled = RemoteConfigs.inter_all && RemoteConfigs.inter_tab,
            onNext = onNext
        )
    }

    @JvmStatic
    fun showInterTabJava(activity: Activity, @StringRes adUnitIdRes: Int, onNext: Runnable) {
        showInterTab(activity, adUnitIdRes) { onNext.run() }
    }

    @JvmStatic
    fun showInterBack(activity: Activity, @StringRes adUnitIdRes: Int = R.string.inter_all, onNext: () -> Unit) {
        val adUnitId = activity.getString(adUnitIdRes).ifBlank { activity.getString(R.string.inter_all) }
        showCappedInter(
            activity = activity,
            adUnitId = adUnitId,
            isEnabled = RemoteConfigs.inter_all && RemoteConfigs.inter_back,
            onNext = onNext
        )
    }

    @JvmStatic
    fun showInterBackJava(activity: Activity, @StringRes adUnitIdRes: Int, onNext: Runnable) {
        showInterBack(activity, adUnitIdRes) { onNext.run() }
    }

    private fun showCappedInter(
        activity: Activity,
        adUnitId: String,
        isEnabled: Boolean,
        timeout: Long = 6_000L,
        onNext: () -> Unit
    ) {
        if (!isEnabled || !canShowInterNow() || activity.isFinishing || activity.isDestroyed) {
            onNext()
            return
        }
        loadAndShowInter(
            activity = activity,
            adUnitId = adUnitId,
            isEnabled = true,
            timeout = timeout,
            onNext = onNext
        )
    }

    @JvmStatic
    @JvmOverloads
    fun loadAndShowNative(
        activity: Activity,
        container: ViewGroup?,
        placementKey: String = "native_all",
        @StringRes adUnitIdRes: Int = R.string.native_all,
        @LayoutRes layoutRes: Int = R.layout.layout_native_banner,
        isEnabled: Boolean = RemoteConfigs.native_all,
        requireFullAds: Boolean = false,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        val effectiveEnabled = isEnabled && (!requireFullAds || isFullAdsEnabled())
        val adUnitId = activity.getString(adUnitIdRes).ifBlank { activity.getString(R.string.native_all) }
        loadAndShowNative(
            activity = activity,
            container = container,
            placementKey = placementKey,
            adUnitId = adUnitId,
            layoutRes = layoutRes,
            isEnabled = effectiveEnabled,
            onLoaded = onLoaded,
            onFailed = onFailed
        )
    }

    @JvmStatic
    @JvmOverloads
    fun loadAndShowNative(
        activity: Activity,
        container: ViewGroup?,
        placementKey: String,
        adUnitId: String,
        @LayoutRes layoutRes: Int = R.layout.layout_native_banner,
        isEnabled: Boolean = true,
        onLoaded: (() -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        if (container == null) return
        if (isProUser() || !isEnabled || adUnitId.isBlank() || activity.isFinishing || activity.isDestroyed) {
            container.visibility = View.GONE
            onFailed?.invoke()
            return
        }

        try {
            val frameLayout = resolveFrameLayout(activity, container, R.id.flNativeContainer)
            val effectiveKey = if (placementKey.isNotBlank()) {
                if (placementKey.contains(activity.javaClass.simpleName)) {
                    placementKey
                } else {
                    "${placementKey}_${activity.javaClass.simpleName}"
                }
            } else {
                "native_${activity.javaClass.simpleName}"
            }

            container.visibility = View.VISIBLE
            CSCNativeManager.loadAndShowNative(
                adFrame = frameLayout,
                adName = effectiveKey,
                adId = adUnitId,
                adLayout = layoutRes,
                isPreload = false,
                canShowAd = isEnabled,
                callback = object : INativeAdCallback {
                    override fun onAdLoaded(adName: String) {
                        activity.runOnUiThread {
                            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                            container.visibility = View.VISIBLE
                            onLoaded?.invoke()
                        }
                    }

                    override fun onAdFailedToLoad(adName: String, errorMessage: String) {
                        Log.e(TAG, "Native onAdFailedToLoad: $adName, error=$errorMessage")
                        activity.runOnUiThread {
                            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                            container.visibility = View.GONE
                            onFailed?.invoke()
                        }
                    }

                    override fun onAdShowFailed(adName: String, reason: String) {
                        Log.e(TAG, "Native onAdShowFailed: $adName, reason=$reason")
                        activity.runOnUiThread {
                            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                            container.visibility = View.GONE
                            onFailed?.invoke()
                        }
                    }

                    override fun onAdDismissed(adName: String) {
                        activity.runOnUiThread {
                            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                            container.visibility = View.GONE
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error loading native ad: $placementKey", e)
            container.visibility = View.GONE
            onFailed?.invoke()
        }
    }

    @JvmStatic
    fun showInter(
        activity: Activity,
        adUnitId: String,
        isEnabled: Boolean = true,
        onNext: () -> Unit
    ) {
        if (isProUser() || !isEnabled || adUnitId.isBlank() || activity.isFinishing || activity.isDestroyed) {
            onNext()
            return
        }

        var executed = false
        val safeNext: () -> Unit = {
            if (!executed) {
                executed = true
                runCatching { StatusShowAd.isInterstitialShown = false }
                activity.runOnUiThread { onNext() }
            }
        }

        try {
            CSCInter.showInter(
                activity = activity,
                adName = adUnitId,
                nextAction = { _: Boolean -> safeNext() },
                onShown = null,
                preload = true,
                canShowAd = isEnabled
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error showing inter ad", e)
            safeNext()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun loadAndShowInter(
        activity: Activity,
        @StringRes adUnitIdRes: Int = R.string.inter_all,
        isEnabled: Boolean = RemoteConfigs.inter_all,
        requireFullAds: Boolean = true,
        timeout: Long = 6_000L,
        onNext: () -> Unit
    ) {
        val effectiveEnabled = isEnabled && (!requireFullAds || isFullAdsEnabled())
        loadAndShowInter(
            activity = activity,
            adUnitId = activity.getString(adUnitIdRes),
            isEnabled = effectiveEnabled,
            timeout = timeout,
            onNext = onNext
        )
    }

    private fun loadAndShowInterWaterfall(
        activity: Activity,
        adUnitIds: List<String>,
        perFloorTimeoutMs: Long,
        onNext: () -> Unit
    ) {
        if (adUnitIds.isEmpty() || !canShowInterNow() || activity.isFinishing || activity.isDestroyed) {
            onNext()
            return
        }

        isInterShowingOrLoading = true
        var finished = false
        var adWasShown = false

        val complete: (Boolean) -> Unit = { shown ->
            if (!finished) {
                finished = true
                if (shown || adWasShown) {
                    lastInterClosedAtMs = System.currentTimeMillis()
                }
                isInterShowingOrLoading = false
                AdLoadingDialog.dismiss()
                runCatching { StatusShowAd.isInterstitialShown = false }
                activity.runOnUiThread { onNext() }
            }
        }

        fun tryIndex(index: Int) {
            if (finished || activity.isFinishing || activity.isDestroyed) {
                complete(false)
                return
            }
            val currentId = adUnitIds.getOrNull(index)
            if (currentId.isNullOrBlank()) {
                complete(false)
                return
            }
            var stepHandled = false
            try {
                CSCInter.loadAndShowInter(
                    activity = activity,
                    adId = currentId,
                    timeDelay = 0L,
                    timeOut = perFloorTimeoutMs,
                    nextAction = { shown: Boolean ->
                        if (stepHandled) return@loadAndShowInter
                        stepHandled = true
                        if (shown || adWasShown) {
                            complete(true)
                        } else if (index + 1 < adUnitIds.size) {
                            tryIndex(index + 1)
                        } else {
                            complete(false)
                        }
                    },
                    onShown = {
                        adWasShown = true
                        AdLoadingDialog.dismiss()
                    },
                    canShowId = true,
                    onLoadFailed = {
                        if (stepHandled) return@loadAndShowInter
                        stepHandled = true
                        if (index + 1 < adUnitIds.size) {
                            tryIndex(index + 1)
                        } else {
                            complete(false)
                        }
                    },
                    showLoading = false,
                    checkCappingTime = false
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error waterfall inter at index=$index", e)
                if (!stepHandled) {
                    stepHandled = true
                    if (index + 1 < adUnitIds.size) {
                        tryIndex(index + 1)
                    } else {
                        complete(false)
                    }
                }
            }
        }

        try {
            AdLoadingDialog.show(activity)
            tryIndex(0)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting inter waterfall", e)
            complete(false)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun loadAndShowInter(
        activity: Activity,
        adUnitId: String,
        isEnabled: Boolean = true,
        timeout: Long = 6_000L,
        onNext: () -> Unit
    ) {
        if (!isEnabled || adUnitId.isBlank() || !canShowInterNow() || activity.isFinishing || activity.isDestroyed) {
            onNext()
            return
        }

        isInterShowingOrLoading = true
        var executed = false
        var adWasShown = false
        val safeNext: (Boolean) -> Unit = { shown ->
            if (!executed) {
                executed = true
                if (shown || adWasShown) {
                    lastInterClosedAtMs = System.currentTimeMillis()
                }
                isInterShowingOrLoading = false
                AdLoadingDialog.dismiss()
                runCatching { StatusShowAd.isInterstitialShown = false }
                activity.runOnUiThread { onNext() }
            }
        }

        try {
            AdLoadingDialog.show(activity)

            CSCInter.loadAndShowInter(
                activity = activity,
                adId = adUnitId,
                timeDelay = 0L,
                timeOut = timeout,
                nextAction = { shown: Boolean ->
                    AdLoadingDialog.dismiss()
                    safeNext(shown)
                },
                onShown = {
                    adWasShown = true
                    AdLoadingDialog.dismiss()
                },
                canShowId = isEnabled,
                onLoadFailed = {
                    AdLoadingDialog.dismiss()
                    safeNext(false)
                },
                showLoading = false,
                checkCappingTime = false
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error loadAndShowInter", e)
            AdLoadingDialog.dismiss()
            safeNext(false)
        }
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun resolveFrameLayout(
        activity: Activity,
        container: ViewGroup,
        wrapperId: Int
    ): FrameLayout {
        if (container is FrameLayout) return container
        val existing = container.findViewById<FrameLayout>(wrapperId)
        if (existing != null) return existing
        return FrameLayout(activity).apply { id = wrapperId }.also { fl ->
            container.removeAllViews()
            container.addView(
                fl,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }
}
