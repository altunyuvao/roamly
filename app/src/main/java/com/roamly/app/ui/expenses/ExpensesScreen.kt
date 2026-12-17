package com.roamly.app.ui.expenses

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import com.roamly.app.model.CategoryBudget
import com.roamly.app.model.ExpenseCategory
import com.roamly.app.model.ExpenseCurrency
import com.roamly.app.model.NewExpense
import com.roamly.app.model.TripExpense
import com.roamly.app.util.AppLocale
import java.text.NumberFormat
import java.time.format.DateTimeFormatter

private val DayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", AppLocale)

private fun formatMoney(amount: Double, currency: ExpenseCurrency): String {
    val number = NumberFormat.getNumberInstance(AppLocale).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "${number.format(amount)} ${currency.symbol}"
}

/** Accepts "12,5" and "12.5"; null for anything that is not a positive amount a column can hold. */
internal fun parseAmount(text: String): Double? {
    val value = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return value.takeIf { it > 0 && it < 1_000_000_000 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    onBack: () -> Unit,
    viewModel: ExpensesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showBudget by rememberSaveable { mutableStateOf(false) }
    val errorText = uiState.actionError?.let { stringResource(it) }

    LaunchedEffect(uiState.added) {
        if (uiState.added) {
            showAdd = false
            viewModel.onAddedHandled()
        }
    }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            viewModel.onActionErrorShown()
            snackbarHostState.showSnackbar(errorText)
        }
    }

    if (showAdd) {
        AddExpenseDialog(
            isSaving = uiState.isSaving,
            onDismiss = { showAdd = false },
            onSave = viewModel::add,
        )
    }

    uiState.suggestFor?.let { cat ->
        AlertDialog(
            onDismissRequest = viewModel::closeSuggestion,
            title = { Text("${cat.emoji()} " + stringResource(R.string.budget_suggest_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when {
                        uiState.suggestLoading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            com.roamly.app.ui.components.RoamlyLoader(size = 48.dp)
                            Text(stringResource(R.string.budget_suggest_loading))
                        }
                        uiState.suggestError != null -> Text(stringResource(uiState.suggestError!!))
                        else -> Text(uiState.suggestText.orEmpty().replace("**", "").replace(Regex("(?m)^\\s*\\*\\s+"), "• "))
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::closeSuggestion) { Text(stringResource(R.string.action_close)) } },
        )
    }

    if (showBudget) {
        BudgetDialog(
            existing = uiState.budgets,
            onDismiss = { showBudget = false },
            onSave = { viewModel.setBudget(it); showBudget = false },
            onClear = { viewModel.clearBudget(it); showBudget = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.expenses_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        floatingActionButton = {
            if (!uiState.isLoading && uiState.loadError == null) {
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.expenses_add)) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                uiState.isLoading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                uiState.loadError != null -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(uiState.loadError!!), textAlign = TextAlign.Center)
                    Button(onClick = viewModel::load) { Text(stringResource(R.string.action_retry)) }
                }
                else -> ExpensesList(uiState.expenses, uiState.budgets, uiState.trip, onEditBudget = { showBudget = true }, onSuggest = viewModel::suggest, onDelete = viewModel::delete)
            }
        }
    }
}

@Composable
private fun ExpensesList(
    expenses: List<TripExpense>,
    budgets: List<CategoryBudget>,
    trip: com.roamly.app.model.Trip?,
    onEditBudget: () -> Unit,
    onSuggest: (CategoryBudget) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { BudgetCard(budgets, expenses, trip, onEditBudget, onSuggest) }
        if (expenses.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.expenses_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            item { SummaryCard(expenses) }
            items(expenses, key = { it.id }) { ExpenseRow(it, onDelete = { onDelete(it.id) }) }
        }
    }
}

/** Budgets per category with how much of each is used; explains that the AI plans around them. */
@Composable
private fun BudgetCard(
    budgets: List<CategoryBudget>,
    expenses: List<TripExpense>,
    trip: com.roamly.app.model.Trip?,
    onEdit: () -> Unit,
    onSuggest: (CategoryBudget) -> Unit,
) {
    val today = java.time.LocalDate.now()
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.budget_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (budgets.isEmpty()) {
                Text(
                    stringResource(R.string.budget_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            budgets.sortedBy { it.category.ordinal }.forEach { b ->
                val spent = expenses.filter { it.category == b.category && it.currency == b.currency }.sumOf { it.amount }
                val ratio = (spent / b.amount).coerceIn(0.0, 1.0).toFloat()
                val over = spent > b.amount
                val near = !over && spent >= b.amount * 0.8
                val barColor = when {
                    over -> MaterialTheme.colorScheme.error
                    near -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.tertiary
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(
                            "${b.category.emoji()} ${stringResource(b.category.labelRes())}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${formatMoney(spent, b.currency)} / ${formatMoney(b.amount, b.currency)}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { ratio },
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    if (over || near) {
                        Text(
                            stringResource(if (over) R.string.budget_over else R.string.budget_near),
                            style = MaterialTheme.typography.labelMedium,
                            color = barColor,
                        )
                    }
                    val daysLeft = trip?.let { t ->
                        when {
                            today.isAfter(t.endDate) -> 0L
                            today.isBefore(t.startDate) -> java.time.temporal.ChronoUnit.DAYS.between(t.startDate, t.endDate) + 1
                            else -> java.time.temporal.ChronoUnit.DAYS.between(today, t.endDate) + 1
                        }
                    } ?: 0L
                    if (!over && daysLeft > 0) {
                        val perDay = (b.amount - spent) / daysLeft
                        val todaySpent = expenses
                            .filter { it.category == b.category && it.currency == b.currency && it.spentOn == today }
                            .sumOf { it.amount }
                        Text(
                            stringResource(R.string.budget_per_day, formatMoney(perDay, b.currency), daysLeft.toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        if (todaySpent > 0) {
                            Text(
                                stringResource(
                                    if (todaySpent > perDay) R.string.budget_today_over else R.string.budget_today_ok,
                                    formatMoney(todaySpent, b.currency),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (todaySpent > perDay) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    TextButton(onClick = { onSuggest(b) }) {
                        Text("✨ " + stringResource(R.string.budget_suggest))
                    }
                }
            }
            Text(
                stringResource(R.string.budget_ai_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Button(onClick = onEdit) { Text(stringResource(R.string.budget_set)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetDialog(
    existing: List<CategoryBudget>,
    onDismiss: () -> Unit,
    onSave: (CategoryBudget) -> Unit,
    onClear: (ExpenseCategory) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(ExpenseCategory.Food) }
    var currency by rememberSaveable { mutableStateOf(ExpenseCurrency.EUR) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    val current = existing.firstOrNull { it.category == category }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.budget_set)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.budget_dialog_message), style = MaterialTheme.typography.bodyMedium)
                CategoryChips(category) { category = it; showError = false }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.take(14); showError = false },
                    label = { Text(stringResource(R.string.budget_amount_label)) },
                    singleLine = true,
                    isError = showError,
                    supportingText = if (showError) { { Text(stringResource(R.string.expenses_error_amount)) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                ChipRow(ExpenseCurrency.entries, selected = currency, onSelect = { currency = it }) { it.code }
                if (current != null) {
                    Text(
                        stringResource(R.string.budget_current, formatMoney(current.amount, current.currency)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { onClear(category) }) { Text(stringResource(R.string.budget_remove)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = parseAmount(amountText)
                if (amount == null) showError = true else onSave(CategoryBudget(category, currency, amount))
            }) { Text(stringResource(R.string.expenses_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Total and a per-category breakdown, one block per currency (amounts in different currencies never mix). */
@Composable
private fun SummaryCard(expenses: List<TripExpense>) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.expenses_total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            expenses.groupBy { it.currency }.forEach { (currency, list) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        formatMoney(list.sumOf { it.amount }, currency),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    list.groupBy { it.category }
                        .map { (category, items) -> category to items.sumOf { it.amount } }
                        .sortedByDescending { it.second }
                        .forEach { (category, sum) ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "${category.emoji()} ${stringResource(category.labelRes())}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(formatMoney(sum, currency), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun ExpenseRow(expense: TripExpense, onDelete: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(expense.category.emoji(), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    expense.note ?: stringResource(expense.category.labelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    expense.spentOn.format(DayFormatter),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(formatMoney(expense.amount, expense.currency), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddExpenseDialog(
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (NewExpense) -> Unit,
    initialCategory: ExpenseCategory = ExpenseCategory.Food,
    initialNote: String = "",
) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(ExpenseCurrency.TRY) }
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var note by rememberSaveable { mutableStateOf(initialNote) }
    var showAmountError by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(R.string.expenses_add)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it.take(14)
                        showAmountError = false
                    },
                    label = { Text(stringResource(R.string.expenses_amount_label)) },
                    singleLine = true,
                    isError = showAmountError,
                    supportingText = if (showAmountError) {
                        { Text(stringResource(R.string.expenses_error_amount)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                ChipRow(ExpenseCurrency.entries, selected = currency, onSelect = { currency = it }) { it.code }
                Text(
                    stringResource(R.string.expenses_category_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                CategoryChips(category) { category = it }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text(stringResource(R.string.expenses_note_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    val amount = parseAmount(amountText)
                    if (amount == null) {
                        showAmountError = true
                    } else {
                        onSave(NewExpense(amount, currency, category, note.trim().ifEmpty { null }))
                    }
                },
            ) {
                if (isSaving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.expenses_save))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChipRow(items: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            FilterChip(selected = item == selected, onClick = { onSelect(item) }, label = { Text(label(item)) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryChips(selected: ExpenseCategory, onSelect: (ExpenseCategory) -> Unit) {
    // Two short rows fit a narrow dialog.
    val all = ExpenseCategory.entries
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        all.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { c ->
                    FilterChip(
                        selected = c == selected,
                        onClick = { onSelect(c) },
                        label = { Text("${c.emoji()} ${stringResource(c.labelRes())}") },
                    )
                }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}

private fun ExpenseCategory.emoji(): String = when (this) {
    ExpenseCategory.Food -> "🍽️"
    ExpenseCategory.Transport -> "🚌"
    ExpenseCategory.Stay -> "🏨"
    ExpenseCategory.Activity -> "🎟️"
    ExpenseCategory.Shopping -> "🛍️"
    ExpenseCategory.Other -> "📦"
}

@StringRes
private fun ExpenseCategory.labelRes(): Int = when (this) {
    ExpenseCategory.Food -> R.string.expense_food
    ExpenseCategory.Transport -> R.string.expense_transport
    ExpenseCategory.Stay -> R.string.expense_stay
    ExpenseCategory.Activity -> R.string.expense_activity
    ExpenseCategory.Shopping -> R.string.expense_shopping
    ExpenseCategory.Other -> R.string.expense_other
}
