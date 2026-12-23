package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class GeocodePlaceResult(
    val title: String,
    val subtitle: String,
    val fullAddress: String,
    val lat: Double,
    val lng: Double
)

/**
 * Main-thread-safe, timeout-guarded wrapper around Android's [Geocoder] supporting both
 * API 33+ async callbacks and legacy API 24–32 on `Dispatchers.IO`.
 */
object GeocoderHelper {

    private const val TIMEOUT_MS = 5_000L

    suspend fun searchAddress(
        context: Context,
        query: String,
        maxResults: Int = 5
    ): List<GeocodePlaceResult> {
        val clean = query.trim()
        if (clean.length < 2 || !Geocoder.isPresent()) return emptyList()
        return withTimeoutOrNull(TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                    val raw = fetchFromLocationName(geocoder, clean, maxResults)
                    raw.mapNotNull { addr -> toPlaceResult(addr) }
                        .distinctBy { "${it.lat.toInt()}_${it.lng.toInt()}_${it.fullAddress}" }
                }.getOrDefault(emptyList())
            }
        }.orEmpty()
    }

    suspend fun reverseGeocode(
        context: Context,
        lat: Double,
        lng: Double
    ): String? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
                    val raw = fetchFromLocation(geocoder, lat, lng, 1)
                    raw.firstOrNull()?.let { formatAddress(it) }
                }.getOrNull()
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun fetchFromLocationName(
        geocoder: Geocoder,
        query: String,
        maxResults: Int
    ): List<Address> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(query, maxResults, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses)
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } else {
            geocoder.getFromLocationName(query, maxResults).orEmpty()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun fetchFromLocation(
        geocoder: Geocoder,
        lat: Double,
        lng: Double,
        maxResults: Int
    ): List<Address> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, maxResults, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses)
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } else {
            geocoder.getFromLocation(lat, lng, maxResults).orEmpty()
        }
    }

    private fun toPlaceResult(addr: Address): GeocodePlaceResult? {
        if (!addr.hasLatitude() || !addr.hasLongitude()) return null
        val full = formatAddress(addr)
        if (full.isBlank()) return null
        val primary = addr.featureName?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
            ?: addr.thoroughfare?.takeIf { it.isNotBlank() }
            ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
            ?: addr.locality?.takeIf { it.isNotBlank() }
            ?: full.substringBefore(",")
        val secondary = full.removePrefix(primary).trimStart(',', ' ').ifBlank { full }
        return GeocodePlaceResult(
            title = primary,
            subtitle = secondary,
            fullAddress = full,
            lat = addr.latitude,
            lng = addr.longitude
        )
    }

    private fun formatAddress(addr: Address): String {
        val line = addr.getAddressLine(0)?.trim()
        if (!line.isNullOrBlank()) return line
        return listOfNotNull(
            addr.featureName,
            addr.thoroughfare,
            addr.subAdminArea,
            addr.locality,
            addr.adminArea,
            addr.countryName
        ).map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", ")
    }
}
