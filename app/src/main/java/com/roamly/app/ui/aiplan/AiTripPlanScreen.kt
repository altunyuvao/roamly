package com.roamly.app.ui.aiplan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.roamly.app.ui.theme.RoamlyGradient
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.Trip
import com.roamly.app.ui.trips.formatTrip

/** "Yapay Zekâ Planı": generates (or re-shows) the plan for the trip in the route. */
@Composable
fun AiTripPlanScreen(
    onBack: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenAssistant: () -> Unit,
    viewModel: AiTripPlanViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val errorText = uiState.error?.let { stringResource(it) }
    val addedText = stringResource(R.string.plan_spent_added)
    LaunchedEffect(uiState.expenseAdded) {
        if (uiState.expenseAdded) {
            viewModel.onExpenseAddedHandled()
            snackbarHostState.showSnackbar(addedText)
        }
    }

    // With no plan on screen the error is shown in place, with a retry button; otherwise as a snackbar.
    LaunchedEffect(errorText, uiState.plan) {
        if (errorText != null && uiState.plan != null) {
            viewModel.onErrorShown()
            snackbarHostState.showSnackbar(errorText)
        }
    }

    AiTripPlanContent(
        uiState = uiState,
        errorText = errorText,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onGenerate = viewModel::generate,
        onRegenerateDay = viewModel::regenerateDay,
        onOpenMap = onOpenMap,
        onOpenAssistant = onOpenAssistant,
        onAddExpense = viewModel::addExpense,
        isSavingExpense = uiState.isSavingExpense,
        expenseAdded = uiState.expenseAdded,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiTripPlanContent(
    uiState: AiTripPlanUiState,
    errorText: String?,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onGenerate: () -> Unit,
    onRegenerateDay: (Int, String) -> Unit,
    onOpenMap: () -> Unit,
    onOpenAssistant: () -> Unit,
    onAddExpense: (com.roamly.app.model.NewExpense) -> Unit,
    isSavingExpense: Boolean,
    expenseAdded: Boolean,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_plan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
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
            val plan = uiState.plan
            when {
                plan != null -> PlanBody(
                    trip = uiState.trip,
                    plan = plan,
                    isGenerating = uiState.isGenerating,
                    regeneratingDay = uiState.regeneratingDay,
                    updatedAt = uiState.updatedAt,
                    onRegenerate = onGenerate,
                    onRegenerateDay = onRegenerateDay,
                    onOpenMap = onOpenMap,
                    onOpenAssistant = onOpenAssistant,
                    onAddExpense = onAddExpense,
                    isSavingExpense = isSavingExpense,
                    expenseAdded = expenseAdded,
                )
                uiState.isGenerating -> GeneratingState(Modifier.align(Alignment.Center))
                else -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        errorText ?: stringResource(R.string.error_unknown),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = onGenerate, enabled = !uiState.isGenerating) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratingState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        com.roamly.app.ui.components.RoamlyLoader(size = 140.dp)
        Text(
            stringResource(R.string.ai_plan_generating),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.ai_plan_generating_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PlanBody(
    trip: Trip?,
    plan: ParsedPlan,
    isGenerating: Boolean,
    regeneratingDay: Int?,
    updatedAt: java.time.LocalTime?,
    onRegenerate: () -> Unit,
    onRegenerateDay: (Int, String) -> Unit,
    onOpenMap: () -> Unit,
    onOpenAssistant: () -> Unit,
    onAddExpense: (com.roamly.app.model.NewExpense) -> Unit,
    isSavingExpense: Boolean,
    expenseAdded: Boolean,
) {
    var expenseFor by remember { mutableStateOf<Pair<com.roamly.app.model.ExpenseCategory, String>?>(null) }
    androidx.compose.runtime.LaunchedEffect(expenseAdded) { if (expenseAdded) expenseFor = null }
    var dayDialog by remember { mutableStateOf<Int?>(null) }
    val busy = isGenerating || regeneratingDay != null
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (trip != null) TripHeader(trip)
        if (busy) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(if (regeneratingDay != null) R.string.ai_plan_busy_day else R.string.ai_plan_busy),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else if (updatedAt != null) {
            Text(
                stringResource(R.string.ai_plan_updated_at, updatedAt.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        WarningCard()
        if (plan.warnings.isNotEmpty()) ValidationNotes(plan.warnings)

        if (plan.overview.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (plan.days.isNotEmpty()) {
                        Text(
                            stringResource(R.string.ai_plan_overview),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    plan.overview.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        plan.days.forEach { day ->
            DayCard(
                day = day,
                isRegenerating = regeneratingDay == day.number,
                canRegenerate = !busy,
                onRegenerate = { dayDialog = day.number },
                onSpent = { cat, note -> expenseFor = cat to note },
            )
        }

        Button(onClick = onOpenMap, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Map, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.ai_plan_open_map))
        }

        OutlinedButton(onClick = onOpenAssistant, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.ai_plan_open_assistant))
        }

        OutlinedButton(onClick = onRegenerate, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            if (isGenerating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = null)
            }
            Spacer(Modifier.size(8.dp))
            Text(stringResource(if (isGenerating) R.string.ai_plan_generating else R.string.ai_plan_regenerate))
        }
    }

    expenseFor?.let { (cat, note) ->
        com.roamly.app.ui.expenses.AddExpenseDialog(
            isSaving = isSavingExpense,
            onDismiss = { expenseFor = null },
            onSave = onAddExpense,
            initialCategory = cat,
            initialNote = note,
        )
    }

    dayDialog?.let { number ->
        RegenerateDayDialog(
            day = number,
            onDismiss = { dayDialog = null },
            onConfirm = { instruction ->
                dayDialog = null
                onRegenerateDay(number, instruction)
            },
        )
    }
}

/** Asks what to change about one day; ready-made options cover the common cases (rain, cheaper, calmer). */
@Composable
private fun RegenerateDayDialog(day: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val options = listOf(
        stringResource(R.string.ai_plan_day_option_rain),
        stringResource(R.string.ai_plan_day_option_cheaper),
        stringResource(R.string.ai_plan_day_option_calm),
        stringResource(R.string.ai_plan_day_option_food),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_plan_day_dialog_title, day)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ai_plan_day_dialog_message), style = MaterialTheme.typography.bodyMedium)
                options.forEach { option ->
                    FilterChip(selected = text == option, onClick = { text = option }, label = { Text(option) })
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(200) },
                    label = { Text(stringResource(R.string.ai_plan_day_dialog_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) { Text(stringResource(R.string.ai_plan_day_regenerate)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun TripHeader(trip: Trip) {
    Column {
        Text(trip.destinationCity, style = MaterialTheme.typography.headlineMedium)
        Text(
            trip.destinationCountry,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.ai_plan_dates, trip.startDate.formatTrip(), trip.endDate.formatTrip()),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun WarningCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.ai_plan_warning_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    stringResource(R.string.ai_plan_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun ValidationNotes(warnings: List<String>) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.ai_plan_validation_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun DayCard(
    day: PlanDay,
    isRegenerating: Boolean,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit,
    onSpent: (com.roamly.app.model.ExpenseCategory, String) -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(RoamlyGradient)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.22f), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${day.number}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.ai_plan_day, day.number),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    day.title?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                    }
                }
                if (isRegenerating) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onRegenerate, enabled = canRegenerate) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.ai_plan_day_regenerate),
                            tint = Color.White.copy(alpha = if (canRegenerate) 1f else 0.4f),
                        )
                    }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            day.slots.forEach { slot ->
                HorizontalDivider()
                SlotRow(slot, onSpent)
            }
            if (day.notes.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    stringResource(R.string.ai_plan_notes),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                day.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            }
        }
    }
}

@Composable
private fun SlotRow(slot: PlanSlot, onSpent: (com.roamly.app.model.ExpenseCategory, String) -> Unit) {
    val (icon, label) = slot.part.presentation()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            slot.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            androidx.compose.material3.TextButton(
                onClick = {
                    val cat = if (slot.part == DayPart.Evening) com.roamly.app.model.ExpenseCategory.Food
                    else com.roamly.app.model.ExpenseCategory.Activity
                    onSpent(cat, slot.lines.firstOrNull().orEmpty().take(60))
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("💸 " + stringResource(R.string.plan_spent_here), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

private fun DayPart.presentation(): Pair<ImageVector, Int> = when (this) {
    DayPart.Morning -> Icons.Filled.WbTwilight to R.string.ai_plan_morning
    DayPart.Afternoon -> Icons.Filled.WbSunny to R.string.ai_plan_afternoon
    DayPart.Evening -> Icons.Filled.NightsStay to R.string.ai_plan_evening
}
