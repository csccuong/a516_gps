package com.geotrack.phonelocation.gpstracker.data.repository

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.location.Geocoder
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberRecord
import com.geotrack.phonelocation.gpstracker.data.model.CircleType
import com.geotrack.phonelocation.gpstracker.data.model.UserProfile
import com.geotrack.phonelocation.gpstracker.domain.FeatureGate
import com.geotrack.phonelocation.gpstracker.service.LocationSharingService
import com.geotrack.phonelocation.gpstracker.util.AvatarUtils
import com.geotrack.phonelocation.gpstracker.util.QrCodeUtils
import com.geotrack.phonelocation.gpstracker.util.UserUidUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

sealed class JoinCircleOutcome {
    data class Success(val circle: CircleGroup) : JoinCircleOutcome()
    data object InvalidCode : JoinCircleOutcome()
    data object AlreadyMember : JoinCircleOutcome()
    data class JoinerAtFreeLimit(val targetCircle: CircleGroup) : JoinCircleOutcome()
    data object CircleFullFreeLimit : JoinCircleOutcome()
    data class Error(val message: String) : JoinCircleOutcome()
}

data class QrInvitePreview(
    val inviteCode: String,
    val circle: CircleGroup,
    val ownerProfile: UserProfile,
    val ownerSharingEnabled: Boolean,
    val displayAddress: String,
    val joinCheck: FeatureGate.JoinCircleCheckResult
) {
    val ownerUid: String get() = ownerProfile.uid
    val ownerName: String get() = ownerProfile.displayName.ifBlank { circle.name }
    val ownerAvatar: String get() = ownerProfile.avatar.ifBlank { AvatarUtils.AVATAR_DEFAULT }
    val ownerLat: Double? get() = if (ownerSharingEnabled) ownerProfile.lat else null
    val ownerLng: Double? get() = if (ownerSharingEnabled) ownerProfile.lng else null
    val hasVisibleLocation: Boolean
        get() = ownerSharingEnabled &&
            ownerProfile.hasValidLocation()
}

sealed class QrPreviewOutcome {
    data class Ready(val preview: QrInvitePreview) : QrPreviewOutcome()
    data object InvalidCode : QrPreviewOutcome()
    data object AlreadyMember : QrPreviewOutcome()
    data object CircleFullFreeLimit : QrPreviewOutcome()
    data class Error(val message: String) : QrPreviewOutcome()
}

/**
 * Single source of truth for user identity, profiles, Connection Circles, and real-time location sync.
 *
 * Schema:
 * - `users/{uid}` -> displayName, avatar, lat (Double), lng (Double), address, updatedAt, sharingEnabled, sharingSessionEndAt, isPro, circles/{circleId}: true
 * - `circles/{circleId}` -> id, name, type, ownerUid, ownerIsPro, inviteCode, createdAt, lastInteractedAt, members/{uid}: { uid, role, joinedAt }
 * - `inviteCodes/{code}` -> { circleId }
 *
 * Mirrors state locally in SharedPreferences so the app remains instant and resilient offline or
 * before Firebase Console Realtime DB rules are finalized.
 */
object CircleRepository {

    private const val TAG = "CircleRepository"
    private const val PREF_NAME = "gpstracker_circle_repo_cache"
    private const val KEY_MY_PROFILE = "my_profile_json"
    private const val KEY_CIRCLES = "circles_json"
    private const val KEY_MEMBER_PROFILES = "member_profiles_json"
    private const val KEY_INVITE_INDEX = "invite_index_json"
    private const val KEY_MEMBER_ALIASES = "member_aliases_json"
    private const val KEY_LAST_FREE_SYNC_MS = "last_free_sync_ms"

    private const val GEOCODE_MIN_DISTANCE_METERS = 60f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()

    private var appContext: Context? = null
    @Volatile
    private var initialized = false

    private val _currentUser = MutableStateFlow(UserProfile())
    val currentUser: StateFlow<UserProfile> = _currentUser.asStateFlow()

    private val _circles = MutableStateFlow<List<CircleGroup>>(emptyList())
    val circles: StateFlow<List<CircleGroup>> = _circles.asStateFlow()

    // Live Firebase profiles for all circle members (unthrottled)
    private val _liveMemberProfiles = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    val liveMemberProfiles: StateFlow<Map<String, UserProfile>> = _liveMemberProfiles.asStateFlow()

    // Snapshot displayed to Free viewers (throttled to 15-min intervals unless manually refreshed)
    private val _displayedMemberProfiles = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    val displayedMemberProfiles: StateFlow<Map<String, UserProfile>> = _displayedMemberProfiles.asStateFlow()

    private val _lastMemberSyncAtMs = MutableStateFlow(0L)
    val lastMemberSyncAtMs: StateFlow<Long> = _lastMemberSyncAtMs.asStateFlow()

    // Local custom nicknames set by the viewer for any circle member (uid -> nickname)
    private val _memberAliases = MutableStateFlow<Map<String, String>>(emptyMap())
    val memberAliases: StateFlow<Map<String, String>> = _memberAliases.asStateFlow()

    // Brief initial Firebase hydration indicator (auto-expires after 2.5s hard timeout)
    private val _isInitialSyncing = MutableStateFlow(false)
    val isInitialSyncing: StateFlow<Boolean> = _isInitialSyncing.asStateFlow()

    @Volatile
    private var persistJob: Job? = null

    // Active Firebase listeners tracked cleanly to prevent duplicate subscriptions / leaks
    private var myUserCirclesListener: Pair<DatabaseReference, ValueEventListener>? = null
    private val circleListeners = ConcurrentHashMap<String, Pair<DatabaseReference, ValueEventListener>>()
    private val memberListeners = ConcurrentHashMap<String, Pair<DatabaseReference, ValueEventListener>>()

    private var lastGeocodedLat: Double = Double.NaN
    private var lastGeocodedLng: Double = Double.NaN
    private var lastGeocodedAddress: String = ""

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val ctx = context.applicationContext
        appContext = ctx
        UserUidUtils.init(ctx)

        restoreLocalCache(ctx)
        if (_circles.value.isEmpty()) {
            _isInitialSyncing.value = true
            scope.launch {
                delay(INITIAL_SYNC_TIMEOUT_MS)
                _isInitialSyncing.value = false
            }
        }

        SubscriptionManager.addProStatusChangeListener { isPro ->
            syncProStatusToBackend(isPro)
            if (isPro) {
                // Immediately unlock live member coordinates when upgraded to PRO
                _displayedMemberProfiles.value = _liveMemberProfiles.value
                _lastMemberSyncAtMs.value = System.currentTimeMillis()
            }
            LocationSharingService.syncServiceState(ctx)
        }

        authenticateAndAttach(ctx)
    }

    /**
     * Called when internet connectivity is restored so Firebase Auth, listeners,
     * pending profile updates, and member locations resync smoothly.
     */
    fun onNetworkRestored() {
        val ctx = appContext ?: return
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
        if (auth != null && auth.currentUser == null) {
            authenticateAndAttach(ctx)
        } else {
            val profile = _currentUser.value
            if (profile.uid.isNotBlank()) {
                pushProfileToFirebase(profile)
                if (myUserCirclesListener == null) {
                    attachMyUserListener(profile.uid)
                }
                syncCircleListeners(_circles.value.map { it.id }.toSet())
            }
            syncDisplayedMemberProfilesIfAllowed(force = false)
        }
    }

    private fun authenticateAndAttach(context: Context) {
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
        val existingFirebaseUid = auth?.currentUser?.uid
        val storedUid = UserUidUtils.getUserUuid(context)

        when {
            !existingFirebaseUid.isNullOrBlank() -> {
                onUidReady(context, existingFirebaseUid)
            }
            auth != null -> {
                auth.signInAnonymously()
                    .addOnSuccessListener { result ->
                        val uid = result.user?.uid
                        if (!uid.isNullOrBlank()) {
                            onUidReady(context, uid)
                        } else {
                            onUidReady(context, ensureLocalUid(context, storedUid))
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "Anonymous auth unavailable, using local UID fallback", e)
                        onUidReady(context, ensureLocalUid(context, storedUid))
                    }
            }
            else -> {
                onUidReady(context, ensureLocalUid(context, storedUid))
            }
        }
    }

    private fun ensureLocalUid(context: Context, existing: String): String {
        if (existing.isNotBlank()) return existing
        return UserUidUtils.generateUserUuid(context)
    }

    private fun onUidReady(context: Context, uid: String) {
        UserUidUtils.updateUserUuid(context, uid)
        val current = _currentUser.value
        val now = System.currentTimeMillis()
        val defaultName = current.displayName.ifBlank { "User ${Build.MODEL}" }
        val isPro = SubscriptionManager.isPro
        val initialSessionEnd = if (current.sharingSessionEndAt > now) {
            current.sharingSessionEndAt
        } else {
            now + FeatureGate.freeSharingSessionDurationMs
        }

        val updatedProfile = current.copy(
            uid = uid,
            displayName = defaultName,
            avatar = current.avatar.ifBlank { "avatar_default" },
            isPro = isPro,
            sharingSessionEndAt = initialSessionEnd
        )
        _currentUser.value = updatedProfile
        persistLocalCache()

        pushProfileToFirebase(updatedProfile)
        attachMyUserListener(uid)
    }

    private fun dbRoot(): DatabaseReference? {
        return runCatching { FirebaseDatabase.getInstance().reference }.getOrNull()
    }

    private fun pushProfileToFirebase(profile: UserProfile) {
        val root = dbRoot() ?: return
        if (profile.uid.isBlank()) return
        val map = hashMapOf<String, Any>(
            "uid" to profile.uid,
            "displayName" to profile.displayName,
            "username" to profile.displayName,
            "model" to Build.MODEL,
            "avatar" to profile.avatar,
            "address" to profile.address,
            "updatedAt" to profile.updatedAt,
            "sharingEnabled" to profile.sharingEnabled,
            "share" to if (profile.sharingEnabled) "ON" else "OFF",
            "sharingSessionEndAt" to profile.sharingSessionEndAt,
            "isPro" to profile.isPro
        )
        profile.lat?.let { map["lat"] = it; map["latitudes"] = it.toString() }
        profile.lng?.let { map["lng"] = it; map["longitudes"] = it.toString() }
        runCatching {
            root.child("users").child(profile.uid).updateChildren(map)
        }
    }

    private fun attachMyUserListener(uid: String) {
        val root = dbRoot() ?: return
        myUserCirclesListener?.let { (ref, listener) -> ref.removeEventListener(listener) }

        val userRef = root.child("users").child(uid)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                _isInitialSyncing.value = false
                if (!snapshot.exists()) return
                val remoteProfile = parseUserProfile(uid, snapshot)
                val local = _currentUser.value
                _currentUser.value = local.copy(
                    displayName = remoteProfile.displayName.ifBlank { local.displayName },
                    avatar = remoteProfile.avatar.ifBlank { local.avatar },
                    sharingEnabled = if (snapshot.hasChild("sharingEnabled")) remoteProfile.sharingEnabled else local.sharingEnabled,
                    sharingSessionEndAt = maxOf(remoteProfile.sharingSessionEndAt, local.sharingSessionEndAt),
                    lat = remoteProfile.lat ?: local.lat,
                    lng = remoteProfile.lng ?: local.lng,
                    address = remoteProfile.address.ifBlank { local.address },
                    updatedAt = maxOf(remoteProfile.updatedAt, local.updatedAt),
                    isPro = SubscriptionManager.isPro
                )

                val remoteCircleIds = mutableSetOf<String>()
                snapshot.child("circles").children.forEach { child ->
                    val cid = child.key
                    if (!cid.isNullOrBlank() && child.getValue(Boolean::class.java) != false) {
                        remoteCircleIds.add(cid)
                    }
                }
                if (remoteCircleIds.isNotEmpty() || snapshot.hasChild("circles")) {
                    syncCircleListeners(remoteCircleIds)
                }
                persistLocalCache()
            }

            override fun onCancelled(error: DatabaseError) {
                _isInitialSyncing.value = false
                Log.w(TAG, "User listener cancelled: ${error.message}")
            }
        }
        userRef.addValueEventListener(listener)
        myUserCirclesListener = userRef to listener
    }

    private fun syncCircleListeners(targetCircleIds: Set<String>) {
        val root = dbRoot() ?: return

        // Remove stale listeners
        val staleIds = circleListeners.keys.filterNot { targetCircleIds.contains(it) }
        staleIds.forEach { cid ->
            circleListeners.remove(cid)?.let { (ref, l) -> ref.removeEventListener(l) }
        }
        if (staleIds.isNotEmpty()) {
            _circles.value = _circles.value.filter { targetCircleIds.contains(it.id) }
            reconcileMemberListeners()
        }

        // Attach missing circle listeners
        targetCircleIds.forEach { cid ->
            if (!circleListeners.containsKey(cid)) {
                val ref = root.child("circles").child(cid)
                val listener = object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (!snapshot.exists()) {
                            _circles.value = _circles.value.filterNot { it.id == cid }
                            reconcileMemberListeners()
                            persistLocalCache()
                            return
                        }
                        val group = parseCircleGroup(cid, snapshot)
                        val myUid = _currentUser.value.uid
                        if (myUid.isNotBlank() && !group.members.containsKey(myUid)) {
                            // Removed from circle by owner
                            _circles.value = _circles.value.filterNot { it.id == cid }
                            root.child("users").child(myUid).child("circles").child(cid).removeValue()
                        } else {
                            upsertCircleInMemory(group)
                        }
                        reconcileMemberListeners()
                        persistLocalCache()
                    }

                    override fun onCancelled(error: DatabaseError) {
                        Log.w(TAG, "Circle $cid listener cancelled: ${error.message}")
                    }
                }
                ref.addValueEventListener(listener)
                circleListeners[cid] = ref to listener
            }
        }
    }

    private fun reconcileMemberListeners() {
        val root = dbRoot() ?: return
        val myUid = _currentUser.value.uid
        val neededUids = _circles.value
            .flatMap { it.members.keys }
            .filter { it.isNotBlank() && it != myUid }
            .toSet()

        val staleUids = memberListeners.keys.filterNot { neededUids.contains(it) }
        staleUids.forEach { uid ->
            memberListeners.remove(uid)?.let { (ref, l) -> ref.removeEventListener(l) }
        }

        neededUids.forEach { uid ->
            if (!memberListeners.containsKey(uid)) {
                val ref = root.child("users").child(uid)
                val listener = object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (!snapshot.exists()) return
                        val profile = parseUserProfile(uid, snapshot)
                        val updatedLive = _liveMemberProfiles.value.toMutableMap()
                        updatedLive[uid] = profile
                        _liveMemberProfiles.value = updatedLive

                        syncDisplayedMemberProfilesIfAllowed(force = false)
                        // Always propagate profile metadata (avatar photo & name) even during Free 15-min location throttle
                        val displayed = _displayedMemberProfiles.value
                        val existingDisplayed = displayed[uid]
                        if (existingDisplayed != null &&
                            (existingDisplayed.avatar != profile.avatar ||
                                existingDisplayed.displayName != profile.displayName)
                        ) {
                            val patched = displayed.toMutableMap()
                            patched[uid] = existingDisplayed.copy(
                                displayName = profile.displayName,
                                avatar = profile.avatar
                            )
                            _displayedMemberProfiles.value = patched
                        }
                        persistLocalCache()
                    }

                    override fun onCancelled(error: DatabaseError) = Unit
                }
                ref.addValueEventListener(listener)
                memberListeners[uid] = ref to listener
            }
        }
    }

    /**
     * Enforces Real-Time Tracking Function List rule:
     * - PRO viewer: live continuous updates immediately.
     * - Free viewer: auto-syncs only every 15 minutes (or immediately when manual Refresh is consumed).
     */
    fun syncDisplayedMemberProfilesIfAllowed(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val isPro = SubscriptionManager.isPro
        val lastSync = _lastMemberSyncAtMs.value
        val initialEmpty = _displayedMemberProfiles.value.isEmpty() && _liveMemberProfiles.value.isNotEmpty()
        val intervalElapsed = (now - lastSync) >= FeatureGate.freeAutoSyncIntervalMs

        if (isPro || force || initialEmpty || intervalElapsed) {
            _displayedMemberProfiles.value = _liveMemberProfiles.value
            _lastMemberSyncAtMs.value = now
            appContext?.let {
                prefs(it).edit().putLong(KEY_LAST_FREE_SYNC_MS, now).apply()
            }
        }
    }

    fun forceManualRefreshMembers(onComplete: (() -> Unit)? = null) {
        val root = dbRoot()
        val myUid = _currentUser.value.uid
        val neededUids = _circles.value
            .flatMap { it.members.keys }
            .filter { it.isNotBlank() && it != myUid }
            .toSet()

        if (root == null || neededUids.isEmpty()) {
            syncDisplayedMemberProfilesIfAllowed(force = true)
            onComplete?.invoke()
            return
        }

        val finished = AtomicBoolean(false)
        val notifyDone = {
            if (finished.compareAndSet(false, true)) {
                onComplete?.invoke()
            }
        }

        // Strict 4-second watchdog so manual refresh spinner never gets stuck on poor network
        val watchdog = scope.launch {
            delay(MANUAL_REFRESH_TIMEOUT_MS)
            notifyDone()
        }

        val remaining = AtomicInteger(neededUids.size)
        neededUids.forEach { uid ->
            root.child("users").child(uid).get()
                .addOnSuccessListener { snap ->
                    if (snap.exists()) {
                        val profile = parseUserProfile(uid, snap)
                        val map = _liveMemberProfiles.value.toMutableMap()
                        map[uid] = profile
                        _liveMemberProfiles.value = map
                        syncDisplayedMemberProfilesIfAllowed(force = true)
                        persistLocalCache()
                    }
                    if (remaining.decrementAndGet() <= 0) {
                        watchdog.cancel()
                        notifyDone()
                    }
                }
                .addOnFailureListener {
                    if (remaining.decrementAndGet() <= 0) {
                        watchdog.cancel()
                        notifyDone()
                    }
                }
        }
        syncDisplayedMemberProfilesIfAllowed(force = true)
    }

    // -------------------------------------------------------------------------
    // Circle CRUD Operations
    // -------------------------------------------------------------------------

    fun createCircle(name: String, type: CircleType): CircleGroup {
        val user = _currentUser.value
        val uid = user.uid.ifBlank { ensureLocalUid(appContext!!, "") }
        val now = System.currentTimeMillis()
        val circleId = "c_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val inviteCode = generateInviteCode()
        val ownerIsPro = SubscriptionManager.isPro

        val ownerRecord = CircleMemberRecord(
            uid = uid,
            role = CircleMemberRecord.ROLE_OWNER,
            joinedAt = now,
            sharingEnabled = true
        )
        val group = CircleGroup(
            id = circleId,
            name = name.trim().ifBlank { "${user.displayName}'s ${type.key.replaceFirstChar { it.uppercase() }}" },
            typeKey = type.key,
            ownerUid = uid,
            ownerIsPro = ownerIsPro,
            inviteCode = inviteCode,
            createdAt = now,
            lastInteractedAt = now,
            members = mapOf(uid to ownerRecord)
        )

        upsertCircleInMemory(group)
        saveInviteIndexLocal(inviteCode, circleId)
        persistLocalCache()

        dbRoot()?.let { root ->
            val circleMap = hashMapOf<String, Any>(
                "id" to group.id,
                "name" to group.name,
                "type" to group.typeKey,
                "ownerUid" to group.ownerUid,
                "ownerIsPro" to group.ownerIsPro,
                "inviteCode" to group.inviteCode,
                "createdAt" to group.createdAt,
                "lastInteractedAt" to group.lastInteractedAt,
                "members" to mapOf(
                    uid to mapOf(
                        "uid" to uid,
                        "role" to CircleMemberRecord.ROLE_OWNER,
                        "joinedAt" to now,
                        "sharingEnabled" to true
                    )
                )
            )
            root.child("circles").child(circleId).setValue(circleMap)
            root.child("inviteCodes").child(inviteCode).setValue(
                mapOf("circleId" to circleId, "createdAt" to now)
            )
            root.child("users").child(uid).child("circles").child(circleId).setValue(true)
            syncCircleListeners(_circles.value.map { it.id }.toSet())
        }

        return group
    }

    /**
     * Resolves circle + owner preview (name, avatar, visible location) for a scanned QR code
     * WITHOUT joining the circle or mutating Firebase / Map state until the user taps "Confirm".
     */
    suspend fun previewCircleByCode(rawCode: String): QrPreviewOutcome {
        val code = QrCodeUtils.extractInviteCode(rawCode) ?: return QrPreviewOutcome.InvalidCode
        val myUid = resolveOrCreateLocalUid()
        if (myUid.isBlank()) return QrPreviewOutcome.Error("User profile is not ready yet.")

        val localMatch = _circles.value.firstOrNull { it.inviteCode.equals(code, ignoreCase = true) }
        if (localMatch != null) {
            return QrPreviewOutcome.AlreadyMember
        }

        val root = dbRoot()
        val targetCircle = if (root != null) {
            fetchCircleByInviteCodeFromFirebase(root, code)
        } else {
            null
        } ?: return QrPreviewOutcome.InvalidCode

        val check = FeatureGate.checkCanJoinCircle(
            targetCircle = targetCircle,
            joinerUid = myUid,
            joinerCircles = _circles.value,
            joinerIsPro = SubscriptionManager.isPro
        )

        when (check) {
            FeatureGate.JoinCircleCheckResult.ALREADY_MEMBER -> return QrPreviewOutcome.AlreadyMember
            FeatureGate.JoinCircleCheckResult.CIRCLE_FULL_FREE_LIMIT -> return QrPreviewOutcome.CircleFullFreeLimit
            FeatureGate.JoinCircleCheckResult.ALLOWED,
            FeatureGate.JoinCircleCheckResult.JOINER_AT_FREE_CIRCLE_LIMIT -> Unit
        }

        val ownerUid = targetCircle.ownerUid
        val fetchedProfile = if (root != null && ownerUid.isNotBlank()) {
            fetchUserProfileFromFirebase(root, ownerUid)
        } else {
            null
        } ?: _liveMemberProfiles.value[ownerUid]
            ?: UserProfile(
                uid = ownerUid,
                displayName = targetCircle.name,
                avatar = AvatarUtils.AVATAR_DEFAULT
            )

        val ownerRecord = targetCircle.members[ownerUid]
        val ownerSharing = fetchedProfile.sharingEnabled && (ownerRecord?.isSharingInCircle ?: true)

        var displayAddress = ""
        if (ownerSharing) {
            displayAddress = fetchedProfile.address.trim()
            if (displayAddress.isBlank() && fetchedProfile.hasValidLocation()) {
                val lat = fetchedProfile.lat!!
                val lng = fetchedProfile.lng!!
                val ctx = appContext
                val resolved = if (ctx != null) {
                    withTimeoutOrNull(PREVIEW_GEOCODE_TIMEOUT_MS) {
                        resolveAddressIo(ctx, lat, lng)
                    }.orEmpty()
                } else {
                    ""
                }
                displayAddress = resolved.ifBlank {
                    String.format(Locale.US, "%.5f, %.5f", lat, lng)
                }
            }
        }

        val normalizedProfile = if (displayAddress.isNotBlank() && fetchedProfile.address.isBlank()) {
            fetchedProfile.copy(address = displayAddress)
        } else {
            fetchedProfile
        }

        return QrPreviewOutcome.Ready(
            QrInvitePreview(
                inviteCode = code,
                circle = targetCircle,
                ownerProfile = normalizedProfile,
                ownerSharingEnabled = ownerSharing,
                displayAddress = displayAddress,
                joinCheck = check
            )
        )
    }

    private fun resolveOrCreateLocalUid(): String {
        val existing = _currentUser.value.uid
        if (existing.isNotBlank()) return existing
        val ctx = appContext ?: return ""
        val fallback = ensureLocalUid(ctx, UserUidUtils.getUserUuid(ctx))
        if (fallback.isNotBlank()) {
            _currentUser.value = _currentUser.value.copy(uid = fallback)
        }
        return fallback
    }

    suspend fun joinCircleByCode(
        rawCode: String,
        shareLocationInCircle: Boolean = true,
        seedOwnerProfile: UserProfile? = null
    ): JoinCircleOutcome {
        val code = QrCodeUtils.extractInviteCode(rawCode) ?: return JoinCircleOutcome.InvalidCode
        val myUid = resolveOrCreateLocalUid()
        if (myUid.isBlank()) return JoinCircleOutcome.Error("User profile is not ready yet.")

        // First check if this code matches a circle already in local cache
        val localMatch = _circles.value.firstOrNull { it.inviteCode.equals(code, ignoreCase = true) }
        if (localMatch != null) {
            return JoinCircleOutcome.AlreadyMember
        }

        val root = dbRoot()
        val targetCircle = if (root != null) {
            fetchCircleByInviteCodeFromFirebase(root, code)
        } else {
            null
        } ?: return JoinCircleOutcome.InvalidCode

        val check = FeatureGate.checkCanJoinCircle(
            targetCircle = targetCircle,
            joinerUid = myUid,
            joinerCircles = _circles.value,
            joinerIsPro = SubscriptionManager.isPro
        )

        return when (check) {
            FeatureGate.JoinCircleCheckResult.ALREADY_MEMBER -> JoinCircleOutcome.AlreadyMember
            FeatureGate.JoinCircleCheckResult.JOINER_AT_FREE_CIRCLE_LIMIT ->
                JoinCircleOutcome.JoinerAtFreeLimit(targetCircle)
            FeatureGate.JoinCircleCheckResult.CIRCLE_FULL_FREE_LIMIT ->
                JoinCircleOutcome.CircleFullFreeLimit
            FeatureGate.JoinCircleCheckResult.ALLOWED -> {
                val now = System.currentTimeMillis()
                val memberRecord = CircleMemberRecord(
                    uid = myUid,
                    role = CircleMemberRecord.ROLE_MEMBER,
                    joinedAt = now,
                    sharingEnabled = shareLocationInCircle
                )
                val updatedCircle = targetCircle.copy(
                    members = targetCircle.members + (myUid to memberRecord),
                    lastInteractedAt = now
                )
                seedMemberProfileForImmediateMap(seedOwnerProfile, myUid)
                upsertCircleInMemory(updatedCircle)
                if (shareLocationInCircle && !_currentUser.value.sharingEnabled) {
                    setSharingEnabled(true)
                } else {
                    persistLocalCache()
                }

                root?.let { r ->
                    r.child("circles").child(targetCircle.id).child("members").child(myUid).setValue(
                        mapOf(
                            "uid" to myUid,
                            "role" to CircleMemberRecord.ROLE_MEMBER,
                            "joinedAt" to now,
                            "sharingEnabled" to shareLocationInCircle
                        )
                    )
                    r.child("users").child(myUid).child("circles").child(targetCircle.id).setValue(true)
                    syncCircleListeners(_circles.value.map { it.id }.toSet())
                }
                JoinCircleOutcome.Success(updatedCircle)
            }
        }
    }

    /**
     * Safely validates the target circle BEFORE leaving/deleting the old Free circle,
     * preventing accidental data loss if the target code expired or the target circle is full (2/2).
     */
    suspend fun leaveOldAndJoinCircle(
        oldCircleId: String,
        rawCode: String,
        shareLocationInCircle: Boolean = true,
        seedOwnerProfile: UserProfile? = null
    ): JoinCircleOutcome {
        val code = QrCodeUtils.extractInviteCode(rawCode) ?: return JoinCircleOutcome.InvalidCode
        val myUid = resolveOrCreateLocalUid()
        if (myUid.isBlank()) return JoinCircleOutcome.Error("User profile is not ready yet.")

        val localMatch = _circles.value.firstOrNull { it.inviteCode.equals(code, ignoreCase = true) }
        if (localMatch != null) {
            return JoinCircleOutcome.AlreadyMember
        }

        val root = dbRoot()
        val targetCircle = if (root != null) {
            fetchCircleByInviteCodeFromFirebase(root, code)
        } else {
            null
        } ?: return JoinCircleOutcome.InvalidCode

        if (targetCircle.members.containsKey(myUid)) {
            return JoinCircleOutcome.AlreadyMember
        }
        if (!targetCircle.ownerIsPro && targetCircle.members.size >= FeatureGate.freeMaxMembersPerCircle) {
            return JoinCircleOutcome.CircleFullFreeLimit
        }

        leaveOrDeleteCircle(oldCircleId)

        val now = System.currentTimeMillis()
        val memberRecord = CircleMemberRecord(
            uid = myUid,
            role = CircleMemberRecord.ROLE_MEMBER,
            joinedAt = now,
            sharingEnabled = shareLocationInCircle
        )
        val updatedCircle = targetCircle.copy(
            members = targetCircle.members + (myUid to memberRecord),
            lastInteractedAt = now
        )
        seedMemberProfileForImmediateMap(seedOwnerProfile, myUid)
        upsertCircleInMemory(updatedCircle)
        if (shareLocationInCircle && !_currentUser.value.sharingEnabled) {
            setSharingEnabled(true)
        } else {
            persistLocalCache()
        }

        root?.let { r ->
            r.child("circles").child(targetCircle.id).child("members").child(myUid).setValue(
                mapOf(
                    "uid" to myUid,
                    "role" to CircleMemberRecord.ROLE_MEMBER,
                    "joinedAt" to now,
                    "sharingEnabled" to shareLocationInCircle
                )
            )
            r.child("users").child(myUid).child("circles").child(targetCircle.id).setValue(true)
            syncCircleListeners(_circles.value.map { it.id }.toSet())
        }
        return JoinCircleOutcome.Success(updatedCircle)
    }

    private fun seedMemberProfileForImmediateMap(profile: UserProfile?, myUid: String) {
        if (profile == null || profile.uid.isBlank() || profile.uid == myUid) return
        val nextLive = _liveMemberProfiles.value.toMutableMap()
        nextLive[profile.uid] = profile
        _liveMemberProfiles.value = nextLive

        val nextDisplayed = _displayedMemberProfiles.value.toMutableMap()
        nextDisplayed[profile.uid] = profile
        _displayedMemberProfiles.value = nextDisplayed
    }

    fun leaveOrDeleteCircle(circleId: String) {
        val myUid = _currentUser.value.uid
        val circle = _circles.value.firstOrNull { it.id == circleId } ?: return
        val isOwner = circle.ownerUid == myUid

        _circles.value = _circles.value.filterNot { it.id == circleId }
        circleListeners.remove(circleId)?.let { (ref, l) -> ref.removeEventListener(l) }
        reconcileMemberListeners()
        persistLocalCache()

        dbRoot()?.let { root ->
            root.child("users").child(myUid).child("circles").child(circleId).removeValue()
            if (isOwner) {
                // Remove entire circle & invite code if owner deletes it
                circle.members.keys.forEach { memberUid ->
                    root.child("users").child(memberUid).child("circles").child(circleId).removeValue()
                }
                if (circle.inviteCode.isNotBlank()) {
                    root.child("inviteCodes").child(circle.inviteCode).removeValue()
                }
                root.child("circles").child(circleId).removeValue()
            } else {
                root.child("circles").child(circleId).child("members").child(myUid).removeValue()
            }
        }
    }

    fun removeMemberFromCircle(circleId: String, memberUid: String) {
        val circle = _circles.value.firstOrNull { it.id == circleId } ?: return
        if (circle.ownerUid != _currentUser.value.uid || memberUid == circle.ownerUid) return

        val updated = circle.copy(members = circle.members - memberUid)
        upsertCircleInMemory(updated)
        reconcileMemberListeners()
        persistLocalCache()

        dbRoot()?.let { root ->
            root.child("circles").child(circleId).child("members").child(memberUid).removeValue()
            root.child("users").child(memberUid).child("circles").child(circleId).removeValue()
        }
    }

    /**
     * Allows the circle Owner to rename the circle or change its category (Family/Friend/School/Office/Travel/Custom).
     */
    fun updateCircle(circleId: String, newName: String, newType: CircleType): CircleGroup? {
        val circle = _circles.value.firstOrNull { it.id == circleId } ?: return null
        if (circle.ownerUid != _currentUser.value.uid) return null

        val cleanName = newName.trim().ifBlank { circle.name }
        val now = System.currentTimeMillis()
        val updated = circle.copy(
            name = cleanName,
            typeKey = newType.key,
            lastInteractedAt = now
        )
        upsertCircleInMemory(updated)
        persistLocalCache()

        dbRoot()?.let { root ->
            val patch = mapOf<String, Any>(
                "name" to cleanName,
                "type" to newType.key,
                "lastInteractedAt" to now
            )
            runCatching {
                root.child("circles").child(circleId).updateChildren(patch)
            }
        }
        return updated
    }

    /**
     * Regenerates a fresh 6-char invite code for the circle (Owner only) and invalidates the old code.
     */
    fun regenerateInviteCode(circleId: String): String? {
        val circle = _circles.value.firstOrNull { it.id == circleId } ?: return null
        if (circle.ownerUid != _currentUser.value.uid) return null

        val oldCode = circle.inviteCode
        var newCode = generateInviteCode()
        var attempts = 0
        while (newCode == oldCode && attempts < 5) {
            newCode = generateInviteCode()
            attempts++
        }

        val now = System.currentTimeMillis()
        val updated = circle.copy(inviteCode = newCode, lastInteractedAt = now)
        upsertCircleInMemory(updated)
        removeInviteIndexLocal(oldCode)
        saveInviteIndexLocal(newCode, circleId)
        persistLocalCache()

        dbRoot()?.let { root ->
            runCatching {
                if (oldCode.isNotBlank()) {
                    root.child("inviteCodes").child(oldCode).removeValue()
                }
                root.child("inviteCodes").child(newCode).setValue(mapOf("circleId" to circleId))
                root.child("circles").child(circleId).updateChildren(
                    mapOf("inviteCode" to newCode, "lastInteractedAt" to now)
                )
            }
        }
        return newCode
    }

    /**
     * Sets or clears a viewer-local custom nickname for another member (never mutates the remote user's profile).
     */
    fun setMemberAlias(memberUid: String, alias: String) {
        if (memberUid.isBlank()) return
        val trimmed = alias.trim()
        val next = _memberAliases.value.toMutableMap()
        if (trimmed.isEmpty()) {
            next.remove(memberUid)
        } else {
            next[memberUid] = trimmed
        }
        _memberAliases.value = next
        persistLocalCache()
    }

    // -------------------------------------------------------------------------
    // Profile, Sharing & Location Publishing
    // -------------------------------------------------------------------------

    fun updateProfile(displayName: String, avatar: String) {
        val cleanName = displayName.trim().ifBlank { _currentUser.value.displayName }
        val normalizedAvatar = if (AvatarUtils.isCustomPhoto(avatar)) {
            avatar
        } else {
            AvatarUtils.AVATAR_DEFAULT
        }
        val updated = _currentUser.value.copy(
            displayName = cleanName,
            avatar = normalizedAvatar
        )
        _currentUser.value = updated
        persistLocalCache()
        pushProfileToFirebase(updated)
    }

    fun setSharingEnabled(enabled: Boolean) {
        val now = System.currentTimeMillis()
        val myUid = _currentUser.value.uid
        val sessionEnd = if (enabled) {
            now + FeatureGate.freeSharingSessionDurationMs
        } else {
            _currentUser.value.sharingSessionEndAt
        }
        val updated = _currentUser.value.copy(
            sharingEnabled = enabled,
            sharingSessionEndAt = sessionEnd
        )
        _currentUser.value = updated

        // If user turns ON the global master switch while every circle was individually paused,
        // re-enable sharing across their circles so the switch always has immediate effect.
        if (enabled && myUid.isNotBlank() && _circles.value.isNotEmpty() &&
            _circles.value.none { it.isMemberSharing(myUid) }
        ) {
            val root = dbRoot()
            val resumed = _circles.value.map { c ->
                val rec = c.members[myUid]
                if (rec != null) {
                    runCatching {
                        root?.child("circles")?.child(c.id)?.child("members")?.child(myUid)
                            ?.child("sharingEnabled")?.setValue(true)
                    }
                    c.copy(members = c.members + (myUid to rec.copy(sharingEnabled = true)))
                } else {
                    c
                }
            }
            _circles.value = resumed
        }

        persistLocalCache()
        pushProfileToFirebase(updated)
    }

    /**
     * Toggles whether the current user's live location is visible inside a specific Circle.
     * Turning ON a circle while the global Master Switch is paused automatically resumes
     * the global switch so the user's explicit per-circle intent takes effect immediately.
     */
    fun setCircleSharingEnabled(circleId: String, enabled: Boolean) {
        val myUid = _currentUser.value.uid
        if (myUid.isBlank()) return
        val circle = _circles.value.firstOrNull { it.id == circleId } ?: return
        val existing = circle.members[myUid] ?: CircleMemberRecord(
            uid = myUid,
            role = if (circle.ownerUid == myUid) CircleMemberRecord.ROLE_OWNER else CircleMemberRecord.ROLE_MEMBER,
            joinedAt = System.currentTimeMillis(),
            sharingEnabled = enabled
        )
        val updatedCircle = circle.copy(
            members = circle.members + (myUid to existing.copy(sharingEnabled = enabled))
        )
        upsertCircleInMemory(updatedCircle)

        if (enabled && !_currentUser.value.sharingEnabled) {
            setSharingEnabled(true)
        } else {
            persistLocalCache()
        }

        dbRoot()?.let { root ->
            runCatching {
                root.child("circles").child(circleId)
                    .child("members").child(myUid)
                    .child("sharingEnabled")
                    .setValue(enabled)
            }
        }

        // Push latest cached coordinates right away when re-enabling visibility
        val u = _currentUser.value
        if (enabled && u.hasValidLocation() && shouldUploadLocationToCloud(false)) {
            pushLocationNode(
                lat = u.lat!!,
                lng = u.lng!!,
                address = u.address,
                updatedAt = System.currentTimeMillis(),
                batteryLevel = u.batteryLevel,
                isCharging = u.isCharging
            )
        }
    }

    fun renewFreeSharingSession() {
        val now = System.currentTimeMillis()
        val updated = _currentUser.value.copy(
            sharingEnabled = true,
            sharingSessionEndAt = now + FeatureGate.freeSharingSessionDurationMs
        )
        _currentUser.value = updated
        persistLocalCache()
        pushProfileToFirebase(updated)
    }

    fun publishMyLocation(lat: Double, lng: Double, forcePublishToCloud: Boolean = false) {
        if (lat == 0.0 && lng == 0.0) return
        val now = System.currentTimeMillis()
        val current = _currentUser.value
        val (batteryLevel, isCharging) = appContext?.let { readDeviceBattery(it) }
            ?: (current.batteryLevel to current.isCharging)
        val updatedLocal = current.copy(
            lat = lat,
            lng = lng,
            address = lastGeocodedAddress.ifBlank { current.address },
            updatedAt = now,
            batteryLevel = batteryLevel,
            isCharging = isCharging
        )
        _currentUser.value = updatedLocal
        persistLocalCache()

        // Reverse-geocode off the main thread only when moved > 60m
        val ctx = appContext
        if (ctx != null && shouldReverseGeocode(lat, lng)) {
            scope.launch {
                val resolved = resolveAddressIo(ctx, lat, lng)
                if (resolved.isNotBlank()) {
                    lastGeocodedLat = lat
                    lastGeocodedLng = lng
                    lastGeocodedAddress = resolved
                    _currentUser.value = _currentUser.value.copy(address = resolved)
                    persistLocalCache()
                    if (shouldUploadLocationToCloud(forcePublishToCloud)) {
                        pushLocationNode(lat, lng, resolved, now, batteryLevel, isCharging)
                    }
                }
            }
        }

        if (shouldUploadLocationToCloud(forcePublishToCloud)) {
            pushLocationNode(lat, lng, updatedLocal.address, now, batteryLevel, isCharging)
        }
    }

    private fun shouldUploadLocationToCloud(force: Boolean): Boolean {
        val user = _currentUser.value
        if (!user.sharingEnabled) return false
        if (!FeatureGate.isSharingInAnyCircle(_circles.value, user.uid)) return false
        if (force) return true
        val mode = FeatureGate.resolveSharingMode(
            sharingEnabled = user.sharingEnabled,
            isPro = SubscriptionManager.isPro,
            userCircles = _circles.value,
            sessionEndAt = user.sharingSessionEndAt,
            userUid = user.uid
        )
        return mode == FeatureGate.SharingMode.UNLIMITED_24_7 ||
            mode == FeatureGate.SharingMode.FREE_SESSION_ACTIVE
    }

    private fun pushLocationNode(
        lat: Double,
        lng: Double,
        address: String,
        updatedAt: Long,
        batteryLevel: Int,
        isCharging: Boolean
    ) {
        val uid = _currentUser.value.uid
        if (uid.isBlank()) return
        val root = dbRoot() ?: return
        val map = hashMapOf<String, Any>(
            "lat" to lat,
            "lng" to lng,
            "latitudes" to lat.toString(),
            "longitudes" to lng.toString(),
            "updatedAt" to updatedAt
        )
        if (batteryLevel in 0..100) {
            map["batteryLevel"] = batteryLevel
            map["isCharging"] = isCharging
        }
        if (address.isNotBlank()) {
            map["address"] = address
        }
        runCatching {
            root.child("users").child(uid).updateChildren(map)
        }
    }

    private fun readDeviceBattery(context: Context): Pair<Int, Boolean> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) {
                ((level * 100f) / scale).toInt().coerceIn(0, 100)
            } else {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: -1
            }
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        }.getOrDefault(-1 to false)
    }

    fun syncProStatusToBackend(isPro: Boolean) {
        val uid = _currentUser.value.uid
        _currentUser.value = _currentUser.value.copy(isPro = isPro)

        // Update all locally known circles owned by this user so ownerIsPro reflects upgrade/downgrade
        val updatedCircles = _circles.value.map { c ->
            if (c.ownerUid == uid) c.copy(ownerIsPro = isPro) else c
        }
        _circles.value = updatedCircles
        persistLocalCache()

        if (uid.isBlank()) return
        val root = dbRoot() ?: return
        runCatching {
            root.child("users").child(uid).child("isPro").setValue(isPro)
            updatedCircles.filter { it.ownerUid == uid }.forEach { c ->
                root.child("circles").child(c.id).child("ownerIsPro").setValue(isPro)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers & Parsing
    // -------------------------------------------------------------------------

    private suspend fun fetchUserProfileFromFirebase(
        root: DatabaseReference,
        uid: String
    ): UserProfile? = withTimeoutOrNull(FIREBASE_PROFILE_LOOKUP_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            root.child("users").child(uid).get()
                .addOnSuccessListener { snap ->
                    if (cont.isActive) {
                        cont.resume(if (snap.exists()) parseUserProfile(uid, snap) else null)
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
    }

    private suspend fun fetchCircleByInviteCodeFromFirebase(
        root: DatabaseReference,
        code: String
    ): CircleGroup? = withTimeoutOrNull(FIREBASE_LOOKUP_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            root.child("inviteCodes").child(code).get()
                .addOnSuccessListener { codeSnap ->
                    val circleId = codeSnap.child("circleId").getValue(String::class.java)
                    if (circleId.isNullOrBlank()) {
                        if (cont.isActive) cont.resume(null)
                        return@addOnSuccessListener
                    }
                    root.child("circles").child(circleId).get()
                        .addOnSuccessListener { circleSnap ->
                            if (cont.isActive) {
                                cont.resume(if (circleSnap.exists()) parseCircleGroup(circleId, circleSnap) else null)
                            }
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
    }

    private fun parseUserProfile(uid: String, snapshot: DataSnapshot): UserProfile {
        val lat = snapshot.child("lat").getValue(Double::class.java)
            ?: snapshot.child("latitudes").value?.toString()?.toDoubleOrNull()
        val lng = snapshot.child("lng").getValue(Double::class.java)
            ?: snapshot.child("longitudes").value?.toString()?.toDoubleOrNull()
        val displayName = snapshot.child("displayName").getValue(String::class.java)
            ?: snapshot.child("username").getValue(String::class.java)?.takeIf { it.isNotBlank() }
            ?: snapshot.child("model").getValue(String::class.java)?.let { "User $it" }
            ?: "Member"
        val avatar = snapshot.child("avatar").getValue(String::class.java)
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?: "avatar_default"
        val address = snapshot.child("address").getValue(String::class.java)
            ?.takeIf { it != "null" }
            ?: ""
        val updatedAt = snapshot.child("updatedAt").getValue(Long::class.java) ?: 0L
        val sharingEnabled = when {
            snapshot.hasChild("sharingEnabled") -> snapshot.child("sharingEnabled").getValue(Boolean::class.java) ?: true
            snapshot.hasChild("share") -> snapshot.child("share").value?.toString() != "OFF"
            else -> true
        }
        val sharingSessionEndAt = snapshot.child("sharingSessionEndAt").getValue(Long::class.java) ?: 0L
        val isPro = snapshot.child("isPro").getValue(Boolean::class.java) ?: false
        val batteryLevel = snapshot.child("batteryLevel").getValue(Int::class.java)
            ?: snapshot.child("batteryLevel").getValue(Long::class.java)?.toInt()
            ?: -1
        val isCharging = snapshot.child("isCharging").getValue(Boolean::class.java) ?: false

        return UserProfile(
            uid = uid,
            displayName = displayName,
            avatar = avatar,
            lat = lat,
            lng = lng,
            address = address,
            updatedAt = updatedAt,
            sharingEnabled = sharingEnabled,
            sharingSessionEndAt = sharingSessionEndAt,
            isPro = isPro,
            batteryLevel = batteryLevel,
            isCharging = isCharging
        )
    }

    private fun parseCircleGroup(circleId: String, snapshot: DataSnapshot): CircleGroup {
        val membersMap = linkedMapOf<String, CircleMemberRecord>()
        snapshot.child("members").children.forEach { child ->
            val mUid = child.key ?: return@forEach
            val role = child.child("role").getValue(String::class.java) ?: CircleMemberRecord.ROLE_MEMBER
            val joinedAt = child.child("joinedAt").getValue(Long::class.java) ?: 0L
            val sharingInCircle = child.child("sharingEnabled").getValue(Boolean::class.java) ?: true
            membersMap[mUid] = CircleMemberRecord(
                uid = mUid,
                role = role,
                joinedAt = joinedAt,
                sharingEnabled = sharingInCircle
            )
        }
        return CircleGroup(
            id = circleId,
            name = snapshot.child("name").getValue(String::class.java) ?: "Connection Circle",
            typeKey = snapshot.child("type").getValue(String::class.java) ?: CircleType.FAMILY.key,
            ownerUid = snapshot.child("ownerUid").getValue(String::class.java) ?: "",
            ownerIsPro = snapshot.child("ownerIsPro").getValue(Boolean::class.java) ?: false,
            inviteCode = snapshot.child("inviteCode").getValue(String::class.java) ?: "",
            createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: 0L,
            lastInteractedAt = snapshot.child("lastInteractedAt").getValue(Long::class.java) ?: 0L,
            members = membersMap
        )
    }

    private fun upsertCircleInMemory(group: CircleGroup) {
        val list = _circles.value.toMutableList()
        val idx = list.indexOfFirst { it.id == group.id }
        if (idx >= 0) {
            list[idx] = group
        } else {
            list.add(group)
        }
        list.sortBy { it.createdAt }
        _circles.value = list
    }

    private fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet.random() }.joinToString("")
    }

    private fun shouldReverseGeocode(lat: Double, lng: Double): Boolean {
        if (lastGeocodedLat.isNaN() || lastGeocodedLng.isNaN() || lastGeocodedAddress.isBlank()) {
            return true
        }
        val results = FloatArray(1)
        Location.distanceBetween(lastGeocodedLat, lastGeocodedLng, lat, lng, results)
        return results[0] >= GEOCODE_MIN_DISTANCE_METERS
    }

    @Suppress("DEPRECATION")
    private fun resolveAddressIo(context: Context, lat: Double, lng: Double): String {
        return runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            val list = geocoder.getFromLocation(lat, lng, 1)
            val addr = list?.firstOrNull()
            when {
                addr == null -> ""
                !addr.getAddressLine(0).isNullOrBlank() -> addr.getAddressLine(0)
                else -> listOfNotNull(addr.locality, addr.adminArea, addr.countryName)
                    .joinToString(", ")
            }
        }.getOrDefault("")
    }

    // -------------------------------------------------------------------------
    // Local Persistence Cache
    // -------------------------------------------------------------------------

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    private fun restoreLocalCache(context: Context) {
        val p = prefs(context)
        runCatching {
            p.getString(KEY_MY_PROFILE, null)?.let { json ->
                gson.fromJson(json, UserProfile::class.java)?.let { profile ->
                    _currentUser.value = profile
                }
            }
            p.getString(KEY_CIRCLES, null)?.let { json ->
                val type = object : TypeToken<List<CircleGroup>>() {}.type
                val restored: List<CircleGroup>? = gson.fromJson(json, type)
                if (!restored.isNullOrEmpty()) {
                    _circles.value = restored
                }
            }
            p.getString(KEY_MEMBER_PROFILES, null)?.let { json ->
                val type = object : TypeToken<Map<String, UserProfile>>() {}.type
                val restored: Map<String, UserProfile>? = gson.fromJson(json, type)
                if (!restored.isNullOrEmpty()) {
                    _liveMemberProfiles.value = restored
                    _displayedMemberProfiles.value = restored
                }
            }
            p.getString(KEY_MEMBER_ALIASES, null)?.let { json ->
                val type = object : TypeToken<Map<String, String>>() {}.type
                val restored: Map<String, String>? = gson.fromJson(json, type)
                if (!restored.isNullOrEmpty()) {
                    _memberAliases.value = restored
                }
            }
            _lastMemberSyncAtMs.value = p.getLong(KEY_LAST_FREE_SYNC_MS, 0L)
        }.onFailure {
            Log.w(TAG, "Cache restore skipped", it)
        }
    }

    private fun persistLocalCache() {
        val ctx = appContext ?: return
        val profileSnapshot = _currentUser.value
        val circlesSnapshot = _circles.value
        val membersSnapshot = _liveMemberProfiles.value
        val aliasesSnapshot = _memberAliases.value

        persistJob?.cancel()
        persistJob = scope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            runCatching {
                prefs(ctx).edit()
                    .putString(KEY_MY_PROFILE, gson.toJson(profileSnapshot))
                    .putString(KEY_CIRCLES, gson.toJson(circlesSnapshot))
                    .putString(KEY_MEMBER_PROFILES, gson.toJson(membersSnapshot))
                    .putString(KEY_MEMBER_ALIASES, gson.toJson(aliasesSnapshot))
                    .apply()
            }
        }
    }

    private const val INITIAL_SYNC_TIMEOUT_MS = 2_500L
    private const val FIREBASE_LOOKUP_TIMEOUT_MS = 8_000L
    private const val FIREBASE_PROFILE_LOOKUP_TIMEOUT_MS = 5_000L
    private const val PREVIEW_GEOCODE_TIMEOUT_MS = 2_000L
    private const val MANUAL_REFRESH_TIMEOUT_MS = 4_000L
    private const val PERSIST_DEBOUNCE_MS = 120L

    private fun saveInviteIndexLocal(code: String, circleId: String) {
        val ctx = appContext ?: return
        runCatching {
            val existingJson = prefs(ctx).getString(KEY_INVITE_INDEX, null)
            val type = object : TypeToken<MutableMap<String, String>>() {}.type
            val map: MutableMap<String, String> = existingJson?.let { gson.fromJson(it, type) } ?: mutableMapOf()
            map[code] = circleId
            prefs(ctx).edit().putString(KEY_INVITE_INDEX, gson.toJson(map)).apply()
        }
    }

    private fun removeInviteIndexLocal(code: String) {
        if (code.isBlank()) return
        val ctx = appContext ?: return
        runCatching {
            val existingJson = prefs(ctx).getString(KEY_INVITE_INDEX, null) ?: return
            val type = object : TypeToken<MutableMap<String, String>>() {}.type
            val map: MutableMap<String, String> = gson.fromJson(existingJson, type) ?: return
            if (map.remove(code) != null) {
                prefs(ctx).edit().putString(KEY_INVITE_INDEX, gson.toJson(map)).apply()
            }
        }
    }
}
