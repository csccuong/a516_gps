package com.geotrack.phonelocation.gpstracker.ui.app.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.data.model.CircleGroup
import com.geotrack.phonelocation.gpstracker.databinding.ItemCircleBinding

class CircleAdapter(
    private val onCircleClick: (CircleGroup, Boolean) -> Unit
) : RecyclerView.Adapter<CircleAdapter.VH>() {

    private var items: List<CircleGroup> = emptyList()
    private var lockedIds: Set<String> = emptySet()
    private var currentUid: String = ""
    private var globalSharingEnabled: Boolean = true

    fun submitList(
        list: List<CircleGroup>,
        locked: Set<String>,
        currentUid: String = "",
        globalSharingEnabled: Boolean = true
    ) {
        items = list
        lockedIds = locked
        this.currentUid = currentUid
        this.globalSharingEnabled = globalSharingEnabled
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemCircleBinding.inflate(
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

    inner class VH(private val b: ItemCircleBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(circle: CircleGroup) {
            val ctx = b.root.context
            val isLocked = lockedIds.contains(circle.id)

            b.ivCircleIcon.setImageResource(circle.type.iconRes)
            b.tvCircleName.text = circle.name

            if (isLocked) {
                b.rootCircleItem.alpha = 0.5f
                b.tvCircleMeta.text = ctx.getString(R.string.circle_locked_status)
                b.tvCircleHiddenPill.visibility = View.GONE
                b.ivCircleLock.visibility = View.VISIBLE
                b.ivCircleChevron.visibility = View.GONE
            } else {
                b.rootCircleItem.alpha = 1f
                b.tvCircleMeta.text = ctx.getString(R.string.member_count_format, circle.members.size)
                val isHiddenInCircle = !globalSharingEnabled ||
                    (currentUid.isNotBlank() && !circle.isMemberSharing(currentUid))
                b.tvCircleHiddenPill.visibility = if (isHiddenInCircle) View.VISIBLE else View.GONE
                b.ivCircleLock.visibility = View.GONE
                b.ivCircleChevron.visibility = View.VISIBLE
            }

            b.rootCircleItem.setOnClickListener {
                onCircleClick(circle, isLocked)
            }
        }
    }
}
