package com.geotrack.phonelocation.gpstracker.data.repository

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberUi
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertEvent
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertItem
import com.geotrack.phonelocation.gpstracker.data.model.ZoneTransitionType
import com.geotrack.phonelocation.gpstracker.data.model.ZoneType
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Manages Safe/Danger Zone Alert geofences and chronological Alert History.
 *
 * - Persists asynchronously via debounced `Dispatchers.IO` (never blocks the main thread).
 * - Evaluates live member positions using pure Haversine distance (works identically in unit tests & runtime).
 * - Tracks previous inside/outside presence per `(zoneId, memberUid)` to fire clean ENTER/EXIT transitions without spam.
 */
object ZoneAlertRepository {

    private const val PREF_NAME = "gpstracker_zone_alerts_prefs"
    private const val KEY_ZONES_JSON = "zones_json"
    private const val KEY_EVENTS_JSON = "events_json"
    private const val KEY_TRAFFIC_ENABLED = "traffic_layer_enabled"
    private const val MAX_HISTORY_EVENTS = 100
    private const val CHANNEL_ZONE_ALERTS = "gpstracker_zone_geofence_alerts"

    private val gson = Gson()
    private val initialized = AtomicBoolean(false)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var persistJob: Job? = null

    private val _zones = MutableStateFlow<List<ZoneAlertItem>>(emptyList())
    val zones: StateFlow<List<ZoneAlertItem>> = _zones.asStateFlow()

    private val _alertHistory = MutableStateFlow<List<ZoneAlertEvent>>(emptyList())
    val alertHistory: StateFlow<List<ZoneAlertEvent>> = _alertHistory.asStateFlow()

    private val _trafficLayerEnabled = MutableStateFlow(false)
    val trafficLayerEnabled: StateFlow<Boolean> = _trafficLayerEnabled.asStateFlow()

    // Presence map: "$zoneId|$memberUid" -> wasInside
    private val presenceState = ConcurrentHashMap<String, Boolean>()

    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (!initialized.compareAndSet(false, true)) return
        loadCache(context.applicationContext)
    }

    fun setTrafficLayerEnabled(enabled: Boolean) {
        _trafficLayerEnabled.value = enabled
        val ctx = appContext ?: return
        ioScope.launch {
            runCatching {
                prefs(ctx).edit().putBoolean(KEY_TRAFFIC_ENABLED, enabled).apply()
            }
        }
    }

    fun createZone(
        name: String,
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        type: ZoneType,
        address: String = "",
        notifyEnter: Boolean = true,
        notifyExit: Boolean = true
    ): ZoneAlertItem {
        val zone = ZoneAlertItem(
            id = "z_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = name.trim().ifBlank { if (type == ZoneType.SAFE) "Safe Zone" else "Danger Zone" },
            lat = lat,
            lng = lng,
            radiusMeters = radiusMeters.coerceIn(100, 2000),
            typeKey = type.key,
            address = address.trim(),
            notifyEnter = notifyEnter,
            notifyExit = notifyExit,
            isEnabled = true,
            createdAt = System.currentTimeMillis()
        )
        _zones.value = listOf(zone) + _zones.value
        schedulePersist()
        return zone
    }

    fun updateZone(updated: ZoneAlertItem) {
        _zones.value = _zones.value.map { if (it.id == updated.id) updated else it }
        clearPresenceForZone(updated.id)
        schedulePersist()
    }

    fun toggleZoneEnabled(zoneId: String, enabled: Boolean) {
        _zones.value = _zones.value.map {
            if (it.id == zoneId) it.copy(isEnabled = enabled) else it
        }
        if (!enabled) clearPresenceForZone(zoneId)
        schedulePersist()
    }

    fun deleteZone(zoneId: String) {
        _zones.value = _zones.value.filterNot { it.id == zoneId }
        clearPresenceForZone(zoneId)
        schedulePersist()
    }

    fun clearAlertHistory() {
        _alertHistory.value = emptyList()
        schedulePersist()
    }

    /**
     * Evaluates all located members against enabled zones.
     * On the first observation of a `(zone, member)` pair, seeds baseline presence silently
     * so opening the app does not fire false alerts; subsequent boundary crossings emit events.
     */
    fun evaluateMemberPositions(
        members: List<CircleMemberUi>,
        nowMs: Long = System.currentTimeMillis(),
        postSystemNotification: Boolean = true
    ): List<ZoneAlertEvent> {
        val activeZones = _zones.value.filter { it.isEnabled }
        if (activeZones.isEmpty() || members.isEmpty()) return emptyList()

        val triggered = mutableListOf<ZoneAlertEvent>()
        for (zone in activeZones) {
            for (member in members) {
                if (member.isLockedByDowngrade || !member.sharingEnabled) continue
                val mLat = member.lat ?: continue
                val mLng = member.lng ?: continue
                if (mLat == 0.0 && mLng == 0.0) continue

                val key = "${zone.id}|${member.uid}"
                val distMeters = haversineDistanceMeters(zone.lat, zone.lng, mLat, mLng)
                val isInside = distMeters <= zone.radiusMeters.toDouble()
                val previous = presenceState.put(key, isInside)

                if (previous == null) {
                    // Seed initial presence silently without firing a spurious alert
                    continue
                }
                if (!previous && isInside && zone.notifyEnter) {
                    triggered += ZoneAlertEvent(
                        id = "ev_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                        zoneId = zone.id,
                        zoneName = zone.name,
                        zoneTypeKey = zone.typeKey,
                        memberUid = member.uid,
                        memberName = member.displayName,
                        transitionKey = ZoneTransitionType.ENTER.key,
                        timestamp = nowMs
                    )
                } else if (previous && !isInside && zone.notifyExit) {
                    triggered += ZoneAlertEvent(
                        id = "ev_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                        zoneId = zone.id,
                        zoneName = zone.name,
                        zoneTypeKey = zone.typeKey,
                        memberUid = member.uid,
                        memberName = member.displayName,
                        transitionKey = ZoneTransitionType.EXIT.key,
                        timestamp = nowMs
                    )
                }
            }
        }

        if (triggered.isNotEmpty()) {
            _alertHistory.value = (triggered + _alertHistory.value).take(MAX_HISTORY_EVENTS)
            schedulePersist()
            if (postSystemNotification) {
                appContext?.let { ctx ->
                    triggered.forEach { postZoneNotification(ctx, it) }
                }
            }
        }
        return triggered
    }

    /** Test-only / reset helper to clear presence & memory state cleanly. */
    internal fun resetForTesting() {
        presenceState.clear()
        _zones.value = emptyList()
        _alertHistory.value = emptyList()
    }

    fun haversineDistanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusM = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2.0).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2.0).pow(2)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return earthRadiusM * c
    }

    private fun clearPresenceForZone(zoneId: String) {
        val prefix = "$zoneId|"
        presenceState.keys.filter { it.startsWith(prefix) }.forEach { presenceState.remove(it) }
    }

    private fun postZoneNotification(context: Context, event: ZoneAlertEvent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ZONE_ALERTS,
                context.getString(R.string.tool_zone_alert),
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }
        val openIntent = Intent(context, AppMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            event.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = context.getString(R.string.tool_zone_alert)
        val desc = if (event.transition == ZoneTransitionType.ENTER) {
            context.getString(R.string.zone_event_entered, event.memberName, event.zoneName)
        } else {
            context.getString(R.string.zone_event_exited, event.memberName, event.zoneName)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ZONE_ALERTS)
            .setSmallIcon(R.drawable.ic_notif_pin)
            .setColor(
                ContextCompat.getColor(
                    context,
                    if (event.zoneType == ZoneType.DANGER) R.color.status_red else R.color.status_green
                )
            )
            .setContentTitle(title)
            .setContentText(desc)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        manager.notify(event.id.hashCode(), notification)
    }

    private fun loadCache(context: Context) {
        val p = prefs(context)
        _trafficLayerEnabled.value = p.getBoolean(KEY_TRAFFIC_ENABLED, false)
        p.getString(KEY_ZONES_JSON, null)?.let { json ->
            runCatching {
                val type = object : TypeToken<List<ZoneAlertItem>>() {}.type
                val list: List<ZoneAlertItem> = gson.fromJson(json, type) ?: emptyList()
                _zones.value = list
            }
        }
        p.getString(KEY_EVENTS_JSON, null)?.let { json ->
            runCatching {
                val type = object : TypeToken<List<ZoneAlertEvent>>() {}.type
                val list: List<ZoneAlertEvent> = gson.fromJson(json, type) ?: emptyList()
                _alertHistory.value = list
            }
        }
    }

    private fun schedulePersist() {
        val ctx = appContext ?: return
        val zonesSnap = _zones.value
        val eventsSnap = _alertHistory.value
        persistJob?.cancel()
        persistJob = ioScope.launch {
            delay(120L)
            runCatching {
                prefs(ctx).edit()
                    .putString(KEY_ZONES_JSON, gson.toJson(zonesSnap))
                    .putString(KEY_EVENTS_JSON, gson.toJson(eventsSnap))
                    .apply()
            }
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }
}
