package com.roamly.app.model

/** The supported interests. [key] is what is stored in user_interests.interest_key (always English). */
enum class Interest(val key: String) {
    Concerts("concerts"),
    Festivals("festivals"),
    History("history"),
    Food("food"),
    Nature("nature"),
    Beach("beach"),
    Art("art"),
    Nightlife("nightlife"),
    Photography("photography"),
    Adventure("adventure"),
    ;

    companion object {
        fun fromKey(key: String?): Interest? = entries.firstOrNull { it.key == key }
    }
}

/** Backend-agnostic interest failures the UI knows how to explain. */
enum class InterestsError {
    NotSignedIn,
    Network,
    Unknown,
}

class InterestsException(val error: InterestsError, cause: Throwable? = null) : Exception(error.name, cause)
