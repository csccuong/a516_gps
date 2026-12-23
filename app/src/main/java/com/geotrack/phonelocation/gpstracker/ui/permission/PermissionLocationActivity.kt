package com.geotrack.phonelocation.gpstracker.ui.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs
import com.geotrack.phonelocation.gpstracker.billing.PaywallMode
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.databinding.ActivityPermissionLocationBinding
import com.geotrack.phonelocation.gpstracker.service.LocationSharingService
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import com.geotrack.phonelocation.gpstracker.ui.common.AppActionDialog
import com.geotrack.phonelocation.gpstracker.ui.paywall.PaywallActivity
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import com.google.android.gms.maps.MapsInitializer

/**
 * Clean, skippable pre-Home Permission screen matching the design language.
 *
 * - Users can tap **Allow & Continue** to grant Location in 1 step, tap individual
 *   permission cards (Location / Notifications on Android 13+), or tap **Skip** /
 *   **Skip for now** at any time to enter Home without blocking.
 * - Remembers completion/skip in SharedPreferences so returning users are not nagged.
 */
class PermissionLocationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPermissionLocationBinding
    private var hasRequestedLocationOnce = false
    private var pendingAutoAdvanceAfterGrant = false
    private var hasNavigatedNext = false
    private var pendingDeepLinkUri: Uri? = null

    private val locationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updatePermissionUi()
        if (isLocationPermissionGranted()) {
            if (pendingAutoAdvanceAfterGrant) {
                pendingAutoAdvanceAfterGrant = false
                binding.root.postDelayed({
                    if (!isFinishing && !isDestroyed) {
                        completeAndNavigateNext()
                    }
                }, 300L)
            }
        } else {
            pendingAutoAdvanceAfterGrant = false
        }
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        updatePermissionUi()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocaleHelper.applySavedLocale(this)
        pendingDeepLinkUri = intent.data ?: intent.getStringExtra(EXTRA_PENDING_DEEP_LINK)?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        }

        // If Location is already granted (or returning after completion), skip straight to Paywall / Home
        if (isLocationPermissionGranted()) {
            completeAndNavigateNext()
            return
        }

        binding = ActivityPermissionLocationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupEdgeToEdgeInsets()
        setupViews()
        updatePermissionUi()
    }

    private var hasPrewarmedMaps = false

    override fun onStart() {
        super.onStart()
        if (::binding.isInitialized) {
            binding.radarPermHero.startAnimation()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        updatePermissionUi()
        if (!hasPrewarmedMaps) {
            hasPrewarmedMaps = true
            binding.root.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    runCatching {
                        MapsInitializer.initialize(applicationContext, MapsInitializer.Renderer.LATEST) {}
                    }
                }
            }, 350L)
        }
    }

    override fun onStop() {
        if (::binding.isInitialized) {
            binding.radarPermHero.stopAnimation()
        }
        super.onStop()
    }

    private fun setupEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val dp12 = (12 * resources.displayMetrics.density).toInt()
        val dp20 = (20 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            (binding.llToolbar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp12
                binding.llToolbar.layoutParams = lp
            }
            binding.body.setPadding(
                binding.body.paddingLeft,
                binding.body.paddingTop,
                binding.body.paddingRight,
                sysBars.bottom + dp20
            )
            insets
        }
    }

    private fun setupViews() {
        binding.cardPermNotification.visibility =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) View.VISIBLE else View.GONE

        val requestLocation: (Boolean) -> Unit = { autoAdvance ->
            if (isLocationPermissionGranted()) {
                if (autoAdvance) completeAndNavigateNext()
            } else if (hasRequestedLocationOnce && shouldPromptOpenSettingsForLocation()) {
                showOpenSettingsDialog()
            } else {
                hasRequestedLocationOnce = true
                markLocationRequested(this)
                pendingAutoAdvanceAfterGrant = autoAdvance
                locationPermLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        binding.cardPermLocation.setOnClickListener { requestLocation(false) }
        binding.btnPermLocationAction.setOnClickListener { requestLocation(false) }

        val requestNotif = View.OnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@OnClickListener
            if (isNotificationPermissionGranted()) return@OnClickListener
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        binding.cardPermNotification.setOnClickListener(requestNotif)
        binding.btnPermNotifAction.setOnClickListener(requestNotif)

        binding.btnContinue.setOnClickListener {
            if (isLocationPermissionGranted()) {
                completeAndNavigateNext()
            } else {
                requestLocation(true)
            }
        }

        binding.btnSkipTop.setOnClickListener { completeAndNavigateNext() }
        binding.btnSkipBottom.setOnClickListener { completeAndNavigateNext() }
    }

    private fun updatePermissionUi() {
        val locationGranted = isLocationPermissionGranted()
        val notifGranted = isNotificationPermissionGranted()
        val green = ContextCompat.getColor(this, R.color.status_green)
        val primary = ContextCompat.getColor(this, R.color.app_primary)

        // 1. Location Access Card
        binding.cardPermLocation.setBackgroundResource(
            if (locationGranted) R.drawable.bg_perm_card_granted else R.drawable.bg_home_feature_card
        )
        binding.flLocIconBg.setBackgroundResource(
            if (locationGranted) R.drawable.bg_green_soft_circle else R.drawable.bg_soft_circle
        )
        ImageViewCompat.setImageTintList(
            binding.ivLocIcon,
            ColorStateList.valueOf(if (locationGranted) green else primary)
        )
        binding.btnPermLocationAction.visibility = if (locationGranted) View.GONE else View.VISIBLE
        binding.ivPermLocationGranted.visibility = if (locationGranted) View.VISIBLE else View.GONE

        // 2. Notifications Card (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            binding.cardPermNotification.setBackgroundResource(
                if (notifGranted) R.drawable.bg_perm_card_granted else R.drawable.bg_home_feature_card
            )
            binding.flNotifIconBg.setBackgroundResource(
                if (notifGranted) R.drawable.bg_green_soft_circle else R.drawable.bg_soft_circle
            )
            ImageViewCompat.setImageTintList(
                binding.ivNotifIcon,
                ColorStateList.valueOf(if (notifGranted) green else primary)
            )
            binding.btnPermNotifAction.visibility = if (notifGranted) View.GONE else View.VISIBLE
            binding.ivPermNotifGranted.visibility = if (notifGranted) View.VISIBLE else View.GONE
            binding.tvNotifBadge.text = getString(
                if (notifGranted) R.string.perm_badge_granted else R.string.perm_badge_optional
            )
            binding.tvNotifBadge.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (notifGranted) R.color.status_green else R.color.app_text_secondary
                )
            )
        }

        // 3. Always-active primary CTA + calm Skip controls
        binding.btnContinue.text = getString(
            if (locationGranted) R.string.perm_continue_cta else R.string.perm_allow_continue_cta
        )
        binding.btnSkipBottom.visibility = if (locationGranted) View.GONE else View.VISIBLE
        binding.btnSkipTop.visibility = if (locationGranted) View.GONE else View.VISIBLE
    }

    private fun isLocationPermissionGranted(): Boolean {
        return LocationSharingService.hasLocationPermission(this)
    }

    private fun isNotificationPermissionGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun shouldPromptOpenSettingsForLocation(): Boolean {
        val canAskFine = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        val canAskCoarse = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        return !canAskFine && !canAskCoarse
    }

    private fun showOpenSettingsDialog() {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRIMARY,
                iconRes = R.drawable.ic_setting_gps,
                title = getString(R.string.perm_settings_dialog_title),
                message = getString(R.string.perm_settings_dialog_msg),
                primaryText = getString(R.string.perm_open_settings),
                onPrimary = {
                    AdsManager.disableAOA()
                    runCatching {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                        )
                    }
                },
                secondaryText = getString(R.string.perm_skip_for_now),
                onSecondary = { completeAndNavigateNext() }
            )
        )
    }

    private fun completeAndNavigateNext() {
        if (hasNavigatedNext) return
        hasNavigatedNext = true
        markCompleted(this)

        val showPostObPaywall = RemoteConfigs.featureConfig().showPostOnboardingPaywall
        val nextIntent = if (showPostObPaywall &&
            !SubscriptionManager.isPro &&
            !SubscriptionManager.hasShownPostOnboardingPaywall(this)
        ) {
            PaywallActivity.createIntent(
                context = this,
                mode = PaywallMode.POST_ONBOARDING,
                launchMainOnClose = true
            )
        } else {
            Intent(this, AppMainActivity::class.java).apply {
                pendingDeepLinkUri?.let { data = it }
            }
        }
        startActivity(nextIntent)
        finish()
    }

    companion object {
        const val EXTRA_PENDING_DEEP_LINK = "extra_pending_deep_link"
        private const val PREF_NAME = "gpstracker_permission_prefs"
        private const val KEY_FLOW_COMPLETED = "perm_flow_completed"
        private const val KEY_LOCATION_REQUESTED = "perm_location_requested"

        fun hasCompletedPermissionFlow(context: Context): Boolean {
            return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FLOW_COMPLETED, false)
        }

        fun markCompleted(context: Context) {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FLOW_COMPLETED, true)
                .apply()
        }

        fun hasRequestedLocationBefore(context: Context): Boolean {
            return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_LOCATION_REQUESTED, false)
        }

        fun markLocationRequested(context: Context) {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_LOCATION_REQUESTED, true)
                .apply()
        }
    }
}
