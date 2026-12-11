package com.roamly.app.model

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
)

/** A city found by the search box. */
data class PlaceSuggestion(
    val city: String,
    val country: String,
    /** Region (e.g. a province), only to tell same-named places apart. */
    val region: String?,
)
