package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.BudgetPreference
import com.roamly.app.model.Interest
import com.roamly.app.model.Profile
import com.roamly.app.model.TravelStyle
import com.roamly.app.ui.theme.RoamlyTheme

@Composable
fun ProfileScreen(
    onTabSelected: (com.roamly.app.ui.components.MainTab) -> Unit,
    onOpenSettings: () -> Unit,
    onEditProfile: () -> Unit,
    onEditInterests: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val savedMessage = stringResource(R.string.profile_saved)
    val interestsSavedMessage = stringResource(R.string.interests_saved)

    LaunchedEffect(uiState.showInterestsSavedMessage) {
        if (uiState.showInterestsSavedMessage) {
            viewModel.onInterestsSavedMessageShown()
            snackbarHostState.showSnackbar(interestsSavedMessage)
        }
    }

    LaunchedEffect(uiState.showSavedMessage) {
        if (uiState.showSavedMessage) {
            viewModel.onSavedMessageShown()
            snackbarHostState.showSnackbar(savedMessage)
        }
    }

    ProfileContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onTabSelected = onTabSelected,
        onOpenSettings = onOpenSettings,
        onEditProfile = onEditProfile,
        onEditInterests = onEditInterests,
        onRetry = viewModel::retry,
        onRetryInterests = viewModel::retryInterests,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileContent(
    uiState: ProfileUiState,
    snackbarHostState: SnackbarHostState,
    onTabSelected: (com.roamly.app.ui.components.MainTab) -> Unit,
    onOpenSettings: () -> Unit,
    onEditProfile: () -> Unit,
    onEditInterests: () -> Unit,
    onRetry: () -> Unit,
    onRetryInterests: () -> Unit,
) {
    val content = uiState.content
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_title)) },
                actions = {
                    if (content is ProfileContent.Loaded && content.profile != null) {
                        IconButton(onClick = onEditProfile) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit_profile))
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.settings_title),
                        )
                    }
                },
            )
        },
        bottomBar = {
            com.roamly.app.ui.components.RoamlyBottomBar(com.roamly.app.ui.components.MainTab.Profile, onTabSelected)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (content) {
                ProfileContent.Loading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                is ProfileContent.Error -> ProfileMessage(
                    title = stringResource(R.string.profile_load_failed),
                    message = stringResource(content.message),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = onRetry,
                    modifier = Modifier.align(Alignment.Center),
                )
                is ProfileContent.Loaded -> if (content.profile == null) {
                    ProfileMessage(
                        title = stringResource(R.string.profile_empty_title),
                        message = stringResource(R.string.profile_empty_message),
                        actionLabel = stringResource(R.string.action_create_profile),
                        onAction = onEditProfile,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    ProfileDetails(
                        profile = content.profile,
                        interests = uiState.interests,
                        onEditProfile = onEditProfile,
                        onEditInterests = onEditInterests,
                        onRetryInterests = onRetryInterests,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileDetails(
    profile: Profile,
    interests: InterestsSection,
    onEditProfile: () -> Unit,
    onEditInterests: () -> Unit,
    onRetryInterests: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileAvatar(fullName = profile.fullName, avatarUrl = profile.avatarUrl)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                profile.fullName ?: stringResource(R.string.profile_no_name),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            profile.username?.let {
                Text(
                    stringResource(R.string.profile_username_format, it),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            profile.city?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(
                        Icons.Filled.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        ProfileInfoCard(
            label = R.string.profile_bio,
            value = profile.bio ?: stringResource(R.string.profile_bio_empty),
        )
        ProfileInfoCard(
            label = R.string.profile_travel_style,
            value = profile.travelStyle?.let { stringResource(it.labelRes()) }
                ?: stringResource(R.string.profile_not_set),
        )
        ProfileInfoCard(
            label = R.string.profile_budget_preference,
            value = profile.budgetPreference?.let { stringResource(it.labelRes()) }
                ?: stringResource(R.string.profile_not_set),
        )
        InterestsCard(interests = interests, onEdit = onEditInterests, onRetry = onRetryInterests)
        OutlinedButton(onClick = onEditProfile, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.action_edit_profile))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterestsCard(interests: InterestsSection, onEdit: () -> Unit, onRetry: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.interests_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            when (interests) {
                InterestsSection.Loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                InterestsSection.Error -> {
                    Text(stringResource(R.string.interests_section_load_failed), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
                is InterestsSection.Loaded -> {
                    if (interests.interests.isEmpty()) {
                        Text(
                            stringResource(R.string.interests_empty_profile),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Interest.entries.filter { it in interests.interests }.forEach {
                                AssistChip(
                                    onClick = onEdit,
                                    label = { Text(stringResource(it.labelRes())) },
                                    leadingIcon = { Icon(it.icon(), contentDescription = null, Modifier.size(18.dp)) },
                                )
                            }
                        }
                    }
                    TextButton(onClick = onEdit) {
                        Text(
                            stringResource(
                                if (interests.interests.isEmpty()) R.string.action_add_interests else R.string.action_edit_interests,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileInfoCard(@StringRes label: Int, value: String) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Centered state for an empty profile or a load failure. */
@Composable
private fun ProfileMessage(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileAvatar(fullName = null)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAction) { Text(actionLabel) }
    }
}

@Preview(showBackground = true)
@Composable
private fun ProfileScreenPreview() {
    RoamlyTheme {
        ProfileContent(
            uiState = ProfileUiState(
                content = ProfileContent.Loaded(
                    Profile(
                        id = "preview",
                        fullName = "Ada Gezgin",
                        username = "ada.travels",
                        avatarUrl = null,
                        bio = "Yavaş seyahat, sokak lezzetleri ve uzun tren yolculukları.",
                        city = "Lizbon",
                        travelStyle = TravelStyle.Food,
                        budgetPreference = BudgetPreference.MidRange,
                    ),
                ),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onTabSelected = {}, onOpenSettings = {},
            onEditProfile = {},
            onEditInterests = {},
            onRetry = {},
            onRetryInterests = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyProfilePreview() {
    RoamlyTheme {
        ProfileContent(
            uiState = ProfileUiState(content = ProfileContent.Loaded(null)),
            snackbarHostState = remember { SnackbarHostState() },
            onTabSelected = {}, onOpenSettings = {},
            onEditProfile = {},
            onEditInterests = {},
            onRetry = {},
            onRetryInterests = {},
        )
    }
}
