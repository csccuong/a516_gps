package com.geotrack.phonelocation.gpstracker.ui.tools

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.data.model.ZoneAlertItem
import com.geotrack.phonelocation.gpstracker.data.model.ZoneType
import com.geotrack.phonelocation.gpstracker.data.repository.ZoneAlertRepository
import com.geotrack.phonelocation.gpstracker.databinding.ItemAddressSuggestionBinding
import com.geotrack.phonelocation.gpstracker.databinding.ViewZonePickerOverlayBinding
import com.geotrack.phonelocation.gpstracker.util.GeocodePlaceResult
import com.geotrack.phonelocation.gpstracker.util.GeocoderHelper
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Interactive on-map Zone Alert creator (Life360 / Grab style):
 * - Top address search bar with live async Geocoder suggestions (flies camera to selected place)
 * - Fixed center teardrop pin + real-time GoogleMap preview circle following every pan/zoom
 * - Live radius slider (100m – 2.0km) & Safe/Danger color toggle resizing & tinting the map circle live
 * - Async reverse-geocoding showing the live street address of the zone center
 */
class ZoneMapPickerController(
    private val activity: Activity,
    private val binding: ViewZonePickerOverlayBinding,
    private val scope: LifecycleCoroutineScope,
    private val onMyLocationRequested: () -> LatLng?,
    private val onModeChanged: (active: Boolean) -> Unit,
    private val onZoneSaved: (ZoneAlertItem) -> Unit,
    private val onBackClicked: (() -> Unit)? = null
) {

    var isActive: Boolean = false
        private set

    private var googleMap: GoogleMap? = null
    private var previewCircle: Circle? = null
    private var selectedType: ZoneType = ZoneType.SAFE
    private var radiusMeters: Int = 300
    private var notifyEnter: Boolean = true
    private var notifyExit: Boolean = true
    private var currentCenter: LatLng = LatLng(21.0285, 105.8542)
    private var resolvedAddress: String = ""

    private var searchJob: Job? = null
    private var reverseGeocodeJob: Job? = null
    private var suppressSearchDebounce: Boolean = false

    private val suggestionAdapter = AddressSuggestionAdapter { place ->
        onSuggestionPicked(place)
    }

    init {
        binding.rvZoneAddressSuggestions.layoutManager = LinearLayoutManager(activity)
        binding.rvZoneAddressSuggestions.adapter = suggestionAdapter

        binding.btnZonePickerBack.setOnClickListener {
            if (onBackClicked != null) {
                onBackClicked.invoke()
            } else {
                exit()
            }
        }

        binding.btnZoneSearchClear.setOnClickListener {
            binding.edtZoneSearchAddress.setText("")
            hideSuggestions()
        }

        binding.btnZoneSearchGo.setOnClickListener {
            triggerAddressSearch(binding.edtZoneSearchAddress.text?.toString().orEmpty(), showNotFoundToast = true)
        }

        binding.edtZoneSearchAddress.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                triggerAddressSearch(binding.edtZoneSearchAddress.text?.toString().orEmpty(), showNotFoundToast = true)
                true
            } else {
                false
            }
        }

        binding.edtZoneSearchAddress.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty()
                binding.btnZoneSearchClear.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                if (suppressSearchDebounce) return
                searchJob?.cancel()
                if (q.trim().length < 3) {
                    hideSuggestions()
                    return
                }
                searchJob = scope.launch {
                    delay(450L)
                    triggerAddressSearch(q, showNotFoundToast = false)
                }
            }
        })

        binding.btnZonePickerMyLoc.setOnClickListener {
            hideKeyboard()
            hideSuggestions()
            val myLatLng = onMyLocationRequested()
            if (myLatLng != null) {
                currentCenter = myLatLng
                googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(myLatLng, 15.6f))
                updatePreviewCircle()
                scheduleReverseGeocode(myLatLng)
            }
        }

        binding.btnPickerTypeSafe.setOnClickListener {
            selectedType = ZoneType.SAFE
            renderTypeUi()
            updatePreviewCircle()
        }

        binding.btnPickerTypeDanger.setOnClickListener {
            selectedType = ZoneType.DANGER
            renderTypeUi()
            updatePreviewCircle()
        }

        binding.seekPickerRadius.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                radiusMeters = (progress + 1) * 100
                renderRadiusLabel()
                updatePreviewCircle()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.chipPickerEnter.setOnClickListener {
            notifyEnter = !notifyEnter
            renderNotifyChips()
        }

        binding.chipPickerExit.setOnClickListener {
            notifyExit = !notifyExit
            renderNotifyChips()
        }

        binding.btnPickerSaveZone.setOnClickListener { saveAndExit() }
    }

    fun attachMap(map: GoogleMap) {
        googleMap = map
        if (isActive) {
            updatePreviewCircle()
        }
    }

    fun enter(map: GoogleMap?, initialLatLng: LatLng?) {
        googleMap = map
        isActive = true
        selectedType = ZoneType.SAFE
        radiusMeters = 300
        notifyEnter = true
        notifyExit = true
        resolvedAddress = ""

        suppressSearchDebounce = true
        binding.edtZoneSearchAddress.setText("")
        suppressSearchDebounce = false
        binding.edtPickerZoneName.setText("")
        binding.seekPickerRadius.progress = 2
        hideSuggestions()

        currentCenter = initialLatLng
            ?: map?.cameraPosition?.target?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }
            ?: LatLng(21.0285, 105.8542)

        renderTypeUi()
        renderRadiusLabel()
        renderNotifyChips()
        binding.tvZonePickerAddress.text = activity.getString(R.string.zone_drag_map_hint)

        binding.rootZonePickerOverlay.visibility = View.VISIBLE
        onModeChanged(true)

        // Defer camera move slightly so padded viewport matches top/bottom cards cleanly
        binding.rootZonePickerOverlay.post {
            if (!isActive) return@post
            googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(currentCenter, 15.4f))
            updatePreviewCircle()
            scheduleReverseGeocode(currentCenter)
        }
    }

    fun exit() {
        if (!isActive) return
        isActive = false
        searchJob?.cancel()
        reverseGeocodeJob?.cancel()
        hideKeyboard()
        hideSuggestions()
        previewCircle?.remove()
        previewCircle = null
        binding.rootZonePickerOverlay.visibility = View.GONE
        onModeChanged(false)
    }

    fun destroy() {
        searchJob?.cancel()
        reverseGeocodeJob?.cancel()
        previewCircle?.remove()
        previewCircle = null
    }

    fun onMapCameraMoveStarted() {
        if (!isActive) return
        hideSuggestions()
        val liftY = -28f * activity.resources.displayMetrics.density
        binding.ivZonePickerCenterPin.animate()
            .translationY(liftY)
            .scaleX(1.08f)
            .scaleY(1.08f)
            .setDuration(140L)
            .start()
        binding.vZoneCenterShadow.animate()
            .scaleX(0.7f)
            .scaleY(0.7f)
            .alpha(0.25f)
            .setDuration(140L)
            .start()
    }

    fun onMapCameraMove() {
        if (!isActive) return
        val target = googleMap?.cameraPosition?.target ?: return
        currentCenter = target
        updatePreviewCircle()
    }

    fun onMapCameraIdle() {
        if (!isActive) return
        val restY = -19f * activity.resources.displayMetrics.density
        binding.ivZonePickerCenterPin.animate()
            .translationY(restY)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(160L)
            .start()
        binding.vZoneCenterShadow.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(0.45f)
            .setDuration(160L)
            .start()

        val target = googleMap?.cameraPosition?.target ?: return
        currentCenter = target
        updatePreviewCircle()
        scheduleReverseGeocode(target)
    }

    private fun triggerAddressSearch(query: String, showNotFoundToast: Boolean) {
        val clean = query.trim()
        if (clean.length < 2) return
        searchJob?.cancel()
        setSearchLoading(true)
        searchJob = scope.launch {
            val results = GeocoderHelper.searchAddress(activity, clean, maxResults = 5)
            setSearchLoading(false)
            if (!isActive) return@launch
            if (results.isEmpty()) {
                hideSuggestions()
                if (showNotFoundToast) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.zone_address_not_found),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                suggestionAdapter.submit(results)
                binding.cardZoneAddressSuggestions.visibility = View.VISIBLE
            }
        }
    }

    private fun onSuggestionPicked(place: GeocodePlaceResult) {
        hideKeyboard()
        hideSuggestions()
        suppressSearchDebounce = true
        binding.edtZoneSearchAddress.setText(place.title)
        binding.edtZoneSearchAddress.setSelection(place.title.length)
        suppressSearchDebounce = false

        resolvedAddress = place.fullAddress
        binding.tvZonePickerAddress.text = place.fullAddress
        if (binding.edtPickerZoneName.text.isNullOrBlank()) {
            binding.edtPickerZoneName.setText(place.title.take(32))
        }

        val target = LatLng(place.lat, place.lng)
        currentCenter = target
        googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15.6f))
        updatePreviewCircle()
    }

    private fun scheduleReverseGeocode(target: LatLng) {
        reverseGeocodeJob?.cancel()
        reverseGeocodeJob = scope.launch {
            delay(280L)
            val addr = GeocoderHelper.reverseGeocode(activity, target.latitude, target.longitude)
            if (!isActive) return@launch
            if (!addr.isNullOrBlank()) {
                resolvedAddress = addr
                binding.tvZonePickerAddress.text = addr
            } else {
                resolvedAddress = ""
                binding.tvZonePickerAddress.text = String.format(
                    Locale.US,
                    "%.5f, %.5f",
                    target.latitude,
                    target.longitude
                )
            }
        }
    }

    private fun updatePreviewCircle() {
        val map = googleMap ?: return
        val isDanger = selectedType == ZoneType.DANGER
        val strokeColor = if (isDanger) 0xDDF04438.toInt() else 0xDD12B76A.toInt()
        val fillColor = if (isDanger) 0x2DF04438 else 0x2D12B76A

        val existing = previewCircle
        if (existing != null) {
            existing.center = currentCenter
            existing.radius = radiusMeters.toDouble()
            existing.strokeColor = strokeColor
            existing.fillColor = fillColor
        } else {
            previewCircle = map.addCircle(
                CircleOptions()
                    .center(currentCenter)
                    .radius(radiusMeters.toDouble())
                    .strokeWidth(5f)
                    .strokeColor(strokeColor)
                    .fillColor(fillColor)
                    .zIndex(10f)
            )
        }
    }

    private fun renderTypeUi() {
        val isSafe = selectedType == ZoneType.SAFE
        val green = ContextCompat.getColor(activity, R.color.status_green)
        val red = ContextCompat.getColor(activity, R.color.status_red)
        val muted = ContextCompat.getColor(activity, R.color.app_text_secondary)

        binding.btnPickerTypeSafe.setBackgroundResource(if (isSafe) R.drawable.bg_segment_active else 0)
        binding.btnPickerTypeSafe.setTextColor(if (isSafe) green else muted)
        binding.btnPickerTypeDanger.setBackgroundResource(if (!isSafe) R.drawable.bg_segment_active else 0)
        binding.btnPickerTypeDanger.setTextColor(if (!isSafe) red else muted)

        val accent = if (isSafe) green else red
        binding.ivZonePickerCenterPin.imageTintList = ColorStateList.valueOf(accent)
        binding.ivPickerAddrIcon.imageTintList = ColorStateList.valueOf(accent)
    }

    private fun renderRadiusLabel() {
        binding.tvPickerRadiusValue.text = if (radiusMeters >= 1000) {
            String.format(Locale.US, "%.1f km", radiusMeters / 1000f)
        } else {
            "$radiusMeters m"
        }
    }

    private fun renderNotifyChips() {
        val primary = ContextCompat.getColor(activity, R.color.app_primary)
        val muted = ContextCompat.getColor(activity, R.color.app_text_secondary)

        binding.chipPickerEnter.setBackgroundResource(
            if (notifyEnter) R.drawable.bg_type_selected else R.drawable.bg_type_default
        )
        binding.chipPickerEnter.setTextColor(if (notifyEnter) primary else muted)

        binding.chipPickerExit.setBackgroundResource(
            if (notifyExit) R.drawable.bg_type_selected else R.drawable.bg_type_default
        )
        binding.chipPickerExit.setTextColor(if (notifyExit) primary else muted)
    }

    private fun saveAndExit() {
        val customName = binding.edtPickerZoneName.text?.toString().orEmpty().trim()
        val fallback = activity.getString(
            if (selectedType == ZoneType.SAFE) R.string.zone_safe else R.string.zone_danger
        )
        val created = ZoneAlertRepository.createZone(
            name = customName.ifBlank { fallback },
            lat = currentCenter.latitude,
            lng = currentCenter.longitude,
            radiusMeters = radiusMeters,
            type = selectedType,
            address = resolvedAddress,
            notifyEnter = notifyEnter,
            notifyExit = notifyExit
        )
        Toast.makeText(
            activity,
            activity.getString(R.string.zone_saved_toast, created.name),
            Toast.LENGTH_SHORT
        ).show()
        exit()
        onZoneSaved(created)
    }

    private fun setSearchLoading(loading: Boolean) {
        binding.ivZoneSearchIcon.visibility = if (loading) View.GONE else View.VISIBLE
        binding.progressZoneSearch.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun hideSuggestions() {
        binding.cardZoneAddressSuggestions.visibility = View.GONE
    }

    private fun hideKeyboard() {
        val view = activity.currentFocus ?: binding.edtZoneSearchAddress
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private class AddressSuggestionAdapter(
        private val onPick: (GeocodePlaceResult) -> Unit
    ) : RecyclerView.Adapter<AddressSuggestionAdapter.VH>() {

        private val items = mutableListOf<GeocodePlaceResult>()

        fun submit(list: List<GeocodePlaceResult>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemAddressSuggestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return VH(b)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.b.tvAddrTitle.text = item.title
            holder.b.tvAddrSubtitle.text = item.subtitle
            holder.b.root.setOnClickListener { onPick(item) }
        }

        class VH(val b: ItemAddressSuggestionBinding) : RecyclerView.ViewHolder(b.root)
    }
}
