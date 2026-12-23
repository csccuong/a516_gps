package com.geotrack.phonelocation.gpstracker.ui.app

import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionState
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberUi
import com.geotrack.phonelocation.gpstracker.data.model.CircleType
import com.geotrack.phonelocation.gpstracker.data.model.UserProfile
import com.geotrack.phonelocation.gpstracker.data.repository.CircleRepository
import com.geotrack.phonelocation.gpstracker.data.repository.JoinCircleOutcome
import com.geotrack.phonelocation.gpstracker.data.repository.QrPreviewOutcome
import com.geotrack.phonelocation.gpstracker.domain.FeatureGate
import com.google.android.gms.maps.GoogleMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Top-level screen destinations for the No-Nav-Bar Home Hub architecture:
 * - [HOME]: Full-screen Home Dashboard Hub with action cards into every feature.
 * - [MAP_PEOPLE]: Full-screen Live Google Map with floating People panel + Back to Home.
 * - [MAP_CIRCLES]: Full-screen Live Google Map with Circles / Detail / Create / Add Member panels.
 * - [SETTING]: Dedicated full-screen Settings view with Back button.
 */
enum class MainScreen {
    HOME,
    MAP_PEOPLE,
    MAP_CIRCLES,
    SETTING
}

enum class ConnectionSubView {
    CIRCLES_LIST,
    CIRCLE_DETAIL,
    ADD_CHOICE,
    CREATE_CIRCLE,
    ADD_MEMBER
}

data class MainMapUiState(
    val currentUser: UserProfile = UserProfile(),
    val isPro: Boolean = false,
    val circles: List<CircleGroup> = emptyList(),
    val lockedCircleIds: Set<String> = emptySet(),
    val activeScreen: MainScreen = MainScreen.HOME,
    val connectionSubView: ConnectionSubView = ConnectionSubView.CIRCLES_LIST,
    val selectedCircleId: String? = null,
    val peopleFilterCircleId: String? = null,
    val searchQuery: String = "",
    val peopleMembers: List<CircleMemberUi> = emptyList(),
    val selectedCircleMembers: List<CircleMemberUi> = emptyList(),
    val mapType: Int = GoogleMap.MAP_TYPE_NORMAL,
    val lastSyncAtMs: Long = 0L,
    val sharingMode: FeatureGate.SharingMode = FeatureGate.SharingMode.FREE_SESSION_ACTIVE
) {
    val isMapScreen: Boolean
        get() = activeScreen == MainScreen.MAP_PEOPLE || activeScreen == MainScreen.MAP_CIRCLES

    val selectedCircle: CircleGroup?
        get() = circles.firstOrNull { it.id == selectedCircleId }
            ?: circles.firstOrNull { !lockedCircleIds.contains(it.id) }
            ?: circles.firstOrNull()

    val activePeopleFilterCircle: CircleGroup?
        get() = peopleFilterCircleId?.let { id ->
            circles.firstOrNull { it.id == id && !lockedCircleIds.contains(it.id) }
        }
}

class MainMapViewModel : ViewModel() {

    private val _activeScreen = MutableStateFlow(MainScreen.HOME)
    private val _connectionSubView = MutableStateFlow(ConnectionSubView.CIRCLES_LIST)
    private val _selectedCircleId = MutableStateFlow<String?>(null)
    private val _peopleFilterCircleId = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _mapType = MutableStateFlow(GoogleMap.MAP_TYPE_NORMAL)

    private val _focusedMember = MutableStateFlow<CircleMemberUi?>(null)
    val focusedMember: StateFlow<CircleMemberUi?> = _focusedMember.asStateFlow()

    private val navStateFlow = combine<Any?, NavState>(
        _activeScreen,
        _connectionSubView,
        _selectedCircleId,
        _peopleFilterCircleId,
        _searchQuery,
        _mapType
    ) { values ->
        NavState(
            screen = values[0] as MainScreen,
            subView = values[1] as ConnectionSubView,
            selectedId = values[2] as String?,
            peopleFilterCircleId = values[3] as String?,
            searchQuery = values[4] as String,
            mapType = values[5] as Int
        )
    }

    private val repoExtrasFlow = combine(
        CircleRepository.displayedMemberProfiles,
        CircleRepository.lastMemberSyncAtMs,
        CircleRepository.memberAliases
    ) { profiles, lastSync, aliases ->
        Triple(profiles, lastSync, aliases)
    }

    val uiState: StateFlow<MainMapUiState> = combine(
        CircleRepository.currentUser,
        SubscriptionManager.state,
        CircleRepository.circles,
        repoExtrasFlow,
        navStateFlow
    ) { user, sub: SubscriptionState, circles, extras, nav ->
        val (memberProfiles, lastSync, aliases) = extras
        val isPro = sub.isPro
        val lockedIds = circles
            .filter { FeatureGate.isCircleLocked(it, circles, isPro) }
            .map { it.id }
            .toSet()

        val effectiveMapType = if (FeatureGate.canUseMapType(nav.mapType, isPro)) {
            nav.mapType
        } else {
            GoogleMap.MAP_TYPE_NORMAL
        }

        val activeCircle = circles.firstOrNull { it.id == nav.selectedId && !lockedIds.contains(it.id) }
            ?: circles.firstOrNull { !lockedIds.contains(it.id) }

        val selectedCircleMembers = if (activeCircle != null) {
            buildMemberList(activeCircle, user, memberProfiles, aliases)
        } else {
            emptyList()
        }

        val unlockedCircles = circles.filterNot { lockedIds.contains(it.id) }
        val filteredCircle = nav.peopleFilterCircleId?.let { filterId ->
            unlockedCircles.firstOrNull { it.id == filterId }
        }
        val peopleSourceCircles = if (filteredCircle != null) listOf(filteredCircle) else unlockedCircles

        val allPeopleRaw = if (peopleSourceCircles.isEmpty()) {
            listOf(buildSelfMemberUi(user, "", "", user.sharingEnabled))
        } else {
            val seen = LinkedHashMap<String, CircleMemberUi>()
            val firstCircle = peopleSourceCircles.first()
            val selfSharingForView = if (filteredCircle != null) {
                user.sharingEnabled && filteredCircle.isMemberSharing(user.uid)
            } else {
                user.sharingEnabled && FeatureGate.isSharingInAnyCircle(peopleSourceCircles, user.uid)
            }
            seen[user.uid] = buildSelfMemberUi(user, firstCircle.id, firstCircle.name, selfSharingForView)
            peopleSourceCircles.forEach { circle ->
                buildMemberList(circle, user, memberProfiles, aliases).forEach { m ->
                    if (m.isSelf) return@forEach
                    val existing = seen[m.uid]
                    // If a member is in multiple circles and actively sharing in at least one, prefer the visible entry
                    if (existing == null || (!existing.sharingEnabled && m.sharingEnabled)) {
                        seen[m.uid] = m
                    }
                }
            }
            seen.values.toList()
        }

        val q = nav.searchQuery.trim()
        val filteredPeople = if (q.isNotBlank() && FeatureGate.canUseMemberSearch(isPro)) {
            allPeopleRaw.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.rawDisplayName.contains(q, ignoreCase = true)
            }
        } else {
            allPeopleRaw
        }

        // Keep focused member card fresh when aliases, battery, or coordinates update
        _focusedMember.value?.let { focused ->
            val refreshed = allPeopleRaw.firstOrNull { it.uid == focused.uid }
                ?: selectedCircleMembers.firstOrNull { it.uid == focused.uid }
            if (refreshed != null && refreshed != focused) {
                _focusedMember.value = refreshed
            }
        }

        val sharingMode = FeatureGate.resolveSharingMode(
            sharingEnabled = user.sharingEnabled,
            isPro = isPro,
            userCircles = circles,
            sessionEndAt = user.sharingSessionEndAt,
            userUid = user.uid
        )

        MainMapUiState(
            currentUser = user,
            isPro = isPro,
            circles = circles,
            lockedCircleIds = lockedIds,
            activeScreen = nav.screen,
            connectionSubView = nav.subView,
            selectedCircleId = activeCircle?.id,
            peopleFilterCircleId = filteredCircle?.id,
            searchQuery = nav.searchQuery,
            peopleMembers = filteredPeople,
            selectedCircleMembers = selectedCircleMembers,
            mapType = effectiveMapType,
            lastSyncAtMs = lastSync,
            sharingMode = sharingMode
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainMapUiState()
    )

    private var formOpenedViaChoice: Boolean = false
    private var returnScreenOnFormBack: MainScreen? = null
    private var returnScreenFromSetting: MainScreen? = null

    fun goHome() {
        formOpenedViaChoice = false
        returnScreenOnFormBack = null
        returnScreenFromSetting = null
        _focusedMember.value = null
        _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
        _activeScreen.value = MainScreen.HOME
    }

    fun openMapPeople() {
        formOpenedViaChoice = false
        returnScreenOnFormBack = null
        _activeScreen.value = MainScreen.MAP_PEOPLE
    }

    fun openCirclesList() {
        formOpenedViaChoice = false
        returnScreenOnFormBack = null
        _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
        _activeScreen.value = MainScreen.MAP_CIRCLES
    }

    fun openSetting() {
        if (_activeScreen.value != MainScreen.SETTING) {
            returnScreenFromSetting = _activeScreen.value
        }
        _activeScreen.value = MainScreen.SETTING
    }

    fun setPeopleFilterCircle(circleId: String?) {
        _peopleFilterCircleId.value = circleId
        if (circleId != null) {
            _selectedCircleId.value = circleId
        }
    }

    fun openCircleDetail(circleId: String) {
        formOpenedViaChoice = false
        returnScreenOnFormBack = null
        _selectedCircleId.value = circleId
        _activeScreen.value = MainScreen.MAP_CIRCLES
        _connectionSubView.value = ConnectionSubView.CIRCLE_DETAIL
    }

    fun openAddCircleChoice() {
        formOpenedViaChoice = false
        returnScreenOnFormBack = _activeScreen.value
        _activeScreen.value = MainScreen.MAP_CIRCLES
        _connectionSubView.value = ConnectionSubView.ADD_CHOICE
    }

    fun openCreateCircle(fromChoice: Boolean = false) {
        formOpenedViaChoice = fromChoice
        if (!fromChoice) {
            returnScreenOnFormBack = _activeScreen.value
        }
        _activeScreen.value = MainScreen.MAP_CIRCLES
        _connectionSubView.value = ConnectionSubView.CREATE_CIRCLE
    }

    fun openAddMember(circleId: String? = null) {
        formOpenedViaChoice = false
        returnScreenOnFormBack = if (_activeScreen.value != MainScreen.MAP_CIRCLES) {
            _activeScreen.value
        } else {
            null
        }
        if (circleId != null) {
            _selectedCircleId.value = circleId
        }
        _activeScreen.value = MainScreen.MAP_CIRCLES
        _connectionSubView.value = ConnectionSubView.ADD_MEMBER
    }

    /**
     * Unified Back navigation across all screens & circle sub-views.
     * Returns `true` if navigation moved back inside the app, or `false` if already at [MainScreen.HOME].
     */
    fun navigateBack(): Boolean {
        return when (_activeScreen.value) {
            MainScreen.HOME -> false
            MainScreen.SETTING -> {
                val target = returnScreenFromSetting ?: MainScreen.HOME
                returnScreenFromSetting = null
                _activeScreen.value = target
                true
            }
            MainScreen.MAP_PEOPLE -> {
                goHome()
                true
            }
            MainScreen.MAP_CIRCLES -> navigateBackInsideCircles()
        }
    }

    private fun navigateBackInsideCircles(): Boolean {
        return when (_connectionSubView.value) {
            ConnectionSubView.CIRCLES_LIST -> {
                goHome()
                true
            }
            ConnectionSubView.CREATE_CIRCLE -> {
                if (formOpenedViaChoice) {
                    formOpenedViaChoice = false
                    _connectionSubView.value = ConnectionSubView.ADD_CHOICE
                } else {
                    val prev = returnScreenOnFormBack
                    returnScreenOnFormBack = null
                    _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
                    if (prev != null && prev != MainScreen.MAP_CIRCLES) {
                        _activeScreen.value = prev
                    }
                }
                true
            }
            ConnectionSubView.ADD_MEMBER -> {
                val prev = returnScreenOnFormBack
                returnScreenOnFormBack = null
                if (prev != null && prev != MainScreen.MAP_CIRCLES) {
                    _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
                    _activeScreen.value = prev
                } else {
                    _connectionSubView.value = if (_selectedCircleId.value != null) {
                        ConnectionSubView.CIRCLE_DETAIL
                    } else {
                        ConnectionSubView.CIRCLES_LIST
                    }
                }
                true
            }
            ConnectionSubView.ADD_CHOICE -> {
                val prev = returnScreenOnFormBack
                returnScreenOnFormBack = null
                _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
                if (prev != null && prev != MainScreen.MAP_CIRCLES) {
                    _activeScreen.value = prev
                }
                true
            }
            ConnectionSubView.CIRCLE_DETAIL -> {
                _connectionSubView.value = ConnectionSubView.CIRCLES_LIST
                true
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setMapType(mapType: Int) {
        _mapType.value = mapType
    }

    fun setFocusedMember(member: CircleMemberUi?) {
        _focusedMember.value = member
    }

    fun createCircle(name: String, type: CircleType): CircleGroup {
        val created = CircleRepository.createCircle(name, type)
        formOpenedViaChoice = false
        returnScreenOnFormBack = null
        _selectedCircleId.value = created.id
        _activeScreen.value = MainScreen.MAP_CIRCLES
        _connectionSubView.value = ConnectionSubView.CIRCLE_DETAIL
        return created
    }

    fun previewQrInvite(code: String, onResult: (QrPreviewOutcome) -> Unit) {
        viewModelScope.launch {
            onResult(CircleRepository.previewCircleByCode(code))
        }
    }

    fun joinCircle(
        code: String,
        shareLocationInCircle: Boolean = true,
        seedOwnerProfile: UserProfile? = null,
        openMapOnSuccess: Boolean = false,
        onResult: (JoinCircleOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val result = CircleRepository.joinCircleByCode(code, shareLocationInCircle, seedOwnerProfile)
            if (result is JoinCircleOutcome.Success) {
                formOpenedViaChoice = false
                returnScreenOnFormBack = null
                _selectedCircleId.value = result.circle.id
                if (openMapOnSuccess) {
                    _peopleFilterCircleId.value = result.circle.id
                    _activeScreen.value = MainScreen.MAP_PEOPLE
                } else {
                    _activeScreen.value = MainScreen.MAP_CIRCLES
                    _connectionSubView.value = ConnectionSubView.CIRCLE_DETAIL
                }
            }
            onResult(result)
        }
    }

    fun leaveOldAndJoinNew(
        oldCircleId: String,
        newInviteCode: String,
        shareLocationInCircle: Boolean = true,
        seedOwnerProfile: UserProfile? = null,
        openMapOnSuccess: Boolean = false,
        onResult: (JoinCircleOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val result = CircleRepository.leaveOldAndJoinCircle(
                oldCircleId = oldCircleId,
                rawCode = newInviteCode,
                shareLocationInCircle = shareLocationInCircle,
                seedOwnerProfile = seedOwnerProfile
            )
            if (result is JoinCircleOutcome.Success) {
                formOpenedViaChoice = false
                returnScreenOnFormBack = null
                _selectedCircleId.value = result.circle.id
                if (openMapOnSuccess) {
                    _peopleFilterCircleId.value = result.circle.id
                    _activeScreen.value = MainScreen.MAP_PEOPLE
                } else {
                    _activeScreen.value = MainScreen.MAP_CIRCLES
                    _connectionSubView.value = ConnectionSubView.CIRCLE_DETAIL
                }
            }
            onResult(result)
        }
    }

    private fun buildSelfMemberUi(
        user: UserProfile,
        circleId: String,
        circleName: String,
        effectiveSharingEnabled: Boolean = user.sharingEnabled
    ): CircleMemberUi {
        return CircleMemberUi(
            uid = user.uid,
            displayName = user.displayName,
            rawDisplayName = user.displayName,
            hasCustomAlias = false,
            avatar = user.avatar,
            isSelf = true,
            isOwner = true,
            lat = user.lat,
            lng = user.lng,
            address = user.address,
            updatedAt = user.updatedAt,
            sharingEnabled = effectiveSharingEnabled,
            distanceMeters = 0f,
            isLockedByDowngrade = false,
            circleId = circleId,
            circleName = circleName,
            batteryLevel = user.batteryLevel,
            isCharging = user.isCharging
        )
    }

    private fun buildMemberList(
        circle: CircleGroup,
        self: UserProfile,
        memberProfiles: Map<String, UserProfile>,
        aliases: Map<String, String>
    ): List<CircleMemberUi> {
        return circle.sortedMembers().map { record ->
            val isSelf = record.uid == self.uid
            val profile = if (isSelf) self else memberProfiles[record.uid]
            val locked = FeatureGate.isMemberLockedByOwnerDowngrade(
                circle = circle,
                memberUid = record.uid,
                viewerUid = self.uid
            )
            val effectiveSharing = (profile?.sharingEnabled ?: true) && record.isSharingInCircle
            val hideRemoteLocation = !isSelf && (locked || !effectiveSharing)
            val dist = computeDistance(self.lat, self.lng, profile?.lat, profile?.lng)
            val rawName = profile?.displayName?.ifBlank { "Member" } ?: "Member"
            val customAlias = if (!isSelf) aliases[record.uid]?.takeIf { it.isNotBlank() } else null
            CircleMemberUi(
                uid = record.uid,
                displayName = customAlias ?: rawName,
                rawDisplayName = rawName,
                hasCustomAlias = customAlias != null,
                avatar = profile?.avatar?.ifBlank { "avatar_default" } ?: "avatar_default",
                isSelf = isSelf,
                isOwner = record.uid == circle.ownerUid,
                lat = if (hideRemoteLocation) null else profile?.lat,
                lng = if (hideRemoteLocation) null else profile?.lng,
                address = if (hideRemoteLocation) "" else profile?.address.orEmpty(),
                updatedAt = profile?.updatedAt ?: record.joinedAt,
                sharingEnabled = effectiveSharing,
                distanceMeters = if (hideRemoteLocation || isSelf) null else dist,
                isLockedByDowngrade = locked,
                circleId = circle.id,
                circleName = circle.name,
                batteryLevel = if (locked) -1 else (profile?.batteryLevel ?: -1),
                isCharging = !locked && (profile?.isCharging ?: false)
            )
        }
    }

    private fun computeDistance(lat1: Double?, lng1: Double?, lat2: Double?, lng2: Double?): Float? {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) return null
        if ((lat1 == 0.0 && lng1 == 0.0) || (lat2 == 0.0 && lng2 == 0.0)) return null
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, out)
        return out[0]
    }

    private data class NavState(
        val screen: MainScreen,
        val subView: ConnectionSubView,
        val selectedId: String?,
        val peopleFilterCircleId: String?,
        val searchQuery: String,
        val mapType: Int
    )
}
