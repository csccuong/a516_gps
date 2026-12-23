package com.geotrack.phonelocation.gpstracker.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberUi
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import java.util.concurrent.ConcurrentHashMap

/**
 * Local retention notifications for:
 * 1. Low battery alerts when a circle member's battery drops to <= 20% (with 25% reset hysteresis).
 * 2. New member alerts when someone joins one of the user's circles.
 */
object RetentionNotifier {

    const val CHANNEL_SOCIAL_ALERTS = "gpstracker_social_alerts"
    const val LOW_BATTERY_THRESHOLD = 20
    const val RESET_BATTERY_THRESHOLD = 25

    private val lowBatteryAlerted = ConcurrentHashMap<String, Boolean>()
    private val knownCircleMembers = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var membersSeeded: Boolean = false

    fun evaluateLowBattery(context: Context, members: List<CircleMemberUi>) {
        members.forEach { member ->
            if (member.isSelf || member.isLockedByDowngrade) return@forEach
            val level = member.batteryLevel
            if (level !in 1..100) return@forEach

            val uid = member.uid
            val alreadyAlerted = lowBatteryAlerted[uid]
            if (alreadyAlerted == null) {
                // Seed initial state silently on first observation
                lowBatteryAlerted[uid] = level <= LOW_BATTERY_THRESHOLD && !member.isCharging
                return@forEach
            }

            if (member.isCharging || level >= RESET_BATTERY_THRESHOLD) {
                lowBatteryAlerted[uid] = false
                return@forEach
            }

            if (!alreadyAlerted && level <= LOW_BATTERY_THRESHOLD) {
                lowBatteryAlerted[uid] = true
                postNotification(
                    context = context,
                    notificationId = ("low_bat_$uid").hashCode(),
                    title = context.getString(R.string.notif_low_battery_title, member.displayName),
                    message = context.getString(R.string.notif_low_battery_desc, member.displayName, level),
                    colorRes = R.color.status_red,
                    shortcutAction = AppMainActivity.SHORTCUT_LIVE_MAP
                )
            }
        }
    }

    fun evaluateNewMembers(
        context: Context,
        circles: List<CircleGroup>,
        selfUid: String,
        membersByUid: Map<String, CircleMemberUi>
    ) {
        if (circles.isEmpty()) return

        if (!membersSeeded) {
            circles.forEach { circle ->
                circle.members.keys.forEach { uid ->
                    knownCircleMembers.add("${circle.id}|$uid")
                }
            }
            membersSeeded = true
            return
        }

        circles.forEach { circle ->
            circle.members.keys.forEach { uid ->
                val key = "${circle.id}|$uid"
                if (knownCircleMembers.add(key) && uid != selfUid) {
                    val memberName = membersByUid[uid]?.displayName
                        ?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.notif_new_member_fallback)
                    postNotification(
                        context = context,
                        notificationId = ("new_member_$key").hashCode(),
                        title = context.getString(R.string.notif_new_member_title),
                        message = context.getString(R.string.notif_new_member_desc, memberName, circle.name),
                        colorRes = R.color.app_primary,
                        shortcutAction = AppMainActivity.SHORTCUT_LIVE_MAP
                    )
                }
            }
        }
    }

    private fun postNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        colorRes: Int,
        shortcutAction: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_SOCIAL_ALERTS,
                context.getString(R.string.notif_channel_social),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }
        val openIntent = Intent(context, AppMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AppMainActivity.EXTRA_SHORTCUT_ACTION, shortcutAction)
        }
        val pending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SOCIAL_ALERTS)
            .setSmallIcon(R.drawable.ic_notif_pin)
            .setColor(ContextCompat.getColor(context, colorRes))
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pending)
            .build()
        manager.notify(notificationId, notification)
    }
}
