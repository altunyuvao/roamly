package com.roamly.app.ui.trips

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.domain.repository.WeatherRepository
import com.roamly.app.model.Trip
import com.roamly.app.model.TripError
import com.roamly.app.model.TripException
import com.roamly.app.model.TripWeather
import com.roamly.app.model.WeatherError
import com.roamly.app.model.WeatherException
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TripDetailsUiState(
    val isLoading: Boolean = true,
    val trip: Trip? = null,
    @param:StringRes val loadError: Int? = null,
    val isDeleting: Boolean = false,
    /** A failed delete; the dialog is closed and the trip stays. */
    @param:StringRes val deleteError: Int? = null,
    /** Set once the trip is gone; the screen then closes. */
    val deleted: Boolean = false,
    @param:StringRes val successMessage: Int? = null,
    val weather: WeatherUiState = WeatherUiState.Loading,
)

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Loaded(val weather: TripWeather) : WeatherUiState
    data class Failed(@param:StringRes val message: Int) : WeatherUiState
}

@HiltViewModel
class TripDetailsViewModel @Inject constructor(
    private val tripRepository: TripRepository,
    private val weatherRepository: WeatherRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** The trip the weather on screen belongs to, so it reloads only when city or dates change. */
    private var weatherKey: String? = null

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.TripDetails>().tripId

    private val _uiState = MutableStateFlow(TripDetailsUiState())
    val uiState: StateFlow<TripDetailsUiState> = _uiState.asStateFlow()

    init {
        // EditTripScreen leaves its result on this screen's back stack entry.
        viewModelScope.launch {
            savedStateHandle.getStateFlow<String?>(TripEvents.KEY, null).collect { event ->
                if (event == null) return@collect
                savedStateHandle[TripEvents.KEY] = null
                if (event == TripEvents.UPDATED) {
                    _uiState.update { it.copy(successMessage = R.string.trip_updated) }
                }
            }
        }
    }

    /** Called whenever the screen becomes visible, so an edit shows up as soon as the user comes back. */
    fun refresh() {
        if (_uiState.value.isDeleting || _uiState.value.deleted) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.trip == null, loadError = null) }
            tripRepository.getTrip(tripId).fold(
                onSuccess = { trip ->
                    _uiState.update { it.copy(isLoading = false, trip = trip) }
                    loadWeather(trip)
                },
                onFailure = { error ->
                    _uiState.update {
                        // Keep showing the trip we have if only the refresh failed.
                        if (it.trip != null && (error as? TripException)?.error != TripError.NotFound) {
                            it.copy(isLoading = false)
                        } else {
                            it.copy(isLoading = false, trip = null, loadError = error.tripMessageRes())
                        }
                    }
                },
            )
        }
    }

    fun retryWeather() {
        weatherKey = null
        _uiState.value.trip?.let { loadWeather(it) }
    }

    private fun loadWeather(trip: Trip) {
        val key = "${trip.destinationCity}|${trip.destinationCountry}|${trip.startDate}|${trip.endDate}"
        if (key == weatherKey) return
        weatherKey = key
        _uiState.update { it.copy(weather = WeatherUiState.Loading) }
        viewModelScope.launch {
            weatherRepository.loadWeather(
                trip.destinationCity,
                trip.destinationCountry,
                trip.startDate,
                trip.endDate,
            ).fold(
                onSuccess = { w -> _uiState.update { it.copy(weather = WeatherUiState.Loaded(w)) } },
                onFailure = { e ->
                    weatherKey = null
                    val message = when ((e as? WeatherException)?.error) {
                        WeatherError.CityNotFound -> R.string.weather_error_city
                        WeatherError.Network -> R.string.error_network
                        else -> R.string.weather_error_unknown
                    }
                    _uiState.update { it.copy(weather = WeatherUiState.Failed(message)) }
                },
            )
        }
    }

    fun delete() {
        val state = _uiState.value
        if (state.trip == null || state.isDeleting || state.deleted) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true, deleteError = null) }
            tripRepository.deleteTrip(tripId).fold(
                onSuccess = { _uiState.update { it.copy(isDeleting = false, deleted = true) } },
                onFailure = { error ->
                    // Already gone (deleted elsewhere): the goal is reached.
                    if ((error as? TripException)?.error == TripError.NotFound) {
                        _uiState.update { it.copy(isDeleting = false, deleted = true) }
                    } else {
                        _uiState.update { it.copy(isDeleting = false, deleteError = error.tripMessageRes()) }
                    }
                },
            )
        }
    }

    fun onMessageShown() = _uiState.update { it.copy(successMessage = null, deleteError = null) }
}
