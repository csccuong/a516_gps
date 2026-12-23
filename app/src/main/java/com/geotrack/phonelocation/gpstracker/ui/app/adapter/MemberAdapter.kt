package com.geotrack.phonelocation.gpstracker.ui.app.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.data.model.CircleMemberUi
import com.geotrack.phonelocation.gpstracker.databinding.ItemMemberBinding
import com.geotrack.phonelocation.gpstracker.util.getAvatarDrawable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MemberAdapter(
    private val showOwnerRemoveAction: Boolean = false,
    private val onMemberClick: (CircleMemberUi) -> Unit,
    private val onMemberLongClick: ((CircleMemberUi) -> Unit)? = null,
    private val onRemoveClick: ((CircleMemberUi) -> Unit)? = null
) : RecyclerView.Adapter<MemberAdapter.VH>() {

    private var items: List<CircleMemberUi> = emptyList()
    private var viewerIsOwner: Boolean = false

    fun submitList(list: List<CircleMemberUi>, isOwner: Boolean = false) {
        items = list
        viewerIsOwner = isOwner
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemMemberBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return VH(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    inner class VH(private val b: ItemMemberBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: CircleMemberUi) {
            val ctx = b.root.context
            b.ivMemberAvatar.setImageDrawable(ctx.getAvatarDrawable(item.avatar, item.displayName))

            b.tvMemberName.text = if (item.isSelf) {
                ctx.getString(R.string.you_suffix, item.displayName)
            } else {
                item.displayName
            }

            val batteryText = if (!item.isLockedByDowngrade) {
                formatBatteryText(item.batteryLevel, item.isCharging)
            } else {
                null
            }
            if (batteryText != null) {
                b.tvMemberBattery.visibility = View.VISIBLE
                b.tvMemberBattery.text = batteryText
                val colorRes = when {
                    item.isCharging -> R.color.status_green
                    item.batteryLevel <= 20 -> R.color.status_red
                    else -> R.color.app_primary
                }
                b.tvMemberBattery.setTextColor(ContextCompat.getColor(ctx, colorRes))
            } else {
                b.tvMemberBattery.visibility = View.GONE
            }

            val canRemove = showOwnerRemoveAction && viewerIsOwner && !item.isSelf
            if (item.isLockedByDowngrade) {
                b.rootMemberItem.alpha = 0.55f
                b.tvMemberSubtitle.text = ctx.getString(R.string.member_locked_label)
                b.ivMemberLock.visibility = View.VISIBLE
                b.ivMemberChevron.visibility = View.GONE
            } else {
                b.rootMemberItem.alpha = 1f
                b.ivMemberLock.visibility = View.GONE
                b.ivMemberChevron.visibility = View.VISIBLE
                b.tvMemberSubtitle.text = buildSubtitle(item)
            }
            b.btnMemberRemove.visibility = if (canRemove) View.VISIBLE else View.GONE
            b.btnMemberRemove.setOnClickListener { onRemoveClick?.invoke(item) }

            b.rootMemberItem.setOnClickListener {
                onMemberClick(item)
            }
            b.rootMemberItem.setOnLongClickListener {
                if (onMemberLongClick != null && !item.isSelf && !item.isLockedByDowngrade) {
                    onMemberLongClick.invoke(item)
                    true
                } else {
                    false
                }
            }
        }

        private fun buildSubtitle(item: CircleMemberUi): String {
            val ctx = b.root.context
            if (!item.sharingEnabled && !item.isSelf) {
                return ctx.getString(R.string.sharing_paused_label)
            }
            val parts = mutableListOf<String>()
            if (item.isSelf && !item.sharingEnabled) {
                parts.add(ctx.getString(R.string.circle_location_hidden_short))
            }
            if (item.address.isNotBlank()) {
                parts.add(item.address)
            } else if (item.updatedAt > 0L) {
                val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(item.updatedAt))
                parts.add(ctx.getString(R.string.since_time, timeStr))
            } else {
                parts.add(ctx.getString(R.string.locating))
            }

            item.distanceMeters?.let { meters ->
                val formatted = formatDistance(meters)
                parts.add(ctx.getString(R.string.distance_away, formatted))
            }

            if (item.updatedAt > 0L && item.address.isNotBlank()) {
                formatRelativeTime(ctx, item.updatedAt)?.let { parts.add(it) }
            }
            return parts.joinToString(" · ")
        }
    }

    companion object {
        fun formatDistance(meters: Float): String {
            return if (meters < 1000f) {
                "${meters.toInt()} m"
            } else {
                String.format(Locale.US, "%.1f km", meters / 1000f)
            }
        }

        fun formatBatteryText(level: Int, isCharging: Boolean): String? {
            if (level !in 0..100) return null
            return if (isCharging) "⚡$level%" else "$level%"
        }

        fun formatRelativeTime(context: Context, updatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String? {
            if (updatedAtMs <= 0L) return null
            val diffSec = ((nowMs - updatedAtMs).coerceAtLeast(0L)) / 1000L
            return when {
                diffSec < 60L -> context.getString(R.string.just_now)
                diffSec < 3600L -> context.getString(R.string.minutes_ago, (diffSec / 60L).toInt())
                diffSec < 86400L -> context.getString(R.string.hours_ago, (diffSec / 3600L).toInt())
                else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(updatedAtMs))
            }
        }
    }
}
