package com.geotrack.phonelocation.gpstracker.data.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.geotrack.phonelocation.gpstracker.R

enum class CircleType(
    val key: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int
) {
    FAMILY("family", R.string.circle_type_family, R.drawable.ic_circle_family),
    FRIEND("friend", R.string.circle_type_friend, R.drawable.ic_circle_friend),
    SCHOOL("school", R.string.circle_type_school, R.drawable.ic_circle_school),
    OFFICE("office", R.string.circle_type_office, R.drawable.ic_circle_office),
    TRAVEL("travel", R.string.circle_type_travel, R.drawable.ic_circle_travel),
    CUSTOM("custom", R.string.circle_type_custom, R.drawable.ic_circle_custom);

    companion object {
        fun fromKey(key: String?): CircleType {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: FAMILY
        }
    }
}

data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val avatar: String = "avatar_default",
    val lat: Double? = null,
    val lng: Double? = null,
    val address: String = "",
    val updatedAt: Long = 0L,
    val sharingEnabled: Boolean = true,
    val sharingSessionEndAt: Long = 0L,
    val isPro: Boolean = false,
    val proExpiresAt: Long = 0L,
    val batteryLevel: Int = -1,
    val isCharging: Boolean = false
) {
    fun hasValidLocation(): Boolean {
        val la = lat ?: return false
        val lo = lng ?: return false
        return !(la == 0.0 && lo == 0.0) && !la.isNaN() && !lo.isNaN()
    }
}

data class CircleMemberRecord(
    val uid: String = "",
    val role: String = ROLE_MEMBER,
    val joinedAt: Long = 0L,
    /**
     * Nullable so legacy Gson local-cache JSON missing this field deserializes as null
     * instead of Kotlin primitive `false`; always read via [isSharingInCircle].
     */
    val sharingEnabled: Boolean? = true
) {
    val isOwner: Boolean get() = role == ROLE_OWNER
    val isSharingInCircle: Boolean get() = sharingEnabled != false

    companion object {
        const val ROLE_OWNER = "owner"
        const val ROLE_MEMBER = "member"
    }
}

data class CircleGroup(
    val id: String = "",
    val name: String = "",
    val typeKey: String = CircleType.FAMILY.key,
    val ownerUid: String = "",
    val ownerIsPro: Boolean = false,
    val inviteCode: String = "",
    val createdAt: Long = 0L,
    val lastInteractedAt: Long = 0L,
    val members: Map<String, CircleMemberRecord> = emptyMap()
) {
    val type: CircleType get() = CircleType.fromKey(typeKey)

    fun isMemberSharing(uid: String): Boolean {
        return members[uid]?.isSharingInCircle ?: true
    }

    fun sortedMembers(): List<CircleMemberRecord> {
        return members.values.sortedWith(
            compareByDescending<CircleMemberRecord> { it.uid == ownerUid }
                .thenBy { it.joinedAt }
                .thenBy { it.uid }
        )
    }
}

data class CircleMemberUi(
    val uid: String,
    val displayName: String,
    val rawDisplayName: String = displayName,
    val hasCustomAlias: Boolean = false,
    val avatar: String,
    val isSelf: Boolean,
    val isOwner: Boolean,
    val lat: Double?,
    val lng: Double?,
    val address: String,
    val updatedAt: Long,
    val sharingEnabled: Boolean,
    val distanceMeters: Float?,
    val isLockedByDowngrade: Boolean,
    val circleId: String,
    val circleName: String,
    val batteryLevel: Int = -1,
    val isCharging: Boolean = false
) {
    fun hasValidLocation(): Boolean {
        val la = lat ?: return false
        val lo = lng ?: return false
        return !(la == 0.0 && lo == 0.0) && !la.isNaN() && !lo.isNaN()
    }
}
