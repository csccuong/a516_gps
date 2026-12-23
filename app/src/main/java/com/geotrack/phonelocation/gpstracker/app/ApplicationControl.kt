package com.geotrack.phonelocation.gpstracker.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.ViewTreeObserver
import android.webkit.WebView
import com.cscmobi.libraryads.CSCApplication
import com.cscmobi.libraryads.ads.open_ads.CSCOpenAds
import com.cscmobi.libraryads.commons.sharepreference.CSCSPFHolder
import com.cscmobi.libraryads.data.AdsLanguageConfig
import com.cscmobi.libraryads.data.AdsOBConfig
import com.cscmobi.libraryads.data.AdsSplashConfig
import com.cscmobi.libraryads.data.LanguageConfig
import com.cscmobi.libraryads.data.LanguageSetting
import com.cscmobi.libraryads.data.OBConfig
import com.cscmobi.libraryads.data.OnActivityCallBack
import com.cscmobi.libraryads.data.SplashConfig
import com.cscmobi.libraryads.data.UiLanguageConfig
import com.cscmobi.libraryads.data.UiOBConfig
import com.cscmobi.libraryads.data.UiSplashConfig
import com.facebook.FacebookSdk
import com.geotrack.phonelocation.gpstracker.BuildConfig
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdLoadingDialog
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs
import com.geotrack.phonelocation.gpstracker.billing.PaywallMode
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.data.repository.CircleRepository
import com.geotrack.phonelocation.gpstracker.service.LocationSharingService
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import com.geotrack.phonelocation.gpstracker.ui.common.NoInternetDialog
import com.geotrack.phonelocation.gpstracker.ui.language.LanguageScreenEnhancer
import com.geotrack.phonelocation.gpstracker.ui.paywall.PaywallActivity
import com.geotrack.phonelocation.gpstracker.ui.permission.PermissionLocationActivity
import com.geotrack.phonelocation.gpstracker.ui.qr.QrScannerActivity
import com.geotrack.phonelocation.gpstracker.util.EnumSelectLanguage
import com.geotrack.phonelocation.gpstracker.util.FirebaseUserBootstrap
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import com.geotrack.phonelocation.gpstracker.util.NetworkMonitor
import com.geotrack.phonelocation.gpstracker.util.SystemBarsHelper
import com.google.firebase.FirebaseApp
import java.util.WeakHashMap

class ApplicationControl : Application() {

    private var protectedActivitiesActive = 0

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(base))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        LocaleHelper.applySavedLocale(this)
    }

    override fun onCreate() {
        super.onCreate()
        LocaleHelper.applySavedLocale(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = getProcessName()
            if (packageName != processName) {
                runCatching { WebView.setDataDirectorySuffix(processName) }
            }
        }

        runCatching { FirebaseApp.initializeApp(this) }
        runCatching {
            val fbClientToken = getString(R.string.facebook_client_token)
            if (fbClientToken.isNotBlank()) {
                FacebookSdk.setClientToken(fbClientToken)
            }
        }

        FirebaseUserBootstrap.initialize(this)
        SubscriptionManager.initialize(this)
        NetworkMonitor.initialize(this)
        NoInternetDialog.initGlobalObserver()
        NetworkMonitor.addOnReconnectedListener {
            SubscriptionManager.retryConnectionIfNeeded()
            CircleRepository.onNetworkRestored()
        }

        val appAdMobId = getString(R.string.app_id)
        AdsManager.isTestAdsMode = appAdMobId.startsWith(GOOGLE_TEST_AD_ID_PREFIX)

        initFO()
        LocaleHelper.syncAndApplyLocale(this)
        clearFalseOrganicFlagForTestAds()
        registerLifecycleGuards()
    }

    private fun initFO() {
        val cscLibrary = CSCApplication(
            this,
            RemoteConfigs,
            getString(R.string.app_id),
            BuildConfig.DEBUG
        )

        cscLibrary.initSdk(
            adjustAppToken = getString(R.string.adjust_app_token),
            gsmAppId = getString(R.string.gsm_app_id),
            splashConfig = SplashConfig(
                uiSplashConfig = UiSplashConfig(
                    resLayout = R.layout.activity_splash,
                    showFOForever = false,
                    homeActivity = AppMainActivity::class.java,
                    timeout = 45_000L
                ),
                adsSplashConfig = AdsSplashConfig(
                    bannerId = getString(R.string.banner_splash),
                    interHighId = getString(R.string.inter_splash_high),
                    interAllId = getString(R.string.inter_splash),
                    admobAOAId = getString(R.string.resume_open_app),
                    isCheckOrganicUser = true
                )
            ),
            languageConfig = LanguageConfig(
                uiLanguageConfig = UiLanguageConfig(
                    resLayout = R.layout.activity_language_app,
                    itemLangDefault = R.layout.item_select_language_default,
                    itemLangSelected = R.layout.item_select_language_selected,
                    listLanguage = EnumSelectLanguage.toLanguageModelList(),
                    languageSetting = object : LanguageSetting {
                        override fun onDone(activity: Activity) {
                            val selectedCode = runCatching {
                                CSCSPFHolder.get().language_code_selected
                            }.getOrNull().orEmpty()
                            val previousCode = LocaleHelper.getAppSavedLanguage(activity)
                            val finalCode = selectedCode.ifBlank { previousCode }
                            if (finalCode.isNotBlank()) {
                                LocaleHelper.changeLanguage(this@ApplicationControl, finalCode)
                            }
                            activity.finish()
                            val mainIntent = Intent(
                                this@ApplicationControl,
                                AppMainActivity::class.java
                            ).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            startActivity(mainIntent)
                        }
                    }
                ),
                adsLanguageConfig = AdsLanguageConfig(
                    nativeLangHighId = getString(R.string.native_language_high),
                    nativeLangId = getString(R.string.native_language),
                    nativeLangClickHighId = getString(R.string.native_language_high_click),
                    nativeLangClickId = getString(R.string.native_language_click),
                    layoutNative = R.layout.layout_native_media,
                    layoutNativeClick = R.layout.layout_native_media_click
                )
            ),
            obConfig = OBConfig(
                uiOBConfig = UiOBConfig(
                    resFragmentOB1 = R.layout.fragment_intro1,
                    resFragmentOB2 = R.layout.fragment_intro2,
                    resFragmentOB3 = R.layout.fragment_intro3,
                    resFragmentOB4 = R.layout.fragment_intro4,
                    activityCallback = object : OnActivityCallBack {
                        override fun onNextActivity(activity: Activity, inSession2: Boolean) {
                            FirebaseUserBootstrap.initialize(activity)
                            val savedLang = runCatching {
                                CSCSPFHolder.get().language_code_selected
                            }.getOrNull()
                            if (!savedLang.isNullOrBlank()) {
                                LocaleHelper.changeLanguage(activity, savedLang)
                            }
                            if (inSession2) {
                                val intent = resolvePostFoIntent(activity).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                activity.startActivity(intent)
                            }
                        }
                    },
                    nextOBActivity = PermissionLocationActivity::class.java
                ),
                adsOBConfig = AdsOBConfig(
                    nativeOB1Id = getString(R.string.native_onboarding_1),
                    nativeOB2Id = "",
                    nativeOB3Id = "",
                    nativeOB4Id = getString(R.string.native_onboarding_4),
                    nativeOBFull12Id = getString(R.string.native_onboarding_full_1_2),
                    nativeOBFull34Id = getString(R.string.native_onboarding_full_3_4),
                    layoutNativeOB1 = R.layout.layout_native_media_fo,
                    layoutNativeOB4 = R.layout.layout_native_media_fo,
                    layoutNativeFullOB = R.layout.admob_layout_native_full,
                    isLoadNativeOBInLanguage = true
                )
            )
        )

        runCatching {
            val field = CSCApplication::class.java.getDeclaredField("cscOpenAds").apply {
                isAccessible = true
            }
            AdsManager.registerOpenAds(field.get(cscLibrary) as? CSCOpenAds)
        }
    }

    private fun resolvePostFoIntent(context: Context): Intent {
        if (!PermissionLocationActivity.hasCompletedPermissionFlow(context) &&
            !LocationSharingService.hasLocationPermission(context)
        ) {
            return Intent(context, PermissionLocationActivity::class.java)
        }
        val showPostObPaywall = RemoteConfigs.featureConfig().showPostOnboardingPaywall
        if (showPostObPaywall &&
            !SubscriptionManager.isPro &&
            !SubscriptionManager.hasShownPostOnboardingPaywall(context)
        ) {
            return PaywallActivity.createIntent(
                context = context,
                mode = PaywallMode.POST_ONBOARDING,
                launchMainOnClose = true
            )
        }
        return Intent(context, AppMainActivity::class.java)
    }

    private fun registerLifecycleGuards() {
        val focusListeners = WeakHashMap<Activity, ViewTreeObserver.OnWindowFocusChangeListener>()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
                LocaleHelper.syncAndApplyLocale(this@ApplicationControl)
                LocaleHelper.applySavedLocale(activity)
                clearFalseOrganicFlagForTestAds()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                clearFalseOrganicFlagForTestAds()
                if (isCscFoActivity(activity)) {
                    SystemBarsHelper.applyImmersiveSticky(activity)
                }
            }

            override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
                LanguageScreenEnhancer.attachIfLanguageActivity(activity)
                if (isCscFoActivity(activity)) {
                    SystemBarsHelper.applyImmersiveSticky(activity)
                    val decorView = activity.window?.decorView ?: return
                    if (!focusListeners.containsKey(activity)) {
                        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                            if (hasFocus && !activity.isFinishing && !activity.isDestroyed) {
                                SystemBarsHelper.applyImmersiveSticky(activity)
                            }
                        }
                        focusListeners[activity] = listener
                        decorView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
                    }
                }
            }

            override fun onActivityStarted(activity: Activity) {
                if (isAoaProtectedActivity(activity)) {
                    protectedActivitiesActive++
                    AdsManager.disableAOA()
                }
            }

            override fun onActivityResumed(activity: Activity) {
                clearFalseOrganicFlagForTestAds()
                if (isCscFoActivity(activity)) {
                    SystemBarsHelper.applyImmersiveSticky(activity)
                }
                NoInternetDialog.onActivityResumed(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                NoInternetDialog.onActivityPaused(activity)
            }

            override fun onActivityStopped(activity: Activity) {
                if (isAoaProtectedActivity(activity)) {
                    protectedActivitiesActive = (protectedActivitiesActive - 1).coerceAtLeast(0)
                    if (protectedActivitiesActive == 0) {
                        AdsManager.enableAOA()
                    }
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) {
                NoInternetDialog.onActivityDestroyed(activity)
                AdLoadingDialog.dismiss()
                val listener = focusListeners.remove(activity) ?: return
                val observer = activity.window?.decorView?.viewTreeObserver ?: return
                if (observer.isAlive) {
                    observer.removeOnWindowFocusChangeListener(listener)
                }
            }
        })
    }

    private fun isCscFoActivity(activity: Activity): Boolean {
        return activity.javaClass.name.startsWith("com.cscmobi.libraryads.views.")
    }

    private fun clearFalseOrganicFlagForTestAds() {
        if (!AdsManager.isTestAdsMode) return
        runCatching {
            val prefs = CSCSPFHolder.get()
            if (prefs.is_organic) {
                prefs.is_organic = false
            }
        }
    }

    private fun isAoaProtectedActivity(activity: Activity): Boolean {
        return activity is PermissionLocationActivity ||
            activity is PaywallActivity ||
            activity is QrScannerActivity
    }

    companion object {
        private const val GOOGLE_TEST_AD_ID_PREFIX = "ca-app-pub-3940256099942544"
    }
}
