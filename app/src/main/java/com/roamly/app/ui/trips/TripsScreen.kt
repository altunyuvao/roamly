package com.roamly.app.ui.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.Trip

/** "Seyahatlerim": the signed-in user's trips, earliest first. */
@Composable
fun TripsScreen(
    onTabSelected: (com.roamly.app.ui.components.MainTab) -> Unit,
    onCreateTrip: () -> Unit,
    onTripClick: (String) -> Unit,
    viewModel: TripsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val successText = uiState.successMessage?.let { stringResource(it) }

    // Reload every time the screen comes back, e.g. after creating or deleting a trip.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    LaunchedEffect(successText) {
        if (successText != null) {
            viewModel.onSuccessMessageShown()
            snackbarHostState.showSnackbar(successText)
        }
    }

    TripsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onTabSelected = onTabSelected,
        onCreateTrip = onCreateTrip,
        onTripClick = onTripClick,
        onRetry = viewModel::refresh,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripsContent(
    uiState: TripsUiState,
    snackbarHostState: SnackbarHostState,
    onTabSelected: (com.roamly.app.ui.components.MainTab) -> Unit,
    onCreateTrip: () -> Unit,
    onTripClick: (String) -> Unit,
    onRetry: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trips_title)) },
            )
        },
        bottomBar = {
            com.roamly.app.ui.components.RoamlyBottomBar(com.roamly.app.ui.components.MainTab.Trips, onTabSelected)
        },
        floatingActionButton = {
            // With nothing to show, the empty state already offers the same action.
            if (uiState.trips.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onCreateTrip,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.trips_new)) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                uiState.isLoading && uiState.trips.isEmpty() ->
                    com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                uiState.loadError != null && uiState.trips.isEmpty() -> TripsMessage(
                    title = stringResource(R.string.trips_load_failed),
                    message = stringResource(uiState.loadError),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = onRetry,
                    modifier = Modifier.align(Alignment.Center),
                )
                uiState.trips.isEmpty() -> TripsMessage(
                    title = stringResource(R.string.trips_empty_title),
                    message = stringResource(R.string.trips_empty_message),
                    actionLabel = stringResource(R.string.trips_create_first),
                    onAction = onCreateTrip,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.loadError != null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(stringResource(uiState.loadError), style = MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                                }
                            }
                        }
                    }
                    items(uiState.trips, key = { it.id }) { trip ->
                        TripCard(trip = trip, onClick = { onTripClick(trip.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TripCard(trip: Trip, onClick: () -> Unit) {
    val days = tripDurationDays(trip.startDate, trip.endDate)
    androidx.compose.material3.Card(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        com.roamly.app.ui.components.CityPhoto(
            city = trip.destinationCity,
            country = trip.destinationCountry,
            modifier = Modifier.fillMaxWidth().height(170.dp),
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(trip.destinationCity, style = MaterialTheme.typography.headlineSmall, color = androidx.compose.ui.graphics.Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    "${trip.destinationCountry} · ${stringResource(R.string.trip_duration_days, days)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                )
                Text(
                    "${trip.startDate.formatTrip()} – ${trip.endDate.formatTrip()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                )
            }
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Text(
                    stringResource(trip.budget.labelRes()),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Centered state for an empty list or a load failure. */
@Composable
private fun TripsMessage(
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
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(88.dp),
        ) {
            Icon(
                Icons.Filled.Flight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(24.dp),
            )
        }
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
