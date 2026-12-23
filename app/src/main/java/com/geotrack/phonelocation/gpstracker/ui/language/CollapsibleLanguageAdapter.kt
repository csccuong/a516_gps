package com.geotrack.phonelocation.gpstracker.ui.language

import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.databinding.ItemLanguageChildBinding
import com.geotrack.phonelocation.gpstracker.databinding.ItemLanguageGroupBinding

/**
 * Collapsible (accordion) Language Adapter supporting parent language groups with nested
 * regional sub-languages (e.g. English -> US/UK/CA/AU, Español -> ES/MX/AR/CO, etc.)
 * plus direct single-tap languages.
 */
class CollapsibleLanguageAdapter(
    private val groups: List<LanguageGroupItem>,
    initialSelectedCode: String?,
    initialExpandedGroupCode: String?,
    private val onLanguageChosen: (group: LanguageGroupItem, chosenCode: String) -> Unit
) : RecyclerView.Adapter<CollapsibleLanguageAdapter.GroupViewHolder>() {

    private var selectedCode: String? = initialSelectedCode
    private var expandedBaseCode: String? = initialExpandedGroupCode
    private var attachedRecyclerView: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        attachedRecyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GroupViewHolder {
        val binding = ItemLanguageGroupBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return GroupViewHolder(binding)
    }

    override fun getItemCount(): Int = groups.size

    override fun onBindViewHolder(holder: GroupViewHolder, position: Int) {
        holder.bind(groups[position])
    }

    private fun toggleGroupExpanded(group: LanguageGroupItem) {
        val prevExpanded = expandedBaseCode
        val nextExpanded = if (prevExpanded == group.baseCode) null else group.baseCode
        expandedBaseCode = nextExpanded

        attachedRecyclerView?.let { rv ->
            TransitionManager.beginDelayedTransition(
                rv,
                AutoTransition().apply { duration = 180L }
            )
        }

        if (prevExpanded != null) {
            val prevIdx = groups.indexOfFirst { it.baseCode == prevExpanded }
            if (prevIdx >= 0) notifyItemChanged(prevIdx)
        }
        val currIdx = groups.indexOfFirst { it.baseCode == group.baseCode }
        if (currIdx >= 0) {
            notifyItemChanged(currIdx)
            if (nextExpanded != null) {
                attachedRecyclerView?.post {
                    attachedRecyclerView?.smoothScrollToPosition(currIdx)
                }
            }
        }
    }

    private fun selectLanguage(group: LanguageGroupItem, code: String) {
        val prevSelected = selectedCode
        selectedCode = code

        if (!prevSelected.isNullOrBlank()) {
            val prevIdx = groups.indexOfFirst { it.matchesCode(prevSelected) }
            if (prevIdx >= 0) notifyItemChanged(prevIdx)
        }
        val currIdx = groups.indexOfFirst { it.baseCode == group.baseCode }
        if (currIdx >= 0) notifyItemChanged(currIdx)

        onLanguageChosen(group, code)
    }

    inner class GroupViewHolder(
        private val b: ItemLanguageGroupBinding
    ) : RecyclerView.ViewHolder(b.root) {

        fun bind(group: LanguageGroupItem) {
            val ctx = b.root.context
            val isExpanded = group.isExpandable && expandedBaseCode == group.baseCode
            val matchedChild = group.findSubOption(selectedCode)
            val isSelectedGroup = if (group.isExpandable) {
                matchedChild != null && selectedCode != null && group.matchesCode(selectedCode)
            } else {
                group.matchesCode(selectedCode)
            }

            // Card border / surface state
            b.rootLangCard.setBackgroundResource(
                if (isExpanded || isSelectedGroup) R.drawable.bg_lang_card_active else R.drawable.bg_lang_card
            )

            // Icon: Translate (A/文) badge for multi-region parent groups, flag for single languages
            if (group.isExpandable) {
                b.ivLangTranslateIcon.visibility = View.VISIBLE
                b.ivLangFlag.visibility = View.GONE
            } else {
                b.ivLangTranslateIcon.visibility = View.GONE
                b.ivLangFlag.visibility = View.VISIBLE
                b.ivLangFlag.setImageResource(group.flagRes)
            }

            b.tvLangNative.text = group.nativeName
            if (isSelectedGroup && matchedChild != null) {
                b.tvLangSubtitle.text = "${group.englishName} · ${matchedChild.label}"
                b.tvLangSubtitle.setTextColor(ContextCompat.getColor(ctx, R.color.app_primary))
            } else {
                b.tvLangSubtitle.text = group.englishName
                b.tvLangSubtitle.setTextColor(ContextCompat.getColor(ctx, R.color.app_text_secondary))
            }

            if (group.isExpandable) {
                b.ivLangChevron.visibility = View.VISIBLE
                b.ivLangSingleRadio.visibility = View.GONE
                b.ivLangChevron.rotation = if (isExpanded) 180f else 0f
                b.ivLangChevron.setColorFilter(
                    ContextCompat.getColor(
                        ctx,
                        if (isExpanded || isSelectedGroup) R.color.app_primary else R.color.app_text_secondary
                    )
                )

                b.llLangHeader.setOnClickListener {
                    toggleGroupExpanded(group)
                }

                if (isExpanded) {
                    b.llSubLanguagesWrapper.visibility = View.VISIBLE
                    bindChildren(group)
                } else {
                    b.llSubLanguagesWrapper.visibility = View.GONE
                }
            } else {
                b.ivLangChevron.visibility = View.GONE
                b.llSubLanguagesWrapper.visibility = View.GONE
                b.ivLangSingleRadio.visibility = View.VISIBLE
                b.ivLangSingleRadio.setImageResource(
                    if (isSelectedGroup) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
                )
                b.llLangHeader.setOnClickListener {
                    selectLanguage(group, group.baseCode)
                }
            }
        }

        private fun bindChildren(group: LanguageGroupItem) {
            val container = b.llSubLanguagesContainer
            val inflater = LayoutInflater.from(container.context)
            val ctx = container.context
            container.removeAllViews()

            val activeChild = if (group.matchesCode(selectedCode)) {
                group.findSubOption(selectedCode)
            } else {
                null
            }

            group.subOptions.forEach { child ->
                val childBinding = ItemLanguageChildBinding.inflate(inflater, container, false)
                val isChildSelected = activeChild?.bcp47Code.equals(child.bcp47Code, ignoreCase = true)

                childBinding.rootLangChild.setBackgroundResource(
                    if (isChildSelected) R.drawable.bg_lang_child_selected else 0
                )
                childBinding.tvChildRegionCode.text = child.regionTag
                childBinding.tvChildRegionCode.setBackgroundResource(
                    if (isChildSelected) R.drawable.bg_lang_region_pill_selected else R.drawable.bg_lang_region_pill
                )
                childBinding.tvChildRegionCode.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isChildSelected) R.color.white else R.color.app_primary
                    )
                )
                childBinding.tvChildLabel.text = child.label
                childBinding.tvChildLabel.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isChildSelected) R.color.app_primary else R.color.app_text_primary
                    )
                )
                childBinding.ivChildRadio.setImageResource(
                    if (isChildSelected) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
                )
                childBinding.rootLangChild.setOnClickListener {
                    selectLanguage(group, child.bcp47Code)
                }
                container.addView(childBinding.root)
            }
        }
    }
}
