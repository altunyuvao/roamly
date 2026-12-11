package com.roamly.app.ui.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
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
fun LoginScreen(
    onBack: () -> Unit,
    onRegisterClick: () -> Unit,
    onForgotPasswordClick: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LoginContent(
        uiState = uiState,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onLoginClick = viewModel::signIn,
        onBack = onBack,
        onRegisterClick = onRegisterClick,
        onForgotPasswordClick = onForgotPasswordClick,
    )
}

@Composable
private fun LoginContent(
    uiState: AuthUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLoginClick: () -> Unit,
    onBack: () -> Unit,
    onRegisterClick: () -> Unit,
    onForgotPasswordClick: () -> Unit,
) {
    AuthScaffold(
        title = stringResource(R.string.login_title),
        subtitle = stringResource(R.string.login_subtitle),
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
        )
        AuthTextField(
            value = uiState.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.field_password),
            icon = Icons.Filled.Lock,
            keyboardType = KeyboardType.Password,
            isPassword = true,
            error = uiState.passwordError?.let { stringResource(it) },
            enabled = !uiState.isLoading,
            imeAction = ImeAction.Done,
            onImeDone = onLoginClick,
        )
        TextButton(
            onClick = onForgotPasswordClick,
            enabled = !uiState.isLoading,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(stringResource(R.string.login_forgot_password))
        }
        uiState.errorMessage?.let { AuthMessage(stringResource(it), isError = true) }
        uiState.infoMessage?.let { AuthMessage(stringResource(it), isError = false) }
        AuthSubmitButton(
            text = stringResource(R.string.action_login),
            isLoading = uiState.isLoading,
            onClick = onLoginClick,
        )
        TextButton(
            onClick = onRegisterClick,
            enabled = !uiState.isLoading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.login_no_account))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    RoamlyTheme {
        LoginContent(
            uiState = AuthUiState(errorMessage = R.string.error_invalid_credentials),
            onEmailChange = {},
            onPasswordChange = {},
            onLoginClick = {},
            onBack = {},
            onRegisterClick = {},
            onForgotPasswordClick = {},
        )
    }
}
