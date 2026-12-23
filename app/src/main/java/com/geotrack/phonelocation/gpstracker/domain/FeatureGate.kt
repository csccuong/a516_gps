package com.geotrack.phonelocation.gpstracker.domain

import android.content.Context
import android.content.SharedPreferences
import com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs
import com.geotrack.phonelocation.gpstracker.data.model.AppFeatureConfig
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.google.android.gms.maps.GoogleMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centralized Free vs PRO feature gating engine implementing all Function List rules & edge cases,
 * backed dynamically by the Remote Config JSON object (`app_config`).
 */
object FeatureGate {

    private const val PREF_NAME = "gpstracker_feature_gate_prefs"
    private const val KEY_REFRESH_DAY = "refresh_day"
    private const val KEY_REFRESH_COUNT = "refresh_count"
    private const val KEY_LOCATE_DAY = "locate_day"
    private const val KEY_LOCATE_COUNT = "locate_count"

    // Default fallback constants (runtime limits read live from RemoteConfigs.featureConfig())
    const val FREE_MAX_CIRCLES = AppFeatureConfig.DEFAULT_MAX_CIRCLES
    const val FREE_MAX_MEMBERS_PER_CIRCLE = AppFeatureConfig.DEFAULT_MAX_MEMBERS_PER_CIRCLE
    const val FREE_MANUAL_REFRESH_PER_DAY = AppFeatureConfig.DEFAULT_MANUAL_REFRESH_PER_DAY
    const val FREE_QUICK_LOCATE_PER_DAY = AppFeatureConfig.DEFAULT_QUICK_LOCATE_PER_DAY
    const val FREE_AUTO_SYNC_INTERVAL_MS = AppFeatureConfig.DEFAULT_AUTO_SYNC_INTERVAL_MINUTES * 60_000L
    const val FREE_SHARING_SESSION_DURATION_MS = AppFeatureConfig.DEFAULT_SHARING_SESSION_HOURS * 3_600_000L

    fun currentConfig(): AppFeatureConfig = RemoteConfigs.featureConfig()

    val freeMaxCircles: Int get() = currentConfig().maxCircles
    val freeMaxMembersPerCircle: Int get() = currentConfig().maxMembersPerCircle
    val freeManualRefreshPerDay: Int get() = currentConfig().manualRefreshPerDay
    val freeQuickLocatePerDay: Int get() = currentConfig().quickLocatePerDay
    val freeAutoSyncIntervalMinutes: Int get() = currentConfig().autoSyncIntervalMinutes
    val freeAutoSyncIntervalMs: Long get() = currentConfig().autoSyncIntervalMs
    val freeSharingSessionHours: Int get() = currentConfig().sharingSessionHours
    val freeSharingSessionDurationMs: Long get() = currentConfig().sharingSessionDurationMs

    enum class CircleActionResult {
        ALLOWED,
        BLOCKED_PAYWALL
    }

    enum class JoinCircleCheckResult {
        ALLOWED,
        ALREADY_MEMBER,
        JOINER_AT_FREE_CIRCLE_LIMIT, // Free user already at circle limit -> show Upgrade or Leave Old popup
        CIRCLE_FULL_FREE_LIMIT       // Free owner's circle already at member limit -> show limit error
    }

    enum class SharingMode {
        PAUSED_BY_USER,      // Mutual Consent: user explicitly paused sharing
        UNLIMITED_24_7,      // User is PRO OR belongs to a circle owned by a PRO user
        FREE_SESSION_ACTIVE, // All-Free group with active Free session
        FREE_SESSION_EXPIRED // All-Free group whose Free session ended
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    private fun todayKey(): String {
        return SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    }

    // -------------------------------------------------------------------------
    // 1. Circle Limits & Downgrade Locking
    // -------------------------------------------------------------------------

    fun canCreateOrJoinCircle(
        userCircles: List<CircleGroup>,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): CircleActionResult {
        if (isPro) return CircleActionResult.ALLOWED
        return if (userCircles.size < config.maxCircles) {
            CircleActionResult.ALLOWED
        } else {
            CircleActionResult.BLOCKED_PAYWALL
        }
    }

    /**
     * When a PRO user downgrades to Free while owning/joining more than `config.maxCircles`,
     * only the earliest `config.maxCircles` remain active; additional circles become Locked
     * (dimmed, tap -> Paywall, data preserved).
     */
    fun resolveUnlockedCircleIdsForFree(
        userCircles: List<CircleGroup>,
        config: AppFeatureConfig = currentConfig()
    ): Set<String> {
        if (userCircles.isEmpty()) return emptySet()
        return userCircles
            .sortedWith(compareBy<CircleGroup> { it.createdAt }.thenBy { it.id })
            .take(config.maxCircles)
            .map { it.id }
            .toSet()
    }

    fun resolveUnlockedCircleIdForFree(
        userCircles: List<CircleGroup>,
        config: AppFeatureConfig = currentConfig()
    ): String? {
        return resolveUnlockedCircleIdsForFree(userCircles, config).firstOrNull()
    }

    fun isCircleLocked(
        circle: CircleGroup,
        allUserCircles: List<CircleGroup>,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (isPro) return false
        if (allUserCircles.size <= config.maxCircles) return false
        return circle.id !in resolveUnlockedCircleIdsForFree(allUserCircles, config)
    }

    // -------------------------------------------------------------------------
    // 2. Real-Time Tracking: Map Types, Throttled Sync, Manual Refresh
    // -------------------------------------------------------------------------

    fun canUseMapType(
        googleMapType: Int,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (isPro || !config.lockPremiumMapTypes) return true
        return googleMapType == GoogleMap.MAP_TYPE_NORMAL
    }

    fun getRemainingManualRefreshesToday(
        context: Context,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Int {
        if (isPro) return Int.MAX_VALUE
        val p = prefs(context)
        val today = todayKey()
        val savedDay = p.getString(KEY_REFRESH_DAY, "")
        val used = if (savedDay == today) p.getInt(KEY_REFRESH_COUNT, 0) else 0
        return (config.manualRefreshPerDay - used).coerceAtLeast(0)
    }

    fun consumeManualRefresh(
        context: Context,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (isPro) return true
        val p = prefs(context)
        val today = todayKey()
        val savedDay = p.getString(KEY_REFRESH_DAY, "")
        val used = if (savedDay == today) p.getInt(KEY_REFRESH_COUNT, 0) else 0
        if (used >= config.manualRefreshPerDay) return false
        p.edit()
            .putString(KEY_REFRESH_DAY, today)
            .putInt(KEY_REFRESH_COUNT, used + 1)
            .apply()
        return true
    }

    // -------------------------------------------------------------------------
    // 3. Invite & Member Limits (Evaluated by Circle Owner's PRO status!)
    // -------------------------------------------------------------------------

    fun canOwnerAddMember(
        circle: CircleGroup,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (circle.ownerIsPro) return true
        return circle.members.size < config.maxMembersPerCircle
    }

    fun checkCanJoinCircle(
        targetCircle: CircleGroup,
        joinerUid: String,
        joinerCircles: List<CircleGroup>,
        joinerIsPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): JoinCircleCheckResult {
        if (targetCircle.members.containsKey(joinerUid)) {
            return JoinCircleCheckResult.ALREADY_MEMBER
        }
        // Check target circle capacity first so a user trying to enter a full Free circle
        // always receives the accurate "circle full" message instead of leaving their old circle.
        if (!targetCircle.ownerIsPro && targetCircle.members.size >= config.maxMembersPerCircle) {
            return JoinCircleCheckResult.CIRCLE_FULL_FREE_LIMIT
        }
        if (!joinerIsPro && joinerCircles.size >= config.maxCircles) {
            return JoinCircleCheckResult.JOINER_AT_FREE_CIRCLE_LIMIT
        }
        return JoinCircleCheckResult.ALLOWED
    }

    /**
     * When a PRO Circle Owner downgrades to Free while the circle exceeds `config.maxMembersPerCircle`,
     * only the Owner + the earliest `(maxMembersPerCircle - 1)` members stay visible;
     * excess members are hidden/blurred with a PRO lock on the Owner's screen.
     */
    fun isMemberLockedByOwnerDowngrade(
        circle: CircleGroup,
        memberUid: String,
        viewerUid: String,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (circle.ownerIsPro) return false
        if (circle.members.size <= config.maxMembersPerCircle) return false
        if (viewerUid != circle.ownerUid) return false
        if (memberUid == circle.ownerUid) return false

        val unlockedNonOwnerCount = (config.maxMembersPerCircle - 1).coerceAtLeast(1)
        val unlockedNonOwnerUids = circle.members.values
            .filter { it.uid != circle.ownerUid }
            .sortedWith(compareBy({ it.joinedAt }, { it.uid }))
            .take(unlockedNonOwnerCount)
            .map { it.uid }
            .toSet()

        return memberUid !in unlockedNonOwnerUids
    }

    // -------------------------------------------------------------------------
    // 4. Quick Member Lookup (Search bar + Quick Locate daily quota)
    // -------------------------------------------------------------------------

    fun canUseMemberSearch(
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Boolean = isPro || !config.lockMemberSearch

    fun getRemainingQuickLocatesToday(
        context: Context,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Int {
        if (isPro) return Int.MAX_VALUE
        val p = prefs(context)
        val today = todayKey()
        val savedDay = p.getString(KEY_LOCATE_DAY, "")
        val used = if (savedDay == today) p.getInt(KEY_LOCATE_COUNT, 0) else 0
        return (config.quickLocatePerDay - used).coerceAtLeast(0)
    }

    fun consumeQuickLocate(
        context: Context,
        isPro: Boolean,
        config: AppFeatureConfig = currentConfig()
    ): Boolean {
        if (isPro) return true
        val p = prefs(context)
        val today = todayKey()
        val savedDay = p.getString(KEY_LOCATE_DAY, "")
        val used = if (savedDay == today) p.getInt(KEY_LOCATE_COUNT, 0) else 0
        if (used >= config.quickLocatePerDay) return false
        p.edit()
            .putString(KEY_LOCATE_DAY, today)
            .putInt(KEY_LOCATE_COUNT, used + 1)
            .apply()
        return true
    }

    // -------------------------------------------------------------------------
    // 5. Unlimited 24/7 Sharing vs Free Session & Mutual Consent
    // -------------------------------------------------------------------------

    fun isSharingInAnyCircle(userCircles: List<CircleGroup>, userUid: String): Boolean {
        if (userCircles.isEmpty() || userUid.isBlank()) return true
        return userCircles.any { it.isMemberSharing(userUid) }
    }

    fun hasProCircleSponsor(userCircles: List<CircleGroup>, userUid: String = ""): Boolean {
        return userCircles.any { circle ->
            circle.ownerIsPro && (userUid.isBlank() || circle.isMemberSharing(userUid))
        }
    }

    fun resolveSharingMode(
        sharingEnabled: Boolean,
        isPro: Boolean,
        userCircles: List<CircleGroup>,
        sessionEndAt: Long,
        nowMs: Long = System.currentTimeMillis(),
        userUid: String = ""
    ): SharingMode {
        if (!sharingEnabled) return SharingMode.PAUSED_BY_USER
        if (!isSharingInAnyCircle(userCircles, userUid)) return SharingMode.PAUSED_BY_USER
        if (isPro || hasProCircleSponsor(userCircles, userUid)) {
            return SharingMode.UNLIMITED_24_7
        }
        return if (sessionEndAt > nowMs) {
            SharingMode.FREE_SESSION_ACTIVE
        } else {
            SharingMode.FREE_SESSION_EXPIRED
        }
    }
}
