package com.roamly.app.ui.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.domain.repository.DestinationRepository
import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.domain.repository.PlaceSearchRepository
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.Trip
import com.roamly.app.model.Destination
import com.roamly.app.model.Interest
import com.roamly.app.model.PlaceSuggestion
import com.roamly.app.util.greetingFor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A destination with the user's interests it matches, for the "recommended for you" row. */
data class RecommendedDestination(
    val destination: Destination,
    val matches: List<Interest>,
    val photoUrl: String? = null,
)

/** A country card; [photoUrl] shows a well-known landmark of the country. */
data class CountryCard(val name: String, val nameEn: String, val photoUrl: String? = null)

data class HomeUiState(
    @param:StringRes val greeting: Int = greetingFor(),
    val recommended: List<RecommendedDestination> = emptyList(),
    /** True when the list is ordered by the user's interests rather than the default order. */
    val personalised: Boolean = false,
    /** The user's next (or current) trip, shown as a large card at the top. */
    val upcomingTrip: Trip? = null,
    /** Only destinations good for this interest are shown when set. */
    val filter: Interest? = null,
    val allRecommended: List<RecommendedDestination> = emptyList(),
    val countries: List<CountryCard> = emptyList(),
    /** English name of the country whose destinations are shown, or null for all. */
    val countryFilter: String? = null,
    val query: String = "",
    val results: List<PlaceSuggestion> = emptyList(),
    val isSearching: Boolean = false,
    /** True once a search finished with nothing found. */
    val noResults: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val destinationRepository: DestinationRepository,
    private val interestsRepository: InterestsRepository,
    private val placeSearch: PlaceSearchRepository,
    private val tripRepository: TripRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            tripRepository.getMyTrips().onSuccess { trips ->
                val today = java.time.LocalDate.now()
                _uiState.update { it.copy(upcomingTrip = trips.firstOrNull { t -> !t.endDate.isBefore(today) }) }
            }
        }
        viewModelScope.launch {
            val catalog = destinationRepository.popularDestinations().first()
            val mine = interestsRepository.getMyInterests().getOrNull().orEmpty()
            val ranked = catalog
                .map { d -> RecommendedDestination(d, d.tags.filter { it in mine }.sortedBy { it.ordinal }) }
                // Most matching interests first; the catalog order breaks ties.
                .sortedByDescending { it.matches.size }
            val shown = ranked.take(MAX_SHOWN)
            val countries = catalog.distinctBy { it.countryEn }.map { CountryCard(it.country, it.countryEn) }
            _uiState.update { it.copy(recommended = shown, allRecommended = ranked, personalised = mine.isNotEmpty(), countries = countries) }
            // Each country shows a landmark photo; they arrive one by one like the city photos.
            countries.forEach { c ->
                launch {
                    val url = (COUNTRY_LANDMARKS[c.nameEn]?.let { placeSearch.cityPhotoUrl(it) })
                        ?: catalog.firstOrNull { it.countryEn == c.nameEn }?.let { placeSearch.cityPhotoUrl(it.wikiTitle) }
                        ?: catalog.firstOrNull { it.countryEn == c.nameEn }?.let { placeSearch.cityPhotoUrl(it.countryWiki) }
                        ?: return@launch
                    _uiState.update { s -> s.copy(countries = s.countries.map { if (it.nameEn == c.nameEn) it.copy(photoUrl = url) else it }) }
                }
            }
            // Photos arrive one by one so the list shows immediately.
            ranked.take(MAX_SHOWN).forEach { item ->
                launch {
                    val url = placeSearch.cityPhotoUrl(item.destination.wikiTitle) ?: return@launch
                    _uiState.update { state ->
                        state.copy(
                            recommended = state.recommended.map {
                                if (it.destination.id == item.destination.id) it.copy(photoUrl = url) else it
                            },
                            allRecommended = state.allRecommended.map {
                                if (it.destination.id == item.destination.id) it.copy(photoUrl = url) else it
                            },
                        )
                    }
                }
            }
        }
    }

    fun onQueryChange(value: String) {
        val query = value.take(60)
        _uiState.update { it.copy(query = query, noResults = false) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _uiState.update { it.copy(results = emptyList(), isSearching = false) }
            return
        }
        _uiState.update { it.copy(isSearching = true) }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS) // wait until the user pauses typing
            val found = placeSearch.searchCities(query)
            _uiState.update { it.copy(results = found, isSearching = false, noResults = found.isEmpty()) }
        }
    }

    /** Tapping the active interest again shows everything. */
    fun onFilter(interest: Interest?) {
        _uiState.update { state -> applyFilters(state.copy(filter = if (state.filter == interest) null else interest)) }
        loadMissingPhotos()
    }

    /** Tapping the active country again shows everything. */
    fun onCountry(countryEn: String?) {
        _uiState.update { state -> applyFilters(state.copy(countryFilter = if (state.countryFilter == countryEn) null else countryEn)) }
        loadMissingPhotos()
    }

    private fun applyFilters(state: HomeUiState): HomeUiState {
        val f = state.filter
        val c = state.countryFilter
        val list = if (f == null && c == null) {
            state.allRecommended.take(MAX_SHOWN)
        } else {
            state.allRecommended.filter { (f == null || f in it.destination.tags) && (c == null || it.destination.countryEn == c) }
        }
        return state.copy(recommended = list)
    }

    private fun loadMissingPhotos() {
        // Photos of destinations beyond the first batch load on demand.
        _uiState.value.recommended.filter { it.photoUrl == null }.forEach { item ->
            viewModelScope.launch {
                val url = placeSearch.cityPhotoUrl(item.destination.wikiTitle) ?: return@launch
                _uiState.update { state ->
                    state.copy(
                        recommended = state.recommended.map { if (it.destination.id == item.destination.id) it.copy(photoUrl = url) else it },
                        allRecommended = state.allRecommended.map { if (it.destination.id == item.destination.id) it.copy(photoUrl = url) else it },
                    )
                }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(query = "", results = emptyList(), isSearching = false, noResults = false) }
    }

    internal companion object {
        /** A landmark per country (English Wikipedia titles), because a country article's picture is often just a flag. */
        val COUNTRY_LANDMARKS = mapOf(
            "France" to "Eiffel Tower", "Italy" to "Colosseum", "Spain" to "Sagrada Família", "Türkiye" to "Hagia Sophia",
            "Portugal" to "Belém Tower", "Japan" to "Fushimi Inari-taisha", "Iceland" to "Seljalandsfoss",
            "Netherlands" to "Canals of Amsterdam", "Czechia" to "Charles Bridge", "Austria" to "Schönbrunn Palace",
            "Germany" to "Brandenburg Gate", "United Kingdom" to "Big Ben", "USA" to "Statue of Liberty",
            "Croatia" to "Walls of Dubrovnik", "Greece" to "Acropolis of Athens", "Indonesia" to "Tanah Lot",
            "Morocco" to "Koutoubia Mosque", "Egypt" to "Giza pyramid complex", "Thailand" to "Wat Arun",
            "Hungary" to "Hungarian Parliament Building",
        )
        const val MAX_SHOWN = 12
        const val DEBOUNCE_MS = 400L
    }
}
