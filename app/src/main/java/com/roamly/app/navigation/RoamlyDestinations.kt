package com.roamly.app.navigation

import kotlinx.serialization.Serializable

/** Type-safe Navigation Compose routes. */
sealed interface RoamlyRoute {
    @Serializable data object Welcome : RoamlyRoute

    /** [passwordChanged] shows a confirmation after a password reset. */
    @Serializable data class Login(val passwordChanged: Boolean = false) : RoamlyRoute {
        companion object {
            const val ARG_PASSWORD_CHANGED = "passwordChanged"
        }
    }

    @Serializable data object Register : RoamlyRoute
    @Serializable data object ForgotPassword : RoamlyRoute
    @Serializable data object ResetPassword : RoamlyRoute
    @Serializable data object Home : RoamlyRoute
    @Serializable data object Profile : RoamlyRoute
    @Serializable data object EditProfile : RoamlyRoute
    @Serializable data object Interests : RoamlyRoute
    @Serializable data object Trips : RoamlyRoute
    /** [city]/[country] pre-fill the form when a destination was picked on the home screen. */
    @Serializable data class CreateTrip(val city: String? = null, val country: String? = null) : RoamlyRoute

    /** Chat with the AI assistant; [tripId] null lets the server pick the user's next trip. */
    @Serializable data class Assistant(val tripId: String? = null) : RoamlyRoute
    @Serializable data object Settings : RoamlyRoute
    @Serializable data class TripDetails(val tripId: String) : RoamlyRoute
    @Serializable data class AiTripPlan(val tripId: String) : RoamlyRoute
    @Serializable data class TripMap(val tripId: String) : RoamlyRoute
    @Serializable data class EventsList(val tripId: String) : RoamlyRoute
    @Serializable data class Expenses(val tripId: String) : RoamlyRoute
    @Serializable data class Buddies(val tripId: String) : RoamlyRoute
    @Serializable data object Conversations : RoamlyRoute
    @Serializable data class Chat(val partnerId: String, val partnerName: String) : RoamlyRoute
    @Serializable data class EditTrip(val tripId: String) : RoamlyRoute
}
