package com.roamly.app.ui.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.ui.theme.RoamlyTheme

@Composable
fun ForgotPasswordScreen(
    onBack: () -> Unit,
    viewModel: ForgotPasswordViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ForgotPasswordContent(
        uiState = uiState,
        onEmailChange = viewModel::onEmailChange,
        onSendClick = viewModel::sendResetLink,
        onBack = onBack,
    )
}

@Composable
private fun ForgotPasswordContent(
    uiState: ForgotPasswordUiState,
    onEmailChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onBack: () -> Unit,
) {
    AuthScaffold(
        title = stringResource(R.string.forgot_password_title),
        subtitle = stringResource(R.string.forgot_password_subtitle),
        onBack = onBack,
    ) {
        AuthTextField(
            value = uiState.email,
            onValueChange = onEmailChange,
            label = stringResource(R.string.field_email),
            icon = Icons.Filled.Email,
            keyboardType = KeyboardType.Email,
            error = uiState.emailError?.let { stringResource(it) },
            enabled = !uiState.isLoading,
            imeAction = ImeAction.Done,
            onImeDone = onSendClick,
        )
        uiState.errorMessage?.let { AuthMessage(stringResource(it), isError = true) }
        if (uiState.emailSent) {
            AuthMessage(stringResource(R.string.forgot_password_email_sent), isError = false)
        }
        AuthSubmitButton(
            text = stringResource(
                if (uiState.emailSent) R.string.action_resend_reset_link else R.string.action_send_reset_link,
            ),
            isLoading = uiState.isLoading,
            onClick = onSendClick,
        )
        TextButton(
            onClick = onBack,
            enabled = !uiState.isLoading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.action_back_to_login))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ForgotPasswordScreenPreview() {
    RoamlyTheme {
        ForgotPasswordContent(
            uiState = ForgotPasswordUiState(email = "traveler@example.com", emailSent = true),
            onEmailChange = {},
            onSendClick = {},
            onBack = {},
        )
    }
}
