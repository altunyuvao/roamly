package com.roamly.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.domain.repository.DestinationRepository
import com.roamly.app.model.Destination
import androidx.annotation.StringRes
import com.roamly.app.util.greetingFor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    @param:StringRes val greeting: Int = greetingFor(),
    val destinations: List<Destination> = emptyList(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    destinationRepository: DestinationRepository,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = destinationRepository.popularDestinations()
        .map { HomeUiState(destinations = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )
}
