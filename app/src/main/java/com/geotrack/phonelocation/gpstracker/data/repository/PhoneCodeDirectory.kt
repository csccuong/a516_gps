package com.geotrack.phonelocation.gpstracker.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager
import com.geotrack.phonelocation.gpstracker.data.model.AreaCodeItem
import com.geotrack.phonelocation.gpstracker.data.model.CountryDialCode
import com.geotrack.phonelocation.gpstracker.data.model.PhoneLookupResult
import com.geotrack.phonelocation.gpstracker.data.model.SimNetworkInfo

/**
 * Offline global ISD/STD directory, phone number prefix lookup, and permission-safe SIM/Network reader.
 * Zero extra dependencies, zero dangerous runtime permissions (fully compliant with Google Play Policy).
 */
object PhoneCodeDirectory {

    val countries: List<CountryDialCode> = listOf(
        CountryDialCode(
            countryName = "United States / Canada",
            isoCode = "US",
            isdCode = "+1",
            lat = 39.8283,
            lng = -98.5795,
            areaCodes = listOf(
                AreaCodeItem("New York", "212", "United States", "+1", 40.7128, -74.0060),
                AreaCodeItem("Los Angeles", "213", "United States", "+1", 34.0522, -118.2437),
                AreaCodeItem("Chicago", "312", "United States", "+1", 41.8781, -87.6298),
                AreaCodeItem("San Francisco", "415", "United States", "+1", 37.7749, -122.4194),
                AreaCodeItem("Houston", "713", "United States", "+1", 29.7604, -95.3698),
                AreaCodeItem("Miami", "305", "United States", "+1", 25.7617, -80.1918),
                AreaCodeItem("Seattle", "206", "United States", "+1", 47.6062, -122.3321),
                AreaCodeItem("Toronto", "416", "Canada", "+1", 43.6532, -79.3832),
                AreaCodeItem("Vancouver", "604", "Canada", "+1", 49.2827, -123.1207)
            )
        ),
        CountryDialCode(
            countryName = "Vietnam",
            isoCode = "VN",
            isdCode = "+84",
            lat = 16.0544,
            lng = 108.2022,
            areaCodes = listOf(
                AreaCodeItem("Hanoi", "24", "Vietnam", "+84", 21.0285, 105.8542),
                AreaCodeItem("Ho Chi Minh City", "28", "Vietnam", "+84", 10.8231, 106.6297),
                AreaCodeItem("Da Nang", "236", "Vietnam", "+84", 16.0544, 108.2022),
                AreaCodeItem("Hai Phong", "225", "Vietnam", "+84", 20.8449, 106.6881),
                AreaCodeItem("Can Tho", "292", "Vietnam", "+84", 10.0452, 105.7469)
            ),
            mobilePrefixHints = mapOf(
                "32" to "Viettel", "33" to "Viettel", "34" to "Viettel", "35" to "Viettel",
                "36" to "Viettel", "37" to "Viettel", "38" to "Viettel", "39" to "Viettel",
                "86" to "Viettel", "96" to "Viettel", "97" to "Viettel", "98" to "Viettel",
                "81" to "VinaPhone", "82" to "VinaPhone", "83" to "VinaPhone", "84" to "VinaPhone",
                "85" to "VinaPhone", "88" to "VinaPhone", "91" to "VinaPhone", "94" to "VinaPhone",
                "70" to "MobiFone", "76" to "MobiFone", "77" to "MobiFone", "78" to "MobiFone",
                "79" to "MobiFone", "89" to "MobiFone", "90" to "MobiFone", "93" to "MobiFone"
            )
        ),
        CountryDialCode(
            countryName = "United Kingdom",
            isoCode = "GB",
            isdCode = "+44",
            lat = 54.7024,
            lng = -3.2766,
            areaCodes = listOf(
                AreaCodeItem("London", "20", "United Kingdom", "+44", 51.5074, -0.1278),
                AreaCodeItem("Manchester", "161", "United Kingdom", "+44", 53.4808, -2.2426),
                AreaCodeItem("Birmingham", "121", "United Kingdom", "+44", 52.4862, -1.8904),
                AreaCodeItem("Edinburgh", "131", "United Kingdom", "+44", 55.9533, -3.1883)
            ),
            mobilePrefixHints = mapOf("7" to "UK Mobile")
        ),
        CountryDialCode(
            countryName = "India",
            isoCode = "IN",
            isdCode = "+91",
            lat = 20.5937,
            lng = 78.9629,
            areaCodes = listOf(
                AreaCodeItem("New Delhi", "11", "India", "+91", 28.6139, 77.2090),
                AreaCodeItem("Mumbai", "22", "India", "+91", 19.0760, 72.8777),
                AreaCodeItem("Bengaluru", "80", "India", "+91", 12.9716, 77.5946),
                AreaCodeItem("Kolkata", "33", "India", "+91", 22.5726, 88.3639),
                AreaCodeItem("Chennai", "44", "India", "+91", 13.0827, 80.2707),
                AreaCodeItem("Hyderabad", "40", "India", "+91", 17.3850, 78.4867)
            ),
            mobilePrefixHints = mapOf("9" to "India Mobile", "8" to "India Mobile", "7" to "India Mobile", "6" to "Jio / Mobile")
        ),
        CountryDialCode(
            countryName = "Germany",
            isoCode = "DE",
            isdCode = "+49",
            lat = 51.1657,
            lng = 10.4515,
            areaCodes = listOf(
                AreaCodeItem("Berlin", "30", "Germany", "+49", 52.5200, 13.4050),
                AreaCodeItem("Munich", "89", "Germany", "+49", 48.1351, 11.5820),
                AreaCodeItem("Frankfurt", "69", "Germany", "+49", 50.1109, 8.6821),
                AreaCodeItem("Hamburg", "40", "Germany", "+49", 53.5511, 9.9937)
            ),
            mobilePrefixHints = mapOf("15" to "Germany Mobile", "16" to "Germany Mobile", "17" to "Germany Mobile")
        ),
        CountryDialCode(
            countryName = "France",
            isoCode = "FR",
            isdCode = "+33",
            lat = 46.2276,
            lng = 2.2137,
            areaCodes = listOf(
                AreaCodeItem("Paris", "1", "France", "+33", 48.8566, 2.3522),
                AreaCodeItem("Lyon", "4", "France", "+33", 45.7640, 4.8357),
                AreaCodeItem("Marseille", "491", "France", "+33", 43.2965, 5.3698)
            ),
            mobilePrefixHints = mapOf("6" to "France Mobile", "7" to "France Mobile")
        ),
        CountryDialCode(
            countryName = "Japan",
            isoCode = "JP",
            isdCode = "+81",
            lat = 36.2048,
            lng = 138.2529,
            areaCodes = listOf(
                AreaCodeItem("Tokyo", "3", "Japan", "+81", 35.6762, 139.6503),
                AreaCodeItem("Osaka", "6", "Japan", "+81", 34.6937, 135.5023),
                AreaCodeItem("Nagoya", "52", "Japan", "+81", 35.1815, 136.9066),
                AreaCodeItem("Kyoto", "75", "Japan", "+81", 35.0116, 135.7681)
            ),
            mobilePrefixHints = mapOf("70" to "Japan Mobile", "80" to "Japan Mobile", "90" to "Japan Mobile")
        ),
        CountryDialCode(
            countryName = "South Korea",
            isoCode = "KR",
            isdCode = "+82",
            lat = 35.9078,
            lng = 127.7669,
            areaCodes = listOf(
                AreaCodeItem("Seoul", "2", "South Korea", "+82", 37.5665, 126.9780),
                AreaCodeItem("Busan", "51", "South Korea", "+82", 35.1796, 129.0756),
                AreaCodeItem("Incheon", "32", "South Korea", "+82", 37.4563, 126.7052)
            ),
            mobilePrefixHints = mapOf("10" to "Korea Mobile")
        ),
        CountryDialCode(
            countryName = "Australia",
            isoCode = "AU",
            isdCode = "+61",
            lat = -25.2744,
            lng = 133.7751,
            areaCodes = listOf(
                AreaCodeItem("Sydney", "2", "Australia", "+61", -33.8688, 151.2093),
                AreaCodeItem("Melbourne", "3", "Australia", "+61", -37.8136, 144.9631),
                AreaCodeItem("Brisbane", "7", "Australia", "+61", -27.4698, 153.0251)
            ),
            mobilePrefixHints = mapOf("4" to "Australia Mobile")
        ),
        CountryDialCode(
            countryName = "China",
            isoCode = "CN",
            isdCode = "+86",
            lat = 35.8617,
            lng = 104.1954,
            areaCodes = listOf(
                AreaCodeItem("Beijing", "10", "China", "+86", 39.9042, 116.4074),
                AreaCodeItem("Shanghai", "21", "China", "+86", 31.2304, 121.4737),
                AreaCodeItem("Guangzhou", "20", "China", "+86", 23.1291, 113.2644),
                AreaCodeItem("Shenzhen", "755", "China", "+86", 22.5431, 114.0579)
            ),
            mobilePrefixHints = mapOf("13" to "China Mobile", "15" to "China Mobile", "18" to "China Mobile")
        ),
        CountryDialCode(
            countryName = "Taiwan",
            isoCode = "TW",
            isdCode = "+886",
            lat = 23.6978,
            lng = 120.9605,
            areaCodes = listOf(
                AreaCodeItem("Taipei", "2", "Taiwan", "+886", 25.0330, 121.5654),
                AreaCodeItem("Kaohsiung", "7", "Taiwan", "+886", 22.6273, 120.3014)
            )
        ),
        CountryDialCode(
            countryName = "Thailand",
            isoCode = "TH",
            isdCode = "+66",
            lat = 15.8700,
            lng = 100.9925,
            areaCodes = listOf(
                AreaCodeItem("Bangkok", "2", "Thailand", "+66", 13.7563, 100.5018),
                AreaCodeItem("Chiang Mai", "53", "Thailand", "+66", 18.7883, 98.9853)
            ),
            mobilePrefixHints = mapOf("8" to "Thailand Mobile", "9" to "Thailand Mobile", "6" to "Thailand Mobile")
        ),
        CountryDialCode(
            countryName = "Indonesia",
            isoCode = "ID",
            isdCode = "+62",
            lat = -0.7893,
            lng = 113.9213,
            areaCodes = listOf(
                AreaCodeItem("Jakarta", "21", "Indonesia", "+62", -6.2088, 106.8456),
                AreaCodeItem("Surabaya", "31", "Indonesia", "+62", -7.2575, 112.7521),
                AreaCodeItem("Bali (Denpasar)", "361", "Indonesia", "+62", -8.6500, 115.2167)
            ),
            mobilePrefixHints = mapOf("8" to "Indonesia Mobile")
        ),
        CountryDialCode(
            countryName = "Brazil",
            isoCode = "BR",
            isdCode = "+55",
            lat = -14.2350,
            lng = -51.9253,
            areaCodes = listOf(
                AreaCodeItem("Sao Paulo", "11", "Brazil", "+55", -23.5505, -46.6333),
                AreaCodeItem("Rio de Janeiro", "21", "Brazil", "+55", -22.9068, -43.1729)
            )
        ),
        CountryDialCode(
            countryName = "Spain",
            isoCode = "ES",
            isdCode = "+34",
            lat = 40.4637,
            lng = -3.7492,
            areaCodes = listOf(
                AreaCodeItem("Madrid", "91", "Spain", "+34", 40.4168, -3.7038),
                AreaCodeItem("Barcelona", "93", "Spain", "+34", 41.3874, 2.1686)
            )
        ),
        CountryDialCode(
            countryName = "Italy",
            isoCode = "IT",
            isdCode = "+39",
            lat = 41.8719,
            lng = 12.5674,
            areaCodes = listOf(
                AreaCodeItem("Rome", "06", "Italy", "+39", 41.9028, 12.4964),
                AreaCodeItem("Milan", "02", "Italy", "+39", 45.4642, 9.1900)
            )
        ),
        CountryDialCode(
            countryName = "Russia / Kazakhstan",
            isoCode = "RU",
            isdCode = "+7",
            lat = 55.7558,
            lng = 37.6173,
            areaCodes = listOf(
                AreaCodeItem("Moscow", "495", "Russia", "+7", 55.7558, 37.6173),
                AreaCodeItem("Saint Petersburg", "812", "Russia", "+7", 59.9311, 30.3609),
                AreaCodeItem("Almaty", "727", "Kazakhstan", "+7", 43.2220, 76.8512)
            )
        ),
        CountryDialCode("Turkey", "TR", "+90", 38.9637, 35.2433, listOf(AreaCodeItem("Istanbul", "212", "Turkey", "+90", 41.0082, 28.9784))),
        CountryDialCode("Poland", "PL", "+48", 51.9194, 19.1451, listOf(AreaCodeItem("Warsaw", "22", "Poland", "+48", 52.2297, 21.0122))),
        CountryDialCode("Ukraine", "UA", "+380", 48.3794, 31.1656, listOf(AreaCodeItem("Kyiv", "44", "Ukraine", "+380", 50.4501, 30.5234))),
        CountryDialCode("Saudi Arabia", "SA", "+966", 23.8859, 45.0792, listOf(AreaCodeItem("Riyadh", "11", "Saudi Arabia", "+966", 24.7136, 46.6753))),
        CountryDialCode("United Arab Emirates", "AE", "+971", 23.4241, 53.8478, listOf(AreaCodeItem("Dubai", "4", "UAE", "+971", 25.2048, 55.2708))),
        CountryDialCode("Egypt", "EG", "+20", 26.8206, 30.8025, listOf(AreaCodeItem("Cairo", "2", "Egypt", "+20", 30.0444, 31.2357))),
        CountryDialCode("Singapore", "SG", "+65", 1.3521, 103.8198),
        CountryDialCode("Malaysia", "MY", "+60", 4.2105, 101.9758, listOf(AreaCodeItem("Kuala Lumpur", "3", "Malaysia", "+60", 3.1390, 101.6869))),
        CountryDialCode("Philippines", "PH", "+63", 12.8797, 121.7740, listOf(AreaCodeItem("Manila", "2", "Philippines", "+63", 14.5995, 120.9842))),
        CountryDialCode("Mexico", "MX", "+52", 23.6345, -102.5528, listOf(AreaCodeItem("Mexico City", "55", "Mexico", "+52", 19.4326, -99.1332))),
        CountryDialCode("Argentina", "AR", "+54", -38.4161, -63.6167, listOf(AreaCodeItem("Buenos Aires", "11", "Argentina", "+54", -34.6037, -58.3816))),
        CountryDialCode("Portugal", "PT", "+351", 39.3999, -8.2245, listOf(AreaCodeItem("Lisbon", "21", "Portugal", "+351", 38.7223, -9.1393))),
        CountryDialCode("Netherlands", "NL", "+31", 52.1326, 5.2913, listOf(AreaCodeItem("Amsterdam", "20", "Netherlands", "+31", 52.3676, 4.9041))),
        CountryDialCode("Switzerland", "CH", "+41", 46.8182, 8.2275, listOf(AreaCodeItem("Zurich", "44", "Switzerland", "+41", 47.3769, 8.5417))),
        CountryDialCode("Sweden", "SE", "+46", 60.1282, 18.6435, listOf(AreaCodeItem("Stockholm", "8", "Sweden", "+46", 59.3293, 18.0686))),
        CountryDialCode("New Zealand", "NZ", "+64", -40.9006, 174.8860, listOf(AreaCodeItem("Auckland", "9", "New Zealand", "+64", -36.8509, 174.7645))),
        CountryDialCode("South Africa", "ZA", "+27", -30.5595, 22.9375, listOf(AreaCodeItem("Johannesburg", "11", "South Africa", "+27", -26.2041, 28.0473))),
        CountryDialCode("Pakistan", "PK", "+92", 30.3753, 69.3451, listOf(AreaCodeItem("Karachi", "21", "Pakistan", "+92", 24.8607, 67.0011))),
        CountryDialCode("Bangladesh", "BD", "+880", 23.6850, 90.3563, listOf(AreaCodeItem("Dhaka", "2", "Bangladesh", "+880", 23.8103, 90.4125))),
        CountryDialCode("Nigeria", "NG", "+234", 9.0820, 8.6753, listOf(AreaCodeItem("Lagos", "1", "Nigeria", "+234", 6.5244, 3.3792))),
        CountryDialCode("Hong Kong", "HK", "+852", 22.3193, 114.1694),
        CountryDialCode("Israel", "IL", "+972", 31.0461, 34.8516),
        CountryDialCode("Greece", "GR", "+30", 39.0742, 21.8243),
        CountryDialCode("Belgium", "BE", "+32", 50.5039, 4.4699),
        CountryDialCode("Austria", "AT", "+43", 47.5162, 14.5501),
        CountryDialCode("Norway", "NO", "+47", 60.4720, 8.4689),
        CountryDialCode("Denmark", "DK", "+45", 56.2639, 9.5018),
        CountryDialCode("Finland", "FI", "+358", 61.9241, 25.7482),
        CountryDialCode("Ireland", "IE", "+353", 53.1424, -7.6921),
        CountryDialCode("Czech Republic", "CZ", "+420", 49.8175, 15.4730),
        CountryDialCode("Romania", "RO", "+40", 45.9432, 24.9668),
        CountryDialCode("Colombia", "CO", "+57", 4.5709, -74.2973),
        CountryDialCode("Chile", "CL", "+56", -35.6751, -71.5430),
        CountryDialCode("Peru", "PE", "+51", -9.1900, -75.0152)
    )

    val allAreaCodes: List<AreaCodeItem> by lazy {
        countries.flatMap { it.areaCodes }.sortedBy { it.city }
    }

    private val countriesByLongestIsd: List<CountryDialCode> by lazy {
        countries.sortedByDescending { it.isdCode.length }
    }

    fun searchIsdCodes(query: String): List<CountryDialCode> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return countries
        return countries.filter {
            it.countryName.lowercase().contains(q) ||
                it.isoCode.lowercase().contains(q) ||
                it.isdCode.contains(q) ||
                it.isdCode.removePrefix("+").contains(q)
        }
    }

    fun searchStdCodes(query: String): List<AreaCodeItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return allAreaCodes
        return allAreaCodes.filter {
            it.city.lowercase().contains(q) ||
                it.stdCode.contains(q) ||
                it.countryName.lowercase().contains(q) ||
                it.isdCode.contains(q)
        }
    }

    /**
     * Parses international phone numbers (`+84 912 345 678`, `001 212 555 0199`, `+44 20 7946 0000`)
     * into country, ISD code, city/carrier hint, and coordinates.
     */
    fun lookupPhoneNumber(rawInput: String): PhoneLookupResult {
        val cleanedDigits = rawInput.trim()
            .replace(Regex("[\\s\\-().]"), "")
            .let { if (it.startsWith("00")) "+${it.drop(2)}" else it }

        val plusPrefixed = when {
            cleanedDigits.startsWith("+") -> cleanedDigits
            cleanedDigits.startsWith("0") && cleanedDigits.length in 9..11 -> "+84${cleanedDigits.drop(1)}"
            else -> "+$cleanedDigits"
        }

        val onlyDigits = plusPrefixed.removePrefix("+")
        if (onlyDigits.length < 6 || !onlyDigits.all { it.isDigit() }) {
            return PhoneLookupResult(
                normalizedNumber = rawInput.trim(),
                countryName = "",
                isoCode = "",
                isdCode = "",
                regionOrCarrier = "",
                lat = 0.0,
                lng = 0.0,
                isValid = false
            )
        }

        val matchedCountry = countriesByLongestIsd.firstOrNull { country ->
            plusPrefixed.startsWith(country.isdCode)
        } ?: return PhoneLookupResult(
            normalizedNumber = plusPrefixed,
            countryName = "",
            isoCode = "",
            isdCode = "",
            regionOrCarrier = "",
            lat = 0.0,
            lng = 0.0,
            isValid = false
        )

        val national = plusPrefixed.removePrefix(matchedCountry.isdCode).trimStart('0')

        // Check STD / city area code match first
        val matchedArea = matchedCountry.areaCodes
            .sortedByDescending { it.stdCode.length }
            .firstOrNull { national.startsWith(it.stdCode.trimStart('0')) }

        if (matchedArea != null) {
            return PhoneLookupResult(
                normalizedNumber = plusPrefixed,
                countryName = matchedArea.countryName,
                isoCode = matchedCountry.isoCode,
                isdCode = matchedCountry.isdCode,
                regionOrCarrier = "${matchedArea.city} (STD ${matchedArea.stdCode})",
                lat = matchedArea.lat,
                lng = matchedArea.lng,
                isValid = true
            )
        }

        // Otherwise check mobile carrier prefix hint
        val matchedCarrier = matchedCountry.mobilePrefixHints.entries
            .sortedByDescending { it.key.length }
            .firstOrNull { national.startsWith(it.key) }
            ?.value

        return PhoneLookupResult(
            normalizedNumber = plusPrefixed,
            countryName = matchedCountry.countryName,
            isoCode = matchedCountry.isoCode,
            isdCode = matchedCountry.isdCode,
            regionOrCarrier = matchedCarrier ?: matchedCountry.countryName,
            lat = matchedCountry.lat,
            lng = matchedCountry.lng,
            isValid = true
        )
    }

    /**
     * Reads SIM & Network diagnostics without requiring READ_PHONE_STATE (safe on Android 7–17).
     */
    fun readSimNetworkInfo(context: Context): SimNetworkInfo {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        val carrier = runCatching {
            tm?.simOperatorName?.takeIf { it.isNotBlank() }
                ?: tm?.networkOperatorName?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "—"

        val countryIso = runCatching {
            tm?.simCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
                ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
        }.getOrNull() ?: "—"

        val operatorCode = runCatching {
            tm?.simOperator?.takeIf { it.isNotBlank() }
                ?: tm?.networkOperator?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "—"

        val simStateLabel = when (runCatching { tm?.simState }.getOrNull()) {
            TelephonyManager.SIM_STATE_READY -> "Ready"
            TelephonyManager.SIM_STATE_ABSENT -> "No SIM"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Locked"
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK Locked"
            TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network Locked"
            else -> "Unknown"
        }

        val networkTypeLabel = runCatching {
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data (4G/5G)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Connected"
            }
        }.getOrNull() ?: "Offline"

        val isRoaming = runCatching { tm?.isNetworkRoaming == true }.getOrDefault(false)

        return SimNetworkInfo(
            carrierName = carrier,
            simCountryIso = countryIso,
            operatorCode = operatorCode,
            simStateLabel = simStateLabel,
            networkTypeLabel = networkTypeLabel,
            isRoaming = isRoaming
        )
    }
}
