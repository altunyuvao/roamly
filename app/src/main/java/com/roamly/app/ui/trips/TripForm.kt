package com.roamly.app.ui.trips

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.roamly.app.R
import com.roamly.app.model.TripBudget
import com.roamly.app.ui.auth.AuthMessage
import com.roamly.app.ui.auth.AuthSubmitButton
import java.time.LocalDate

/** The form behind both "Yeni Seyahat Oluştur" and "Seyahati Düzenle". */
@Composable
internal fun TripForm(
    uiState: TripFormUiState,
    submitLabel: String,
    onCityChange: (String) -> Unit,
    onCountryChange: (String) -> Unit,
    onStartDateChange: (LocalDate) -> Unit,
    onEndDateChange: (LocalDate) -> Unit,
    onBudgetChange: (TripBudget) -> Unit,
    onNotesChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val enabled = !uiState.isSaving && !uiState.saved
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TripTextField(
            value = uiState.city,
            onValueChange = onCityChange,
            label = stringResource(R.string.trip_field_city),
            error = uiState.cityError?.let { stringResource(it) },
            enabled = enabled,
            capitalization = KeyboardCapitalization.Words,
        )
        TripTextField(
            value = uiState.country,
            onValueChange = onCountryChange,
            label = stringResource(R.string.trip_field_country),
            error = uiState.countryError?.let { stringResource(it) },
            enabled = enabled,
            capitalization = KeyboardCapitalization.Words,
        )
        TripDateField(
            label = stringResource(R.string.trip_field_start_date),
            date = uiState.startDate,
            error = uiState.startDateError?.let { stringResource(it) },
            enabled = enabled,
            minDate = null,
            onDateSelected = onStartDateChange,
        )
        TripDateField(
            label = stringResource(R.string.trip_field_end_date),
            date = uiState.endDate,
            error = uiState.endDateError?.let { stringResource(it) },
            enabled = enabled,
            // Dates before the start can't be picked; the view model still validates.
            minDate = uiState.startDate,
            onDateSelected = onEndDateChange,
        )
        BudgetSelector(
            selected = uiState.budget,
            error = uiState.budgetError?.let { stringResource(it) },
            enabled = enabled,
            onSelected = onBudgetChange,
        )
        TripTextField(
            value = uiState.notes,
            onValueChange = onNotesChange,
            label = stringResource(R.string.trip_field_notes),
            error = uiState.notesError?.let { stringResource(it) },
            hint = stringResource(R.string.field_bio_counter, uiState.notes.trim().length, MAX_TRIP_NOTES_LENGTH),
            enabled = enabled,
            singleLine = false,
            capitalization = KeyboardCapitalization.Sentences,
        )
        uiState.errorMessage?.let { AuthMessage(stringResource(it), isError = true) }
        AuthSubmitButton(
            text = submitLabel,
            isLoading = uiState.isSaving || uiState.saved,
            onClick = onSubmit,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TripTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
    hint: String? = null,
    singleLine: Boolean = true,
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
            imeAction = if (singleLine) ImeAction.Next else ImeAction.Default,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A read-only field that opens the Android Material date picker when tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripDateField(
    label: String,
    date: LocalDate?,
    error: String?,
    enabled: Boolean,
    minDate: LocalDate?,
    onDateSelected: (LocalDate) -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // A read-only text field swallows clicks, so open the picker when the press is released.
    LaunchedEffect(pressed) {
        if (pressed && enabled) showPicker = true
    }

    OutlinedTextField(
        value = date?.formatTrip().orEmpty(),
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        placeholder = { Text(stringResource(R.string.trip_date_placeholder)) },
        trailingIcon = { Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.trip_pick_date)) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth(),
    )

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: minDate)?.toPickerMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    minDate == null || utcTimeMillis >= minDate.toPickerMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { onDateSelected(it.fromPickerMillis()) }
                        showPicker = false
                    },
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetSelector(
    selected: TripBudget?,
    error: String?,
    enabled: Boolean,
    onSelected: (TripBudget) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.trip_field_budget),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TripBudget.entries.forEach { budget ->
                FilterChip(
                    selected = budget == selected,
                    onClick = { onSelected(budget) },
                    enabled = enabled,
                    label = { Text(stringResource(budget.labelRes())) },
                )
            }
        }
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
