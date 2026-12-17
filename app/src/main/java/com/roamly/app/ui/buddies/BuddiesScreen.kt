package com.roamly.app.ui.buddies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.TripBuddy
import com.roamly.app.ui.profile.labelRes
import com.roamly.app.util.AppLocale
import java.time.format.DateTimeFormatter

private val DayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", AppLocale)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuddiesScreen(
    onBack: () -> Unit,
    onOpenChat: (String, String) -> Unit,
    onOpenConversations: () -> Unit,
    viewModel: BuddiesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.buddies_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onOpenConversations) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = stringResource(R.string.conversations_title))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            val trip = uiState.trip
            when {
                uiState.isLoading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                trip == null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(uiState.error ?: R.string.error_unknown), textAlign = TextAlign.Center)
                    Button(onClick = viewModel::load) { Text(stringResource(R.string.action_retry)) }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        OptInCard(
                            city = trip.destinationCity,
                            checked = trip.lookingForBuddy,
                            enabled = !uiState.isWorking,
                            onChange = viewModel::setLookingForBuddy,
                        )
                    }
                    uiState.error?.let { message ->
                        item {
                            Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (trip.lookingForBuddy) {
                        if (uiState.isWorking && uiState.buddies.isEmpty()) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    com.roamly.app.ui.components.RoamlyLoader()
                                }
                            }
                        } else if (uiState.buddies.isEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.buddies_empty),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                )
                            }
                        } else {
                            items(uiState.buddies, key = { it.userId }) { BuddyCard(it, onMessage = { onOpenChat(it.userId, it.displayName) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptInCard(city: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.buddies_switch_label, city),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(12.dp))
                Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
            }
            Text(
                stringResource(R.string.buddies_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BuddyCard(buddy: TripBuddy, onMessage: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(buddy.displayName, style = MaterialTheme.typography.titleLarge)
            val details = listOfNotNull(
                buddy.travelStyle?.let { stringResource(it.labelRes()) },
                buddy.city,
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                stringResource(
                    R.string.buddies_dates,
                    buddy.tripStart.format(DayFormatter),
                    buddy.tripEnd.format(DayFormatter),
                    buddy.overlapDays,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            buddy.bio?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (buddy.sharedInterests.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.buddies_shared_interests),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    buddy.sharedInterests.take(3).forEach { interest ->
                        AssistChip(onClick = {}, label = { Text(stringResource(interest.labelRes())) })
                    }
                }
            }
            Button(onClick = onMessage, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.chat_send_message))
            }
        }
    }
}
