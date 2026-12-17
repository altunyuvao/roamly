package com.roamly.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.BudgetPreference
import com.roamly.app.model.TravelStyle
import com.roamly.app.ui.auth.AuthMessage
import com.roamly.app.ui.auth.AuthSubmitButton
import com.roamly.app.ui.theme.RoamlyTheme

/** Creates the user's profile, or edits it if one exists. [onSaved] is called after a successful save. */
@Composable
fun EditProfileScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: EditProfileViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.saved) {
        if (uiState.saved) onSaved()
    }

    EditProfileContent(
        uiState = uiState,
        onBack = onBack,
        onRetryLoad = viewModel::retryLoad,
        onFullNameChange = viewModel::onFullNameChange,
        onUsernameChange = viewModel::onUsernameChange,
        onCityChange = viewModel::onCityChange,
        onBioChange = viewModel::onBioChange,
        onTravelStyleChange = viewModel::onTravelStyleChange,
        onBudgetPreferenceChange = viewModel::onBudgetPreferenceChange,
        onSave = viewModel::save,
        onAvatarPicked = viewModel::onAvatarPicked,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileContent(
    uiState: EditProfileUiState,
    onBack: () -> Unit,
    onRetryLoad: () -> Unit,
    onFullNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onTravelStyleChange: (TravelStyle?) -> Unit,
    onBudgetPreferenceChange: (BudgetPreference?) -> Unit,
    onSave: () -> Unit,
    onAvatarPicked: (ByteArray?) -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (uiState.isNewProfile) R.string.edit_profile_create_title else R.string.edit_profile_title,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !uiState.isSaving) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                uiState.isLoading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                uiState.loadError != null -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(uiState.loadError),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = onRetryLoad) { Text(stringResource(R.string.action_retry)) }
                }
                else -> EditProfileForm(
                    uiState = uiState,
                    onFullNameChange = onFullNameChange,
                    onUsernameChange = onUsernameChange,
                    onCityChange = onCityChange,
                    onBioChange = onBioChange,
                    onTravelStyleChange = onTravelStyleChange,
                    onBudgetPreferenceChange = onBudgetPreferenceChange,
                    onSave = onSave,
                    onAvatarPicked = onAvatarPicked,
                )
            }
        }
    }
}

@Composable
private fun EditProfileForm(
    uiState: EditProfileUiState,
    onFullNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onTravelStyleChange: (TravelStyle?) -> Unit,
    onBudgetPreferenceChange: (BudgetPreference?) -> Unit,
    onSave: () -> Unit,
    onAvatarPicked: (ByteArray?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) onAvatarPicked(readAvatarJpeg(context, uri)) }
    val enabled = !uiState.isSaving && !uiState.saved
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ProfileAvatar(fullName = uiState.fullName, size = 88.dp, avatarUrl = uiState.avatarUrl)
            if (uiState.isNewProfile) {
                Text(
                    stringResource(R.string.edit_profile_photo_save_first),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                androidx.compose.material3.TextButton(
                    enabled = enabled && !uiState.isUploadingAvatar,
                    onClick = {
                        picker.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    },
                ) {
                    Text(stringResource(if (uiState.isUploadingAvatar) R.string.edit_profile_photo_uploading else R.string.edit_profile_photo_change))
                }
            }
        }
        ProfileTextField(
            value = uiState.fullName,
            onValueChange = onFullNameChange,
            label = stringResource(R.string.field_full_name),
            error = uiState.fullNameError?.let { stringResource(it) },
            enabled = enabled,
            capitalization = KeyboardCapitalization.Words,
        )
        ProfileTextField(
            value = uiState.username,
            onValueChange = onUsernameChange,
            label = stringResource(R.string.field_username),
            error = uiState.usernameError?.let { stringResource(it) },
            hint = stringResource(R.string.field_username_hint),
            enabled = enabled,
            keyboardType = KeyboardType.Ascii,
        )
        ProfileTextField(
            value = uiState.city,
            onValueChange = onCityChange,
            label = stringResource(R.string.field_city),
            error = uiState.cityError?.let { stringResource(it) },
            enabled = enabled,
            capitalization = KeyboardCapitalization.Words,
        )
        ProfileTextField(
            value = uiState.bio,
            onValueChange = onBioChange,
            label = stringResource(R.string.field_bio),
            error = uiState.bioError?.let { stringResource(it) },
            hint = stringResource(R.string.field_bio_counter, uiState.bio.trim().length, MAX_BIO_LENGTH),
            enabled = enabled,
            singleLine = false,
            capitalization = KeyboardCapitalization.Sentences,
        )
        ProfileDropdown(
            label = stringResource(R.string.profile_travel_style),
            options = TravelStyle.entries,
            selected = uiState.travelStyle,
            optionLabel = { stringResource(it.labelRes()) },
            onSelected = onTravelStyleChange,
            enabled = enabled,
        )
        ProfileDropdown(
            label = stringResource(R.string.profile_budget_preference),
            options = BudgetPreference.entries,
            selected = uiState.budgetPreference,
            optionLabel = { stringResource(it.labelRes()) },
            onSelected = onBudgetPreferenceChange,
            enabled = enabled,
        )
        uiState.errorMessage?.let { AuthMessage(stringResource(it), isError = true) }
        AuthSubmitButton(
            text = stringResource(
                if (uiState.isNewProfile) R.string.action_create_profile else R.string.action_save_profile,
            ),
            isLoading = uiState.isSaving || uiState.saved,
            onClick = onSave,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
    hint: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        maxLines = if (singleLine) 1 else 6,
        enabled = enabled,
        isError = error != null,
        supportingText = (error ?: hint)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            keyboardType = keyboardType,
            imeAction = if (singleLine) ImeAction.Next else ImeAction.Default,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(showBackground = true)
@Composable
private fun EditProfileScreenPreview() {
    RoamlyTheme {
        EditProfileContent(
            uiState = EditProfileUiState(
                isLoading = false,
                isNewProfile = false,
                fullName = "Ada Gezgin",
                username = "ada",
                usernameError = R.string.error_username_taken,
                travelStyle = TravelStyle.Nature,
            ),
            onBack = {},
            onRetryLoad = {},
            onFullNameChange = {},
            onUsernameChange = {},
            onCityChange = {},
            onBioChange = {},
            onTravelStyleChange = {},
            onBudgetPreferenceChange = {},
            onSave = {},
        )
    }
}

/** Reads the picked picture, scales it down (longest side 512 px) and returns it as JPEG; null if unreadable. */
private fun readAvatarJpeg(context: android.content.Context, uri: android.net.Uri): ByteArray? = try {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 512) {
            val scale = 512f / longest
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    }
    java.io.ByteArrayOutputStream().use { out ->
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray()
    }
} catch (e: Exception) {
    null
}
