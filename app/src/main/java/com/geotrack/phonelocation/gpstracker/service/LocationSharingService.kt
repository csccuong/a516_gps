package com.geotrack.phonelocation.gpstracker.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.data.repository.CircleRepository
import com.geotrack.phonelocation.gpstracker.domain.FeatureGate
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Android 14-17 (targetSdk 37) compliant Foreground Location Service.
 *
 * Enforces Function List rules:
 * - PRO user OR Free member inside a PRO-owned Circle -> 24/7 continuous background sharing.
 * - All-Free group -> active for 3-hour session; stops automatically on expiry and posts a reminder notification.
 * - Mutual Consent -> ongoing notification always includes a one-tap "Pause Sharing" action.
 */
class LocationSharingService : Service() {

    private lateinit var fusedClient: FusedLocationProviderClient
    private val mainHandler = Handler(Looper.getMainLooper())
    private var locationCallback: LocationCallback? = null

    private val sessionCheckRunnable = object : Runnable {
        override fun run() {
            val user = CircleRepository.currentUser.value
            val mode = FeatureGate.resolveSharingMode(
                sharingEnabled = user.sharingEnabled,
                isPro = SubscriptionManager.isPro,
                userCircles = CircleRepository.circles.value,
                sessionEndAt = user.sharingSessionEndAt,
                userUid = user.uid
            )
            when (mode) {
                FeatureGate.SharingMode.PAUSED_BY_USER -> {
                    stopSelf()
                }
                FeatureGate.SharingMode.FREE_SESSION_EXPIRED -> {
                    postSessionExpiredNotification()
                    stopSelf()
                }
                FeatureGate.SharingMode.UNLIMITED_24_7,
                FeatureGate.SharingMode.FREE_SESSION_ACTIVE -> {
                    updateOngoingNotification(mode)
                    mainHandler.postDelayed(this, SESSION_POLL_INTERVAL_MS)
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_SHARING -> {
                CircleRepository.setSharingEnabled(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (!hasLocationPermission(this)) {
            Log.w(TAG, "Missing location permission; stopping LocationSharingService")
            stopSelf()
            return START_NOT_STICKY
        }

        CircleRepository.initialize(applicationContext)
        val user = CircleRepository.currentUser.value
        val mode = FeatureGate.resolveSharingMode(
            sharingEnabled = user.sharingEnabled,
            isPro = SubscriptionManager.isPro,
            userCircles = CircleRepository.circles.value,
            sessionEndAt = user.sharingSessionEndAt,
            userUid = user.uid
        )

        if (mode == FeatureGate.SharingMode.PAUSED_BY_USER ||
            mode == FeatureGate.SharingMode.FREE_SESSION_EXPIRED
        ) {
            if (mode == FeatureGate.SharingMode.FREE_SESSION_EXPIRED) {
                postSessionExpiredNotification()
            }
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildOngoingNotification(mode)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID_ONGOING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID_ONGOING, notification)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot start foreground location service", e)
            stopSelf()
            return START_NOT_STICKY
        }

        startLocationUpdates(mode == FeatureGate.SharingMode.UNLIMITED_24_7)
        mainHandler.removeCallbacks(sessionCheckRunnable)
        mainHandler.postDelayed(sessionCheckRunnable, SESSION_POLL_INTERVAL_MS)

        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(isUnlimited247: Boolean) {
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }

        val intervalMs = if (isUnlimited247) 15_000L else 30_000L
        val minDistanceMeters = if (isUnlimited247) 20f else 45f

        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .setMinUpdateDistanceMeters(minDistanceMeters)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                CircleRepository.publishMyLocation(loc.latitude, loc.longitude)
            }
        }
        locationCallback = callback
        fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(sessionCheckRunnable)
        locationCallback?.let {
            runCatching { fusedClient.removeLocationUpdates(it) }
        }
        locationCallback = null
        super.onDestroy()
    }

    private fun updateOngoingNotification(mode: FeatureGate.SharingMode) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(mode))
    }

    private fun buildOngoingNotification(mode: FeatureGate.SharingMode): Notification {
        val openAppIntent = Intent(this, AppMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, LocationSharingService::class.java).apply {
            action = ACTION_PAUSE_SHARING
        }
        val pausePending = PendingIntent.getService(
            this,
            101,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (mode == FeatureGate.SharingMode.UNLIMITED_24_7) {
            getString(R.string.notif_sharing_24_7_desc)
        } else {
            val remainingMin = ((CircleRepository.currentUser.value.sharingSessionEndAt - System.currentTimeMillis()) / 60_000L)
                .coerceAtLeast(1L)
            getString(R.string.notif_sharing_session_desc, remainingMin)
        }

        return NotificationCompat.Builder(this, CHANNEL_SHARING)
            .setSmallIcon(R.drawable.ic_notif_pin)
            .setColor(ContextCompat.getColor(this, R.color.app_primary))
            .setContentTitle(getString(R.string.notif_sharing_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.notif_action_pause_sharing), pausePending)
            .build()
    }

    private fun postSessionExpiredNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openAppIntent = Intent(this, AppMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SESSION_EXPIRED_PROMPT, true)
        }
        val openPending = PendingIntent.getActivity(
            this,
            102,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notif_pin)
            .setColor(ContextCompat.getColor(this, R.color.app_primary))
            .setContentTitle(getString(R.string.notif_session_expired_title))
            .setContentText(getString(R.string.notif_session_expired_desc))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPending)
            .build()

        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID_SESSION_EXPIRED, notification)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val ongoingChannel = NotificationChannel(
                CHANNEL_SHARING,
                getString(R.string.notif_channel_sharing),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(ongoingChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    companion object {
        private const val TAG = "LocationSharingService"
        private const val CHANNEL_SHARING = "gpstracker_location_sharing"
        private const val CHANNEL_ALERTS = "gpstracker_session_alerts"
        private const val NOTIFICATION_ID_ONGOING = 51601
        private const val NOTIFICATION_ID_SESSION_EXPIRED = 51602
        private const val SESSION_POLL_INTERVAL_MS = 60_000L

        const val ACTION_START = "com.geotrack.phonelocation.gpstracker.action.START_SHARING"
        const val ACTION_STOP = "com.geotrack.phonelocation.gpstracker.action.STOP_SHARING"
        const val ACTION_PAUSE_SHARING = "com.geotrack.phonelocation.gpstracker.action.PAUSE_SHARING"
        const val EXTRA_SESSION_EXPIRED_PROMPT = "extra_session_expired_prompt"

        fun hasLocationPermission(context: Context): Boolean {
            val fine = ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        fun syncServiceState(context: Context) {
            val user = CircleRepository.currentUser.value
            val mode = FeatureGate.resolveSharingMode(
                sharingEnabled = user.sharingEnabled,
                isPro = SubscriptionManager.isPro,
                userCircles = CircleRepository.circles.value,
                sessionEndAt = user.sharingSessionEndAt,
                userUid = user.uid
            )
            val shouldRun = hasLocationPermission(context) &&
                (mode == FeatureGate.SharingMode.UNLIMITED_24_7 || mode == FeatureGate.SharingMode.FREE_SESSION_ACTIVE)

            if (shouldRun) {
                val intent = Intent(context, LocationSharingService::class.java).apply {
                    action = ACTION_START
                }
                runCatching {
                    ContextCompat.startForegroundService(context, intent)
                }.onFailure {
                    Log.w(TAG, "Unable to start foreground service right now", it)
                }
            } else {
                val stopIntent = Intent(context, LocationSharingService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching { context.stopService(stopIntent) }
            }
        }
    }
}
