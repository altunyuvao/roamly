package com.roamly.app.model

/** A row of public.profiles. [id] is always the authenticated user's id. */
data class Profile(
    val id: String,
    val fullName: String?,
    val username: String?,
    val avatarUrl: String?,
    val bio: String?,
    val city: String?,
    val travelStyle: TravelStyle?,
    val budgetPreference: BudgetPreference?,
)

/** The user-editable profile fields. The id is never part of it; it comes from the session. */
data class ProfileUpdate(
    val fullName: String,
    val username: String,
    val city: String?,
    val bio: String?,
    val travelStyle: TravelStyle?,
    val budgetPreference: BudgetPreference?,
)

/** [value] is what is stored in the travel_style column. */
enum class TravelStyle(val value: String) {
    Adventure("adventure"),
    Relaxation("relaxation"),
    Culture("culture"),
    Food("food"),
    Nature("nature"),
    CityBreak("city_break"),
    Backpacking("backpacking"),
    Luxury("luxury"),
    ;

    companion object {
        fun fromValue(value: String?): TravelStyle? = entries.firstOrNull { it.value == value }
    }
}

/** [value] is what is stored in the budget_preference column. */
enum class BudgetPreference(val value: String) {
    Budget("budget"),
    MidRange("mid_range"),
    Luxury("luxury"),
    ;

    companion object {
        fun fromValue(value: String?): BudgetPreference? = entries.firstOrNull { it.value == value }
    }
}

/** Backend-agnostic profile failures the UI knows how to explain. */
enum class ProfileError {
    UsernameTaken,
    NotSignedIn,
    Network,
    Unknown,
}

class ProfileException(val error: ProfileError, cause: Throwable? = null) : Exception(error.name, cause)
