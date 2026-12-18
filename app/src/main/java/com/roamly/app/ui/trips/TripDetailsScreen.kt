package com.roamly.app.ui.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.Trip

/** "Seyahat Detayları". [onDeleted] runs once the trip has been removed. */
@Composable
fun TripDetailsScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onGeneratePlan: (String) -> Unit,
    onOpenExpenses: (String) -> Unit,
    onOpenBuddies: (String) -> Unit,
    onDeleted: () -> Unit,
    viewModel: TripDetailsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    val messageText = (uiState.deleteError ?: uiState.successMessage)?.let { stringResource(it) }

    // Reload when coming back from the edit screen.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LaunchedEffect(uiState.deleted) {
        if (uiState.deleted) onDeleted()
    }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            viewModel.onMessageShown()
            snackbarHostState.showSnackbar(messageText)
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.trip_delete_title)) },
            text = {
                Text(
                    uiState.trip?.let {
                        stringResource(R.string.trip_delete_message, "${it.destinationCity}, ${it.destinationCountry}")
                    } ?: stringResource(R.string.trip_delete_message_generic),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.delete()
                    },
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    TripDetailsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onEdit = { uiState.trip?.let { onEdit(it.id) } },
        onGeneratePlan = { uiState.trip?.let { onGeneratePlan(it.id) } },
        onOpenExpenses = { uiState.trip?.let { onOpenExpenses(it.id) } },
        onOpenBuddies = { uiState.trip?.let { onOpenBuddies(it.id) } },
        onDelete = { showDeleteDialog = true },
        onRetry = viewModel::refresh,
        onRetryWeather = viewModel::retryWeather,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripDetailsContent(
    uiState: TripDetailsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onGeneratePlan: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenBuddies: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onRetryWeather: () -> Unit,
) {
    val busy = uiState.isDeleting
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trip_details_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !busy) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (uiState.trip != null) {
                        IconButton(onClick = onEdit, enabled = !busy) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.trip_edit_title))
                        }
                        IconButton(onClick = onDelete, enabled = !busy) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val trip = uiState.trip
            when {
                trip != null -> TripDetailsBody(
                    trip = trip,
                    weather = uiState.weather,
                    onRetryWeather = onRetryWeather,
                    isDeleting = uiState.isDeleting,
                    onEdit = onEdit,
                    onGeneratePlan = onGeneratePlan,
                    onOpenExpenses = onOpenExpenses,
                    onOpenBuddies = onOpenBuddies,
                    onDelete = onDelete,
                )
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
                    Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
                else -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun TripDetailsBody(
    trip: Trip,
    weather: WeatherUiState,
    onRetryWeather: () -> Unit,
    isDeleting: Boolean,
    onEdit: () -> Unit,
    onGeneratePlan: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenBuddies: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.roamly.app.ui.components.CityPhoto(
            city = trip.destinationCity,
            country = trip.destinationCountry,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(28.dp)),
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                Text(trip.destinationCity, style = MaterialTheme.typography.headlineLarge, color = Color.White, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    "${trip.destinationCountry} · ${trip.startDate.formatTrip()} – ${trip.endDate.formatTrip()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.9f),
                )
            }
        }
        DetailCard(
            label = R.string.trip_duration,
            value = stringResource(R.string.trip_duration_days, tripDurationDays(trip.startDate, trip.endDate)),
        )
        DetailCard(label = R.string.trip_field_budget, value = stringResource(trip.budget.labelRes()))
        DetailCard(
            label = R.string.trip_field_notes,
            value = trip.notes ?: stringResource(R.string.trip_notes_empty),
        )
        WeatherCard(state = weather, onRetry = onRetryWeather)
        Spacer(Modifier.height(4.dp))
        Button(onClick = onGeneratePlan, enabled = !isDeleting, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.trip_action_ai_plan))
        }
        OutlinedButton(onClick = onOpenBuddies, enabled = !isDeleting, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Group, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.trip_action_buddies))
        }
        OutlinedButton(onClick = onOpenExpenses, enabled = !isDeleting, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Wallet, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.trip_action_expenses))
        }
        OutlinedButton(onClick = onEdit, enabled = !isDeleting, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Edit, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.trip_edit_title))
        }
        OutlinedButton(onClick = onDelete, enabled = !isDeleting, modifier = Modifier.fillMaxWidth()) {
            if (isDeleting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.trip_action_delete), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun DetailCard(label: Int, value: String) {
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
