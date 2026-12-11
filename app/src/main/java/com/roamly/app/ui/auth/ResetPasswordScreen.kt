package com.roamly.app.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.ui.theme.RoamlyTheme

/**
 * Shown while a password recovery session is active.
 * @param onPasswordChanged called once the new password is saved.
 * @param onCancel abandons the reset; the recovery link can't be used again.
 */
@Composable
fun ResetPasswordScreen(
    onPasswordChanged: () -> Unit,
    onCancel: () -> Unit,
    viewModel: ResetPasswordViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showCancelDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.passwordChanged) {
        if (uiState.passwordChanged) onPasswordChanged()
    }
    BackHandler(enabled = !uiState.isLoading && !uiState.passwordChanged) { showCancelDialog = true }

    ResetPasswordContent(
        uiState = uiState,
        onPasswordChange = viewModel::onPasswordChange,
        onConfirmPasswordChange = viewModel::onConfirmPasswordChange,
        onSaveClick = viewModel::savePassword,
        onBack = { if (!uiState.isLoading) showCancelDialog = true },
    )

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text(stringResource(R.string.reset_password_cancel_title)) },
            text = { Text(stringResource(R.string.reset_password_cancel_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog = false
                    onCancel()
                }) {
                    Text(stringResource(R.string.action_cancel_reset))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text(stringResource(R.string.action_keep_resetting))
                }
            },
        )
    }
}

@Composable
private fun ResetPasswordContent(
    uiState: ResetPasswordUiState,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onSaveClick: () -> Unit,
    onBack: () -> Unit,
) {
    val enabled = !uiState.isLoading && !uiState.passwordChanged
    AuthScaffold(
        title = stringResource(R.string.reset_password_title),
        subtitle = stringResource(R.string.reset_password_subtitle),
        onBack = onBack,
    ) {
        PasswordTextField(
            value = uiState.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.field_new_password),
            error = uiState.passwordError?.let { stringResource(it) },
            enabled = enabled,
        )
        PasswordTextField(
            value = uiState.confirmPassword,
            onValueChange = onConfirmPasswordChange,
            label = stringResource(R.string.field_confirm_new_password),
            error = uiState.confirmPasswordError?.let { stringResource(it) },
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeDone = onSaveClick,
        )
        uiState.errorMessage?.let { AuthMessage(stringResource(it), isError = true) }
        AuthSubmitButton(
            text = stringResource(R.string.action_save_password),
            isLoading = uiState.isLoading || uiState.passwordChanged,
            onClick = onSaveClick,
        )
        TextButton(
            onClick = onBack,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ResetPasswordScreenPreview() {
    RoamlyTheme {
        ResetPasswordContent(
            uiState = ResetPasswordUiState(confirmPasswordError = R.string.error_passwords_mismatch),
            onPasswordChange = {},
            onConfirmPasswordChange = {},
            onSaveClick = {},
            onBack = {},
        )
    }
}
