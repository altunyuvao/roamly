package com.roamly.app.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.ChatRepository
import com.roamly.app.model.BuddyError
import com.roamly.app.model.BuddyException
import com.roamly.app.model.ChatMessage
import com.roamly.app.model.Conversation
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MAX_LENGTH = 1000

@StringRes
internal fun Throwable.chatMessageRes(): Int = when ((this as? BuddyException)?.error) {
    BuddyError.NotSignedIn -> R.string.error_profile_signed_out
    BuddyError.Network -> R.string.error_network
    BuddyError.Unknown, null -> R.string.error_unknown
}

data class ChatUiState(
    val partnerName: String = "",
    val isLoading: Boolean = true,
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val isSending: Boolean = false,
    @param:StringRes val error: Int? = null,
    @param:StringRes val notice: Int? = null,
    val blocked: Boolean = false,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<RoamlyRoute.Chat>()

    private val _uiState = MutableStateFlow(ChatUiState(partnerName = route.partnerName))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** Called every few seconds while the screen is visible. */
    fun refresh() {
        viewModelScope.launch {
            chatRepository.messages(route.partnerId).fold(
                onSuccess = { list ->
                    val hadNew = list.any { !it.fromMe } && list.lastOrNull { !it.fromMe } != _uiState.value.messages.lastOrNull { !it.fromMe }
                    _uiState.update { it.copy(isLoading = false, messages = list, error = null) }
                    if (hadNew) chatRepository.markRead(route.partnerId)
                },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, error = e.chatMessageRes()) } },
            )
        }
    }

    fun onInputChange(value: String) = _uiState.update { it.copy(input = value.take(MAX_LENGTH)) }

    fun send() {
        val state = _uiState.value
        val text = state.input.trim()
        if (text.isEmpty() || state.isSending) return
        _uiState.update { it.copy(isSending = true) }
        viewModelScope.launch {
            chatRepository.send(route.partnerId, text).fold(
                onSuccess = {
                    _uiState.update { it.copy(isSending = false, input = "") }
                    refresh()
                },
                onFailure = { e -> _uiState.update { it.copy(isSending = false, error = e.chatMessageRes()) } },
            )
        }
    }

    fun onErrorShown() = _uiState.update { it.copy(error = null) }

    fun onNoticeShown() = _uiState.update { it.copy(notice = null) }

    fun block() {
        viewModelScope.launch {
            chatRepository.block(route.partnerId).fold(
                onSuccess = { _uiState.update { it.copy(blocked = true) } },
                onFailure = { e -> _uiState.update { it.copy(error = e.chatMessageRes()) } },
            )
        }
    }

    fun report(reason: String) {
        viewModelScope.launch {
            chatRepository.report(route.partnerId, reason).fold(
                onSuccess = { _uiState.update { it.copy(notice = R.string.chat_report_sent) } },
                onFailure = { e -> _uiState.update { it.copy(error = e.chatMessageRes()) } },
            )
        }
    }
}

data class ConversationsUiState(
    val isLoading: Boolean = true,
    val conversations: List<Conversation> = emptyList(),
    @param:StringRes val error: Int? = null,
)

@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConversationsUiState())
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            chatRepository.conversations().fold(
                onSuccess = { list -> _uiState.update { it.copy(isLoading = false, conversations = list, error = null) } },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, error = e.chatMessageRes()) } },
            )
        }
    }
}
