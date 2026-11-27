package com.example.japaneseimmersion

import android.content.Context
import androidx.core.app.LocaleManagerCompat
import androidx.core.content.edit
import java.util.Locale

internal enum class HelpLanguage(val tag: String, val label: String) {
    ENGLISH("en", "English"),
    RUSSIAN("ru", "Русский");

    val locale: Locale = Locale.forLanguageTag(tag)

    companion object {
        private const val PREFERENCES = "reading-settings"
        private const val LANGUAGE = "help-language"

        fun read(context: Context): HelpLanguage = readOverride(context) ?: systemDefault(context)

        fun systemDefault(context: Context): HelpLanguage {
            val systemLanguage = LocaleManagerCompat.getSystemLocales(context)[0]?.language
            return entries.firstOrNull { it.tag == systemLanguage } ?: ENGLISH
        }

        fun readOverride(context: Context): HelpLanguage? {
            val tag = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(LANGUAGE, null)
            return entries.firstOrNull { it.tag == tag }
        }

        fun saveOverride(context: Context, language: HelpLanguage?) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
                putString(LANGUAGE, language?.tag)
            }
        }
    }
}
