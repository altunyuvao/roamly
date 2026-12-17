package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.R
import com.roamly.app.domain.repository.ProfileRepository
import com.roamly.app.model.BudgetPreference
import com.roamly.app.model.Profile
import com.roamly.app.model.ProfileError
import com.roamly.app.model.ProfileException
import com.roamly.app.model.ProfileUpdate
import com.roamly.app.model.TravelStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// Keep in sync with the matching R.string.error_* messages.
internal const val MAX_FULL_NAME_LENGTH = 80
internal const val MAX_CITY_LENGTH = 80
internal const val MAX_BIO_LENGTH = 300
private const val MIN_USERNAME_LENGTH = 3
private const val MAX_USERNAME_LENGTH = 30
private val USERNAME_REGEX = Regex("^[a-z0-9._]+$")

data class EditProfileUiState(
    val isLoading: Boolean = true,
    @param:StringRes val loadError: Int? = null,
    /** True when the user has no profile row yet; saving creates it. */
    val isNewProfile: Boolean = true,
    val fullName: String = "",
    val username: String = "",
    val city: String = "",
    val bio: String = "",
    val travelStyle: TravelStyle? = null,
    val budgetPreference: BudgetPreference? = null,
    val avatarUrl: String? = null,
    val isUploadingAvatar: Boolean = false,
    @param:StringRes val fullNameError: Int? = null,
    @param:StringRes val usernameError: Int? = null,
    @param:StringRes val cityError: Int? = null,
    @param:StringRes val bioError: Int? = null,
    @param:StringRes val errorMessage: Int? = null,
    val isSaving: Boolean = false,
    /** Set once the profile is saved; the screen then closes. */
    val saved: Boolean = false,
)

@HiltViewModel
class EditProfileViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditProfileUiState())
    val uiState: StateFlow<EditProfileUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun retryLoad() = load()

    fun onFullNameChange(value: String) = _uiState.update {
        it.copy(fullName = value, fullNameError = null, errorMessage = null)
    }

    // Usernames are unique in the database; storing them lowercase avoids "Ana" vs "ana" look-alikes.
    fun onUsernameChange(value: String) = _uiState.update {
        it.copy(username = value.trim().lowercase(), usernameError = null, errorMessage = null)
    }

    fun onCityChange(value: String) = _uiState.update {
        it.copy(city = value, cityError = null, errorMessage = null)
    }

    fun onBioChange(value: String) = _uiState.update {
        it.copy(bio = value, bioError = null, errorMessage = null)
    }

    fun onTravelStyleChange(value: TravelStyle?) = _uiState.update { it.copy(travelStyle = value, errorMessage = null) }

    fun onBudgetPreferenceChange(value: BudgetPreference?) =
        _uiState.update { it.copy(budgetPreference = value, errorMessage = null) }

    fun onAvatarPicked(jpeg: ByteArray?) {
        if (jpeg == null) {
            _uiState.update { it.copy(errorMessage = R.string.edit_profile_photo_failed) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingAvatar = true, errorMessage = null) }
            profileRepository.uploadAvatar(jpeg).fold(
                onSuccess = { url -> _uiState.update { it.copy(isUploadingAvatar = false, avatarUrl = url) } },
                onFailure = { _uiState.update { it.copy(isUploadingAvatar = false, errorMessage = R.string.edit_profile_photo_failed) } },
            )
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving || state.saved) return
        val fullName = state.fullName.trim()
        val username = state.username.trim()
        val city = state.city.trim()
        val bio = state.bio.trim()

        val fullNameError = when {
            fullName.isEmpty() -> R.string.error_full_name_required
            fullName.length > MAX_FULL_NAME_LENGTH -> R.string.error_full_name_too_long
            else -> null
        }
        val usernameError = when {
            username.isEmpty() -> R.string.error_username_required
            username.length !in MIN_USERNAME_LENGTH..MAX_USERNAME_LENGTH -> R.string.error_username_length
            !USERNAME_REGEX.matches(username) -> R.string.error_username_characters
            else -> null
        }
        val cityError = if (city.length > MAX_CITY_LENGTH) R.string.error_city_too_long else null
        val bioError = if (bio.length > MAX_BIO_LENGTH) R.string.error_bio_too_long else null
        _uiState.update {
            it.copy(
                fullNameError = fullNameError,
                usernameError = usernameError,
                cityError = cityError,
                bioError = bioError,
                errorMessage = null,
            )
        }
        if (listOfNotNull(fullNameError, usernameError, cityError, bioError).isNotEmpty()) return

        val update = ProfileUpdate(
            fullName = fullName,
            username = username,
            city = city.ifEmpty { null },
            bio = bio.ifEmpty { null },
            travelStyle = state.travelStyle,
            budgetPreference = state.budgetPreference,
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            profileRepository.saveMyProfile(update).fold(
                onSuccess = { _uiState.update { it.copy(isSaving = false, saved = true) } },
                onFailure = { error ->
                    _uiState.update {
                        if ((error as? ProfileException)?.error == ProfileError.UsernameTaken) {
                            it.copy(isSaving = false, usernameError = R.string.error_username_taken)
                        } else {
                            it.copy(isSaving = false, errorMessage = error.profileMessageRes())
                        }
                    }
                },
            )
        }
    }

    private fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            profileRepository.getMyProfile().fold(
                onSuccess = { profile -> _uiState.update { it.withProfile(profile).copy(isLoading = false) } },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, loadError = error.profileMessageRes()) }
                },
            )
        }
    }
}

private fun EditProfileUiState.withProfile(profile: Profile?): EditProfileUiState =
    if (profile == null) {
        copy(isNewProfile = true)
    } else {
        copy(
            isNewProfile = false,
            fullName = profile.fullName.orEmpty(),
            username = profile.username.orEmpty(),
            city = profile.city.orEmpty(),
            bio = profile.bio.orEmpty(),
            travelStyle = profile.travelStyle,
            budgetPreference = profile.budgetPreference,
            avatarUrl = profile.avatarUrl,
        )
    }
