package com.roamly.app.ui.trips

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.R
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.Trip
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TripsUiState(
    val isLoading: Boolean = true,
    val trips: List<Trip> = emptyList(),
    /** Set when loading failed; [trips] then holds whatever was loaded before. */
    @param:StringRes val loadError: Int? = null,
    /** A one-time confirmation (created, updated or deleted) for the snackbar. */
    @param:StringRes val successMessage: Int? = null,
    val hasLoaded: Boolean = false,
)

@HiltViewModel
class TripsViewModel @Inject constructor(
    private val tripRepository: TripRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TripsUiState())
    val uiState: StateFlow<TripsUiState> = _uiState.asStateFlow()

    init {
        // The create and details screens leave their result on this screen's back stack entry.
        viewModelScope.launch {
            savedStateHandle.getStateFlow<String?>(TripEvents.KEY, null).collect { event ->
                if (event == null) return@collect
                savedStateHandle[TripEvents.KEY] = null
                val message = when (event) {
                    TripEvents.CREATED -> R.string.trip_created
                    TripEvents.UPDATED -> R.string.trip_updated
                    TripEvents.DELETED -> R.string.trip_deleted
                    else -> null
                }
                if (message != null) _uiState.update { it.copy(successMessage = message) }
            }
        }
    }

    /** Called whenever the screen becomes visible, so changes made elsewhere show up without a restart. */
    fun refresh() {
        viewModelScope.launch {
            // Keep showing the current list while refreshing it.
            _uiState.update { it.copy(isLoading = !it.hasLoaded, loadError = null) }
            tripRepository.getMyTrips().fold(
                onSuccess = { trips ->
                    _uiState.update { it.copy(isLoading = false, trips = trips, hasLoaded = true) }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, loadError = error.tripMessageRes()) }
                },
            )
        }
    }

    fun onSuccessMessageShown() = _uiState.update { it.copy(successMessage = null) }
}
