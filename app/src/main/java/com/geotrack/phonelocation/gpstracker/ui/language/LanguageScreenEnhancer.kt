package com.geotrack.phonelocation.gpstracker.ui.language

import android.app.Activity
import android.util.Log
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cscmobi.libraryads.commons.utils.Constants as CscConstants
import com.cscmobi.libraryads.data.LanguageModel
import com.cscmobi.libraryads.views.adapters.LanguageAdapter
import com.cscmobi.libraryads.views.adapters.OnAdapterClick
import com.cscmobi.libraryads.views.language.CSCLanguageActivity
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper

/**
 * Enhances library-gma's [CSCLanguageActivity] with an expandable/collapsible parent-child
 * language selector while preserving 100% of library-gma's FO Ads (`native_language` ->
 * `native_language_click`), Onboarding preload, Done button, and Setting-mode callbacks.
 */
object LanguageScreenEnhancer {

    private const val TAG = "LanguageScreenEnhancer"

    fun attachIfLanguageActivity(activity: Activity) {
        if (activity !is CSCLanguageActivity) return
        val rcv = activity.findViewById<RecyclerView>(R.id.rcvLanguage) ?: return
        if (rcv.adapter is CollapsibleLanguageAdapter) return

        // Post once so CSCLanguageActivity.initView() has guaranteed finished binding its LanguageAdapter
        rcv.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            if (rcv.adapter is CollapsibleLanguageAdapter) return@post

            val originalAdapter = rcv.adapter as? LanguageAdapter ?: return@post
            val originalClick = extractOnAdapterClick(originalAdapter) ?: return@post

            val fromSetting = activity.intent?.getBooleanExtra(CscConstants.FROM_SETTING, false) == true
            val savedCode = LocaleHelper.getSavedLanguage(activity).takeIf { it.isNotBlank() }

            val groups = LanguageGroupItem.buildAllGroups()
            val initialSelected = if (fromSetting) savedCode else null
            val initialExpanded = if (fromSetting && !savedCode.isNullOrBlank()) {
                groups.firstOrNull { it.isExpandable && it.matchesCode(savedCode) }?.baseCode
            } else {
                null
            }

            val collapsibleAdapter = CollapsibleLanguageAdapter(
                groups = groups,
                initialSelectedCode = initialSelected,
                initialExpandedGroupCode = initialExpanded
            ) { group, chosenCode ->
                // Forward directly to library-gma's original OnAdapterClick so btnDone,
                // native_language_click swap, aniTap, currentLanguage, and Firebase events
                // all run identically to the stock SDK flow.
                val model = LanguageModel(
                    txtLanguage = group.nameRes,
                    icFlag = group.flagRes,
                    code = chosenCode,
                    isSelect = true
                )
                runCatching {
                    originalClick.onSelect(model)
                }.onFailure { e ->
                    Log.w(TAG, "Failed forwarding language selection to CSCLanguageActivity", e)
                }
            }

            if (rcv.layoutManager == null) {
                rcv.layoutManager = LinearLayoutManager(activity)
            }
            rcv.itemAnimator = null
            rcv.adapter = collapsibleAdapter

            if (initialExpanded != null) {
                val idx = groups.indexOfFirst { it.baseCode == initialExpanded }
                if (idx >= 0) rcv.scrollToPosition(idx)
            }
        }
    }

    private fun extractOnAdapterClick(adapter: LanguageAdapter): OnAdapterClick? {
        return runCatching {
            val field = LanguageAdapter::class.java.getDeclaredField("onAdapterClick").apply {
                isAccessible = true
            }
            field.get(adapter) as? OnAdapterClick
        }.onFailure { e ->
            Log.w(TAG, "Unable to read LanguageAdapter.onAdapterClick", e)
        }.getOrNull()
    }
}
