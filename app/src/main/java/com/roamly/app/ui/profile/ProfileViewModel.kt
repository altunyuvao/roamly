package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.domain.repository.ProfileRepository
import com.roamly.app.model.Interest
import com.roamly.app.model.Profile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ProfileContent {
    data object Loading : ProfileContent

    /** [profile] is null when the user hasn't created a profile yet. */
    data class Loaded(val profile: Profile?) : ProfileContent

    data class Error(@param:StringRes val message: Int) : ProfileContent
}

data class ProfileUiState(
    val content: ProfileContent = ProfileContent.Loading,
    /** Shows a confirmation after returning from a successful save. */
    val showSavedMessage: Boolean = false,
    val interests: InterestsSection = InterestsSection.Loading,
    val showInterestsSavedMessage: Boolean = false,
)

/** The "İlgi Alanlarım" section loads separately so its failure never hides the profile. */
sealed interface InterestsSection {
    data object Loading : InterestsSection
    data class Loaded(val interests: Set<Interest>) : InterestsSection
    data object Error : InterestsSection
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val interestsRepository: InterestsRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        load()
        loadInterests()
        // InterestsScreen sets this flag on this screen's back stack entry after a confirmed save.
        viewModelScope.launch {
            savedStateHandle.getStateFlow(KEY_INTERESTS_SAVED, false).collect { saved ->
                if (!saved) return@collect
                savedStateHandle[KEY_INTERESTS_SAVED] = false
                _uiState.update { it.copy(showInterestsSavedMessage = true) }
                loadInterests()
            }
        }
        // EditProfileScreen sets this flag on this screen's back stack entry after saving.
        viewModelScope.launch {
            savedStateHandle.getStateFlow(KEY_PROFILE_SAVED, false).collect { saved ->
                if (!saved) return@collect
                savedStateHandle[KEY_PROFILE_SAVED] = false
                _uiState.update { it.copy(showSavedMessage = true) }
                load()
            }
        }
    }

    fun retry() {
        load()
        loadInterests()
    }

    fun retryInterests() = loadInterests()

    fun onInterestsSavedMessageShown() = _uiState.update { it.copy(showInterestsSavedMessage = false) }

    fun onSavedMessageShown() = _uiState.update { it.copy(showSavedMessage = false) }

    private fun loadInterests() {
        viewModelScope.launch {
            _uiState.update {
                if (it.interests is InterestsSection.Loaded) it else it.copy(interests = InterestsSection.Loading)
            }
            val section = interestsRepository.getMyInterests().fold(
                onSuccess = { InterestsSection.Loaded(it) },
                onFailure = { InterestsSection.Error },
            )
            _uiState.update { it.copy(interests = section) }
        }
    }

    private fun load() {
        viewModelScope.launch {
            // Keep showing the current profile while refreshing it.
            _uiState.update {
                if (it.content is ProfileContent.Loaded) it else it.copy(content = ProfileContent.Loading)
            }
            val content = profileRepository.getMyProfile().fold(
                onSuccess = { ProfileContent.Loaded(it) },
                onFailure = { ProfileContent.Error(it.profileMessageRes()) },
            )
            _uiState.update { it.copy(content = content) }
        }
    }

    companion object {
        const val KEY_PROFILE_SAVED = "profile_saved"
        const val KEY_INTERESTS_SAVED = "interests_saved"
    }
}
