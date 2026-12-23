package com.geotrack.phonelocation.gpstracker.ui.tools

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.data.model.AreaCodeItem
import com.geotrack.phonelocation.gpstracker.data.model.CountryDialCode
import com.geotrack.phonelocation.gpstracker.data.model.NearbyPlaceCatalog
import com.geotrack.phonelocation.gpstracker.data.model.NearbyPlaceCategory
import com.geotrack.phonelocation.gpstracker.data.model.PhoneLookupResult
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertEvent
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertItem
import com.geotrack.phonelocation.gpstracker.data.model.ZoneTransitionType
import com.geotrack.phonelocation.gpstracker.data.model.ZoneType
import com.geotrack.phonelocation.gpstracker.data.repository.PhoneCodeDirectory
import com.geotrack.phonelocation.gpstracker.data.repository.ZoneAlertRepository
import com.geotrack.phonelocation.gpstracker.databinding.DialogAlertHistoryBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogGuideBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogNearbyPlacesBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogNumberLocatorBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogSimInfoBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogStdIsdBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogTrafficFinderBinding
import com.geotrack.phonelocation.gpstracker.databinding.DialogZoneAlertBinding
import com.geotrack.phonelocation.gpstracker.databinding.ItemAlertEventBinding
import com.geotrack.phonelocation.gpstracker.databinding.ItemCodeRowBinding
import com.geotrack.phonelocation.gpstracker.databinding.ItemNearbyTileBinding
import com.geotrack.phonelocation.gpstracker.databinding.ItemZoneBinding
import com.geotrack.phonelocation.gpstracker.ui.common.AppActionDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Modular Figma-bottom sheet suite powering all 7 restored GPS Tools:
 * 1. Zone Alert (Safe/Danger geofences)
 * 2. Alert History
 * 3. Nearby Places
 * 4. Traffic Finder
 * 5. Number Locator
 * 6. STD / ISD Codes
 * 7. SIM Card Info & How-to-Use Guide
 */
object ToolsSheets {

    private fun prepareSheet(activity: Activity, view: View): BottomSheetDialog {
        return BottomSheetDialog(activity).apply {
            setContentView(view)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
            @Suppress("DEPRECATION")
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnShowListener {
                findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                    ?.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. Zone Alert List + Create/Edit Zone
    // -------------------------------------------------------------------------

    fun showZoneAlertList(
        activity: Activity,
        onCreateZoneRequested: () -> Unit,
        onFocusZoneOnMap: (ZoneAlertItem) -> Unit,
        onZonesChanged: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogZoneAlertBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        var adapter: ZoneAdapter? = null
        fun refreshList() {
            val zones = ZoneAlertRepository.zones.value
            b.llZoneEmpty.visibility = if (zones.isEmpty()) View.VISIBLE else View.GONE
            b.rvZones.visibility = if (zones.isEmpty()) View.GONE else View.VISIBLE
            adapter?.submit(zones)
            onZonesChanged()
        }

        adapter = ZoneAdapter(
            onClick = { zone ->
                dialog.dismiss()
                onFocusZoneOnMap(zone)
            },
            onToggle = { zone, enabled ->
                ZoneAlertRepository.toggleZoneEnabled(zone.id, enabled)
                onZonesChanged()
            },
            onDelete = { zone ->
                AppActionDialog.show(
                    activity,
                    AppActionDialog.Config(
                        tone = AppActionDialog.Tone.DANGER,
                        iconRes = R.drawable.ic_delete,
                        title = activity.getString(R.string.tool_zone_alert),
                        message = activity.getString(R.string.zone_delete_confirm, zone.name),
                        primaryText = activity.getString(android.R.string.ok),
                        onPrimary = {
                            ZoneAlertRepository.deleteZone(zone.id)
                            refreshList()
                        },
                        secondaryText = activity.getString(R.string.cancel)
                    )
                )
            }
        )

        b.rvZones.layoutManager = LinearLayoutManager(activity)
        b.rvZones.adapter = adapter
        b.btnZoneSheetClose.setOnClickListener { dialog.dismiss() }
        b.btnAddZone.setOnClickListener {
            dialog.dismiss()
            onCreateZoneRequested()
        }

        refreshList()
        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 2. Alert History
    // -------------------------------------------------------------------------

    fun showAlertHistory(activity: Activity, onHistoryCleared: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogAlertHistoryBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        val adapter = AlertHistoryAdapter(activity)
        fun refresh() {
            val list = ZoneAlertRepository.alertHistory.value
            b.llHistoryEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            b.rvAlertHistory.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
            b.btnClearAlertHistory.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
            adapter.submit(list)
        }

        b.rvAlertHistory.layoutManager = LinearLayoutManager(activity)
        b.rvAlertHistory.adapter = adapter
        b.btnAlertHistoryClose.setOnClickListener { dialog.dismiss() }
        b.btnClearAlertHistory.setOnClickListener {
            AppActionDialog.show(
                activity,
                AppActionDialog.Config(
                    tone = AppActionDialog.Tone.DANGER,
                    iconRes = R.drawable.ic_delete,
                    title = activity.getString(R.string.tool_alert_history),
                    message = activity.getString(R.string.history_clear_confirm),
                    primaryText = activity.getString(R.string.clear),
                    onPrimary = {
                        ZoneAlertRepository.clearAlertHistory()
                        refresh()
                        onHistoryCleared()
                    },
                    secondaryText = activity.getString(R.string.cancel)
                )
            )
        }

        refresh()
        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 3. Nearby Places
    // -------------------------------------------------------------------------

    fun openNearbyQuery(
        activity: Activity,
        currentLatLng: Pair<Double, Double>?,
        query: String
    ) {
        val clean = query.trim()
        if (clean.isEmpty() || activity.isFinishing || activity.isDestroyed) return
        AdsManager.disableAOA()
        val geoUri = if (currentLatLng != null) {
            Uri.parse("geo:${currentLatLng.first},${currentLatLng.second}?q=${Uri.encode(clean)}")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
        }
        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        runCatching { activity.startActivity(mapIntent) }.onFailure {
            val webUrl = "https://www.google.com/maps/search/?api=1&query=${Uri.encode(clean)}"
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))) }
        }
    }

    fun showNearbyPlaces(activity: Activity, currentLatLng: Pair<Double, Double>?) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogNearbyPlacesBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        fun openMapsQuery(query: String) {
            val clean = query.trim()
            if (clean.isEmpty()) return
            dialog.dismiss()
            openNearbyQuery(activity, currentLatLng, clean)
        }

        b.btnNearbyClose.setOnClickListener { dialog.dismiss() }
        b.btnNearbyGo.setOnClickListener { openMapsQuery(b.edtNearbyCustom.text?.toString().orEmpty()) }
        b.edtNearbyCustom.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                openMapsQuery(b.edtNearbyCustom.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        b.rvNearbyCategories.layoutManager = GridLayoutManager(activity, 3)
        b.rvNearbyCategories.adapter = NearbyAdapter(NearbyPlaceCatalog.categories) { cat ->
            openMapsQuery(cat.mapQuery)
        }

        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 4. Traffic Finder
    // -------------------------------------------------------------------------

    fun showTrafficFinder(
        activity: Activity,
        currentLatLng: Pair<Double, Double>?,
        onTrafficToggled: (Boolean) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogTrafficFinderBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        b.switchTrafficOverlay.isChecked = ZoneAlertRepository.trafficLayerEnabled.value
        b.switchTrafficOverlay.setOnCheckedChangeListener { _, isChecked ->
            ZoneAlertRepository.setTrafficLayerEnabled(isChecked)
            onTrafficToggled(isChecked)
        }

        fun checkDestinationTraffic() {
            val dest = b.edtTrafficDestination.text?.toString().orEmpty().trim()
            if (dest.isEmpty()) {
                ZoneAlertRepository.setTrafficLayerEnabled(true)
                onTrafficToggled(true)
                dialog.dismiss()
                return
            }
            dialog.dismiss()
            AdsManager.disableAOA()
            val originParam = currentLatLng?.let { "&origin=${it.first},${it.second}" }.orEmpty()
            val url = "https://www.google.com/maps/dir/?api=1$originParam&destination=${Uri.encode(dest)}&travelmode=driving"
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }

        b.btnTrafficClose.setOnClickListener { dialog.dismiss() }
        b.btnTrafficCheckRoute.setOnClickListener { checkDestinationTraffic() }
        b.edtTrafficDestination.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                checkDestinationTraffic()
                true
            } else {
                false
            }
        }

        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 5. Number Locator
    // -------------------------------------------------------------------------

    fun showNumberLocator(
        activity: Activity,
        onViewResultOnMap: (PhoneLookupResult) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogNumberLocatorBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        var lastResult: PhoneLookupResult? = null

        fun runLookup() {
            val raw = b.edtPhoneLookup.text?.toString().orEmpty()
            val result = PhoneCodeDirectory.lookupPhoneNumber(raw)
            if (!result.isValid) {
                b.cardLookupResult.visibility = View.GONE
                b.tvNumberLookupError.text = activity.getString(R.string.number_invalid_err)
                b.tvNumberLookupError.visibility = View.VISIBLE
                lastResult = null
            } else {
                b.tvNumberLookupError.visibility = View.GONE
                b.tvLookupCountry.text = "${result.countryName} (${result.isdCode})"
                b.tvLookupRegion.text = "${result.regionOrCarrier} · ${result.normalizedNumber}"
                b.cardLookupResult.visibility = View.VISIBLE
                lastResult = result
            }
        }

        b.btnNumberLocatorClose.setOnClickListener { dialog.dismiss() }
        b.btnLookupNumber.setOnClickListener { runLookup() }
        b.edtPhoneLookup.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runLookup()
                true
            } else {
                false
            }
        }
        b.btnLookupViewMap.setOnClickListener {
            val res = lastResult ?: return@setOnClickListener
            dialog.dismiss()
            onViewResultOnMap(res)
        }

        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 6. STD / ISD Codes
    // -------------------------------------------------------------------------

    fun showStdIsdCodes(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogStdIsdBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        var showingStd = false
        val adapter = DialCodeAdapter { label, code ->
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, code))
            Toast.makeText(activity, activity.getString(R.string.copied_value, code), Toast.LENGTH_SHORT).show()
        }

        fun refresh() {
            val q = b.edtSearchCodes.text?.toString().orEmpty()
            val activeColor = ContextCompat.getColor(activity, R.color.app_primary)
            val inactiveColor = ContextCompat.getColor(activity, R.color.app_text_secondary)
            b.tabIsdCodes.setBackgroundResource(if (!showingStd) R.drawable.bg_segment_active else 0)
            b.tabIsdCodes.setTextColor(if (!showingStd) activeColor else inactiveColor)
            b.tabStdCodes.setBackgroundResource(if (showingStd) R.drawable.bg_segment_active else 0)
            b.tabStdCodes.setTextColor(if (showingStd) activeColor else inactiveColor)

            if (!showingStd) {
                adapter.submitIsd(PhoneCodeDirectory.searchIsdCodes(q))
            } else {
                adapter.submitStd(PhoneCodeDirectory.searchStdCodes(q))
            }
        }

        b.rvDialCodes.layoutManager = LinearLayoutManager(activity)
        b.rvDialCodes.adapter = adapter
        b.btnStdIsdClose.setOnClickListener { dialog.dismiss() }
        b.tabIsdCodes.setOnClickListener {
            showingStd = false
            refresh()
        }
        b.tabStdCodes.setOnClickListener {
            showingStd = true
            refresh()
        }
        b.edtSearchCodes.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = refresh()
            override fun afterTextChanged(s: Editable?) = Unit
        })

        refresh()
        dialog.show()
    }

    // -------------------------------------------------------------------------
    // 7. SIM Card Info & How-to-Use Guide
    // -------------------------------------------------------------------------

    fun showSimCardInfo(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogSimInfoBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)

        val info = PhoneCodeDirectory.readSimNetworkInfo(activity)
        b.tvSimCarrier.text = info.carrierName
        b.tvSimCountry.text = info.simCountryIso
        b.tvSimOperatorCode.text = info.operatorCode
        b.tvSimState.text = info.simStateLabel
        b.tvSimNetwork.text = info.networkTypeLabel

        b.btnSimInfoClose.setOnClickListener { dialog.dismiss() }
        b.btnSimDone.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun showHowToUseGuide(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val b = DialogGuideBinding.inflate(LayoutInflater.from(activity))
        val dialog = prepareSheet(activity, b.root)
        b.btnGuideClose.setOnClickListener { dialog.dismiss() }
        b.btnGuideDone.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    // -------------------------------------------------------------------------
    // Internal Lightweight Adapters
    // -------------------------------------------------------------------------

    private class ZoneAdapter(
        private val onClick: (ZoneAlertItem) -> Unit,
        private val onToggle: (ZoneAlertItem, Boolean) -> Unit,
        private val onDelete: (ZoneAlertItem) -> Unit
    ) : RecyclerView.Adapter<ZoneAdapter.VH>() {

        private val items = mutableListOf<ZoneAlertItem>()

        fun submit(list: List<ZoneAlertItem>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemZoneBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val ctx = holder.b.root.context
            holder.b.tvZoneName.text = item.name
            val typeLabel = ctx.getString(
                if (item.type == ZoneType.SAFE) R.string.zone_safe else R.string.zone_danger
            )
            val addrPart = item.address.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            holder.b.tvZoneMeta.text = "$typeLabel · ${item.radiusMeters}m$addrPart"
            val isDanger = item.type == ZoneType.DANGER
            holder.b.flZoneTypeDot.setBackgroundResource(
                if (isDanger) R.drawable.bg_dialog_badge_danger else R.drawable.bg_dialog_badge_primary
            )
            holder.b.ivZoneTypeIcon.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(ctx, if (isDanger) R.color.status_red else R.color.status_green)
            )
            holder.b.switchZoneEnabled.setOnCheckedChangeListener(null)
            holder.b.switchZoneEnabled.isChecked = item.isEnabled
            holder.b.switchZoneEnabled.setOnCheckedChangeListener { _, checked ->
                onToggle(item, checked)
            }
            holder.b.root.setOnClickListener { onClick(item) }
            holder.b.btnZoneDelete.setOnClickListener { onDelete(item) }
        }

        class VH(val b: ItemZoneBinding) : RecyclerView.ViewHolder(b.root)
    }

    private class AlertHistoryAdapter(
        private val context: Context
    ) : RecyclerView.Adapter<AlertHistoryAdapter.VH>() {

        private val items = mutableListOf<ZoneAlertEvent>()

        fun submit(list: List<ZoneAlertEvent>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemAlertEventBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ev = items[position]
            holder.b.tvEventMessage.text = if (ev.transition == ZoneTransitionType.ENTER) {
                context.getString(R.string.zone_event_entered, ev.memberName, ev.zoneName)
            } else {
                context.getString(R.string.zone_event_exited, ev.memberName, ev.zoneName)
            }
            holder.b.tvEventTime.text = DateUtils.getRelativeTimeSpanString(
                ev.timestamp,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            holder.b.dotEventType.setBackgroundResource(
                if (ev.zoneType == ZoneType.DANGER) R.drawable.bg_danger_button else R.drawable.bg_dot_green
            )
        }

        class VH(val b: ItemAlertEventBinding) : RecyclerView.ViewHolder(b.root)
    }

    private class NearbyAdapter(
        private val items: List<NearbyPlaceCategory>,
        private val onClick: (NearbyPlaceCategory) -> Unit
    ) : RecyclerView.Adapter<NearbyAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemNearbyTileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.b.ivNearbyIcon.setImageResource(item.iconRes)
            holder.b.tvNearbyTitle.setText(item.titleRes)
            holder.b.root.setOnClickListener { onClick(item) }
        }

        class VH(val b: ItemNearbyTileBinding) : RecyclerView.ViewHolder(b.root)
    }

    private class DialCodeAdapter(
        private val onCopy: (label: String, code: String) -> Unit
    ) : RecyclerView.Adapter<DialCodeAdapter.VH>() {

        private data class Row(val primary: String, val secondary: String, val code: String)
        private val rows = mutableListOf<Row>()

        fun submitIsd(list: List<CountryDialCode>) {
            rows.clear()
            list.forEach { rows += Row(it.countryName, it.isoCode, it.isdCode) }
            notifyDataSetChanged()
        }

        fun submitStd(list: List<AreaCodeItem>) {
            rows.clear()
            list.forEach { rows += Row(it.city, "${it.countryName} (${it.isdCode})", it.stdCode) }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemCodeRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = rows[position]
            holder.b.tvCodePrimary.text = row.primary
            holder.b.tvCodeSecondary.text = row.secondary
            holder.b.tvCodeValue.text = row.code
            holder.b.root.setOnClickListener { onCopy(row.primary, row.code) }
        }

        class VH(val b: ItemCodeRowBinding) : RecyclerView.ViewHolder(b.root)
    }
}
