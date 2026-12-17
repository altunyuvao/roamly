package com.roamly.app.util

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

internal const val SETTINGS_PREFS = "roamly_settings"
internal const val KEY_THEME = "theme"

/** Roamly is Turkish-only, regardless of the device language. */
val AppLocale: Locale = Locale.forLanguageTag("tr-TR")

/**
 * Returns a context whose resources use [AppLocale], so Turkish strings and Turkish translations of
 * library UI (e.g. Material accessibility labels) are used even on a phone set to English.
 * The JVM default locale is deliberately left alone: a Turkish default breaks the case conversions
 * of libraries that don't pass a locale ("I".lowercase() becomes "ı").
 */
fun Context.withAppLocale(): Context {
    val configuration = Configuration(resources.configuration)
    configuration.setLocales(LocaleList(AppLocale))
    return createConfigurationContext(configuration)
}
