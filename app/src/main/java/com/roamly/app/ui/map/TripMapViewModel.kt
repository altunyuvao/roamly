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
    /** True while the phone is looking up the positions of the plan's places. */
    val isLocating: Boolean = false,
)

@HiltViewModel
class TripMapViewModel @Inject constructor(
    private val aiPlanRepository: AiPlanRepository,
    private val placeSearch: com.roamly.app.domain.repository.PlaceSearchRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.TripMap>().tripId

    private val _uiState = MutableStateFlow(TripMapUiState())
    val uiState: StateFlow<TripMapUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val data = aiPlanRepository.loadSavedPlan(tripId)?.json?.let(::parseMapData)
            _uiState.update { it.copy(isLoading = false, data = data) }
            if (data != null) locate(data)
        }
    }

    /** Looks up the places the server could not place, one by one, and adds each to the map as it is found. */
    private suspend fun locate(data: MapData) {
        val center = data.center
        if (center == null || data.unplaced.isEmpty()) return
        _uiState.update { it.copy(isLocating = true) }
        val found = mutableListOf<com.roamly.app.model.FoundPlace>()
        for (item in data.unplaced) {
            val hit = placeSearch.geocodePlace(item.localName, center.lat, center.lon)
                ?: placeSearch.geocodePlace(item.name, center.lat, center.lon)
            if (hit != null && distanceKm(center.lat, center.lon, hit.first, hit.second) <= MAX_DISTANCE_KM) {
                found += com.roamly.app.model.FoundPlace(item.name, item.category, hit.first, hit.second, item.day)
                val place = MapPlace(item.name, item.category, hit.first, hit.second, item.day)
                _uiState.update { s -> s.copy(data = s.data?.let { d -> d.copy(places = d.places + place) }) }
            }
            kotlinx.coroutines.delay(300) // be gentle with the free service
        }
        if (found.isNotEmpty()) aiPlanRepository.savePlacesIntoPlan(tripId, found)
        _uiState.update { it.copy(isLocating = false) }
    }

    fun onSelect(place: MapPlace?) = _uiState.update { it.copy(selected = place) }
}

private const val MAX_DISTANCE_KM = 40.0

private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = Math.PI / 180
    val dLat = (lat2 - lat1) * r
    val dLon = (lon2 - lon1) * r
    val h = Math.sin(dLat / 2).let { it * it } +
        Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin(dLon / 2).let { it * it }
    return 6371 * 2 * Math.asin(Math.sqrt(h))
}
