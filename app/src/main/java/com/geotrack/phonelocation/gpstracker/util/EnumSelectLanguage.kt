package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import com.cscmobi.libraryads.data.LanguageModel
import com.geotrack.phonelocation.gpstracker.R
import java.util.Locale

enum class EnumSelectLanguage(
    val id: Int,
    val nameLanguage: Int,
    val flag: Int,
    val code: String
) {
    ENGLISH(1, R.string.english, R.drawable.flag_us, "en"),
    SPANISH(2, R.string.spanish, R.drawable.flag_es, "es"),
    PORTUGUESE(3, R.string.portuguese, R.drawable.flag_portugese, "pt"),
    HINDI(4, R.string.hindi, R.drawable.flag_hi, "hi"),
    FRENCH(5, R.string.french, R.drawable.flag_fr, "fr"),
    RUSSIAN(6, R.string.russia, R.drawable.flag_russian, "ru"),
    GERMAN(7, R.string.germany, R.drawable.flag_de, "de"),
    INDONESIAN(8, R.string.indonesia, R.drawable.flag_indonesia, "in"),
    VIETNAMESE(9, R.string.vietnamese, R.drawable.flag_vi, "vi"),
    ARABIC(10, R.string.arabic, R.drawable.flag_arabic, "ar"),
    JAPANESE(11, R.string.japan, R.drawable.flag_japanese, "ja"),
    KOREAN(12, R.string.korea, R.drawable.flag_korea, "ko"),
    THAI(13, R.string.thailand, R.drawable.flag_th, "th"),
    TURKISH(14, R.string.turkey, R.drawable.flag_turkish, "tr"),
    POLAND(15, R.string.poland, R.drawable.flag_poland, "pl"),
    UKRAINE(16, R.string.ukraine, R.drawable.flag_ukraine, "uk"),
    KAZAKHSTAN(17, R.string.kazakhstan, R.drawable.flag_kazakhstan, "kk"),
    ITALIAN(18, R.string.italian, R.drawable.flag_it, "it"),
    CHINESE(19, R.string.chinese, R.drawable.flag_zh, "zh");

    companion object {
        fun toLanguageModelList(): ArrayList<LanguageModel> {
            val systemLang = Locale.getDefault().language
            val normalizedSystem = if (systemLang.equals("id", ignoreCase = true)) "in" else systemLang
            val hasSystemMatch = entries.any { it.code.equals(normalizedSystem, ignoreCase = true) }
            val defaultSelectedCode = if (hasSystemMatch) normalizedSystem else "en"

            val list = arrayListOf<LanguageModel>()
            for (lang in entries) {
                list.add(
                    LanguageModel(
                        txtLanguage = lang.nameLanguage,
                        icFlag = lang.flag,
                        code = lang.code,
                        isSelect = lang.code.equals(defaultSelectedCode, ignoreCase = true)
                    )
                )
            }
            return list
        }

        fun displayNameForCode(context: Context, code: String?): String {
            val base = code?.trim()?.substringBefore('-')?.substringBefore('_')
            val normalized = when {
                base.isNullOrBlank() -> Locale.getDefault().language
                base.equals("id", ignoreCase = true) -> "in"
                else -> base
            }
            val match = entries.firstOrNull { it.code.equals(normalized, ignoreCase = true) } ?: ENGLISH
            return context.getString(match.nameLanguage)
        }
    }
}
