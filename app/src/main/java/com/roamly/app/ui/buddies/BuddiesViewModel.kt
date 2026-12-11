package com.roamly.app.ui.buddies

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.BuddyRepository
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.BuddyError
import com.roamly.app.model.BuddyException
import com.roamly.app.model.Trip
import com.roamly.app.model.TripBuddy
import com.roamly.app.navigation.RoamlyRoute
import com.roamly.app.ui.trips.tripMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BuddiesUiState(
    /** Loading the trip itself. */
    val isLoading: Boolean = true,
    val trip: Trip? = null,
    val buddies: List<TripBuddy> = emptyList(),
    /** True while the switch is being saved or the matches are being fetched. */
    val isWorking: Boolean = false,
    @param:StringRes val error: Int? = null,
)

@HiltViewModel
class BuddiesViewModel @Inject constructor(
    private val tripRepository: TripRepository,
    private val buddyRepository: BuddyRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.Buddies>().tripId

    private val _uiState = MutableStateFlow(BuddiesUiState())
    val uiState: StateFlow<BuddiesUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update { it.copy(isLoading = it.trip == null, error = null) }
        viewModelScope.launch {
            tripRepository.getTrip(tripId).fold(
                onSuccess = { trip ->
                    _uiState.update { it.copy(isLoading = false, trip = trip) }
                    if (trip.lookingForBuddy) search()
                },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, error = e.tripMessageRes()) } },
            )
        }
    }

    fun setLookingForBuddy(value: Boolean) {
        if (_uiState.value.isWorking) return
        _uiState.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            tripRepository.setLookingForBuddy(tripId, value).fold(
                onSuccess = { trip ->
                    _uiState.update { it.copy(trip = trip, isWorking = false, buddies = if (value) it.buddies else emptyList()) }
                    if (value) search()
                },
                onFailure = { e -> _uiState.update { it.copy(isWorking = false, error = e.tripMessageRes()) } },
            )
        }
    }

    fun search() {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, error = null) }
            buddyRepository.findBuddies(tripId).fold(
                onSuccess = { list -> _uiState.update { it.copy(isWorking = false, buddies = list) } },
                onFailure = { e -> _uiState.update { it.copy(isWorking = false, error = e.buddyMessageRes()) } },
            )
        }
    }
}

@StringRes
private fun Throwable.buddyMessageRes(): Int = when ((this as? BuddyException)?.error) {
    BuddyError.NotSignedIn -> R.string.error_profile_signed_out
    BuddyError.Network -> R.string.error_network
    BuddyError.Unknown, null -> R.string.error_unknown
}
