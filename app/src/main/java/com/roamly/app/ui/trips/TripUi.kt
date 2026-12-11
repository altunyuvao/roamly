package com.roamly.app.ui.trips

import androidx.annotation.StringRes
import com.roamly.app.R
import com.roamly.app.model.TripBudget
import com.roamly.app.model.TripError
import com.roamly.app.model.TripException
import com.roamly.app.util.AppLocale
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val TripDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", AppLocale)

/** e.g. "5 Mart 2027". */
internal fun LocalDate.formatTrip(): String = format(TripDateFormatter)

/** Number of days from start to end, both included. */
internal fun tripDurationDays(start: LocalDate, end: LocalDate): Long = ChronoUnit.DAYS.between(start, end) + 1

/** The Material date picker works in UTC midnight milliseconds. */
internal fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun Long.fromPickerMillis(): LocalDate =
    java.time.Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@StringRes
internal fun TripBudget.labelRes(): Int = when (this) {
    TripBudget.Low -> R.string.trip_budget_low
    TripBudget.Medium -> R.string.trip_budget_medium
    TripBudget.High -> R.string.trip_budget_high
}

/** A user-facing message for a failed trip request; never the raw backend error. */
@StringRes
internal fun Throwable.tripMessageRes(): Int = when ((this as? TripException)?.error) {
    TripError.NotSignedIn -> R.string.error_profile_signed_out
    TripError.NotFound -> R.string.error_trip_not_found
    TripError.Network -> R.string.error_network
    TripError.Unknown, null -> R.string.error_unknown
}

/** Values passed between trip screens through the previous back stack entry's SavedStateHandle. */
internal object TripEvents {
    const val KEY = "trip_event"
    const val CREATED = "created"
    const val UPDATED = "updated"
    const val DELETED = "deleted"
}
