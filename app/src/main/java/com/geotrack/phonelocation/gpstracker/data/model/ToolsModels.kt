package com.geotrack.phonelocation.gpstracker.data.model

import com.geotrack.phonelocation.gpstracker.R

enum class ZoneType(val key: String) {
    SAFE("safe"),
    DANGER("danger");

    companion object {
        fun fromKey(key: String?): ZoneType {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SAFE
        }
    }
}

data class ZoneAlertItem(
    val id: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val radiusMeters: Int = 300,
    val typeKey: String = ZoneType.SAFE.key,
    val address: String = "",
    val notifyEnter: Boolean = true,
    val notifyExit: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    val type: ZoneType get() = ZoneType.fromKey(typeKey)
}

enum class ZoneTransitionType(val key: String) {
    ENTER("enter"),
    EXIT("exit");

    companion object {
        fun fromKey(key: String?): ZoneTransitionType {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: ENTER
        }
    }
}

data class ZoneAlertEvent(
    val id: String = "",
    val zoneId: String = "",
    val zoneName: String = "",
    val zoneTypeKey: String = ZoneType.SAFE.key,
    val memberUid: String = "",
    val memberName: String = "",
    val transitionKey: String = ZoneTransitionType.ENTER.key,
    val timestamp: Long = System.currentTimeMillis()
) {
    val zoneType: ZoneType get() = ZoneType.fromKey(zoneTypeKey)
    val transition: ZoneTransitionType get() = ZoneTransitionType.fromKey(transitionKey)
}

data class AreaCodeItem(
    val city: String,
    val stdCode: String,
    val countryName: String,
    val isdCode: String,
    val lat: Double,
    val lng: Double
)

data class CountryDialCode(
    val countryName: String,
    val isoCode: String,
    val isdCode: String,
    val lat: Double,
    val lng: Double,
    val areaCodes: List<AreaCodeItem> = emptyList(),
    val mobilePrefixHints: Map<String, String> = emptyMap()
)

data class PhoneLookupResult(
    val normalizedNumber: String,
    val countryName: String,
    val isoCode: String,
    val isdCode: String,
    val regionOrCarrier: String,
    val lat: Double,
    val lng: Double,
    val isValid: Boolean
)

data class SimNetworkInfo(
    val carrierName: String,
    val simCountryIso: String,
    val operatorCode: String,
    val simStateLabel: String,
    val networkTypeLabel: String,
    val isRoaming: Boolean
)

data class NearbyPlaceCategory(
    val id: String,
    val titleRes: Int,
    val mapQuery: String,
    val iconRes: Int
)

object NearbyPlaceCatalog {
    val categories: List<NearbyPlaceCategory> = listOf(
        NearbyPlaceCategory("hospital", R.string.nearby_hospital, "hospital", R.drawable.ic_nearby_hospital),
        NearbyPlaceCategory("pharmacy", R.string.nearby_pharmacy, "pharmacy", R.drawable.ic_nearby_pharmacy),
        NearbyPlaceCategory("police", R.string.nearby_police, "police station", R.drawable.ic_nearby_police),
        NearbyPlaceCategory("gas", R.string.nearby_gas, "gas station", R.drawable.ic_nearby_gas),
        NearbyPlaceCategory("atm", R.string.nearby_atm, "ATM", R.drawable.ic_nearby_atm),
        NearbyPlaceCategory("bank", R.string.nearby_bank, "bank", R.drawable.ic_nearby_bank),
        NearbyPlaceCategory("restaurant", R.string.nearby_restaurant, "restaurant", R.drawable.ic_nearby_restaurant),
        NearbyPlaceCategory("cafe", R.string.nearby_cafe, "coffee shop", R.drawable.ic_nearby_cafe),
        NearbyPlaceCategory("hotel", R.string.nearby_hotel, "hotel", R.drawable.ic_nearby_hotel),
        NearbyPlaceCategory("supermarket", R.string.nearby_supermarket, "supermarket", R.drawable.ic_nearby_market),
        NearbyPlaceCategory("parking", R.string.nearby_parking, "parking", R.drawable.ic_nearby_parking),
        NearbyPlaceCategory("bus", R.string.nearby_transit, "bus station", R.drawable.ic_nearby_transit)
    )
}
