package com.roamly.app.ui.aiplan

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.AiPlanError
import com.roamly.app.model.AiPlanException
import com.roamly.app.model.Trip
import com.roamly.app.navigation.RoamlyRoute
import com.roamly.app.ui.trips.tripMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AiTripPlanUiState(
    val trip: Trip? = null,
    val plan: ParsedPlan? = null,
    /** True from the moment a request starts until it ends; blocks any second request. */
    val isGenerating: Boolean = false,
    /** The day being rewritten on its own, if any; blocks other requests like [isGenerating]. */
    val regeneratingDay: Int? = null,
    /** When this app session last received a fresh plan; null until then. */
    val updatedAt: java.time.LocalTime? = null,
    @param:StringRes val error: Int? = null,
    val isSavingExpense: Boolean = false,
    /** Set after a successful add so the dialog closes and a message shows. */
    val expenseAdded: Boolean = false,
)

@HiltViewModel
class AiTripPlanViewModel @Inject constructor(
    private val aiPlanRepository: AiPlanRepository,
    private val tripRepository: TripRepository,
    private val expenseRepository: com.roamly.app.domain.repository.ExpenseRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.AiTripPlan>().tripId

    private val _uiState = MutableStateFlow(AiTripPlanUiState())
    val uiState: StateFlow<AiTripPlanUiState> = _uiState.asStateFlow()

    init {
        val cached = aiPlanRepository.getCachedPlan(tripId)
        if (cached != null) {
            _uiState.update { it.copy(plan = parseAiPlan(cached)) }
            loadTrip()
        } else {
            // Look for a plan saved earlier before spending an AI request on a new one.
            _uiState.update { it.copy(isGenerating = true) }
            viewModelScope.launch {
                val saved = aiPlanRepository.loadSavedPlan(tripId)
                if (saved != null) {
                    loadTripNow()
                    _uiState.update { it.copy(isGenerating = false, plan = parseAiPlan(saved)) }
                } else {
                    _uiState.update { it.copy(isGenerating = false) }
                    generate()
                }
            }
        }
    }

    /** Pressing the button again while a request is running does nothing. */
    fun generate() {
        if (_uiState.value.isGenerating || _uiState.value.regeneratingDay != null) return
        _uiState.update { it.copy(isGenerating = true, error = null) }
        viewModelScope.launch {
            // The header shows the trip; the plan itself is generated server-side from the trip id alone.
            if (_uiState.value.trip == null) loadTripNow()
            aiPlanRepository.generatePlan(tripId).fold(
                onSuccess = { plan ->
                    _uiState.update { it.copy(isGenerating = false, plan = parseAiPlan(plan), updatedAt = java.time.LocalTime.now()) }
                },
                onFailure = { error ->
                    // An earlier plan stays visible if only the regeneration failed.
                    _uiState.update { it.copy(isGenerating = false, error = error.aiMessageRes()) }
                },
            )
        }
    }

    /** Rewrites one day of the saved plan; the other days stay exactly as they are. */
    fun regenerateDay(day: Int, instruction: String) {
        val state = _uiState.value
        if (state.isGenerating || state.regeneratingDay != null) return
        _uiState.update { it.copy(regeneratingDay = day, error = null) }
        viewModelScope.launch {
            aiPlanRepository.regenerateDay(tripId, day, instruction).fold(
                onSuccess = { plan ->
                    _uiState.update { it.copy(regeneratingDay = null, plan = parseAiPlan(plan), updatedAt = java.time.LocalTime.now()) }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(regeneratingDay = null, error = error.aiMessageRes()) }
                },
            )
        }
    }

    fun addExpense(expense: com.roamly.app.model.NewExpense) {
        if (_uiState.value.isSavingExpense) return
        _uiState.update { it.copy(isSavingExpense = true) }
        viewModelScope.launch {
            expenseRepository.addExpense(tripId, expense).fold(
                onSuccess = { _uiState.update { it.copy(isSavingExpense = false, expenseAdded = true) } },
                onFailure = { _uiState.update { it.copy(isSavingExpense = false, error = R.string.error_unknown) } },
            )
        }
    }

    fun onExpenseAddedHandled() = _uiState.update { it.copy(expenseAdded = false) }

    fun onErrorShown() = _uiState.update { it.copy(error = null) }

    private fun loadTrip() {
        viewModelScope.launch { loadTripNow() }
    }

    private suspend fun loadTripNow() {
        tripRepository.getTrip(tripId).onSuccess { trip -> _uiState.update { it.copy(trip = trip) } }
    }
}

@StringRes
private fun Throwable.aiMessageRes(): Int = when ((this as? AiPlanException)?.error) {
    AiPlanError.NotSignedIn -> R.string.error_profile_signed_out
    AiPlanError.NotFound -> R.string.error_trip_not_found
    AiPlanError.QuotaExceeded -> R.string.error_ai_quota
    AiPlanError.AiServiceUnavailable -> R.string.error_ai_service
    AiPlanError.Network -> R.string.error_network
    AiPlanError.EmptyResponse -> R.string.error_ai_empty
    AiPlanError.Unknown, null -> R.string.error_unknown
}
