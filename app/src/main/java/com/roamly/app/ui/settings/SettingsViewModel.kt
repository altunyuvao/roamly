package com.roamly.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roamly.app.data.AppSettings
import com.roamly.app.data.ThemeMode
import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.model.Interest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** null while loading; an empty set when the user has not chosen any interest yet. */
data class SettingsUiState(val interests: Set<Interest>? = null, val interestsFailed: Boolean = false)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val interestsRepository: InterestsRepository,
    private val settings: AppSettings,
    private val authRepository: com.roamly.app.domain.repository.AuthRepository,
) : ViewModel() {

    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting.asStateFlow()
    private val _deleteFailed = MutableStateFlow(false)
    val deleteFailed: StateFlow<Boolean> = _deleteFailed.asStateFlow()

    fun deleteAccount() {
        if (_deleting.value) return
        _deleting.value = true
        _deleteFailed.value = false
        viewModelScope.launch {
            authRepository.deleteAccount().onFailure { _deleteFailed.value = true }
            _deleting.value = false
        }
    }

    fun dismissDeleteError() { _deleteFailed.value = false }

    val themeMode: StateFlow<ThemeMode> = settings.themeMode

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /** Called every time the screen comes back, so interests edited on the next screen show up. */
    fun reloadInterests() {
        viewModelScope.launch {
            interestsRepository.getMyInterests().fold(
                onSuccess = { _uiState.value = SettingsUiState(interests = it) },
                onFailure = { _uiState.value = SettingsUiState(interests = _uiState.value.interests, interestsFailed = true) },
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
}
