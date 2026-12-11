package com.roamly.app.ui.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TripMapUiState(
    val isLoading: Boolean = true,
    /** Null when the trip has no saved structured plan (nothing to show on the map yet). */
    val data: MapData? = null,
    val selected: MapPlace? = null,
)

@HiltViewModel
class TripMapViewModel @Inject constructor(
    private val aiPlanRepository: AiPlanRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.TripMap>().tripId

    private val _uiState = MutableStateFlow(TripMapUiState())
    val uiState: StateFlow<TripMapUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val data = aiPlanRepository.loadSavedPlan(tripId)?.json?.let(::parseMapData)
            _uiState.update { it.copy(isLoading = false, data = data) }
        }
    }

    fun onSelect(place: MapPlace?) = _uiState.update { it.copy(selected = place) }
}
