package com.roamly.app.ui.trips

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.Trip
import com.roamly.app.model.TripBudget
import com.roamly.app.model.TripDraft
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

// Keep in sync with the matching R.string.error_trip_* messages.
internal const val MAX_TRIP_PLACE_LENGTH = 80
internal const val MAX_TRIP_NOTES_LENGTH = 1000

data class TripFormUiState(
    val isLoading: Boolean = false,
    @param:StringRes val loadError: Int? = null,
    val city: String = "",
    val country: String = "",
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val budget: TripBudget? = null,
    val notes: String = "",
    @param:StringRes val cityError: Int? = null,
    @param:StringRes val countryError: Int? = null,
    @param:StringRes val startDateError: Int? = null,
    @param:StringRes val endDateError: Int? = null,
    @param:StringRes val budgetError: Int? = null,
    @param:StringRes val notesError: Int? = null,
    @param:StringRes val errorMessage: Int? = null,
    val isSaving: Boolean = false,
    /** Set once the trip is saved; the screen then closes. */
    val saved: Boolean = false,
)

/** Form handling shared by creating and editing a trip. */
abstract class TripFormViewModel(
    protected val tripRepository: TripRepository,
    initialLoading: Boolean,
) : ViewModel() {

    protected val _uiState = MutableStateFlow(TripFormUiState(isLoading = initialLoading))
    val uiState: StateFlow<TripFormUiState> = _uiState.asStateFlow()

    /** Writes the validated trip: a create or an update. */
    protected abstract suspend fun persist(draft: TripDraft): Result<Trip>

    fun onCityChange(value: String) = _uiState.update { it.copy(city = value, cityError = null, errorMessage = null) }

    fun onCountryChange(value: String) =
        _uiState.update { it.copy(country = value, countryError = null, errorMessage = null) }

    fun onStartDateChange(value: LocalDate) = _uiState.update {
        it.copy(startDate = value, startDateError = null, endDateError = null, errorMessage = null)
    }

    fun onEndDateChange(value: LocalDate) =
        _uiState.update { it.copy(endDate = value, endDateError = null, errorMessage = null) }

    fun onBudgetChange(value: TripBudget) =
        _uiState.update { it.copy(budget = value, budgetError = null, errorMessage = null) }

    fun onNotesChange(value: String) =
        _uiState.update { it.copy(notes = value, notesError = null, errorMessage = null) }

    fun save() {
        val state = _uiState.value
        // Ignore taps while a request is running or after it succeeded, so nothing is submitted twice.
        if (state.isLoading || state.loadError != null || state.isSaving || state.saved) return
        val city = state.city.trim()
        val country = state.country.trim()
        val notes = state.notes.trim()
        val start = state.startDate
        val end = state.endDate
        val budget = state.budget

        val cityError = when {
            city.isEmpty() -> R.string.error_trip_city_required
            city.length > MAX_TRIP_PLACE_LENGTH -> R.string.error_trip_city_too_long
            else -> null
        }
        val countryError = when {
            country.isEmpty() -> R.string.error_trip_country_required
            country.length > MAX_TRIP_PLACE_LENGTH -> R.string.error_trip_country_too_long
            else -> null
        }
        val startError = if (start == null) R.string.error_trip_start_required else null
        val endError = when {
            end == null -> R.string.error_trip_end_required
            start != null && end.isBefore(start) -> R.string.error_trip_end_before_start
            else -> null
        }
        val budgetError = if (budget == null) R.string.error_trip_budget_required else null
        val notesError = if (notes.length > MAX_TRIP_NOTES_LENGTH) R.string.error_trip_notes_too_long else null

        _uiState.update {
            it.copy(
                cityError = cityError,
                countryError = countryError,
                startDateError = startError,
                endDateError = endError,
                budgetError = budgetError,
                notesError = notesError,
                errorMessage = null,
            )
        }
        if (listOfNotNull(cityError, countryError, startError, endError, budgetError, notesError).isNotEmpty()) return
        // The checks above guarantee these are non-null.
        if (start == null || end == null || budget == null) return

        val draft = TripDraft(
            destinationCity = city,
            destinationCountry = country,
            startDate = start,
            endDate = end,
            budget = budget,
            notes = notes.ifEmpty { null },
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            persist(draft).fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, saved = true) } },
                onFailure = { error ->
                    _uiState.update { it.copy(isSaving = false, errorMessage = error.tripMessageRes()) }
                },
            )
        }
    }

    protected fun TripFormUiState.withTrip(trip: Trip): TripFormUiState = copy(
        city = trip.destinationCity,
        country = trip.destinationCountry,
        startDate = trip.startDate,
        endDate = trip.endDate,
        budget = trip.budget,
        notes = trip.notes.orEmpty(),
    )
}

@HiltViewModel
class CreateTripViewModel @Inject constructor(
    tripRepository: TripRepository,
    savedStateHandle: SavedStateHandle,
) : TripFormViewModel(tripRepository, initialLoading = false) {

    init {
        // A destination picked on the home screen pre-fills the place fields.
        val route = savedStateHandle.toRoute<RoamlyRoute.CreateTrip>()
        _uiState.update {
            it.copy(city = route.city.orEmpty().take(MAX_TRIP_PLACE_LENGTH), country = route.country.orEmpty().take(MAX_TRIP_PLACE_LENGTH))
        }
    }

    override suspend fun persist(draft: TripDraft): Result<Trip> = tripRepository.createTrip(draft)
}

@HiltViewModel
class EditTripViewModel @Inject constructor(
    tripRepository: TripRepository,
    savedStateHandle: SavedStateHandle,
) : TripFormViewModel(tripRepository, initialLoading = true) {

    // The trip id is fixed by the route; only the trip's fields are ever edited.
    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.EditTrip>().tripId

    init {
        load()
    }

    fun retryLoad() = load()

    override suspend fun persist(draft: TripDraft): Result<Trip> = tripRepository.updateTrip(tripId, draft)

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            tripRepository.getTrip(tripId).fold(
                onSuccess = { trip -> _uiState.update { it.withTrip(trip).copy(isLoading = false) } },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, loadError = error.tripMessageRes()) }
                },
            )
        }
    }
}
