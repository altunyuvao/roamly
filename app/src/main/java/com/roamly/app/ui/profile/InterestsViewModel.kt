package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.R
import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.model.Interest
import com.roamly.app.model.InterestsError
import com.roamly.app.model.InterestsException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class InterestsUiState(
    val isLoading: Boolean = true,
    @param:StringRes val loadError: Int? = null,
    /** What the database currently holds. Only changes after a load or a confirmed save. */
    val savedInterests: Set<Interest> = emptySet(),
    /** The user's unsaved choices. */
    val selectedInterests: Set<Interest> = emptySet(),
    val isSaving: Boolean = false,
    @param:StringRes val errorMessage: Int? = null,
    /** Set once a save is confirmed by the database; the screen then closes. */
    val saved: Boolean = false,
) {
    val hasChanges: Boolean get() = selectedInterests != savedInterests
}

@HiltViewModel
class InterestsViewModel @Inject constructor(
    private val interestsRepository: InterestsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(InterestsUiState())
    val uiState: StateFlow<InterestsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun retryLoad() = load()

    /** Only edits the in-memory selection; nothing is written until [save]. */
    fun onInterestToggle(interest: Interest) = _uiState.update {
        if (it.isSaving || it.isLoading || it.loadError != null || it.saved) return@update it
        val selected = if (interest in it.selectedInterests) it.selectedInterests - interest else it.selectedInterests + interest
        it.copy(selectedInterests = selected, errorMessage = null)
    }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving || state.saved || state.loadError != null || !state.hasChanges) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            interestsRepository.saveMyInterests(state.selectedInterests).fold(
                onSuccess = { stored ->
                    _uiState.update { it.copy(isSaving = false, savedInterests = stored, saved = true) }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isSaving = false, errorMessage = error.interestsMessageRes(forSave = true)) }
                    // A failure may have applied only some of the changes. Re-read the database so the
                    // "unsaved changes" state is accurate, but keep the user's selection for a retry.
                    interestsRepository.getMyInterests().onSuccess { stored ->
                        _uiState.update { it.copy(savedInterests = stored) }
                    }
                },
            )
        }
    }

    fun onErrorShown() = _uiState.update { it.copy(errorMessage = null) }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            interestsRepository.getMyInterests().fold(
                onSuccess = { stored ->
                    _uiState.update {
                        it.copy(isLoading = false, savedInterests = stored, selectedInterests = stored)
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, loadError = error.interestsMessageRes(forSave = false)) }
                },
            )
        }
    }
}

@StringRes
internal fun Throwable.interestsMessageRes(forSave: Boolean): Int = when ((this as? InterestsException)?.error) {
    InterestsError.NotSignedIn -> R.string.error_profile_signed_out
    InterestsError.Network -> R.string.error_network
    InterestsError.Unknown, null ->
        if (forSave) R.string.interests_save_failed else R.string.error_unknown
}
