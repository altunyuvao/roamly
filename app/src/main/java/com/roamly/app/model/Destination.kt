package com.roamly.app.model

import com.roamly.app.util.AppLanguage
import com.roamly.app.util.currentLanguage

/**
 * A suggested destination. [wikiTitle] is the English Wikipedia article used to find a photo;
 * [tags] are the interests it is good for, so suggestions can be ranked for each user.
 */
data class Destination(
    val id: String,
    val city: String,
    val country: String,
    val highlight: String,
    val wikiTitle: String = city,
    val tags: Set<Interest> = emptySet(),
    /** English texts, shown when the app language is English. */
    val cityEn: String = city,
    val countryEn: String = country,
    val highlightEn: String = highlight,
    /** English Wikipedia article of the country, for its photo. */
    val countryWiki: String = countryEn,
)

fun Destination.cityName(): String = if (currentLanguage == AppLanguage.English) cityEn else city
fun Destination.countryName(): String = if (currentLanguage == AppLanguage.English) countryEn else country
fun Destination.highlightText(): String = if (currentLanguage == AppLanguage.English) highlightEn else highlight

/** A city found by the search box. */
data class PlaceSuggestion(
    val city: String,
    val country: String,
    /** Region (e.g. a province), only to tell same-named places apart. */
    val region: String?,
)
