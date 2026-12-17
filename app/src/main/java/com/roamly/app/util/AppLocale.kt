package com.roamly.app.util

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/** The languages Roamly's interface is available in. Turkish is the default. */
enum class AppLanguage(val tag: String) {
    Turkish("tr"),
    English("en"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: Turkish
    }
}

internal const val SETTINGS_PREFS = "roamly_settings"
internal const val KEY_LANGUAGE = "language"
internal const val KEY_THEME = "theme"

/** The language chosen in Settings. It is read once at startup and updated when the user changes it. */
@Volatile
var currentLanguage: AppLanguage = AppLanguage.Turkish

/** The locale used for dates, numbers and text case; follows the language chosen in Settings. */
val AppLocale: Locale get() = Locale.forLanguageTag(currentLanguage.tag)

/**
 * Returns a context whose resources use the language chosen in Settings (Turkish by default), regardless of
 * the device language. The JVM default locale is deliberately left alone: a Turkish default breaks the case
 * conversions of libraries that don't pass a locale ("I".lowercase() becomes "ı").
 */
fun Context.withAppLocale(): Context {
    currentLanguage = AppLanguage.fromTag(
        getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null),
    )
    val configuration = Configuration(resources.configuration)
    configuration.setLocales(LocaleList(AppLocale))
    return createConfigurationContext(configuration)
}
