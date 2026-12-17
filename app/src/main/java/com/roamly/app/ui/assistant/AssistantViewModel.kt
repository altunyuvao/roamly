package com.roamly.app.ui.assistant

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.domain.repository.AssistantRepository
import com.roamly.app.domain.repository.PlanProposal
import com.roamly.app.domain.repository.ChatTurn
import com.roamly.app.model.AiPlanError
import com.roamly.app.model.AiPlanException
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AssistantUiState(
    val messages: List<ChatTurn> = emptyList(),
    val input: String = "",
    val isSending: Boolean = false,
    /** A prepared plan change waiting for the user's yes or no; the saved plan is untouched until then. */
    val proposal: PlanProposal? = null,
    val isApplying: Boolean = false,
    @param:StringRes val error: Int? = null,
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val repository: AssistantRepository,
    private val planRepository: AiPlanRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String? = savedStateHandle.toRoute<RoamlyRoute.Assistant>().tripId

    private val _uiState = MutableStateFlow(AssistantUiState())
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    fun onInputChange(value: String) = _uiState.update { it.copy(input = value.take(MAX_LENGTH), error = null) }

    fun sendSuggestion(text: String) {
        _uiState.update { it.copy(input = text) }
        send()
    }

    fun send() {
        val state = _uiState.value
        val text = state.input.trim()
        if (text.isEmpty() || state.isSending) return
        val history = state.messages + ChatTurn(fromUser = true, text = text)
        _uiState.update { it.copy(messages = history, input = "", isSending = true, proposal = null, error = null) }
        viewModelScope.launch {
            repository.reply(history, tripId).fold(
                onSuccess = { reply ->
                    _uiState.update {
                        it.copy(messages = it.messages + ChatTurn(false, reply.text), isSending = false, proposal = reply.proposal)
                    }
                },
                onFailure = { e ->
                    // Give the text back so the user can simply try again.
                    _uiState.update {
                        it.copy(
                            messages = it.messages.dropLast(1),
                            input = text,
                            isSending = false,
                            error = e.messageRes(),
                        )
                    }
                },
            )
        }
    }

    /** The user accepted the proposal: only now is the saved plan replaced. */
    fun applyProposal() {
        val proposal = _uiState.value.proposal ?: return
        if (_uiState.value.isApplying) return
        _uiState.update { it.copy(isApplying = true) }
        viewModelScope.launch {
            planRepository.applyPlan(proposal.tripId, proposal.planText, proposal.planJson).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isApplying = false,
                            proposal = null,
                            messages = it.messages + ChatTurn(false, APPLIED_MARKER),
                        )
                    }
                },
                onFailure = { e -> _uiState.update { it.copy(isApplying = false, error = e.messageRes()) } },
            )
        }
    }

    fun dismissProposal() = _uiState.update { it.copy(proposal = null) }

    fun onErrorShown() = _uiState.update { it.copy(error = null) }

    private companion object {
        const val MAX_LENGTH = 800
        /** Replaced by a localized sentence when shown; keeps the ViewModel free of Android resources. */
        const val APPLIED_MARKER = "__plan_applied__"
    }
}

@StringRes
internal fun Throwable.messageRes(): Int = when ((this as? AiPlanException)?.error) {
    AiPlanError.NotSignedIn -> R.string.error_profile_signed_out
    AiPlanError.NotFound -> R.string.error_trip_not_found
    AiPlanError.QuotaExceeded -> R.string.error_ai_quota
    AiPlanError.AiServiceUnavailable -> R.string.error_ai_service
    AiPlanError.Network -> R.string.error_network
    AiPlanError.EmptyResponse -> R.string.error_ai_empty
    AiPlanError.Unknown, null -> R.string.error_unknown
}
