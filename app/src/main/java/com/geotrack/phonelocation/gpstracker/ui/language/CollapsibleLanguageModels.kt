package com.geotrack.phonelocation.gpstracker.ui.language

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.geotrack.phonelocation.gpstracker.R
import java.util.Locale

data class LanguageSubOption(
    val regionTag: String,
    val label: String,
    val bcp47Code: String
)

data class LanguageGroupItem(
    val baseCode: String,
    val nativeName: String,
    val englishName: String,
    @param:StringRes val nameRes: Int,
    @param:DrawableRes val flagRes: Int,
    val subOptions: List<LanguageSubOption> = emptyList()
) {
    val isExpandable: Boolean get() = subOptions.isNotEmpty()

    fun matchesCode(code: String?): Boolean {
        if (code.isNullOrBlank()) return false
        val norm = normalizeBase(code)
        return norm.equals(normalizeBase(baseCode), ignoreCase = true) ||
            subOptions.any { it.bcp47Code.equals(code, ignoreCase = true) }
    }

    fun findSubOption(code: String?): LanguageSubOption? {
        if (code.isNullOrBlank() || subOptions.isEmpty()) return null
        return subOptions.firstOrNull { it.bcp47Code.equals(code, ignoreCase = true) }
            ?: if (matchesCode(code)) subOptions.first() else null
    }

    companion object {
        fun normalizeBase(code: String): String {
            val base = code.trim().substringBefore('-').substringBefore('_').lowercase(Locale.US)
            return if (base == "id") "in" else base
        }

        fun buildAllGroups(): List<LanguageGroupItem> = listOf(
            LanguageGroupItem(
                baseCode = "en",
                nativeName = "English",
                englishName = "English",
                nameRes = R.string.english,
                flagRes = R.drawable.flag_us,
                subOptions = listOf(
                    LanguageSubOption("US", "United States", "en-US"),
                    LanguageSubOption("UK", "United Kingdom", "en-GB"),
                    LanguageSubOption("CA", "Canada", "en-CA"),
                    LanguageSubOption("AU", "Australia", "en-AU")
                )
            ),
            LanguageGroupItem(
                baseCode = "es",
                nativeName = "Español",
                englishName = "Spanish",
                nameRes = R.string.spanish,
                flagRes = R.drawable.flag_es,
                subOptions = listOf(
                    LanguageSubOption("ES", "España", "es-ES"),
                    LanguageSubOption("MX", "México", "es-MX"),
                    LanguageSubOption("AR", "Argentina", "es-AR"),
                    LanguageSubOption("CO", "Colombia", "es-CO")
                )
            ),
            LanguageGroupItem(
                baseCode = "pt",
                nativeName = "Português",
                englishName = "Portuguese",
                nameRes = R.string.portuguese,
                flagRes = R.drawable.flag_portugese,
                subOptions = listOf(
                    LanguageSubOption("BR", "Brasil", "pt-BR"),
                    LanguageSubOption("PT", "Portugal", "pt-PT")
                )
            ),
            LanguageGroupItem(
                baseCode = "ar",
                nativeName = "العربية",
                englishName = "Arabic",
                nameRes = R.string.arabic,
                flagRes = R.drawable.flag_arabic,
                subOptions = listOf(
                    LanguageSubOption("SA", "السعودية · Saudi Arabia", "ar-SA"),
                    LanguageSubOption("EG", "مصر · Egypt", "ar-EG"),
                    LanguageSubOption("AE", "الإمارات · UAE", "ar-AE")
                )
            ),
            LanguageGroupItem(
                baseCode = "fr",
                nativeName = "Français",
                englishName = "French",
                nameRes = R.string.french,
                flagRes = R.drawable.flag_fr,
                subOptions = listOf(
                    LanguageSubOption("FR", "France", "fr-FR"),
                    LanguageSubOption("CA", "Canada", "fr-CA"),
                    LanguageSubOption("BE", "Belgique", "fr-BE")
                )
            ),
            LanguageGroupItem(
                baseCode = "de",
                nativeName = "Deutsch",
                englishName = "German",
                nameRes = R.string.germany,
                flagRes = R.drawable.flag_de,
                subOptions = listOf(
                    LanguageSubOption("DE", "Deutschland", "de-DE"),
                    LanguageSubOption("AT", "Österreich", "de-AT"),
                    LanguageSubOption("CH", "Schweiz", "de-CH")
                )
            ),
            LanguageGroupItem(
                baseCode = "zh",
                nativeName = "中文",
                englishName = "Chinese",
                nameRes = R.string.chinese,
                flagRes = R.drawable.flag_zh,
                subOptions = listOf(
                    LanguageSubOption("CN", "简体中文 · Simplified", "zh-CN"),
                    LanguageSubOption("TW", "繁體中文 · Traditional", "zh-TW")
                )
            ),
            LanguageGroupItem(
                baseCode = "vi",
                nativeName = "Tiếng Việt",
                englishName = "Vietnamese",
                nameRes = R.string.vietnamese,
                flagRes = R.drawable.flag_vi
            ),
            LanguageGroupItem(
                baseCode = "hi",
                nativeName = "हिन्दी",
                englishName = "Hindi",
                nameRes = R.string.hindi,
                flagRes = R.drawable.flag_hi
            ),
            LanguageGroupItem(
                baseCode = "ru",
                nativeName = "Русский",
                englishName = "Russian",
                nameRes = R.string.russia,
                flagRes = R.drawable.flag_russian
            ),
            LanguageGroupItem(
                baseCode = "in",
                nativeName = "Bahasa Indonesia",
                englishName = "Indonesian",
                nameRes = R.string.indonesia,
                flagRes = R.drawable.flag_indonesia
            ),
            LanguageGroupItem(
                baseCode = "ja",
                nativeName = "日本語",
                englishName = "Japanese",
                nameRes = R.string.japan,
                flagRes = R.drawable.flag_japanese
            ),
            LanguageGroupItem(
                baseCode = "ko",
                nativeName = "한국어",
                englishName = "Korean",
                nameRes = R.string.korea,
                flagRes = R.drawable.flag_korea
            ),
            LanguageGroupItem(
                baseCode = "th",
                nativeName = "ไทย",
                englishName = "Thai",
                nameRes = R.string.thailand,
                flagRes = R.drawable.flag_th
            ),
            LanguageGroupItem(
                baseCode = "tr",
                nativeName = "Türkçe",
                englishName = "Turkish",
                nameRes = R.string.turkey,
                flagRes = R.drawable.flag_turkish
            ),
            LanguageGroupItem(
                baseCode = "pl",
                nativeName = "Polski",
                englishName = "Polish",
                nameRes = R.string.poland,
                flagRes = R.drawable.flag_poland
            ),
            LanguageGroupItem(
                baseCode = "uk",
                nativeName = "Українська",
                englishName = "Ukrainian",
                nameRes = R.string.ukraine,
                flagRes = R.drawable.flag_ukraine
            ),
            LanguageGroupItem(
                baseCode = "kk",
                nativeName = "Қазақша",
                englishName = "Kazakh",
                nameRes = R.string.kazakhstan,
                flagRes = R.drawable.flag_kazakhstan
            ),
            LanguageGroupItem(
                baseCode = "it",
                nativeName = "Italiano",
                englishName = "Italian",
                nameRes = R.string.italian,
                flagRes = R.drawable.flag_it
            )
        )
    }
}
