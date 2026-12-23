package com.geotrack.phonelocation.gpstracker.ui.app

import android.Manifest
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.PopupMenu
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.cscmobi.libraryads.commons.utils.Constants as CscConstants
import com.cscmobi.libraryads.views.language.CSCLanguageActivity
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.billing.IapCatalog
import com.geotrack.phonelocation.gpstracker.billing.PaywallMode
import com.geotrack.phonelocation.gpstracker.billing.PlanPeriod
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberUi
import com.geotrack.phonelocation.gpstracker.data.model.CircleType
import com.geotrack.phonelocation.gpstracker.data.model.PhoneLookupResult
import com.geotrack.phonelocation.gpstracker.data.model.UserProfile
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertItem
import com.geotrack.phonelocation.gpstracker.data.model.ZoneType
import com.geotrack.phonelocation.gpstracker.data.repository.CircleRepository
import com.geotrack.phonelocation.gpstracker.data.repository.JoinCircleOutcome
import com.geotrack.phonelocation.gpstracker.data.repository.QrInvitePreview
import com.geotrack.phonelocation.gpstracker.data.repository.QrPreviewOutcome
import com.geotrack.phonelocation.gpstracker.data.repository.ZoneAlertRepository
import com.geotrack.phonelocation.gpstracker.databinding.ActivityMainBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogEditCircleBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogEditProfileBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogMapTypeBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogQrConfirmBinding
import com.geotrack.phonelocation.gpstracker.domain.FeatureGate
import com.geotrack.phonelocation.gpstracker.service.LocationSharingService
import com.geotrack.phonelocation.gpstracker.ui.app.adapter.CircleAdapter
import com.geotrack.phonelocation.gpstracker.ui.app.adapter.MemberAdapter
import com.geotrack.phonelocation.gpstracker.ui.common.AppActionDialog
import com.geotrack.phonelocation.gpstracker.ui.common.LoadingOverlay
import com.geotrack.phonelocation.gpstracker.ui.common.JoinCircleBottomSheet
import com.geotrack.phonelocation.gpstracker.ui.common.NoInternetDialog
import com.geotrack.phonelocation.gpstracker.ui.paywall.PaywallActivity
import com.geotrack.phonelocation.gpstracker.ui.paywall.PremiumOfferPopupDialog
import com.geotrack.phonelocation.gpstracker.ui.permission.PermissionLocationActivity
import com.geotrack.phonelocation.gpstracker.ui.qr.QrScannerActivity
import com.geotrack.phonelocation.gpstracker.ui.tools.ToolsSheets
import com.geotrack.phonelocation.gpstracker.ui.tools.ZoneMapPickerController
import com.geotrack.phonelocation.gpstracker.util.AvatarUtils
import com.geotrack.phonelocation.gpstracker.util.FirebaseUserBootstrap
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import com.geotrack.phonelocation.gpstracker.util.NetworkMonitor
import com.geotrack.phonelocation.gpstracker.util.QrCodeUtils
import com.geotrack.phonelocation.gpstracker.util.RetentionNotifier
import com.geotrack.phonelocation.gpstracker.util.getAvatarDrawable
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single-Map Host Activity matching Figma `- UI` (People | Connection | Setting).
 * Keeps a single GoogleMap instance alive underneath floating white bottom cards,
 * manages lifecycle-aware GPS updates (zero leaks), and enforces all 5 Function List rules.
 */
class AppMainActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainMapViewModel by viewModels()

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var foregroundLocationCallback: LocationCallback? = null
    private var googleMap: GoogleMap? = null
    private var hasCenteredInitialSelf = false

    // Marker, avatar, zone circle, and async QR bitmap caches (zero main-thread jank)
    private val memberMarkers = HashMap<String, Marker>()
    private val memberMarkerIconKeys = HashMap<String, String>()
    private val zoneMapCircles = HashMap<String, Circle>()
    private var phoneLookupMarker: Marker? = null
    private val avatarIconCache = LruCache<String, BitmapDescriptor>(64)
    private val qrBitmapCache = HashMap<String, Bitmap>()
    private var qrRenderJob: Job? = null
    private var lastRenderedQrCode: String? = null
    private var refreshSpinAnimator: ObjectAnimator? = null
    private var mapLoadedOrTimedOut: Boolean = false
    private var mapPillWatchdogRunnable: Runnable? = null
    private var zonePickerStartedFromHome: Boolean = false
    private lateinit var loadingOverlay: LoadingOverlay
    private lateinit var joinCircleSheet: JoinCircleBottomSheet
    private var qrConfirmDialog: Dialog? = null
    private lateinit var zoneMapPicker: ZoneMapPickerController
    private var isInlineKeyboardOpen: Boolean = false
    private var isZoneImeOpen: Boolean = false

    private lateinit var peopleAdapter: MemberAdapter
    private lateinit var circleDetailAdapter: MemberAdapter
    private lateinit var circleAdapter: CircleAdapter

    private var selectedCreateType: CircleType = CircleType.FAMILY
    private var showingQrTabInAddMember: Boolean = false
    private var suppressShareSwitchCallback: Boolean = false
    private var suppressCircleShareSwitchCallback: Boolean = false
    private var isPanelCollapsed: Boolean = false
    private var lastRenderedScreen: MainScreen? = null
    private var lastRenderedSubView: ConnectionSubView? = null
    private var lastAdRenderMode: String? = null
    private var lastSyncedSharingMode: FeatureGate.SharingMode? = null
    private var gpsReceiverRegistered: Boolean = false
    private var statusBarInsetTop: Int = 0
    private var navBarInsetBottom: Int = 0

    private val gpsProviderReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshGpsAndNetworkWarningBanner()
        }
    }

    private var pendingActionAfterLocationGrant: (() -> Unit)? = null
    private var lastLocationPromptLaunchMs: Long = 0L

    private val foregroundPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val pending = pendingActionAfterLocationGrant
        pendingActionAfterLocationGrant = null
        updatePermissionStatuses()
        refreshGpsAndNetworkWarningBanner()
        if (granted) {
            startForegroundSelfLocationUpdates()
            LocationSharingService.syncServiceState(this)
            pending?.invoke()
            return@registerForActivityResult
        }
        val canAskFine = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        val canAskCoarse = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val elapsedMs = SystemClock.elapsedRealtime() - lastLocationPromptLaunchMs
        if (!canAskFine && !canAskCoarse && elapsedMs < 350L) {
            showOpenLocationSettingsDialog(onSkip = pending)
        } else {
            pending?.invoke()
        }
    }

    private val backgroundPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        updatePermissionStatuses()
        LocationSharingService.syncServiceState(this)
    }

    private var onAvatarPhotoPicked: ((Uri) -> Unit)? = null

    private val pickAvatarLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAvatarPhotoPicked?.invoke(uri)
        }
    }

    private val fallbackPickAvatarLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            onAvatarPhotoPicked?.invoke(uri)
        }
    }

    private fun launchAvatarPhotoPicker(onPicked: (Uri) -> Unit) {
        onAvatarPhotoPicked = onPicked
        try {
            pickAvatarLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            runCatching {
                fallbackPickAvatarLauncher.launch("image/*")
            }.onFailure {
                Toast.makeText(this, R.string.avatar_upload_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocaleHelper.applySavedLocale(this)
        FirebaseUserBootstrap.initialize(this)
        PermissionLocationActivity.markCompleted(this)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        loadingOverlay = LoadingOverlay(this)
        joinCircleSheet = JoinCircleBottomSheet(
            activity = this,
            onSubmitCode = { code, shareLocation, sheet -> submitJoinCircleCode(code, shareLocation, sheet) },
            onScanQrRequested = { sheet -> launchQrScanner(sheet) }
        )
        zoneMapPicker = ZoneMapPickerController(
            activity = this,
            binding = binding.zonePickerOverlay,
            scope = lifecycleScope,
            onMyLocationRequested = {
                val u = viewModel.uiState.value.currentUser
                if (u.lat != null && u.lng != null && (u.lat != 0.0 || u.lng != 0.0)) {
                    LatLng(u.lat, u.lng)
                } else {
                    null
                }
            },
            onModeChanged = { active -> applyZonePickerChromeVisibility(active) },
            onZoneSaved = { zone ->
                zonePickerStartedFromHome = false
                renderZoneCirclesOnMap()
                renderHomeHubBadges()
                expandBottomPanel()
                viewModel.openMapPeople()
                focusZoneOnMap(zone)
            },
            onBackClicked = {
                exitZonePickerWithInterIfHome()
            }
        )

        setupEdgeToEdgeInsets()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        initAdapters()
        initNavigationAndControls()
        initHomeHubActions()
        initPanelActions()
        initBackHandler()
        observeState()

        // Pre-warm SupportMapFragment silently underneath the instant Home Hub on Frame 2
        // so opening Live Map later is instant with zero cold-start white flash.
        binding.rootMain.post {
            if (!isFinishing && !isDestroyed) {
                initMap()
            }
        }

        handleIntentExtras(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    override fun onStart() {
        super.onStart()
        if (!gpsReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                gpsProviderReceiver,
                IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            gpsReceiverRegistered = true
        }
        startForegroundSelfLocationUpdates()
        LocationSharingService.syncServiceState(this)
    }

    override fun onResume() {
        super.onResume()
        AdsManager.enableAOA()
        updatePermissionStatuses()
        refreshGpsAndNetworkWarningBanner()
        CircleRepository.syncDisplayedMemberProfilesIfAllowed(force = false)
        renderRefreshBadge(viewModel.uiState.value.isPro)
        refreshBottomAd(viewModel.uiState.value.isPro)
    }

    override fun onStop() {
        if (gpsReceiverRegistered) {
            runCatching { unregisterReceiver(gpsProviderReceiver) }
            gpsReceiverRegistered = false
        }
        stopRefreshSpinner()
        binding.panelCircles.shimmerCirclesLoading.stopShimmer()
        stopForegroundSelfLocationUpdates()
        super.onStop()
    }

    override fun onDestroy() {
        mapPillWatchdogRunnable?.let { binding.cardMapLoadingPill.removeCallbacks(it) }
        binding.radarMapLoading.stopAnimation()
        qrRenderJob?.cancel()
        stopRefreshSpinner()
        if (::joinCircleSheet.isInitialized) {
            joinCircleSheet.dismiss()
        }
        runCatching { qrConfirmDialog?.dismiss() }
        qrConfirmDialog = null
        if (::zoneMapPicker.isInitialized) {
            zoneMapPicker.destroy()
        }
        super.onDestroy()
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(LocationSharingService.EXTRA_SESSION_EXPIRED_PROMPT, false) == true) {
            showSessionExpiredDialog()
        }
        if (intent?.getBooleanExtra(EXTRA_SHOW_WELCOME_OFFER_POPUP, false) == true) {
            intent.removeExtra(EXTRA_SHOW_WELCOME_OFFER_POPUP)
            if (PremiumOfferPopupDialog.shouldAutoShowWelcomeOffer(this)) {
                PremiumOfferPopupDialog.markAutoShownWelcomeOffer(this)
                binding.rootMain.postDelayed({
                    if (!isFinishing && !isDestroyed && !SubscriptionManager.isPro) {
                        PremiumOfferPopupDialog.show(this)
                    }
                }, 400L)
            }
        }
        // Handle App Shortcuts (Live Map, Scan QR, Zone Alert)
        val shortcutAction = intent?.getStringExtra(EXTRA_SHORTCUT_ACTION)
        if (!shortcutAction.isNullOrBlank()) {
            intent.removeExtra(EXTRA_SHORTCUT_ACTION)
            binding.rootMain.post {
                if (isFinishing || isDestroyed) return@post
                when (shortcutAction) {
                    SHORTCUT_LIVE_MAP -> {
                        expandBottomPanel()
                        viewModel.openMapPeople()
                        maybeShowMapLoadingPill()
                    }
                    SHORTCUT_JOIN_QR -> {
                        launchQrScanner(joinCircleSheet)
                    }
                    SHORTCUT_ZONE_ALERT -> {
                        binding.panelHomeHub.cardHomeFeatZoneAlert.performClick()
                    }
                }
            }
        }
        // Handle invite deep link: gpstracker://join?code=XXXXXX
        val deepLinkUri = intent?.data
        if (deepLinkUri != null) {
            val extracted = QrCodeUtils.extractInviteCode(deepLinkUri.toString())
            if (extracted != null) {
                intent.data = null
                binding.rootMain.post {
                    if (!isFinishing && !isDestroyed) {
                        joinCircleSheet.show(prefilledCode = extracted, autoOpenKeyboard = false)
                    }
                }
            }
        }
    }

    private fun setupEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        val dp10 = (10 * resources.displayMetrics.density).toInt()
        val dp12 = (12 * resources.displayMetrics.density).toInt()
        val dp14 = (14 * resources.displayMetrics.density).toInt()
        val dp16 = (16 * resources.displayMetrics.density).toInt()
        val dp24 = (24 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootMain) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            statusBarInsetTop = sysBars.top
            navBarInsetBottom = sysBars.bottom

            binding.panelHomeHub.llHomeHubContent.setPadding(
                dp16,
                sysBars.top + dp14,
                dp16,
                sysBars.bottom + dp24
            )
            binding.panelSetting.llSettingContent.setPadding(
                dp16,
                sysBars.top + dp14,
                dp16,
                sysBars.bottom + dp24
            )

            (binding.llTopOverlay.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp12
                binding.llTopOverlay.layoutParams = lp
            }
            (binding.zonePickerOverlay.cardZonePickerTopBar.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp12
                binding.zonePickerOverlay.cardZonePickerTopBar.layoutParams = lp
            }
            val zoneImeVisible = zoneMapPicker.isActive && ime.bottom > sysBars.bottom
            if (zoneImeVisible != isZoneImeOpen || zoneImeVisible) {
                isZoneImeOpen = zoneImeVisible
                if (zoneMapPicker.isActive) {
                    if (zoneImeVisible) {
                        binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                    } else {
                        lastAdRenderMode = null
                        refreshBottomAd(viewModel.uiState.value.isPro)
                    }
                }
            }
            (binding.zonePickerOverlay.cardZonePickerBottom.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val pickerBottom = if (zoneImeVisible) {
                    ime.bottom + dp10
                } else {
                    dp10
                }
                lp.bottomMargin = pickerBottom
                (lp as? ConstraintLayout.LayoutParams)?.goneBottomMargin = sysBars.bottom + dp12
                binding.zonePickerOverlay.cardZonePickerBottom.layoutParams = lp
            }

            // Only lift the inline floating bottom card cleanly when an inline EditText
            // (Create Circle name / People search) opens the keyboard on a Map screen.
            val onMapScreen = viewModel.uiState.value.isMapScreen
            val inlineImeVisible = onMapScreen &&
                ime.bottom > sysBars.bottom &&
                !joinCircleSheet.isShowing &&
                !zoneMapPicker.isActive
            if (inlineImeVisible != isInlineKeyboardOpen || inlineImeVisible) {
                isInlineKeyboardOpen = inlineImeVisible
                if (!zoneMapPicker.isActive && onMapScreen) {
                    if (inlineImeVisible) {
                        binding.frAdsCollap.visibility = View.GONE
                        binding.llMapControls.visibility = View.GONE
                        binding.cardFocusMember.visibility = View.GONE
                        (binding.cardBottomPanel.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                            lp.bottomMargin = dp10
                            lp.goneBottomMargin = ime.bottom + dp10
                            val rootH = binding.rootMain.height
                            if (rootH > 0) {
                                val topReserve = statusBarInsetTop + (76 * resources.displayMetrics.density).toInt()
                                val minSheetH = (180 * resources.displayMetrics.density).toInt()
                                lp.matchConstraintMaxHeight = (rootH - ime.bottom - topReserve - dp10).coerceAtLeast(minSheetH)
                            }
                            binding.cardBottomPanel.layoutParams = lp
                        }
                    } else {
                        binding.llMapControls.visibility = View.VISIBLE
                        (binding.cardBottomPanel.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                            lp.bottomMargin = dp10
                            lp.goneBottomMargin = sysBars.bottom + dp14
                            lp.matchConstraintMaxHeight = (460 * resources.displayMetrics.density).toInt()
                            binding.cardBottomPanel.layoutParams = lp
                        }
                        lastAdRenderMode = null
                        refreshBottomAd(viewModel.uiState.value.isPro)
                    }
                }
            } else if (!isInlineKeyboardOpen) {
                (binding.cardBottomPanel.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                    lp.bottomMargin = dp10
                    lp.goneBottomMargin = sysBars.bottom + dp14
                    binding.cardBottomPanel.layoutParams = lp
                }
            }

            updateMapPadding()
            insets
        }

        // Keep GoogleMap viewport padded dynamically above the floating bottom card or Zone Picker
        binding.cardBottomPanel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateMapPadding()
        }
        binding.zonePickerOverlay.cardZonePickerBottom.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (zoneMapPicker.isActive) updateMapPadding()
        }
        binding.zonePickerOverlay.cardZonePickerTopBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (zoneMapPicker.isActive) updateMapPadding()
        }
    }

    private fun updateMapPadding() {
        val map = googleMap ?: return
        val rootHeight = binding.rootMain.height
        if (::zoneMapPicker.isInitialized && zoneMapPicker.isActive) {
            val topPad = binding.zonePickerOverlay.cardZonePickerTopBar.bottom
                .coerceAtLeast(statusBarInsetTop + 64)
            val bottomPad = if (rootHeight > 0 && binding.zonePickerOverlay.cardZonePickerBottom.top > 0) {
                (rootHeight - binding.zonePickerOverlay.cardZonePickerBottom.top)
                    .coerceIn(0, (rootHeight * 0.7f).toInt())
            } else {
                navBarInsetBottom + 240
            }
            map.setPadding(0, topPad, 0, bottomPad)
            return
        }
        val topPad = (binding.llTopOverlay.bottom).coerceAtLeast(statusBarInsetTop + 64)
        val bottomPad = if (rootHeight > 0 && binding.cardBottomPanel.top > 0) {
            (rootHeight - binding.cardBottomPanel.top + (12 * resources.displayMetrics.density).toInt())
                .coerceIn(0, (rootHeight * 0.65f).toInt())
        } else {
            navBarInsetBottom + 240
        }
        map.setPadding(0, topPad, 0, bottomPad)
    }

    // -------------------------------------------------------------------------
    // Map Setup & Smooth Marker Diffing (No clear/redraw jank)
    // -------------------------------------------------------------------------

    private fun initMap() {
        val existing = supportFragmentManager.findFragmentById(R.id.mapFragment) as? SupportMapFragment
        val mapFragment = if (existing != null) {
            existing
        } else {
            val created = SupportMapFragment.newInstance()
            runCatching {
                supportFragmentManager.beginTransaction()
                    .replace(R.id.mapFragment, created)
                    .commitAllowingStateLoss()
            }
            created
        }
        mapFragment.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.uiSettings.isCompassEnabled = false
        map.uiSettings.isMapToolbarEnabled = false
        map.uiSettings.isMyLocationButtonEnabled = false
        map.mapType = viewModel.uiState.value.mapType
        map.isTrafficEnabled = ZoneAlertRepository.trafficLayerEnabled.value
        zoneMapPicker.attachMap(map)
        map.setOnCameraMoveStartedListener { zoneMapPicker.onMapCameraMoveStarted() }
        map.setOnCameraMoveListener { zoneMapPicker.onMapCameraMove() }
        map.setOnCameraIdleListener { zoneMapPicker.onMapCameraIdle() }
        updateMapPadding()
        renderZoneCirclesOnMap()
        map.setOnMapLoadedCallback {
            mapLoadedOrTimedOut = true
            hideMapLoadingPill()
        }

        map.setOnMarkerClickListener { marker ->
            val uid = marker.tag as? String
            val member = viewModel.uiState.value.peopleMembers.firstOrNull { it.uid == uid }
            if (member != null) {
                viewModel.setFocusedMember(member)
            }
            false
        }

        renderMarkersOnMap(viewModel.uiState.value.peopleMembers)
    }

    @SuppressLint("MissingPermission")
    private fun startForegroundSelfLocationUpdates() {
        if (!LocationSharingService.hasLocationPermission(this)) return
        stopForegroundSelfLocationUpdates()

        // Quick initial fix for instant camera centering on self
        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                CircleRepository.publishMyLocation(loc.latitude, loc.longitude)
                if (!hasCenteredInitialSelf) {
                    hasCenteredInitialSelf = true
                    googleMap?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f)
                    )
                }
            }
        }

        // Smooth live GPS updates for own dot (always smooth for BOTH Free & PRO!)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(3_000L)
            .setMinUpdateDistanceMeters(5f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                CircleRepository.publishMyLocation(loc.latitude, loc.longitude)
                if (!hasCenteredInitialSelf) {
                    hasCenteredInitialSelf = true
                    googleMap?.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f)
                    )
                }
            }
        }
        foregroundLocationCallback = callback
        fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    private fun stopForegroundSelfLocationUpdates() {
        foregroundLocationCallback?.let {
            runCatching { fusedLocationClient.removeLocationUpdates(it) }
        }
        foregroundLocationCallback = null
    }

    private fun renderMarkersOnMap(members: List<CircleMemberUi>) {
        val map = googleMap ?: return
        val visibleMembers = members.filter { !it.isLockedByDowngrade && it.hasValidLocation() }
        val activeUids = visibleMembers.map { it.uid }.toSet()

        // Remove stale or newly locked markers
        val toRemove = memberMarkers.keys.filterNot { activeUids.contains(it) }
        toRemove.forEach { uid ->
            memberMarkers.remove(uid)?.remove()
            memberMarkerIconKeys.remove(uid)
        }

        // Add or smoothly move markers (refreshing icon whenever avatar photo or initials change)
        visibleMembers.forEach { member ->
            val latLng = LatLng(member.lat!!, member.lng!!)
            val title = if (member.isSelf) {
                getString(R.string.you_suffix, member.displayName)
            } else {
                member.displayName
            }
            val iconKey = buildAvatarMarkerCacheKey(member.avatar, member.displayName, member.isSelf)
            val existing = memberMarkers[member.uid]
            if (existing != null) {
                existing.position = latLng
                existing.title = title
                existing.snippet = member.address
                if (memberMarkerIconKeys[member.uid] != iconKey) {
                    existing.setIcon(getCachedAvatarMarker(member.avatar, member.displayName, member.isSelf))
                    memberMarkerIconKeys[member.uid] = iconKey
                }
            } else {
                val marker = map.addMarker(
                    MarkerOptions()
                        .position(latLng)
                        .anchor(0.5f, 1.0f)
                        .title(title)
                        .snippet(member.address)
                        .icon(getCachedAvatarMarker(member.avatar, member.displayName, member.isSelf))
                )
                if (marker != null) {
                    marker.tag = member.uid
                    memberMarkers[member.uid] = marker
                    memberMarkerIconKeys[member.uid] = iconKey
                }
            }
        }
    }

    private fun buildAvatarMarkerCacheKey(
        avatar: String,
        displayName: String,
        isSelf: Boolean
    ): String {
        val sig = AvatarUtils.buildCacheSignature(avatar, displayName)
        return "pin_${sig}_$isSelf"
    }

    /**
     * Draws a Figma-style indigo teardrop location pin with circular-clipped avatar photo or initials & drop shadow.
     */
    private fun getCachedAvatarMarker(
        avatarName: String,
        displayName: String,
        isSelf: Boolean
    ): BitmapDescriptor {
        val cacheKey = buildAvatarMarkerCacheKey(avatarName, displayName, isSelf)
        avatarIconCache.get(cacheKey)?.let { return it }

        val width = 128
        val height = 152
        val cx = width / 2f
        val headRadius = 46f
        val headCy = 54f
        val tipY = height - 10f

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Subtle soft pulse halo for self
        if (isSelf) {
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x265250D3
            }
            canvas.drawCircle(cx, tipY - 4f, 18f, haloPaint)
        }

        // Ground ellipse shadow under pin tip
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33181D27
        }
        canvas.drawOval(RectF(cx - 18f, tipY - 6f, cx + 18f, tipY + 4f), shadowPaint)

        // Teardrop pin body (circle + pointed tail)
        val pinColor = if (isSelf) {
            ContextCompat.getColor(this, R.color.app_primary)
        } else {
            0xFF6B69EC.toInt()
        }
        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pinColor
            setShadowLayer(8f, 0f, 4f, 0x38181D27)
        }
        val pinPath = Path().apply {
            addCircle(cx, headCy, headRadius, Path.Direction.CW)
            moveTo(cx - headRadius * 0.72f, headCy + headRadius * 0.65f)
            lineTo(cx, tipY)
            lineTo(cx + headRadius * 0.72f, headCy + headRadius * 0.65f)
            close()
        }
        canvas.drawPath(pinPath, pinPaint)

        // Crisp white inner circle frame
        val whiteRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawCircle(cx, headCy, headRadius - 5f, whiteRingPaint)

        // Circular-clipped avatar photo or initials
        val drawable = getAvatarDrawable(avatarName, displayName)
        val innerSize = ((headRadius - 8f) * 2).toInt()
        val rawAvatar = drawable.toBitmap(innerSize, innerSize)
        val circularAvatar = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
        val cCanvas = Canvas(circularAvatar)
        val clipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        cCanvas.drawCircle(innerSize / 2f, innerSize / 2f, innerSize / 2f, clipPaint)
        clipPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        cCanvas.drawBitmap(rawAvatar, 0f, 0f, clipPaint)

        val left = cx - innerSize / 2f
        val top = headCy - innerSize / 2f
        canvas.drawBitmap(circularAvatar, left, top, null)

        val descriptor = BitmapDescriptorFactory.fromBitmap(bitmap)
        avatarIconCache.put(cacheKey, descriptor)
        return descriptor
    }

    // -------------------------------------------------------------------------
    // Adapters & UI Binding
    // -------------------------------------------------------------------------

    private fun initAdapters() {
        peopleAdapter = MemberAdapter(
            showOwnerRemoveAction = false,
            onMemberClick = { member -> onMemberCardClicked(member) },
            onMemberLongClick = { member -> showSetNicknameDialog(member) }
        )
        binding.panelPeople.rvPeopleMembers.apply {
            layoutManager = LinearLayoutManager(this@AppMainActivity)
            adapter = peopleAdapter
        }

        circleDetailAdapter = MemberAdapter(
            showOwnerRemoveAction = true,
            onMemberClick = { member -> onMemberCardClicked(member) },
            onMemberLongClick = { member -> showSetNicknameDialog(member) },
            onRemoveClick = { member -> confirmRemoveMember(member) }
        )
        binding.panelCircleDetail.rvCircleMembers.apply {
            layoutManager = LinearLayoutManager(this@AppMainActivity)
            adapter = circleDetailAdapter
        }

        circleAdapter = CircleAdapter { circle, isLocked ->
            if (isLocked) {
                openPaywall()
            } else {
                viewModel.openCircleDetail(circle.id)
            }
        }
        binding.panelCircles.rvCircles.apply {
            layoutManager = LinearLayoutManager(this@AppMainActivity)
            adapter = circleAdapter
        }
    }

    private fun initNavigationAndControls() {
        binding.btnMapBackToHome.setOnClickListener {
            handleNavigateBack()
        }
        binding.btnMapTopSettings.setOnClickListener {
            viewModel.openSetting()
        }

        binding.llSheetHandle.setOnClickListener {
            isPanelCollapsed = !isPanelCollapsed
            animateCardTransition()
            binding.flPanelHost.visibility = if (isPanelCollapsed) View.GONE else View.VISIBLE
        }

        binding.btnProBadge.setOnClickListener { openProOfferOrPaywall() }
        binding.chipSharingStatus.setOnClickListener {
            val mode = viewModel.uiState.value.sharingMode
            if (mode == FeatureGate.SharingMode.FREE_SESSION_EXPIRED) {
                showSessionExpiredDialog()
            } else {
                viewModel.openSetting()
            }
        }

        binding.btnCloseFocus.setOnClickListener { viewModel.setFocusedMember(null) }
        binding.btnFocusDirections.setOnClickListener {
            viewModel.focusedMember.value?.let { openDirectionsToMember(it) }
        }
        binding.btnFocusCopyAddress.setOnClickListener {
            val focused = viewModel.focusedMember.value ?: return@setOnClickListener
            val textToCopy = when {
                focused.address.isNotBlank() -> focused.address
                focused.hasValidLocation() -> String.format(java.util.Locale.US, "%.6f, %.6f", focused.lat, focused.lng)
                else -> ""
            }
            if (textToCopy.isNotBlank()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Location", textToCopy))
                Toast.makeText(this, getString(R.string.address_copied), Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnFocusNickname.setOnClickListener {
            val focused = viewModel.focusedMember.value ?: return@setOnClickListener
            if (!focused.isSelf) {
                showSetNicknameDialog(focused)
            }
        }

        binding.btnFitAllMembers.setOnClickListener { fitAllMembersOnMap() }

        // Map Layers (Street Free / Satellite & Hybrid PRO)
        binding.btnMapLayers.setOnClickListener { showMapTypeSheet() }

        // Manual Refresh (Free 3/day, PRO unlimited)
        binding.btnRefreshMap.setOnClickListener { v ->
            if (NoInternetDialog.showIfOffline(this)) return@setOnClickListener
            val isPro = viewModel.uiState.value.isPro
            if (FeatureGate.consumeManualRefresh(this, isPro)) {
                startRefreshSpinner(v)
                CircleRepository.forceManualRefreshMembers {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            stopRefreshSpinner()
                        }
                    }
                }
                renderRefreshBadge(isPro)
                if (isPro) {
                    Toast.makeText(this, getString(R.string.refresh_done), Toast.LENGTH_SHORT).show()
                } else {
                    val left = FeatureGate.getRemainingManualRefreshesToday(this, false)
                    Toast.makeText(
                        this,
                        getString(R.string.refresh_left_toast, left),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                openPaywall()
            }
        }

        // My Location Crosshair (ALWAYS Free & Unlimited)
        binding.btnMyLocation.setOnClickListener {
            val self = viewModel.uiState.value.currentUser
            if (self.hasValidLocation()) {
                googleMap?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(self.lat!!, self.lng!!), 16f)
                )
                viewModel.setFocusedMember(null)
            } else if (!LocationSharingService.hasLocationPermission(this)) {
                requestForegroundLocationFromInApp()
            } else {
                startForegroundSelfLocationUpdates()
                Toast.makeText(this, getString(R.string.locating), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun initHomeHubActions() {
        val h = binding.panelHomeHub

        // Header: Profile Avatar, Sharing Status, PRO Badge, Settings
        h.ivHomeAvatar.setOnClickListener { showEditProfileDialog() }
        h.chipHomeSharingStatus.setOnClickListener {
            val mode = viewModel.uiState.value.sharingMode
            if (mode == FeatureGate.SharingMode.FREE_SESSION_EXPIRED) {
                showSessionExpiredDialog()
            } else {
                viewModel.openSetting()
            }
        }
        h.btnHomeProBadge.setOnClickListener { openProOfferOrPaywall() }
        h.btnHomeSettings.setOnClickListener { viewModel.openSetting() }

        // Top Live Location Hero Card -> Live Map Tracking (NO inter per ad spec)
        h.cardHomeLiveMapHero.setOnClickListener {
            runWithLocationPermissionPrompt {
                expandBottomPanel()
                viewModel.openMapPeople()
                maybeShowMapLoadingPill()
            }
        }

        // 2x2 Signature Action Tiles: Add Member (NO inter) | Zone Alert | My Circles | Join Circle
        h.cardHomeTileAddMember.setOnClickListener {
            expandBottomPanel()
            handleAddMemberOrCircleAction()
            if (viewModel.uiState.value.isMapScreen) {
                maybeShowMapLoadingPill()
            }
        }
        h.cardHomeTileJoinCircle.setOnClickListener {
            AdsManager.showInterAll(this) {
                openJoinCircleFlow(fromChoice = false)
            }
        }

        // Circles Feature Tile -> Circles List over Live Map
        h.cardHomeFeatCircles.setOnClickListener {
            AdsManager.showInterAll(this) {
                expandBottomPanel()
                viewModel.openCirclesList()
                maybeShowMapLoadingPill()
            }
        }

        // Zone Alert Tile
        h.cardHomeFeatZoneAlert.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showZoneAlertList(
                    activity = this,
                    onCreateZoneRequested = {
                        runWithLocationPermissionPrompt {
                            zonePickerStartedFromHome = viewModel.uiState.value.activeScreen == MainScreen.HOME
                            val self = viewModel.uiState.value.currentUser
                            val startPos = if (self.lat != null && self.lng != null && (self.lat != 0.0 || self.lng != 0.0)) {
                                LatLng(self.lat, self.lng)
                            } else {
                                googleMap?.cameraPosition?.target
                            }
                            zoneMapPicker.enter(googleMap, startPos)
                        }
                    },
                    onFocusZoneOnMap = { zone ->
                        expandBottomPanel()
                        viewModel.openMapPeople()
                        maybeShowMapLoadingPill()
                        focusZoneOnMap(zone)
                    },
                    onZonesChanged = {
                        renderZoneCirclesOnMap()
                        renderHomeHubBadges()
                    }
                )
            }
        }

        // Nearby Places Quick Card: "See all >" + 4 instant 1-tap category shortcuts
        fun openQuickNearby(query: String) {
            runWithLocationPermissionPrompt {
                AdsManager.showInterAll(this) {
                    val self = viewModel.uiState.value.currentUser
                    val latLng = if (self.lat != null && self.lng != null) self.lat to self.lng else null
                    ToolsSheets.openNearbyQuery(this, latLng, query)
                }
            }
        }
        h.btnHomeNearbySeeAll.setOnClickListener {
            runWithLocationPermissionPrompt {
                AdsManager.showInterAll(this) {
                    val self = viewModel.uiState.value.currentUser
                    val latLng = if (self.lat != null && self.lng != null) self.lat to self.lng else null
                    ToolsSheets.showNearbyPlaces(this, latLng)
                }
            }
        }
        h.btnHomeNearbyGas.setOnClickListener { openQuickNearby("gas station") }
        h.btnHomeNearbyHospital.setOnClickListener { openQuickNearby("hospital") }
        h.btnHomeNearbyHotel.setOnClickListener { openQuickNearby("hotel") }
        h.btnHomeNearbyCafe.setOnClickListener { openQuickNearby("coffee shop") }

        // Compact GPS Utilities Grid
        h.cardHomeFeatAlertHistory.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showAlertHistory(this) {
                    renderHomeHubBadges()
                }
            }
        }
        h.cardHomeFeatTraffic.setOnClickListener {
            runWithLocationPermissionPrompt {
                AdsManager.showInterAll(this) {
                    val self = viewModel.uiState.value.currentUser
                    val latLng = if (self.lat != null && self.lng != null) self.lat to self.lng else null
                    ToolsSheets.showTrafficFinder(this, latLng) { enabled ->
                        googleMap?.isTrafficEnabled = enabled
                        renderHomeHubBadges()
                    }
                }
            }
        }
        h.cardHomeFeatNumberLocator.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showNumberLocator(this) { result ->
                    showPhoneLookupResultOnMap(result)
                }
            }
        }
        h.cardHomeFeatStdIsd.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showStdIsdCodes(this)
            }
        }
        h.cardHomeFeatSimInfo.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showSimCardInfo(this)
            }
        }
        h.cardHomeFeatGuide.setOnClickListener {
            AdsManager.showInterAll(this) {
                ToolsSheets.showHowToUseGuide(this)
            }
        }
    }

    private fun initPanelActions() {
        // --- Panel: People ---
        binding.panelPeople.llPeopleCircleSwitcher.setOnClickListener { anchor ->
            showPeopleCircleSwitcherMenu(anchor)
        }
        binding.panelPeople.btnPeopleAddTop.setOnClickListener { handleAddMemberOrCircleAction() }
        binding.panelPeople.btnPeopleJoinCircle.setOnClickListener { openJoinCircleFlow(fromChoice = false) }
        binding.panelPeople.btnPeopleCreateCircle.setOnClickListener { openCreateCircleFlow(fromChoice = false) }
        binding.panelPeople.tvPeopleAddMember.setOnClickListener { handleAddMemberOrCircleAction() }
        binding.panelPeople.btnPeopleQuickJoin.setOnClickListener { openJoinCircleFlow(fromChoice = false) }

        val openPaywallIfSearchLocked = View.OnClickListener {
            if (!FeatureGate.canUseMemberSearch(viewModel.uiState.value.isPro)) {
                openPaywall()
            }
        }
        binding.panelPeople.llSearchBox.setOnClickListener(openPaywallIfSearchLocked)
        binding.panelPeople.badgeSearchPro.setOnClickListener { openPaywall() }
        binding.panelPeople.edtSearchMember.setOnClickListener(openPaywallIfSearchLocked)
        binding.panelPeople.edtSearchMember.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                viewModel.setSearchQuery(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        // --- Panel: Circles List ---
        binding.panelCircles.btnCirclesAddTop.setOnClickListener { handleAddCircleButton() }
        binding.panelCircles.btnEmptyJoinCircle.setOnClickListener { openJoinCircleFlow(fromChoice = false) }
        binding.panelCircles.btnEmptyCreateCircle.setOnClickListener { openCreateCircleFlow(fromChoice = false) }
        binding.panelCircles.tvCirclesAddMember.setOnClickListener { handleAddMemberOrCircleAction() }
        binding.panelCircles.btnCirclesJoinQuick.setOnClickListener { openJoinCircleFlow(fromChoice = false) }

        // --- Panel: Circle Detail ---
        binding.panelCircleDetail.btnCircleDetailBack.setOnClickListener {
            viewModel.navigateBack()
        }
        binding.panelCircleDetail.btnQuickCopyInvite.setOnClickListener {
            val circle = viewModel.uiState.value.selectedCircle ?: return@setOnClickListener
            val isOwner = circle.ownerUid == viewModel.uiState.value.currentUser.uid
            if (isOwner && !FeatureGate.canOwnerAddMember(circle)) {
                openPaywall()
                return@setOnClickListener
            }
            if (circle.inviteCode.isNotBlank()) copyToClipboard(circle.inviteCode)
        }
        binding.panelCircleDetail.btnQuickShowQr.setOnClickListener {
            val circle = viewModel.uiState.value.selectedCircle
            if (circle == null) {
                handleAddCircleButton()
                return@setOnClickListener
            }
            val state = viewModel.uiState.value
            if (state.lockedCircleIds.contains(circle.id)) {
                openPaywall()
                return@setOnClickListener
            }
            val isOwner = circle.ownerUid == state.currentUser.uid
            if (isOwner && !FeatureGate.canOwnerAddMember(circle)) {
                openPaywall()
                return@setOnClickListener
            }
            showingQrTabInAddMember = true
            viewModel.openAddMember(circle.id)
        }
        binding.panelCircleDetail.tvCircleDetailAddMember.setOnClickListener {
            handleAddMemberForCircle(viewModel.uiState.value.selectedCircle)
        }
        binding.panelCircleDetail.btnCircleDetailMenu.setOnClickListener { anchor ->
            val circle = viewModel.uiState.value.selectedCircle ?: return@setOnClickListener
            showCircleDetailOverflowMenu(anchor, circle)
        }
        binding.panelCircleDetail.cardCircleShareLocation.setOnClickListener {
            binding.panelCircleDetail.switchCircleShareLocation.isChecked =
                !binding.panelCircleDetail.switchCircleShareLocation.isChecked
        }
        binding.panelCircleDetail.switchCircleShareLocation.setOnCheckedChangeListener { _, isChecked ->
            if (suppressCircleShareSwitchCallback) return@setOnCheckedChangeListener
            val circle = viewModel.uiState.value.selectedCircle ?: return@setOnCheckedChangeListener
            CircleRepository.setCircleSharingEnabled(circle.id, isChecked)
            LocationSharingService.syncServiceState(this)
            Toast.makeText(
                this,
                getString(
                    if (isChecked) R.string.circle_share_enabled_toast
                    else R.string.circle_share_paused_toast,
                    circle.name
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        // --- Panel: Add Circle Choice ---
        binding.panelAddCircleChoice.btnAddChoiceBack.setOnClickListener {
            viewModel.navigateBack()
        }
        binding.panelAddCircleChoice.rowJoinCircle.setOnClickListener {
            openJoinCircleFlow(fromChoice = true)
        }
        binding.panelAddCircleChoice.rowCreateCircle.setOnClickListener {
            openCreateCircleFlow(fromChoice = true)
        }

        // --- Panel: Create Circle ---
        binding.panelCreateCircle.btnCreateCircleBack.setOnClickListener {
            viewModel.navigateBack()
        }
        val typeClicks = mapOf(
            binding.panelCreateCircle.typeFamily to CircleType.FAMILY,
            binding.panelCreateCircle.typeFriend to CircleType.FRIEND,
            binding.panelCreateCircle.typeSchool to CircleType.SCHOOL,
            binding.panelCreateCircle.typeOffice to CircleType.OFFICE,
            binding.panelCreateCircle.typeTravel to CircleType.TRAVEL,
            binding.panelCreateCircle.typeCustom to CircleType.CUSTOM
        )
        typeClicks.forEach { (view, type) ->
            view.setOnClickListener {
                selectedCreateType = type
                renderCreateCircleTypes()
            }
        }
        binding.panelCreateCircle.btnCreateCircleSubmit.setOnClickListener {
            val state = viewModel.uiState.value
            if (FeatureGate.canCreateOrJoinCircle(state.circles, state.isPro) == FeatureGate.CircleActionResult.BLOCKED_PAYWALL) {
                openPaywall()
                return@setOnClickListener
            }
            val customName = binding.panelCreateCircle.edtCircleName.text.toString().trim()
            val fallbackName = "${state.currentUser.displayName}'s ${getString(selectedCreateType.labelRes)}"
            AdsManager.showInterAll(this) {
                viewModel.createCircle(customName.ifBlank { fallbackName }, selectedCreateType)
                LocationSharingService.syncServiceState(this)
            }
        }

        // --- Panel: Add Member (Invite Code & QR) ---
        binding.panelAddMember.btnAddMemberBack.setOnClickListener {
            handleNavigateBack()
        }
        binding.panelAddMember.tabInviteByCode.setOnClickListener {
            showingQrTabInAddMember = false
            renderAddMemberTabs()
        }
        binding.panelAddMember.tabInviteByQr.setOnClickListener {
            showingQrTabInAddMember = true
            renderAddMemberTabs()
        }
        binding.panelAddMember.btnResetInviteCode.setOnClickListener {
            val circle = viewModel.uiState.value.selectedCircle ?: return@setOnClickListener
            confirmResetInviteCode(circle)
        }
        binding.panelAddMember.btnCopyInviteCode.setOnClickListener {
            val code = viewModel.uiState.value.selectedCircle?.inviteCode.orEmpty()
            if (code.isNotBlank()) copyToClipboard(code)
        }
        binding.panelAddMember.btnShareInviteLink.setOnClickListener {
            shareCircleInvite()
        }

        // --- Screen: Full-Screen Setting ---
        binding.panelSetting.btnSettingBack.setOnClickListener { handleNavigateBack() }
        binding.panelSetting.cardSettingProBanner.setOnClickListener { openProOfferOrPaywall() }
        binding.panelSetting.btnProBannerUpgrade.setOnClickListener { openProOfferOrPaywall() }
        binding.panelSetting.btnEditProfile.setOnClickListener { showEditProfileDialog() }
        binding.panelSetting.ivSettingAvatar.setOnClickListener { showEditProfileDialog() }

        binding.panelSetting.switchShareLocation.setOnCheckedChangeListener { _, isChecked ->
            if (suppressShareSwitchCallback) return@setOnCheckedChangeListener
            CircleRepository.setSharingEnabled(isChecked)
            LocationSharingService.syncServiceState(this)
        }

        binding.panelSetting.btnRenewSession.setOnClickListener {
            CircleRepository.renewFreeSharingSession()
            LocationSharingService.syncServiceState(this)
            Toast.makeText(
                this,
                getString(R.string.session_renewed_toast, FeatureGate.freeSharingSessionHours),
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.panelSetting.rowLocationPerm.setOnClickListener {
            if (!LocationSharingService.hasLocationPermission(this)) {
                requestForegroundLocationFromInApp()
            } else {
                openAppSettings()
            }
        }

        binding.panelSetting.rowBgLocationPerm.setOnClickListener {
            if (hasBackgroundLocationPermission()) {
                openAppSettings()
            } else {
                showBackgroundLocationProminentDisclosure()
            }
        }

        binding.panelSetting.rowSettingLanguage.setOnClickListener {
            val intent = Intent(this, CSCLanguageActivity::class.java)
            intent.putExtra(CscConstants.FROM_SETTING, true)
            startActivity(intent)
        }

        binding.panelSetting.rowSettingShareApp.setOnClickListener {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "${getString(R.string.app_name)}\nhttps://play.google.com/store/apps/details?id=$packageName"
                )
            }
            AdsManager.disableAOA()
            startActivity(Intent.createChooser(share, getString(R.string.setting_share_app)))
        }

        binding.panelSetting.rowSettingRateUs.setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
            }.onFailure {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
                    )
                )
            }
        }

        binding.panelSetting.rowSettingPrivacy.setOnClickListener {
            AdsManager.disableAOA()
            runCatching {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(getString(R.string.privacy_policy_url))
                    )
                )
            }
        }
    }

    private fun exitZonePickerWithInterIfHome() {
        val returningHome = zonePickerStartedFromHome
        if (returningHome) {
            AdsManager.showInterAll(this) {
                zoneMapPicker.exit()
            }
        } else {
            zoneMapPicker.exit()
        }
    }

    private fun handleNavigateBack(): Boolean {
        val state = viewModel.uiState.value
        return when {
            state.activeScreen == MainScreen.HOME -> false
            state.activeScreen == MainScreen.MAP_PEOPLE -> {
                AdsManager.showInterMaps(this) {
                    viewModel.navigateBack()
                }
                true
            }
            state.activeScreen == MainScreen.MAP_CIRCLES &&
                state.connectionSubView == ConnectionSubView.ADD_MEMBER -> {
                AdsManager.showInterMaps(this) {
                    viewModel.navigateBack()
                }
                true
            }
            state.activeScreen == MainScreen.MAP_CIRCLES &&
                state.connectionSubView == ConnectionSubView.CIRCLES_LIST -> {
                AdsManager.showInterAll(this) {
                    viewModel.navigateBack()
                }
                true
            }
            state.activeScreen == MainScreen.SETTING -> {
                AdsManager.showInterAll(this) {
                    viewModel.navigateBack()
                }
                true
            }
            else -> viewModel.navigateBack()
        }
    }

    private fun initBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::zoneMapPicker.isInitialized && zoneMapPicker.isActive) {
                    exitZonePickerWithInterIfHome()
                    return
                }
                if (handleNavigateBack()) return
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })
    }

    private fun applyZonePickerChromeVisibility(active: Boolean) {
        if (active) {
            isZoneImeOpen = false
            binding.flHomeHubScreen.visibility = View.GONE
            binding.flSettingScreen.visibility = View.GONE
            binding.llTopOverlay.visibility = View.GONE
            binding.llMapControls.visibility = View.GONE
            binding.cardBottomPanel.visibility = View.GONE
            binding.cardFocusMember.visibility = View.GONE
            binding.cardMapWarningBanner.visibility = View.GONE
            binding.frAdsCollap.visibility = View.GONE
            lastAdRenderMode = null
            refreshBottomAd(viewModel.uiState.value.isPro)
        } else {
            isZoneImeOpen = false
            binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
            if (zonePickerStartedFromHome) {
                zonePickerStartedFromHome = false
                viewModel.goHome()
            }
            renderState(viewModel.uiState.value)
            refreshGpsAndNetworkWarningBanner()
            lastAdRenderMode = null
            refreshBottomAd(viewModel.uiState.value.isPro)
        }
        binding.rootMain.post { updateMapPadding() }
    }

    // -------------------------------------------------------------------------
    // State Rendering
    // -------------------------------------------------------------------------

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        renderState(state)
                        if (lastSyncedSharingMode != state.sharingMode) {
                            lastSyncedSharingMode = state.sharingMode
                            LocationSharingService.syncServiceState(this@AppMainActivity)
                        }
                    }
                }
                launch {
                    viewModel.focusedMember.collect { focused ->
                        renderFocusedMemberCard(focused)
                    }
                }
                launch {
                    SubscriptionManager.state.collect {
                        renderState(viewModel.uiState.value)
                    }
                }
                launch {
                    NetworkMonitor.isConnected.collect { online ->
                        refreshGpsAndNetworkWarningBanner()
                        if (online) {
                            CircleRepository.syncDisplayedMemberProfilesIfAllowed(force = false)
                        }
                    }
                }
                launch {
                    CircleRepository.isInitialSyncing.collect {
                        renderCirclesSyncState(viewModel.uiState.value)
                    }
                }
                launch {
                    var tickCount = 0
                    while (isActive) {
                        val state = viewModel.uiState.value
                        val needFastCountdown = (state.activeScreen == MainScreen.HOME ||
                            state.activeScreen == MainScreen.SETTING) &&
                            !state.isPro &&
                            SubscriptionManager.is24hSaleActiveNow()
                        delay(if (needFastCountdown) 1_000L else 15_000L)
                        tickCount += if (needFastCountdown) 1 else 15
                        val latest = viewModel.uiState.value
                        renderSharingStatusChip(latest)
                        if (latest.activeScreen == MainScreen.HOME) {
                            renderHomeHub(latest)
                        } else if (latest.activeScreen == MainScreen.SETTING) {
                            renderSettingPanel(latest)
                        }
                        if (tickCount >= 60) {
                            tickCount = 0
                            CircleRepository.syncDisplayedMemberProfilesIfAllowed(force = false)
                        }
                    }
                }
            }
        }
    }

    private fun renderState(state: MainMapUiState) {
        // 1. Top PRO badge & Status chip (shared between Home Hub and Map Top Bar)
        val isSale24h = !state.isPro && SubscriptionManager.is24hSaleActiveNow()
        val proBadgeText = when {
            state.isPro -> getString(R.string.pro_active_badge)
            isSale24h -> getString(R.string.pro_badge_sale)
            else -> getString(R.string.pro_badge)
        }
        binding.tvProBadge.text = proBadgeText
        binding.panelHomeHub.tvHomeProBadge.text = proBadgeText
        renderSharingStatusChip(state)
        renderRefreshBadge(state.isPro)

        // 2. Map type & markers
        googleMap?.let { map ->
            if (map.mapType != state.mapType) {
                map.mapType = state.mapType
            }
        }
        renderMarkersOnMap(state.peopleMembers)
        ZoneAlertRepository.evaluateMemberPositions(state.peopleMembers)
        RetentionNotifier.evaluateLowBattery(this, state.peopleMembers)
        RetentionNotifier.evaluateNewMembers(
            context = this,
            circles = state.circles,
            selfUid = state.currentUser.uid,
            membersByUid = state.peopleMembers.associateBy { it.uid }
        )
        renderZoneCirclesOnMap()
        val locatedCount = state.peopleMembers.count { it.hasValidLocation() }
        binding.btnFitAllMembers.visibility = if (locatedCount >= 2) View.VISIBLE else View.GONE

        // 3. Smooth transition when switching screens or circle sub-views
        if (lastRenderedScreen != state.activeScreen || lastRenderedSubView != state.connectionSubView) {
            if (lastRenderedScreen != null) {
                animateCardTransition()
            }
            lastRenderedScreen = state.activeScreen
            lastRenderedSubView = state.connectionSubView
            if (!state.isMapScreen) {
                hideMapLoadingPill()
            }
        }

        // 4. Screen Layer Visibility (No Bottom Navigation Bar: HOME | MAP_PEOPLE | MAP_CIRCLES | SETTING)
        val pickerActive = ::zoneMapPicker.isInitialized && zoneMapPicker.isActive
        val showHome = state.activeScreen == MainScreen.HOME && !pickerActive
        val showSetting = state.activeScreen == MainScreen.SETTING && !pickerActive
        val showMapChrome = state.isMapScreen && !pickerActive

        binding.flHomeHubScreen.visibility = if (showHome) View.VISIBLE else View.GONE
        binding.flSettingScreen.visibility = if (showSetting) View.VISIBLE else View.GONE
        binding.llTopOverlay.visibility = if (showMapChrome) View.VISIBLE else View.GONE
        binding.cardBottomPanel.visibility = if (showMapChrome) View.VISIBLE else View.GONE
        if (!isInlineKeyboardOpen) {
            binding.llMapControls.visibility = if (showMapChrome) View.VISIBLE else View.GONE
        }
        if (!showMapChrome) {
            binding.cardFocusMember.visibility = View.GONE
        } else {
            renderFocusedMemberCard(viewModel.focusedMember.value)
        }
        refreshGpsAndNetworkWarningBanner()

        // Floating Bottom Card sub-panels (Map mode only)
        binding.panelPeople.root.visibility = if (state.activeScreen == MainScreen.MAP_PEOPLE) View.VISIBLE else View.GONE
        val inConn = state.activeScreen == MainScreen.MAP_CIRCLES
        binding.panelCircles.root.visibility = if (inConn && state.connectionSubView == ConnectionSubView.CIRCLES_LIST) View.VISIBLE else View.GONE
        binding.panelCircleDetail.root.visibility = if (inConn && state.connectionSubView == ConnectionSubView.CIRCLE_DETAIL) View.VISIBLE else View.GONE
        binding.panelAddCircleChoice.root.visibility = if (inConn && state.connectionSubView == ConnectionSubView.ADD_CHOICE) View.VISIBLE else View.GONE
        binding.panelCreateCircle.root.visibility = if (inConn && state.connectionSubView == ConnectionSubView.CREATE_CIRCLE) View.VISIBLE else View.GONE
        binding.panelAddMember.root.visibility = if (inConn && state.connectionSubView == ConnectionSubView.ADD_MEMBER) View.VISIBLE else View.GONE

        // 5. People Panel content
        val unlockedCircles = state.circles.filterNot { state.lockedCircleIds.contains(it.id) }
        binding.panelPeople.tvPeopleTitle.text = state.activePeopleFilterCircle?.name
            ?: getString(R.string.connections_title)
        binding.panelPeople.ivPeopleCircleChevron.visibility =
            if (unlockedCircles.size >= 2) View.VISIBLE else View.GONE
        binding.panelPeople.tvSyncSubtitle.text = if (state.isPro) {
            getString(R.string.live_tracking_active)
        } else {
            getString(R.string.last_sync_free, FeatureGate.freeAutoSyncIntervalMinutes)
        }
        val canSearch = FeatureGate.canUseMemberSearch(state.isPro)
        binding.panelPeople.badgeSearchPro.visibility = if (canSearch) View.GONE else View.VISIBLE
        binding.panelPeople.edtSearchMember.isFocusable = canSearch
        binding.panelPeople.edtSearchMember.isFocusableInTouchMode = canSearch
        if (!canSearch && !binding.panelPeople.edtSearchMember.text.isNullOrEmpty()) {
            binding.panelPeople.edtSearchMember.setText("")
            viewModel.setSearchQuery("")
        }
        binding.panelPeople.edtSearchMember.hint = if (canSearch) {
            getString(R.string.search_members_hint)
        } else {
            getString(R.string.search_pro_locked)
        }
        peopleAdapter.submitList(state.peopleMembers, isOwner = false)
        val hasAnyCircle = state.circles.isNotEmpty()
        binding.panelPeople.llPeopleEmptyActions.visibility = if (hasAnyCircle) View.GONE else View.VISIBLE
        binding.panelPeople.llPeopleFooterActions.visibility = if (hasAnyCircle) View.VISIBLE else View.GONE

        // 6. Circles List & Add Choice content
        val createCircleLocked = FeatureGate.canCreateOrJoinCircle(state.circles, state.isPro) ==
            FeatureGate.CircleActionResult.BLOCKED_PAYWALL
        binding.panelAddCircleChoice.badgeCreateCirclePro.visibility =
            if (createCircleLocked) View.VISIBLE else View.GONE
        val maxFreeCircles = FeatureGate.freeMaxCircles
        binding.panelCircles.tvCirclesQuotaHint.text = when {
            state.isPro -> getString(R.string.circles_quota_pro, state.circles.size)
            state.lockedCircleIds.isNotEmpty() -> {
                val activeCount = (state.circles.size - state.lockedCircleIds.size).coerceAtLeast(1)
                getString(R.string.circles_quota_free_locked, activeCount, state.lockedCircleIds.size)
            }
            else -> getString(R.string.circles_quota_free, state.circles.size, maxFreeCircles)
        }
        renderCirclesSyncState(state)
        circleAdapter.submitList(
            list = state.circles,
            locked = state.lockedCircleIds,
            currentUid = state.currentUser.uid,
            globalSharingEnabled = state.currentUser.sharingEnabled
        )

        // 7. Circle Detail content
        state.selectedCircle?.let { circle ->
            binding.panelCircleDetail.tvCircleDetailTitle.text = circle.name
            val isOwner = circle.ownerUid == state.currentUser.uid
            val canInviteMore = !isOwner || FeatureGate.canOwnerAddMember(circle)
            binding.panelCircleDetail.cardCircleQuickInvite.visibility =
                if (canInviteMore && circle.inviteCode.isNotBlank()) View.VISIBLE else View.GONE
            binding.panelCircleDetail.tvQuickInviteCode.text = circle.inviteCode

            // Per-circle location visibility switch
            val globalOn = state.currentUser.sharingEnabled
            val circleOn = circle.isMemberSharing(state.currentUser.uid)
            val effectiveCircleSharing = globalOn && circleOn
            binding.panelCircleDetail.dotCircleShareStatus.setBackgroundResource(
                if (effectiveCircleSharing) R.drawable.bg_dot_green else R.drawable.bg_dot_gray
            )
            binding.panelCircleDetail.tvCircleShareSub.text = when {
                !globalOn -> getString(R.string.circle_share_global_off_sub)
                circleOn -> getString(R.string.circle_share_on_sub)
                else -> getString(R.string.circle_share_off_sub)
            }
            suppressCircleShareSwitchCallback = true
            binding.panelCircleDetail.switchCircleShareLocation.isChecked = effectiveCircleSharing
            suppressCircleShareSwitchCallback = false
            if (inConn && state.connectionSubView == ConnectionSubView.ADD_MEMBER &&
                isOwner && !FeatureGate.canOwnerAddMember(circle)
            ) {
                viewModel.navigateBack()
            }
            binding.panelCircleDetail.tvCircleMemberHeader.text = if (!circle.ownerIsPro && isOwner) {
                getString(
                    R.string.member_header_free_format,
                    circle.members.size,
                    FeatureGate.freeMaxMembersPerCircle
                )
            } else {
                getString(R.string.member_header_format, circle.members.size)
            }
            circleDetailAdapter.submitList(state.selectedCircleMembers, isOwner = isOwner)

            // Populate Add Member code + off-main-thread cached QR + Owner reset button
            binding.panelAddMember.tvInviteCodeValue.text = circle.inviteCode
            binding.panelAddMember.btnResetInviteCode.visibility = if (isOwner) View.VISIBLE else View.GONE
            renderInviteQrAsync(circle.inviteCode)
        }
        renderAddMemberTabs()

        // 8. Home Dashboard Hub & Full-Screen Setting content
        renderHomeHub(state)
        renderSettingPanel(state)

        // 9. Ads visibility
        refreshBottomAd(state.isPro)
    }

    private fun renderHomeHub(state: MainMapUiState) {
        val h = binding.panelHomeHub
        val user = state.currentUser

        // Header Avatar & Display Name
        h.ivHomeAvatar.setImageDrawable(getAvatarDrawable(user.avatar, user.displayName))
        h.tvHomeDisplayName.text = user.displayName

        // Hero Card live tracking summary
        val memberCount = state.peopleMembers.size.coerceAtLeast(1)
        h.tvHomeHeroMemberCount.text = getString(R.string.member_count_format, memberCount)
        h.tvHomeCurrentAddress.text = user.address.ifBlank { getString(R.string.home_people_sub) }

        // Circles Tile quota badge
        h.tvHomeCirclesBadge.text = if (state.isPro) {
            state.circles.size.toString()
        } else {
            "${state.circles.size}/${FeatureGate.freeMaxCircles}"
        }

        renderHomeHubBadges()
    }

    private fun renderHomeHubBadges() {
        val h = binding.panelHomeHub
        val activeZones = ZoneAlertRepository.zones.value.count { it.isEnabled }
        if (activeZones > 0) {
            h.tvHomeZoneBadge.text = activeZones.toString()
            h.tvHomeZoneBadge.visibility = View.VISIBLE
        } else {
            h.tvHomeZoneBadge.visibility = View.GONE
        }

        val eventCount = ZoneAlertRepository.alertHistory.value.size
        if (eventCount > 0) {
            h.tvHomeHistoryBadge.text = eventCount.toString()
            h.tvHomeHistoryBadge.visibility = View.VISIBLE
        } else {
            h.tvHomeHistoryBadge.visibility = View.GONE
        }

        val trafficOn = ZoneAlertRepository.trafficLayerEnabled.value
        h.tvHomeTrafficBadge.text = getString(
            if (trafficOn) R.string.state_on else R.string.state_off
        )
        h.tvHomeTrafficBadge.setTextColor(
            ContextCompat.getColor(this, if (trafficOn) R.color.status_green else R.color.app_text_secondary)
        )
    }

    private fun renderZoneCirclesOnMap() {
        val map = googleMap ?: return
        val enabledZones = ZoneAlertRepository.zones.value.filter { it.isEnabled }
        val activeIds = enabledZones.map { it.id }.toSet()

        val stale = zoneMapCircles.keys.filterNot { it in activeIds }
        stale.forEach { id -> zoneMapCircles.remove(id)?.remove() }

        enabledZones.forEach { zone ->
            val strokeColor = if (zone.type == ZoneType.DANGER) 0xCCF04438.toInt() else 0xCC12B76A.toInt()
            val fillColor = if (zone.type == ZoneType.DANGER) 0x26F04438 else 0x2612B76A
            val existing = zoneMapCircles[zone.id]
            val pos = LatLng(zone.lat, zone.lng)
            if (existing != null) {
                existing.center = pos
                existing.radius = zone.radiusMeters.toDouble()
                existing.strokeColor = strokeColor
                existing.fillColor = fillColor
            } else {
                zoneMapCircles[zone.id] = map.addCircle(
                    CircleOptions()
                        .center(pos)
                        .radius(zone.radiusMeters.toDouble())
                        .strokeWidth(4f)
                        .strokeColor(strokeColor)
                        .fillColor(fillColor)
                )
            }
        }
    }

    private fun focusZoneOnMap(zone: ZoneAlertItem) {
        val map = googleMap ?: return
        renderZoneCirclesOnMap()
        val zoom = when {
            zone.radiusMeters <= 250 -> 16.2f
            zone.radiusMeters <= 600 -> 15.0f
            zone.radiusMeters <= 1200 -> 14.0f
            else -> 13.2f
        }
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(zone.lat, zone.lng), zoom))
    }

    private fun showPhoneLookupResultOnMap(result: PhoneLookupResult) {
        expandBottomPanel()
        viewModel.openMapPeople()
        maybeShowMapLoadingPill()
        val map = googleMap ?: return
        phoneLookupMarker?.remove()
        val pos = LatLng(result.lat, result.lng)
        phoneLookupMarker = map.addMarker(
            MarkerOptions()
                .position(pos)
                .title("${result.countryName} (${result.isdCode})")
                .snippet(result.regionOrCarrier)
        )?.also { it.showInfoWindow() }
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(pos, 7.5f))
    }

    private fun renderSharingStatusChip(state: MainMapUiState) {
        binding.panelSetting.btnRenewSession.text =
            getString(R.string.renew_session_btn, FeatureGate.freeSharingSessionHours)

        val dotRes: Int
        val statusText: String
        when (state.sharingMode) {
            FeatureGate.SharingMode.UNLIMITED_24_7 -> {
                dotRes = R.drawable.bg_dot_green
                statusText = getString(R.string.status_sharing_24_7)
            }
            FeatureGate.SharingMode.FREE_SESSION_ACTIVE -> {
                val remMs = (state.currentUser.sharingSessionEndAt - System.currentTimeMillis()).coerceAtLeast(0L)
                val hours = (remMs / 3_600_000L).toInt()
                val mins = ((remMs % 3_600_000L) / 60_000L).toInt()
                dotRes = R.drawable.bg_dot_green
                statusText = getString(R.string.status_sharing_session, hours, mins)
            }
            FeatureGate.SharingMode.FREE_SESSION_EXPIRED -> {
                dotRes = R.drawable.bg_dot_gray
                statusText = getString(R.string.status_session_expired)
            }
            FeatureGate.SharingMode.PAUSED_BY_USER -> {
                dotRes = R.drawable.bg_dot_gray
                statusText = getString(R.string.status_sharing_paused)
            }
        }
        binding.dotSharingStatus.setBackgroundResource(dotRes)
        binding.tvSharingStatusChip.text = statusText
        binding.panelHomeHub.dotHomeSharing.setBackgroundResource(dotRes)
        binding.panelHomeHub.tvHomeSharingStatus.text = statusText
    }

    private fun renderRefreshBadge(isPro: Boolean) {
        if (isPro) {
            binding.tvRefreshCountBadge.visibility = View.GONE
        } else {
            val remaining = FeatureGate.getRemainingManualRefreshesToday(this, false)
            binding.tvRefreshCountBadge.visibility = View.VISIBLE
            binding.tvRefreshCountBadge.text = remaining.toString()
        }
    }

    private fun renderSettingPanel(state: MainMapUiState) {
        binding.panelSetting.ivSettingAvatar.setImageDrawable(
            getAvatarDrawable(state.currentUser.avatar, state.currentUser.displayName)
        )
        binding.panelSetting.tvSettingDisplayName.text = state.currentUser.displayName

        if (state.isPro) {
            binding.panelSetting.tvProBannerTitle.text = getString(R.string.pro_banner_active_title)
            binding.panelSetting.tvProBannerSub.text =
                getString(R.string.pro_active_plan_sub, resolveActivePlanTitle())
            binding.panelSetting.btnProBannerUpgrade.visibility = View.GONE
        } else if (SubscriptionManager.is24hSaleActiveNow()) {
            val remaining = IapCatalog.formatCountdown(SubscriptionManager.getSaleRemainingMs())
            binding.panelSetting.tvProBannerTitle.text = getString(R.string.pro_banner_sale_title)
            binding.panelSetting.tvProBannerSub.text = getString(R.string.pro_banner_sale_sub, remaining)
            binding.panelSetting.btnProBannerUpgrade.text = getString(R.string.badge_save_20)
            binding.panelSetting.btnProBannerUpgrade.visibility = View.VISIBLE
        } else {
            binding.panelSetting.tvProBannerTitle.text = getString(R.string.pro_banner_title)
            binding.panelSetting.tvProBannerSub.text = getString(R.string.pro_banner_sub)
            binding.panelSetting.btnProBannerUpgrade.text = getString(R.string.action_upgrade_pro)
            binding.panelSetting.btnProBannerUpgrade.visibility = View.VISIBLE
        }

        suppressShareSwitchCallback = true
        binding.panelSetting.switchShareLocation.isChecked = state.currentUser.sharingEnabled
        suppressShareSwitchCallback = false

        binding.panelSetting.btnRenewSession.text =
            getString(R.string.renew_session_btn, FeatureGate.freeSharingSessionHours)

        when (state.sharingMode) {
            FeatureGate.SharingMode.UNLIMITED_24_7 -> {
                binding.panelSetting.tvSharingPolicyDesc.text =
                    if (!state.isPro && FeatureGate.hasProCircleSponsor(state.circles, state.currentUser.uid)) {
                        getString(R.string.share_location_sub_pro_sponsor)
                    } else {
                        getString(R.string.share_location_sub_24_7)
                    }
                binding.panelSetting.btnRenewSession.visibility = View.GONE
            }
            FeatureGate.SharingMode.FREE_SESSION_ACTIVE -> {
                val remMs = (state.currentUser.sharingSessionEndAt - System.currentTimeMillis()).coerceAtLeast(0L)
                val hours = (remMs / 3_600_000L).toInt()
                val mins = ((remMs % 3_600_000L) / 60_000L).toInt()
                binding.panelSetting.tvSharingPolicyDesc.text =
                    getString(R.string.share_location_sub_session, hours, mins)
                binding.panelSetting.btnRenewSession.visibility = View.VISIBLE
            }
            FeatureGate.SharingMode.FREE_SESSION_EXPIRED -> {
                binding.panelSetting.tvSharingPolicyDesc.text = getString(R.string.share_location_sub_expired)
                binding.panelSetting.btnRenewSession.visibility = View.VISIBLE
            }
            FeatureGate.SharingMode.PAUSED_BY_USER -> {
                val allCirclesIndividuallyPaused = state.currentUser.sharingEnabled &&
                    state.circles.isNotEmpty() &&
                    !FeatureGate.isSharingInAnyCircle(state.circles, state.currentUser.uid)
                binding.panelSetting.tvSharingPolicyDesc.text = getString(
                    if (allCirclesIndividuallyPaused) R.string.share_location_sub_all_circles_paused
                    else R.string.share_location_sub_paused
                )
                binding.panelSetting.btnRenewSession.visibility = View.GONE
            }
        }
    }

    private fun renderFocusedMemberCard(member: CircleMemberUi?) {
        if (member == null || !viewModel.uiState.value.isMapScreen || (::zoneMapPicker.isInitialized && zoneMapPicker.isActive)) {
            binding.cardFocusMember.visibility = View.GONE
            return
        }
        binding.cardFocusMember.visibility = View.VISIBLE
        binding.ivFocusAvatar.setImageDrawable(getAvatarDrawable(member.avatar, member.displayName))
        binding.tvFocusName.text = if (member.isSelf) {
            getString(R.string.you_suffix, member.displayName)
        } else {
            member.displayName
        }
        binding.tvFocusAddress.text = member.address.ifBlank { getString(R.string.locating) }
        val batteryText = MemberAdapter.formatBatteryText(member.batteryLevel, member.isCharging)
        if (batteryText != null) {
            binding.tvFocusBattery.visibility = View.VISIBLE
            binding.tvFocusBattery.text = batteryText
            val colorRes = when {
                member.isCharging -> R.color.status_green
                member.batteryLevel <= 20 -> R.color.status_red
                else -> R.color.app_text_secondary
            }
            binding.tvFocusBattery.setTextColor(ContextCompat.getColor(this, colorRes))
        } else {
            binding.tvFocusBattery.visibility = View.GONE
        }
        val dist = member.distanceMeters
        if (dist != null && !member.isSelf) {
            binding.tvFocusDistance.visibility = View.VISIBLE
            binding.tvFocusDistance.text = MemberAdapter.formatDistance(dist)
        } else {
            binding.tvFocusDistance.visibility = View.GONE
        }
        binding.btnFocusDirections.visibility = if (member.hasValidLocation()) View.VISIBLE else View.GONE
        binding.btnFocusNickname.visibility = if (member.isSelf) View.GONE else View.VISIBLE
        val hasCopyable = member.address.isNotBlank() || member.hasValidLocation()
        binding.btnFocusCopyAddress.visibility = if (hasCopyable) View.VISIBLE else View.GONE
        binding.llFocusActions.visibility =
            if (member.hasValidLocation() || !member.isSelf || hasCopyable) View.VISIBLE else View.GONE
    }

    private fun renderCreateCircleTypes() {
        val pairs = listOf(
            Triple(binding.panelCreateCircle.typeFamily, binding.panelCreateCircle.tvTypeFamily, CircleType.FAMILY),
            Triple(binding.panelCreateCircle.typeFriend, binding.panelCreateCircle.tvTypeFriend, CircleType.FRIEND),
            Triple(binding.panelCreateCircle.typeSchool, binding.panelCreateCircle.tvTypeSchool, CircleType.SCHOOL),
            Triple(binding.panelCreateCircle.typeOffice, binding.panelCreateCircle.tvTypeOffice, CircleType.OFFICE),
            Triple(binding.panelCreateCircle.typeTravel, binding.panelCreateCircle.tvTypeTravel, CircleType.TRAVEL),
            Triple(binding.panelCreateCircle.typeCustom, binding.panelCreateCircle.tvTypeCustom, CircleType.CUSTOM)
        )
        val activeColor = ContextCompat.getColor(this, R.color.app_primary)
        val defaultColor = ContextCompat.getColor(this, R.color.app_text_primary)
        pairs.forEach { (container, label, type) ->
            val selected = type == selectedCreateType
            container.setBackgroundResource(if (selected) R.drawable.bg_type_selected else R.drawable.bg_type_default)
            label.setTextColor(if (selected) activeColor else defaultColor)
        }
    }

    private fun renderAddMemberTabs() {
        val activeColor = ContextCompat.getColor(this, R.color.app_primary)
        val mutedColor = ContextCompat.getColor(this, R.color.app_text_secondary)
        if (!showingQrTabInAddMember) {
            binding.panelAddMember.tabInviteByCode.setBackgroundResource(R.drawable.bg_segment_active)
            binding.panelAddMember.tabInviteByCode.setTextColor(activeColor)
            binding.panelAddMember.tabInviteByQr.background = null
            binding.panelAddMember.tabInviteByQr.setTextColor(mutedColor)
            binding.panelAddMember.llInviteCodeBox.visibility = View.VISIBLE
            binding.panelAddMember.llInviteQrBox.visibility = View.GONE
        } else {
            binding.panelAddMember.tabInviteByQr.setBackgroundResource(R.drawable.bg_segment_active)
            binding.panelAddMember.tabInviteByQr.setTextColor(activeColor)
            binding.panelAddMember.tabInviteByCode.background = null
            binding.panelAddMember.tabInviteByCode.setTextColor(mutedColor)
            binding.panelAddMember.llInviteCodeBox.visibility = View.GONE
            binding.panelAddMember.llInviteQrBox.visibility = View.VISIBLE
        }
    }

    // -------------------------------------------------------------------------
    // Feature Actions & Function List Gate Handlers
    // -------------------------------------------------------------------------

    private fun onMemberCardClicked(member: CircleMemberUi) {
        if (member.isLockedByDowngrade) {
            openPaywall()
            return
        }
        // Tapping self is ALWAYS free & unlimited
        if (member.isSelf) {
            if (member.hasValidLocation()) {
                googleMap?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(member.lat!!, member.lng!!), 16f)
                )
                viewModel.setFocusedMember(member)
            }
            return
        }

        // Never consume Free daily Quick Locate quota if the member has no coordinates yet
        if (!member.hasValidLocation()) {
            Toast.makeText(
                this,
                if (!member.sharingEnabled) getString(R.string.sharing_paused_label) else getString(R.string.locating),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        // Quick Locate Member quota check (Free: 1/day, PRO: unlimited; re-tapping already focused member is free)
        val isPro = viewModel.uiState.value.isPro
        val alreadyFocused = viewModel.focusedMember.value?.uid == member.uid
        if (!alreadyFocused && !FeatureGate.consumeQuickLocate(this, isPro)) {
            openPaywall()
            return
        }

        googleMap?.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(member.lat!!, member.lng!!), 16f)
        )
        memberMarkers[member.uid]?.showInfoWindow()
        viewModel.setFocusedMember(member)
    }

    private fun handleAddCircleButton() {
        viewModel.openAddCircleChoice()
    }

    private fun openJoinCircleFlow(@Suppress("UNUSED_PARAMETER") fromChoice: Boolean) {
        joinCircleSheet.show(prefilledCode = null, autoOpenKeyboard = false)
    }

    private fun openCreateCircleFlow(fromChoice: Boolean) {
        val state = viewModel.uiState.value
        if (FeatureGate.canCreateOrJoinCircle(state.circles, state.isPro) == FeatureGate.CircleActionResult.BLOCKED_PAYWALL) {
            openPaywall()
            return
        }
        selectedCreateType = CircleType.FAMILY
        renderCreateCircleTypes()
        binding.panelCreateCircle.edtCircleName.setText("")
        viewModel.openCreateCircle(fromChoice = fromChoice)
    }

    private fun handleAddMemberOrCircleAction() {
        val state = viewModel.uiState.value
        val activeCircle = state.selectedCircle
        if (activeCircle == null) {
            handleAddCircleButton()
        } else {
            handleAddMemberForCircle(activeCircle)
        }
    }

    private fun handleAddMemberForCircle(circle: CircleGroup?) {
        if (circle == null) {
            handleAddCircleButton()
            return
        }
        val state = viewModel.uiState.value
        if (state.lockedCircleIds.contains(circle.id)) {
            openPaywall()
            return
        }
        // Rule 3: Free owner's circle capped at 2/2 -> tap + Add Member opens Paywall
        val isOwner = circle.ownerUid == state.currentUser.uid
        if (isOwner && !FeatureGate.canOwnerAddMember(circle)) {
            openPaywall()
            return
        }
        showingQrTabInAddMember = false
        viewModel.openAddMember(circle.id)
    }

    private fun submitJoinCircleCode(
        rawCode: String,
        shareLocationInCircle: Boolean,
        sheet: JoinCircleBottomSheet
    ) {
        if (NoInternetDialog.showIfOffline(this)) return
        val code = QrCodeUtils.extractInviteCode(rawCode)
        if (code == null) {
            sheet.showInlineError(getString(R.string.err_invalid_code))
            return
        }

        sheet.setLoading(
            loading = true,
            maxDurationMs = 9_000L
        )

        viewModel.joinCircle(code, shareLocationInCircle) { outcome ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (outcome) {
                    is JoinCircleOutcome.Success -> {
                        sheet.setLoading(false)
                        sheet.dismiss()
                        LocationSharingService.syncServiceState(this)
                        Toast.makeText(this, outcome.circle.name, Toast.LENGTH_SHORT).show()
                    }
                    JoinCircleOutcome.InvalidCode -> {
                        sheet.setLoading(false)
                        sheet.showInlineError(getString(R.string.err_invalid_code))
                    }
                    JoinCircleOutcome.AlreadyMember -> {
                        sheet.setLoading(false)
                        sheet.showInlineError(getString(R.string.err_already_member))
                    }
                    JoinCircleOutcome.CircleFullFreeLimit -> {
                        sheet.setLoading(false)
                        sheet.dismiss()
                        AppActionDialog.show(
                            this,
                            AppActionDialog.Config(
                                tone = AppActionDialog.Tone.WARNING,
                                iconRes = R.drawable.ic_lock,
                                title = getString(R.string.connections_circle_title),
                                message = getString(R.string.err_circle_full_free, FeatureGate.freeMaxMembersPerCircle),
                                primaryText = getString(android.R.string.ok)
                            )
                        )
                    }
                    is JoinCircleOutcome.JoinerAtFreeLimit -> {
                        sheet.setLoading(false)
                        sheet.dismiss()
                        showFreeCircleLimitOnJoinDialog(outcome.targetCircle, code, shareLocationInCircle)
                    }
                    is JoinCircleOutcome.Error -> {
                        sheet.setLoading(false)
                        sheet.showInlineError(outcome.message)
                    }
                }
            }
        }
    }

    private fun showFreeCircleLimitOnJoinDialog(
        targetCircle: CircleGroup,
        inviteCode: String,
        shareLocationInCircle: Boolean,
        seedOwnerProfile: UserProfile? = null,
        openMapOnSuccess: Boolean = false,
        onJoinedSuccess: ((CircleGroup) -> Unit)? = null
    ) {
        val circles = viewModel.uiState.value.circles
        val maxCircles = FeatureGate.freeMaxCircles
        val leaveTarget = circles.firstOrNull()?.takeIf { circles.size == maxCircles }

        val leaveAndJoinAction: (() -> Unit)? = leaveTarget?.let { existingCircle ->
            {
                val token = loadingOverlay.show(
                    message = getString(R.string.loading_joining_circle),
                    graceDelayMs = 80L,
                    maxDurationMs = 9_000L,
                    onTimeout = {
                        Toast.makeText(this, getString(R.string.loading_timeout_retry), Toast.LENGTH_SHORT).show()
                    }
                )
                viewModel.leaveOldAndJoinNew(
                    oldCircleId = existingCircle.id,
                    newInviteCode = inviteCode,
                    shareLocationInCircle = shareLocationInCircle,
                    seedOwnerProfile = seedOwnerProfile,
                    openMapOnSuccess = openMapOnSuccess
                ) { result ->
                    runOnUiThread {
                        loadingOverlay.dismiss(token)
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (result is JoinCircleOutcome.Success) {
                            LocationSharingService.syncServiceState(this)
                            onJoinedSuccess?.invoke(result.circle)
                            Toast.makeText(this, result.circle.name, Toast.LENGTH_SHORT).show()
                        } else if (result is JoinCircleOutcome.CircleFullFreeLimit) {
                            Toast.makeText(
                                this,
                                getString(R.string.err_circle_full_free, FeatureGate.freeMaxMembersPerCircle),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }

        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRO,
                iconRes = R.drawable.ic_crown,
                tagText = getString(R.string.pro_badge),
                title = getString(R.string.free_circle_limit_title, maxCircles),
                message = getString(R.string.free_circle_limit_msg, maxCircles, targetCircle.name),
                primaryText = getString(R.string.action_upgrade_pro),
                showPrimaryCrown = true,
                onPrimary = { openPaywall() },
                secondaryText = if (leaveTarget != null) {
                    getString(R.string.action_leave_and_join)
                } else {
                    getString(R.string.cancel)
                },
                onSecondary = leaveAndJoinAction,
                tertiaryText = if (leaveTarget != null) getString(R.string.cancel) else null
            )
        )
    }

    private var pendingQrShareLocation: Boolean = true

    private val qrScannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val rawValue = result.data?.getStringExtra(QrScannerActivity.EXTRA_QR_RAW_VALUE)
        val extracted = QrCodeUtils.extractInviteCode(rawValue)
        if (extracted == null) {
            if (!joinCircleSheet.isShowing) {
                joinCircleSheet.show(prefilledCode = null, autoOpenKeyboard = false)
            }
            joinCircleSheet.showInlineError(getString(R.string.err_invalid_code))
            return@registerForActivityResult
        }
        if (NoInternetDialog.showIfOffline(this)) return@registerForActivityResult

        joinCircleSheet.dismiss()
        AdsManager.showInterAll(this) {
            previewScannedQrInvite(extracted, pendingQrShareLocation)
        }
    }

    private fun launchQrScanner(sheet: JoinCircleBottomSheet) {
        pendingQrShareLocation = sheet.currentShareLocationPreference()
        qrScannerLauncher.launch(Intent(this, QrScannerActivity::class.java))
    }

    private fun previewScannedQrInvite(code: String, initialShareLocation: Boolean) {
        val token = loadingOverlay.show(
            message = getString(R.string.qr_confirm_loading),
            graceDelayMs = 60L,
            maxDurationMs = 9_000L,
            onTimeout = {
                Toast.makeText(this, getString(R.string.loading_timeout_retry), Toast.LENGTH_SHORT).show()
            }
        )
        viewModel.previewQrInvite(code) { outcome ->
            runOnUiThread {
                loadingOverlay.dismiss(token)
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (outcome) {
                    is QrPreviewOutcome.Ready -> {
                        showQrConfirmDialog(outcome.preview, initialShareLocation)
                    }
                    QrPreviewOutcome.InvalidCode -> {
                        joinCircleSheet.show(prefilledCode = code, autoOpenKeyboard = false)
                        joinCircleSheet.showInlineError(getString(R.string.err_invalid_code))
                    }
                    QrPreviewOutcome.AlreadyMember -> {
                        joinCircleSheet.show(prefilledCode = code, autoOpenKeyboard = false)
                        joinCircleSheet.showInlineError(getString(R.string.err_already_member))
                    }
                    QrPreviewOutcome.CircleFullFreeLimit -> {
                        AppActionDialog.show(
                            this,
                            AppActionDialog.Config(
                                tone = AppActionDialog.Tone.WARNING,
                                iconRes = R.drawable.ic_lock,
                                title = getString(R.string.connections_circle_title),
                                message = getString(R.string.err_circle_full_free, FeatureGate.freeMaxMembersPerCircle),
                                primaryText = getString(android.R.string.ok)
                            )
                        )
                    }
                    is QrPreviewOutcome.Error -> {
                        joinCircleSheet.show(prefilledCode = code, autoOpenKeyboard = false)
                        joinCircleSheet.showInlineError(outcome.message)
                    }
                }
            }
        }
    }

    /**
     * Shows a confirmation popup with the scanned inviter's Name, Avatar, and Location.
     * Nothing is joined or added onto Google Maps unless the user explicitly taps "Confirm".
     */
    private fun showQrConfirmDialog(preview: QrInvitePreview, initialShareLocation: Boolean) {
        if (isFinishing || isDestroyed) return
        runCatching { qrConfirmDialog?.dismiss() }

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val b = DialogQrConfirmBinding.inflate(LayoutInflater.from(this))
        dialog.setContentView(b.root)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)

        dialog.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val marginPx = (22 * resources.displayMetrics.density).toInt()
            val widthPx = (resources.displayMetrics.widthPixels - marginPx * 2)
                .coerceAtMost((364 * resources.displayMetrics.density).toInt())
            win.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        // Owner Avatar, Circle Type Badge, Name & Circle Meta Pill
        b.ivQrConfirmAvatar.setImageDrawable(getAvatarDrawable(preview.ownerAvatar, preview.ownerName))
        b.ivQrConfirmCircleType.setImageResource(preview.circle.type.iconRes)
        b.tvQrConfirmName.text = preview.ownerName
        val countLabel = getString(R.string.member_count_format, preview.circle.members.size)
        b.tvQrConfirmCircleMeta.text = "${preview.circle.name} · $countLabel · ${preview.inviteCode}"

        // Location Info (respecting owner sharing privacy!)
        if (!preview.ownerSharingEnabled) {
            b.tvQrConfirmLocation.text = getString(R.string.sharing_paused_label)
            b.tvQrConfirmLocation.setTextColor(ContextCompat.getColor(this, R.color.app_text_secondary))
            b.ivQrConfirmLocIcon.setColorFilter(ContextCompat.getColor(this, R.color.app_text_secondary))
            b.tvQrConfirmDistance.visibility = View.GONE
        } else if (preview.displayAddress.isNotBlank()) {
            b.tvQrConfirmLocation.text = preview.displayAddress
            b.tvQrConfirmLocation.setTextColor(ContextCompat.getColor(this, R.color.app_text_primary))
            b.ivQrConfirmLocIcon.setColorFilter(ContextCompat.getColor(this, R.color.app_primary))
            val self = viewModel.uiState.value.currentUser
            val pLat = preview.ownerLat
            val pLng = preview.ownerLng
            if (self.hasValidLocation() && pLat != null && pLng != null) {
                val distOut = FloatArray(1)
                Location.distanceBetween(self.lat!!, self.lng!!, pLat, pLng, distOut)
                b.tvQrConfirmDistance.text = MemberAdapter.formatDistance(distOut[0])
                b.tvQrConfirmDistance.visibility = View.VISIBLE
            } else {
                b.tvQrConfirmDistance.visibility = View.GONE
            }
        } else {
            b.tvQrConfirmLocation.text = getString(R.string.qr_confirm_location_unavailable)
            b.tvQrConfirmLocation.setTextColor(ContextCompat.getColor(this, R.color.app_text_secondary))
            b.ivQrConfirmLocIcon.setColorFilter(ContextCompat.getColor(this, R.color.app_text_secondary))
            b.tvQrConfirmDistance.visibility = View.GONE
        }

        // Per-circle sharing switch (carries preference from Join sheet)
        fun renderShareSubtitle(shareOn: Boolean) {
            b.tvQrConfirmShareSub.text = getString(
                if (shareOn) R.string.join_share_location_on_sub
                else R.string.join_share_location_off_sub
            )
        }
        b.switchQrConfirmShare.isChecked = initialShareLocation
        renderShareSubtitle(initialShareLocation)
        b.switchQrConfirmShare.setOnCheckedChangeListener { _, isChecked ->
            renderShareSubtitle(isChecked)
        }
        b.cardQrConfirmShare.setOnClickListener {
            if (b.switchQrConfirmShare.isEnabled) {
                b.switchQrConfirmShare.isChecked = !b.switchQrConfirmShare.isChecked
            }
        }

        var isConfirming = false
        var confirmWatchdog: Runnable? = null

        fun setConfirmLoading(loading: Boolean) {
            isConfirming = loading
            confirmWatchdog?.let { b.root.removeCallbacks(it) }
            confirmWatchdog = null
            dialog.setCancelable(!loading)
            dialog.setCanceledOnTouchOutside(!loading)
            b.btnQrConfirmClose.isEnabled = !loading
            b.btnQrCancel.isEnabled = !loading
            b.btnQrCancel.alpha = if (loading) 0.5f else 1f
            b.switchQrConfirmShare.isEnabled = !loading
            b.cardQrConfirmShare.isEnabled = !loading
            b.tvQrConfirmText.visibility = if (loading) View.INVISIBLE else View.VISIBLE
            b.progressQrConfirm.visibility = if (loading) View.VISIBLE else View.GONE
            if (loading) {
                val r = Runnable {
                    if (isConfirming && dialog.isShowing) {
                        setConfirmLoading(false)
                        Toast.makeText(this, getString(R.string.loading_timeout_retry), Toast.LENGTH_SHORT).show()
                    }
                }
                confirmWatchdog = r
                b.root.postDelayed(r, 9_000L)
            }
        }

        b.btnQrConfirmClose.setOnClickListener { if (!isConfirming) dialog.dismiss() }
        b.btnQrCancel.setOnClickListener { if (!isConfirming) dialog.dismiss() }

        b.btnQrConfirm.setOnClickListener {
            if (isConfirming) return@setOnClickListener
            if (NoInternetDialog.showIfOffline(this)) return@setOnClickListener
            val shareLocation = b.switchQrConfirmShare.isChecked
            setConfirmLoading(true)
            viewModel.joinCircle(
                code = preview.inviteCode,
                shareLocationInCircle = shareLocation,
                seedOwnerProfile = preview.ownerProfile,
                openMapOnSuccess = true
            ) { outcome ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setConfirmLoading(false)
                    when (outcome) {
                        is JoinCircleOutcome.Success -> {
                            dialog.dismiss()
                            LocationSharingService.syncServiceState(this)
                            AdsManager.showInterMaps(this) {
                                focusConfirmedQrMemberOnMap(preview, outcome.circle)
                                Toast.makeText(this, outcome.circle.name, Toast.LENGTH_SHORT).show()
                            }
                        }
                        is JoinCircleOutcome.JoinerAtFreeLimit -> {
                            dialog.dismiss()
                            showFreeCircleLimitOnJoinDialog(
                                targetCircle = outcome.targetCircle,
                                inviteCode = preview.inviteCode,
                                shareLocationInCircle = shareLocation,
                                seedOwnerProfile = preview.ownerProfile,
                                openMapOnSuccess = true,
                                onJoinedSuccess = { joinedCircle ->
                                    AdsManager.showInterMaps(this) {
                                        focusConfirmedQrMemberOnMap(preview, joinedCircle)
                                    }
                                }
                            )
                        }
                        JoinCircleOutcome.CircleFullFreeLimit -> {
                            dialog.dismiss()
                            AppActionDialog.show(
                                this,
                                AppActionDialog.Config(
                                    tone = AppActionDialog.Tone.WARNING,
                                    iconRes = R.drawable.ic_lock,
                                    title = getString(R.string.connections_circle_title),
                                    message = getString(R.string.err_circle_full_free, FeatureGate.freeMaxMembersPerCircle),
                                    primaryText = getString(android.R.string.ok)
                                )
                            )
                        }
                        JoinCircleOutcome.InvalidCode -> {
                            dialog.dismiss()
                            Toast.makeText(this, getString(R.string.err_invalid_code), Toast.LENGTH_SHORT).show()
                        }
                        JoinCircleOutcome.AlreadyMember -> {
                            dialog.dismiss()
                            Toast.makeText(this, getString(R.string.err_already_member), Toast.LENGTH_SHORT).show()
                        }
                        is JoinCircleOutcome.Error -> {
                            Toast.makeText(this, outcome.message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        dialog.setOnDismissListener {
            confirmWatchdog?.let { b.root.removeCallbacks(it) }
            if (qrConfirmDialog === dialog) {
                qrConfirmDialog = null
            }
        }

        qrConfirmDialog = dialog
        dialog.show()
    }

    private fun focusConfirmedQrMemberOnMap(preview: QrInvitePreview, joinedCircle: CircleGroup) {
        expandBottomPanel()
        maybeShowMapLoadingPill()

        val ownerUi = CircleMemberUi(
            uid = preview.ownerUid,
            displayName = preview.ownerName,
            rawDisplayName = preview.ownerName,
            hasCustomAlias = false,
            avatar = preview.ownerAvatar,
            isSelf = preview.ownerUid == viewModel.uiState.value.currentUser.uid,
            isOwner = true,
            lat = preview.ownerLat,
            lng = preview.ownerLng,
            address = preview.displayAddress,
            updatedAt = preview.ownerProfile.updatedAt,
            sharingEnabled = preview.ownerSharingEnabled,
            distanceMeters = run {
                val self = viewModel.uiState.value.currentUser
                val pLat = preview.ownerLat
                val pLng = preview.ownerLng
                if (self.hasValidLocation() && pLat != null && pLng != null) {
                    val out = FloatArray(1)
                    Location.distanceBetween(self.lat!!, self.lng!!, pLat, pLng, out)
                    out[0]
                } else {
                    null
                }
            },
            isLockedByDowngrade = false,
            circleId = joinedCircle.id,
            circleName = joinedCircle.name,
            batteryLevel = preview.ownerProfile.batteryLevel,
            isCharging = preview.ownerProfile.isCharging
        )

        binding.rootMain.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            renderMarkersOnMap(viewModel.uiState.value.peopleMembers)
            if (ownerUi.hasValidLocation()) {
                val target = LatLng(ownerUi.lat!!, ownerUi.lng!!)
                googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15.5f))
                memberMarkers[ownerUi.uid]?.showInfoWindow()
                viewModel.setFocusedMember(ownerUi)
            } else {
                fitAllMembersOnMap()
                viewModel.setFocusedMember(null)
            }
        }, 160L)
    }

    private fun showCircleDetailOverflowMenu(anchor: View, circle: CircleGroup) {
        val isOwner = circle.ownerUid == viewModel.uiState.value.currentUser.uid
        val popup = PopupMenu(this, anchor)
        if (isOwner) {
            popup.menu.add(0, MENU_EDIT_CIRCLE, 0, getString(R.string.edit_circle))
            popup.menu.add(0, MENU_RESET_CODE, 1, getString(R.string.reset_invite_code))
            popup.menu.add(0, MENU_DELETE_OR_LEAVE, 2, getString(R.string.delete_circle))
        } else {
            popup.menu.add(0, MENU_DELETE_OR_LEAVE, 0, getString(R.string.leave_circle))
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_EDIT_CIRCLE -> showEditCircleDialog(circle)
                MENU_RESET_CODE -> confirmResetInviteCode(circle)
                MENU_DELETE_OR_LEAVE -> {
                    val label = if (isOwner) {
                        getString(R.string.delete_circle)
                    } else {
                        getString(R.string.leave_circle)
                    }
                    val confirmMsg = if (isOwner) {
                        getString(R.string.delete_circle_confirm, circle.name)
                    } else {
                        getString(R.string.leave_circle_confirm, circle.name)
                    }
                    AppActionDialog.show(
                        this,
                        AppActionDialog.Config(
                            tone = AppActionDialog.Tone.DANGER,
                            iconRes = R.drawable.ic_delete,
                            title = label,
                            message = confirmMsg,
                            primaryText = label,
                            onPrimary = {
                                CircleRepository.leaveOrDeleteCircle(circle.id)
                                viewModel.openCirclesList()
                                LocationSharingService.syncServiceState(this)
                            },
                            secondaryText = getString(R.string.cancel)
                        )
                    )
                }
            }
            true
        }
        popup.show()
    }

    private fun showEditCircleDialog(circle: CircleGroup) {
        val dialog = BottomSheetDialog(this)
        val b = DialogEditCircleBinding.inflate(LayoutInflater.from(this))
        dialog.setContentView(b.root)
        applyRoundedSheetBackground(dialog)

        b.edtEditCircleName.setText(circle.name)
        var chosenType = circle.type

        val pairs = listOf(
            Triple(b.editTypeFamily, b.tvEditTypeFamily, CircleType.FAMILY),
            Triple(b.editTypeFriend, b.tvEditTypeFriend, CircleType.FRIEND),
            Triple(b.editTypeSchool, b.tvEditTypeSchool, CircleType.SCHOOL),
            Triple(b.editTypeOffice, b.tvEditTypeOffice, CircleType.OFFICE),
            Triple(b.editTypeTravel, b.tvEditTypeTravel, CircleType.TRAVEL),
            Triple(b.editTypeCustom, b.tvEditTypeCustom, CircleType.CUSTOM)
        )
        val activeColor = ContextCompat.getColor(this, R.color.app_primary)
        val defaultColor = ContextCompat.getColor(this, R.color.app_text_primary)

        fun refreshTypes() {
            pairs.forEach { (container, label, type) ->
                val selected = type == chosenType
                container.setBackgroundResource(
                    if (selected) R.drawable.bg_type_selected else R.drawable.bg_type_default
                )
                label.setTextColor(if (selected) activeColor else defaultColor)
            }
        }
        pairs.forEach { (container, _, type) ->
            container.setOnClickListener {
                chosenType = type
                refreshTypes()
            }
        }
        refreshTypes()

        b.btnSaveEditCircle.setOnClickListener {
            val newName = b.edtEditCircleName.text.toString().trim()
            if (CircleRepository.updateCircle(circle.id, newName, chosenType) != null) {
                Toast.makeText(this, getString(R.string.circle_updated), Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun confirmResetInviteCode(circle: CircleGroup) {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.WARNING,
                iconRes = R.drawable.ic_refresh,
                title = getString(R.string.reset_invite_code),
                message = getString(R.string.reset_invite_code_confirm),
                primaryText = getString(R.string.reset_invite_code),
                onPrimary = {
                    val newCode = CircleRepository.regenerateInviteCode(circle.id)
                    if (!newCode.isNullOrBlank()) {
                        Toast.makeText(
                            this,
                            getString(R.string.invite_code_reset_done, newCode),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                secondaryText = getString(R.string.cancel)
            )
        )
    }

    private fun showSetNicknameDialog(member: CircleMemberUi) {
        if (member.isSelf) return
        AppActionDialog.showInput(
            this,
            AppActionDialog.InputConfig(
                iconRes = R.drawable.ic_edit_pencil,
                title = getString(R.string.set_nickname_title),
                message = getString(R.string.set_nickname_sub, member.rawDisplayName),
                hint = getString(R.string.set_nickname_hint),
                initialText = if (member.hasCustomAlias) member.displayName else "",
                primaryText = getString(R.string.action_save),
                secondaryText = getString(R.string.cancel),
                onSubmit = { rawText ->
                    CircleRepository.setMemberAlias(member.uid, rawText)
                    Toast.makeText(this, getString(R.string.nickname_saved), Toast.LENGTH_SHORT).show()
                }
            )
        )
    }

    private fun showPeopleCircleSwitcherMenu(anchor: View) {
        val state = viewModel.uiState.value
        val unlocked = state.circles.filterNot { state.lockedCircleIds.contains(it.id) }
        if (unlocked.size < 2) return
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 0, 0, getString(R.string.all_circles))
        unlocked.forEachIndexed { idx, circle ->
            popup.menu.add(0, idx + 1, idx + 1, circle.name)
        }
        popup.setOnMenuItemClickListener { item ->
            if (item.itemId == 0) {
                viewModel.setPeopleFilterCircle(null)
            } else {
                unlocked.getOrNull(item.itemId - 1)?.let { viewModel.setPeopleFilterCircle(it.id) }
            }
            true
        }
        popup.show()
    }

    private fun openDirectionsToMember(member: CircleMemberUi) {
        val lat = member.lat ?: return
        val lng = member.lng ?: return
        AdsManager.disableAOA()
        val label = Uri.encode(member.displayName)
        val navIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("google.navigation:q=$lat,$lng")
        ).apply {
            setPackage("com.google.android.apps.maps")
        }
        runCatching {
            startActivity(navIntent)
        }.onFailure {
            val webFallback = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
            )
            runCatching { startActivity(webFallback) }
        }
    }

    private fun fitAllMembersOnMap() {
        val map = googleMap ?: return
        val located = viewModel.uiState.value.peopleMembers.filter { it.hasValidLocation() }
        if (located.isEmpty()) return
        if (located.size == 1) {
            val m = located.first()
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(m.lat!!, m.lng!!), 16f))
            return
        }
        val builder = LatLngBounds.Builder()
        located.forEach { m -> builder.include(LatLng(m.lat!!, m.lng!!)) }
        val padPx = (72 * resources.displayMetrics.density).toInt()
        runCatching {
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), padPx))
        }
    }

    private var hasPromptedLocationInHome = false

    /**
     * When the user skipped Location Permission earlier and taps a GPS feature inside Home,
     * shows a friendly custom permission dialog before proceeding (never traps the user).
     */
    private fun runWithLocationPermissionPrompt(onProceed: () -> Unit) {
        if (LocationSharingService.hasLocationPermission(this)) {
            onProceed()
            return
        }
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRIMARY,
                iconRes = R.drawable.ic_setting_gps,
                title = getString(R.string.perm_card_location_title),
                message = getString(R.string.perm_screen_desc),
                primaryText = getString(R.string.perm_allow_btn),
                onPrimary = {
                    requestForegroundLocationFromInApp(onAfterAttempt = onProceed)
                },
                secondaryText = getString(R.string.perm_skip_for_now),
                onSecondary = { onProceed() }
            )
        )
    }

    private fun showOpenLocationSettingsDialog(onSkip: (() -> Unit)? = null) {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRIMARY,
                iconRes = R.drawable.ic_setting_gps,
                title = getString(R.string.perm_settings_dialog_title),
                message = getString(R.string.perm_settings_dialog_msg),
                primaryText = getString(R.string.perm_open_settings),
                onPrimary = { openAppSettings() },
                secondaryText = getString(R.string.perm_skip_for_now),
                onSecondary = { onSkip?.invoke() }
            )
        )
    }

    private fun requestForegroundLocationFromInApp(onAfterAttempt: (() -> Unit)? = null) {
        val canAskFine = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        val canAskCoarse = ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val askedBefore = hasPromptedLocationInHome ||
            PermissionLocationActivity.hasRequestedLocationBefore(this)
        if (askedBefore && !canAskFine && !canAskCoarse) {
            showOpenLocationSettingsDialog(onSkip = onAfterAttempt)
            return
        }
        hasPromptedLocationInHome = true
        PermissionLocationActivity.markLocationRequested(this)
        pendingActionAfterLocationGrant = onAfterAttempt
        lastLocationPromptLaunchMs = SystemClock.elapsedRealtime()
        foregroundPermLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun refreshGpsAndNetworkWarningBanner() {
        val hasLocationPerm = LocationSharingService.hasLocationPermission(this)
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val gpsEnabled = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm?.isLocationEnabled == true
            } else {
                lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                    lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
            }
        }.getOrDefault(true)

        val hasNetwork = NetworkMonitor.isConnectedNow(this)
        val onMapScreen = viewModel.uiState.value.isMapScreen &&
            !(::zoneMapPicker.isInitialized && zoneMapPicker.isActive)

        when {
            !hasLocationPerm -> {
                val msg = getString(R.string.perm_banner_warning)
                val cta = getString(R.string.perm_allow_btn)
                val actionClick = View.OnClickListener { requestForegroundLocationFromInApp() }
                binding.cardMapWarningBanner.visibility = if (onMapScreen) View.VISIBLE else View.GONE
                binding.tvMapWarningText.text = msg
                binding.btnMapWarningAction.text = cta
                binding.btnMapWarningAction.visibility = View.VISIBLE
                binding.btnMapWarningAction.setOnClickListener(actionClick)

                binding.panelHomeHub.cardHomeWarningBanner.visibility = View.VISIBLE
                binding.panelHomeHub.tvHomeWarningText.text = msg
                binding.panelHomeHub.btnHomeWarningAction.text = cta
                binding.panelHomeHub.btnHomeWarningAction.visibility = View.VISIBLE
                binding.panelHomeHub.btnHomeWarningAction.setOnClickListener(actionClick)
            }
            !gpsEnabled -> {
                val msg = getString(R.string.gps_off_warning)
                val cta = getString(R.string.turn_on)
                val actionClick = View.OnClickListener {
                    AdsManager.disableAOA()
                    runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                }
                binding.cardMapWarningBanner.visibility = if (onMapScreen) View.VISIBLE else View.GONE
                binding.tvMapWarningText.text = msg
                binding.btnMapWarningAction.text = cta
                binding.btnMapWarningAction.visibility = View.VISIBLE
                binding.btnMapWarningAction.setOnClickListener(actionClick)

                binding.panelHomeHub.cardHomeWarningBanner.visibility = View.VISIBLE
                binding.panelHomeHub.tvHomeWarningText.text = msg
                binding.panelHomeHub.btnHomeWarningAction.text = cta
                binding.panelHomeHub.btnHomeWarningAction.visibility = View.VISIBLE
                binding.panelHomeHub.btnHomeWarningAction.setOnClickListener(actionClick)
            }
            !hasNetwork -> {
                val msg = getString(R.string.offline_warning)
                val cta = getString(R.string.turn_on)
                val actionClick = View.OnClickListener {
                    NoInternetDialog.showIfOffline(this)
                }
                binding.cardMapWarningBanner.visibility = if (onMapScreen) View.VISIBLE else View.GONE
                binding.tvMapWarningText.text = msg
                binding.btnMapWarningAction.text = cta
                binding.btnMapWarningAction.visibility = View.VISIBLE
                binding.btnMapWarningAction.setOnClickListener(actionClick)

                binding.panelHomeHub.cardHomeWarningBanner.visibility = View.VISIBLE
                binding.panelHomeHub.tvHomeWarningText.text = msg
                binding.panelHomeHub.btnHomeWarningAction.text = cta
                binding.panelHomeHub.btnHomeWarningAction.visibility = View.VISIBLE
                binding.panelHomeHub.btnHomeWarningAction.setOnClickListener(actionClick)
            }
            else -> {
                binding.cardMapWarningBanner.visibility = View.GONE
                binding.panelHomeHub.cardHomeWarningBanner.visibility = View.GONE
            }
        }
    }

    private fun confirmRemoveMember(member: CircleMemberUi) {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.DANGER,
                iconRes = R.drawable.ic_delete,
                title = getString(R.string.remove_member),
                message = getString(R.string.remove_member_confirm, member.displayName),
                primaryText = getString(R.string.remove_member),
                onPrimary = {
                    CircleRepository.removeMemberFromCircle(member.circleId, member.uid)
                },
                secondaryText = getString(R.string.cancel)
            )
        )
    }

    // -------------------------------------------------------------------------
    // Dialogs & Bottom Sheets (Map Type, Edit Profile, Prominent Disclosure, Session)
    // -------------------------------------------------------------------------

    private fun applyRoundedSheetBackground(dialog: BottomSheetDialog) {
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
    }

    private fun showMapTypeSheet() {
        val dialog = BottomSheetDialog(this)
        val b = DialogMapTypeBinding.inflate(LayoutInflater.from(this))
        dialog.setContentView(b.root)
        applyRoundedSheetBackground(dialog)

        val state = viewModel.uiState.value
        val isPro = state.isPro
        val currentType = state.mapType

        val canSatellite = FeatureGate.canUseMapType(GoogleMap.MAP_TYPE_SATELLITE, isPro)
        val canHybrid = FeatureGate.canUseMapType(GoogleMap.MAP_TYPE_HYBRID, isPro)
        b.badgeSatellitePro.visibility = if (canSatellite) View.GONE else View.VISIBLE
        b.badgeHybridPro.visibility = if (canHybrid) View.GONE else View.VISIBLE

        fun styleOption(view: View, label: android.widget.TextView, selected: Boolean) {
            view.setBackgroundResource(if (selected) R.drawable.bg_type_selected else R.drawable.bg_type_default)
            label.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.app_primary else R.color.app_text_primary
                )
            )
        }
        styleOption(b.optMapStreet, b.tvMapStreet, currentType == GoogleMap.MAP_TYPE_NORMAL)
        styleOption(b.optMapSatellite, b.tvMapSatellite, currentType == GoogleMap.MAP_TYPE_SATELLITE)
        styleOption(b.optMapHybrid, b.tvMapHybrid, currentType == GoogleMap.MAP_TYPE_HYBRID)

        b.optMapStreet.setOnClickListener {
            viewModel.setMapType(GoogleMap.MAP_TYPE_NORMAL)
            dialog.dismiss()
        }
        b.optMapSatellite.setOnClickListener {
            dialog.dismiss()
            if (FeatureGate.canUseMapType(GoogleMap.MAP_TYPE_SATELLITE, isPro)) {
                viewModel.setMapType(GoogleMap.MAP_TYPE_SATELLITE)
            } else {
                openPaywall()
            }
        }
        b.optMapHybrid.setOnClickListener {
            dialog.dismiss()
            if (FeatureGate.canUseMapType(GoogleMap.MAP_TYPE_HYBRID, isPro)) {
                viewModel.setMapType(GoogleMap.MAP_TYPE_HYBRID)
            } else {
                openPaywall()
            }
        }

        dialog.show()
    }

    private fun showEditProfileDialog() {
        val dialog = BottomSheetDialog(this)
        val b = DialogEditProfileBinding.inflate(LayoutInflater.from(this))
        dialog.setContentView(b.root)
        applyRoundedSheetBackground(dialog)

        val current = viewModel.uiState.value.currentUser
        b.edtProfileName.setText(current.displayName)
        b.edtProfileName.setSelection(b.edtProfileName.text?.length ?: 0)

        var chosenAvatar = if (AvatarUtils.isCustomPhoto(current.avatar)) {
            current.avatar
        } else {
            AvatarUtils.AVATAR_DEFAULT
        }
        var isProcessingPhoto = false
        var encodeJob: Job? = null

        fun refreshPreview() {
            val previewName = b.edtProfileName.text?.toString().orEmpty().ifBlank { current.displayName }
            val hasPhoto = AvatarUtils.isCustomPhoto(chosenAvatar)
            b.ivEditProfileAvatar.setImageDrawable(getAvatarDrawable(chosenAvatar, previewName))
            b.tvUploadAvatarLabel.setText(
                if (hasPhoto) R.string.avatar_change_photo else R.string.avatar_upload_photo
            )
            b.btnResetAvatarDefault.visibility = if (hasPhoto) View.VISIBLE else View.GONE
            b.tvAvatarHint.visibility = if (hasPhoto) View.GONE else View.VISIBLE
        }

        val openPicker = {
            if (!isProcessingPhoto) {
                launchAvatarPhotoPicker { uri ->
                    encodeJob?.cancel()
                    isProcessingPhoto = true
                    b.pbAvatarProcessing.visibility = View.VISIBLE
                    b.ivEditProfileAvatar.alpha = 0.45f
                    b.btnSaveProfile.isEnabled = false
                    b.btnSaveProfile.alpha = 0.6f

                    encodeJob = lifecycleScope.launch {
                        val encoded = withContext(Dispatchers.IO) {
                            AvatarUtils.encodeAvatarUriToDataUri(this@AppMainActivity, uri)
                        }
                        if (!dialog.isShowing) return@launch
                        isProcessingPhoto = false
                        b.pbAvatarProcessing.visibility = View.GONE
                        b.ivEditProfileAvatar.alpha = 1f
                        b.btnSaveProfile.isEnabled = true
                        b.btnSaveProfile.alpha = 1f

                        if (encoded != null) {
                            chosenAvatar = encoded
                            refreshPreview()
                        } else {
                            Toast.makeText(
                                this@AppMainActivity,
                                R.string.avatar_upload_error,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }

        b.flAvatarPreview.setOnClickListener { openPicker() }
        b.btnUploadAvatarPhoto.setOnClickListener { openPicker() }

        b.btnResetAvatarDefault.setOnClickListener {
            if (isProcessingPhoto) return@setOnClickListener
            chosenAvatar = AvatarUtils.AVATAR_DEFAULT
            refreshPreview()
        }

        b.edtProfileName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!AvatarUtils.isCustomPhoto(chosenAvatar)) {
                    refreshPreview()
                }
            }
        })

        refreshPreview()

        b.btnSaveProfile.setOnClickListener {
            if (isProcessingPhoto) return@setOnClickListener
            val newName = b.edtProfileName.text.toString().trim()
            CircleRepository.updateProfile(newName, chosenAvatar)
            avatarIconCache.evictAll()
            memberMarkerIconKeys.remove(current.uid)
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            encodeJob?.cancel()
            onAvatarPhotoPicked = null
        }

        dialog.show()
    }

    /**
     * Google Play Policy mandatory Prominent Disclosure before requesting ACCESS_BACKGROUND_LOCATION.
     */
    private fun showBackgroundLocationProminentDisclosure() {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRIMARY,
                iconRes = R.drawable.ic_setting_bg_loc,
                title = getString(R.string.bg_disclosure_title),
                message = getString(R.string.bg_disclosure_msg),
                primaryText = getString(R.string.bg_disclosure_allow),
                onPrimary = {
                    if (!LocationSharingService.hasLocationPermission(this)) {
                        foregroundPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        backgroundPermLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                },
                secondaryText = getString(R.string.bg_disclosure_not_now)
            )
        )
    }

    private fun showSessionExpiredDialog() {
        val sessionHours = FeatureGate.freeSharingSessionHours
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.WARNING,
                iconRes = R.drawable.ic_timer_off,
                tagText = getString(R.string.status_session_expired),
                title = getString(R.string.session_expired_dialog_title),
                message = getString(R.string.session_expired_dialog_msg, sessionHours),
                primaryText = getString(R.string.action_upgrade_pro),
                showPrimaryCrown = true,
                onPrimary = { openPaywall() },
                secondaryText = getString(R.string.renew_session_btn, sessionHours),
                onSecondary = {
                    CircleRepository.renewFreeSharingSession()
                    LocationSharingService.syncServiceState(this)
                },
                tertiaryText = getString(R.string.cancel)
            )
        )
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun maybeShowMapLoadingPill() {
        if (mapLoadedOrTimedOut || isFinishing || isDestroyed) return
        val pill = binding.cardMapLoadingPill
        if (pill.visibility == View.VISIBLE) return
        pill.alpha = 0f
        pill.scaleX = 0.94f
        pill.scaleY = 0.94f
        pill.visibility = View.VISIBLE
        binding.radarMapLoading.startAnimation()
        pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200L).start()
        mapPillWatchdogRunnable?.let { pill.removeCallbacks(it) }
        val pillWatchdog = Runnable { hideMapLoadingPill() }
        mapPillWatchdogRunnable = pillWatchdog
        pill.postDelayed(pillWatchdog, MAP_LOADING_TIMEOUT_MS)
    }

    private fun hideMapLoadingPill() {
        if (mapLoadedOrTimedOut && binding.cardMapLoadingPill.visibility != View.VISIBLE) return
        mapLoadedOrTimedOut = true
        mapPillWatchdogRunnable?.let { binding.cardMapLoadingPill.removeCallbacks(it) }
        mapPillWatchdogRunnable = null
        val pill = binding.cardMapLoadingPill
        if (pill.visibility != View.VISIBLE) return
        pill.animate().cancel()
        pill.animate()
            .alpha(0f)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(220L)
            .withEndAction {
                binding.radarMapLoading.stopAnimation()
                pill.visibility = View.GONE
            }
            .start()
    }

    private fun renderCirclesSyncState(state: MainMapUiState) {
        val showSkeleton = state.circles.isEmpty() && CircleRepository.isInitialSyncing.value
        val shimmer = binding.panelCircles.shimmerCirclesLoading
        if (showSkeleton) {
            if (shimmer.visibility != View.VISIBLE) {
                shimmer.visibility = View.VISIBLE
                shimmer.startShimmer()
            }
            binding.panelCircles.llCirclesEmpty.visibility = View.GONE
            binding.panelCircles.rvCircles.visibility = View.GONE
            binding.panelCircles.llCirclesFooterActions.visibility = View.GONE
        } else {
            if (shimmer.visibility == View.VISIBLE) {
                shimmer.stopShimmer()
                shimmer.visibility = View.GONE
            }
            val empty = state.circles.isEmpty()
            binding.panelCircles.llCirclesEmpty.visibility = if (empty) View.VISIBLE else View.GONE
            binding.panelCircles.rvCircles.visibility = if (empty) View.GONE else View.VISIBLE
            binding.panelCircles.llCirclesFooterActions.visibility = if (empty) View.GONE else View.VISIBLE
        }
    }

    private fun renderInviteQrAsync(inviteCode: String) {
        if (inviteCode.isBlank()) return
        val cached = qrBitmapCache[inviteCode]
        if (cached != null) {
            if (lastRenderedQrCode != inviteCode) {
                lastRenderedQrCode = inviteCode
                binding.panelAddMember.progressQrLoading.visibility = View.GONE
                binding.panelAddMember.ivInviteQrCode.setImageBitmap(cached)
                binding.panelAddMember.ivInviteQrCode.alpha = 1f
            }
            return
        }
        if (lastRenderedQrCode == inviteCode && qrRenderJob?.isActive == true) return
        lastRenderedQrCode = inviteCode
        qrRenderJob?.cancel()

        binding.panelAddMember.ivInviteQrCode.alpha = 0f
        binding.panelAddMember.progressQrLoading.visibility = View.VISIBLE
        val payload = QrCodeUtils.buildInvitePayload(inviteCode)

        qrRenderJob = lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                QrCodeUtils.generateQrBitmap(payload, 440)
            }
            if (isFinishing || isDestroyed || lastRenderedQrCode != inviteCode) return@launch
            binding.panelAddMember.progressQrLoading.visibility = View.GONE
            if (bitmap != null) {
                qrBitmapCache[inviteCode] = bitmap
                binding.panelAddMember.ivInviteQrCode.setImageBitmap(bitmap)
                binding.panelAddMember.ivInviteQrCode.animate()
                    .alpha(1f)
                    .setDuration(180L)
                    .start()
            }
        }
    }

    private fun startRefreshSpinner(target: View) {
        stopRefreshSpinner()
        refreshSpinAnimator = ObjectAnimator.ofFloat(target, View.ROTATION, 0f, 360f).apply {
            duration = 750L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopRefreshSpinner() {
        refreshSpinAnimator?.cancel()
        refreshSpinAnimator = null
        if (::binding.isInitialized) {
            binding.btnRefreshMap.rotation = 0f
        }
    }

    private fun expandBottomPanel() {
        if (isPanelCollapsed) {
            isPanelCollapsed = false
            animateCardTransition()
            binding.flPanelHost.visibility = View.VISIBLE
        }
    }

    private fun animateCardTransition() {
        val transition = AutoTransition().apply {
            duration = 190L
        }
        TransitionManager.beginDelayedTransition(binding.rootMain, transition)
    }

    private fun resolveActivePlanTitle(): String {
        val spec = IapCatalog.planSpecById(SubscriptionManager.state.value.activeProductId)
        return when {
            spec == null -> getString(R.string.plan_pro_generic)
            spec.period == PlanPeriod.WEEKLY -> getString(R.string.plan_weekly_title)
            spec.isSale20 -> getString(R.string.plan_monthly_sale_title)
            else -> getString(R.string.plan_monthly_title)
        }
    }

    private fun showActiveProSummaryDialog() {
        AppActionDialog.show(
            this,
            AppActionDialog.Config(
                tone = AppActionDialog.Tone.PRO,
                iconRes = R.drawable.ic_crown,
                tagText = getString(R.string.pro_active_badge),
                title = getString(R.string.pro_summary_title),
                message = getString(R.string.pro_summary_body, resolveActivePlanTitle()),
                useBoxedMessage = true,
                primaryText = getString(R.string.pro_manage_subscription),
                onPrimary = {
                    AdsManager.disableAOA()
                    runCatching {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/account/subscriptions?package=$packageName")
                            )
                        )
                    }
                },
                secondaryText = getString(android.R.string.ok)
            )
        )
    }

    private fun openProOfferOrPaywall() {
        when {
            SubscriptionManager.isPro -> showActiveProSummaryDialog()
            SubscriptionManager.is24hSaleActiveNow() -> PremiumOfferPopupDialog.show(this)
            else -> openPaywall()
        }
    }

    private fun openPaywall() {
        startActivity(
            PaywallActivity.createIntent(
                context = this,
                mode = PaywallMode.IN_APP,
                launchMainOnClose = false
            )
        )
    }

    private fun shareCircleInvite() {
        val circle = viewModel.uiState.value.selectedCircle ?: return
        val message = QrCodeUtils.buildShareMessage(
            appName = getString(R.string.app_name),
            packageName = packageName,
            circleName = circle.name,
            inviteCode = circle.inviteCode
        )
        AdsManager.disableAOA()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, getString(R.string.share_invite_link)))
        }
    }

    private fun copyToClipboard(code: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Invite Code", code))
        Toast.makeText(this, getString(R.string.code_copied), Toast.LENGTH_SHORT).show()
    }

    private fun hasBackgroundLocationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            LocationSharingService.hasLocationPermission(this)
        }
    }

    private fun updatePermissionStatuses() {
        val fgGranted = LocationSharingService.hasLocationPermission(this)
        val bgGranted = hasBackgroundLocationPermission()
        val grantedColor = ContextCompat.getColor(this, R.color.status_green)
        val actionColor = ContextCompat.getColor(this, R.color.app_primary)

        binding.panelSetting.tvLocationPermStatus.text = getString(
            if (fgGranted) R.string.perm_granted else R.string.perm_not_granted
        )
        binding.panelSetting.tvLocationPermStatus.setTextColor(if (fgGranted) grantedColor else actionColor)

        binding.panelSetting.tvBgLocationPermStatus.text = getString(
            if (bgGranted) R.string.perm_granted else R.string.perm_not_granted
        )
        binding.panelSetting.tvBgLocationPermStatus.setTextColor(if (bgGranted) grantedColor else actionColor)
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        AdsManager.disableAOA()
        startActivity(intent)
    }

    private fun refreshBottomAd(isPro: Boolean) {
        val state = viewModel.uiState.value
        val pickerActive = ::zoneMapPicker.isInitialized && zoneMapPicker.isActive
        val targetMode = when {
            isPro || !AdsManager.isFullAdsEnabled() -> "DISABLED"
            pickerActive && isZoneImeOpen -> "HIDDEN_PICKER_IME"
            pickerActive -> "ZONE_COLLAPSE"
            isInlineKeyboardOpen && state.isMapScreen -> "HIDDEN_MAP_IME"
            state.activeScreen == MainScreen.HOME -> "HOME_NATIVE"
            state.activeScreen == MainScreen.MAP_PEOPLE -> "LIVE_MAP_NATIVE_SMALL"
            state.activeScreen == MainScreen.MAP_CIRCLES &&
                state.connectionSubView == ConnectionSubView.ADD_MEMBER -> "ADD_MEMBER_COLLAPSE"
            state.activeScreen == MainScreen.MAP_CIRCLES -> "CONNECTION_COLLAPSE"
            else -> "DISABLED"
        }
        if (targetMode == lastAdRenderMode) return
        lastAdRenderMode = targetMode

        when (targetMode) {
            "ZONE_COLLAPSE" -> {
                binding.panelHomeHub.frHomeNativeAd.visibility = View.GONE
                binding.frAdsCollap.visibility = View.GONE
                AdsManager.showNativeCollapse(this, binding.zonePickerOverlay.frZonePickerAds, "zone_alert")
            }
            "HIDDEN_PICKER_IME" -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.frAdsCollap.visibility = View.GONE
            }
            "HIDDEN_MAP_IME" -> {
                binding.frAdsCollap.visibility = View.GONE
            }
            "HOME_NATIVE" -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.frAdsCollap.visibility = View.GONE
                AdsManager.showNativeHome(this, binding.panelHomeHub.frHomeNativeAd)
            }
            "LIVE_MAP_NATIVE_SMALL" -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.panelHomeHub.frHomeNativeAd.visibility = View.GONE
                AdsManager.showNativeHome(this, binding.frAdsCollap)
            }
            "ADD_MEMBER_COLLAPSE" -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.panelHomeHub.frHomeNativeAd.visibility = View.GONE
                AdsManager.showNativeCollapse(this, binding.frAdsCollap, "add_member")
            }
            "CONNECTION_COLLAPSE" -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.panelHomeHub.frHomeNativeAd.visibility = View.GONE
                AdsManager.showNativeCollapse(this, binding.frAdsCollap, "connection")
            }
            else -> {
                binding.zonePickerOverlay.frZonePickerAds.visibility = View.GONE
                binding.panelHomeHub.frHomeNativeAd.visibility = View.GONE
                binding.frAdsCollap.visibility = View.GONE
            }
        }
    }

    companion object {
        const val EXTRA_SHOW_WELCOME_OFFER_POPUP = "extra_show_welcome_offer_popup"
        const val EXTRA_SHORTCUT_ACTION = "extra_shortcut_action"
        const val SHORTCUT_LIVE_MAP = "live_map"
        const val SHORTCUT_JOIN_QR = "join_qr"
        const val SHORTCUT_ZONE_ALERT = "zone_alert"
        private const val MAP_LOADING_TIMEOUT_MS = 2_200L
        private const val MENU_EDIT_CIRCLE = 1
        private const val MENU_RESET_CODE = 2
        private const val MENU_DELETE_OR_LEAVE = 3
    }
}
