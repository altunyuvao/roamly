package com.roamly.app.ui.events

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.EventsRepository
import com.roamly.app.model.EventsError
import com.roamly.app.model.EventsException
import com.roamly.app.model.TripEvent
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EventsUiState(
    val isLoading: Boolean = true,
    val events: List<TripEvent> = emptyList(),
    @param:StringRes val error: Int? = null,
)

@HiltViewModel
class EventsViewModel @Inject constructor(
    private val eventsRepository: EventsRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.EventsList>().tripId

    private val _uiState = MutableStateFlow(EventsUiState())
    val uiState: StateFlow<EventsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (_uiState.value.events.isEmpty()) _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            eventsRepository.loadEvents(tripId).fold(
                onSuccess = { list -> _uiState.update { EventsUiState(isLoading = false, events = list) } },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, error = e.eventsMessageRes()) } },
            )
        }
    }
}

@StringRes
private fun Throwable.eventsMessageRes(): Int = when ((this as? EventsException)?.error) {
    EventsError.NotConfigured -> R.string.events_error_unconfigured
    EventsError.QuotaExceeded -> R.string.events_error_quota
    EventsError.ServiceUnavailable -> R.string.events_error_service
    EventsError.NotFound -> R.string.error_trip_not_found
    EventsError.NotSignedIn -> R.string.error_profile_signed_out
    EventsError.Network -> R.string.error_network
    EventsError.Unknown, null -> R.string.error_unknown
}
