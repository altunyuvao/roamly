package com.roamly.app.ui.expenses

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.AssistantRepository
import com.roamly.app.domain.repository.ChatTurn
import com.roamly.app.domain.repository.ExpenseRepository
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.model.Trip
import com.roamly.app.ui.assistant.messageRes
import com.roamly.app.model.CategoryBudget
import com.roamly.app.model.ExpenseCategory
import com.roamly.app.model.ExpenseError
import com.roamly.app.model.ExpenseException
import com.roamly.app.model.NewExpense
import com.roamly.app.model.TripExpense
import com.roamly.app.navigation.RoamlyRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExpensesUiState(
    val isLoading: Boolean = true,
    val expenses: List<TripExpense> = emptyList(),
    val budgets: List<CategoryBudget> = emptyList(),
    val trip: Trip? = null,
    /** The category whose AI suggestions are open (loading or shown); null when closed. */
    val suggestFor: ExpenseCategory? = null,
    val suggestLoading: Boolean = false,
    val suggestText: String? = null,
    @param:StringRes val suggestError: Int? = null,
    /** Loading the list failed. */
    @param:StringRes val loadError: Int? = null,
    val isSaving: Boolean = false,
    /** Adding or deleting failed; shown once as a message. */
    @param:StringRes val actionError: Int? = null,
    /** Set after a successful add so the dialog closes. */
    val added: Boolean = false,
)

@HiltViewModel
class ExpensesViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val tripRepository: TripRepository,
    private val assistantRepository: AssistantRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.Expenses>().tripId

    private val _uiState = MutableStateFlow(ExpensesUiState())
    val uiState: StateFlow<ExpensesUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun suggest(budget: CategoryBudget) {
        if (_uiState.value.suggestLoading) return
        val spent = _uiState.value.expenses
            .filter { it.category == budget.category && it.currency == budget.currency }.sumOf { it.amount }
        val left = (budget.amount - spent).coerceAtLeast(0.0)
        val city = _uiState.value.trip?.destinationCity ?: "bu şehir"
        val prompt = "${budget.category.promptName()} için toplam bütçem ${budget.amount.toInt()} ${budget.currency.code}; " +
            "şimdiye kadar ${spent.toInt()} ${budget.currency.code} harcadım, kalan ${left.toInt()} ${budget.currency.code}. " +
            "$city içinde kalan bütçeme uygun 5 somut yer öner (gerçek, bilinen yerler). Her biri için tahmini kişi başı fiyatı " +
            "ve neden uygun olduğunu kısaca yaz. Madde madde ve kısa tut."
        _uiState.update { it.copy(suggestFor = budget.category, suggestLoading = true, suggestText = null, suggestError = null) }
        viewModelScope.launch {
            assistantRepository.reply(listOf(ChatTurn(true, prompt)), tripId).fold(
                onSuccess = { t -> _uiState.update { it.copy(suggestLoading = false, suggestText = t.text) } },
                onFailure = { e -> _uiState.update { it.copy(suggestLoading = false, suggestError = e.messageRes()) } },
            )
        }
    }

    fun closeSuggestion() = _uiState.update { it.copy(suggestFor = null, suggestText = null, suggestError = null) }

    fun load() {
        viewModelScope.launch {
            tripRepository.getTrip(tripId).onSuccess { t -> _uiState.update { it.copy(trip = t) } }
        }
        if (_uiState.value.expenses.isEmpty()) _uiState.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            expenseRepository.getBudgets(tripId).onSuccess { b -> _uiState.update { it.copy(budgets = b) } }
        }
        viewModelScope.launch {
            expenseRepository.getExpenses(tripId).fold(
                onSuccess = { list -> _uiState.update { it.copy(isLoading = false, expenses = list, loadError = null) } },
                onFailure = { e -> _uiState.update { it.copy(isLoading = false, loadError = e.expenseMessageRes()) } },
            )
        }
    }

    fun setBudget(budget: CategoryBudget) {
        viewModelScope.launch {
            expenseRepository.setBudget(tripId, budget).fold(
                onSuccess = {
                    _uiState.update { s -> s.copy(budgets = s.budgets.filterNot { it.category == budget.category } + budget) }
                },
                onFailure = { e -> _uiState.update { it.copy(actionError = e.expenseMessageRes()) } },
            )
        }
    }

    fun clearBudget(category: ExpenseCategory) {
        viewModelScope.launch {
            expenseRepository.clearBudget(tripId, category).fold(
                onSuccess = { _uiState.update { s -> s.copy(budgets = s.budgets.filterNot { it.category == category }) } },
                onFailure = { e -> _uiState.update { it.copy(actionError = e.expenseMessageRes()) } },
            )
        }
    }

    fun add(expense: NewExpense) {
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            expenseRepository.addExpense(tripId, expense).fold(
                onSuccess = { created ->
                    _uiState.update {
                        it.copy(isSaving = false, added = true, expenses = listOf(created) + it.expenses)
                    }
                },
                onFailure = { e -> _uiState.update { it.copy(isSaving = false, actionError = e.expenseMessageRes()) } },
            )
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            expenseRepository.deleteExpense(id).fold(
                onSuccess = { _uiState.update { s -> s.copy(expenses = s.expenses.filterNot { it.id == id }) } },
                onFailure = { e -> _uiState.update { it.copy(actionError = e.expenseMessageRes()) } },
            )
        }
    }

    fun onAddedHandled() = _uiState.update { it.copy(added = false) }

    fun onActionErrorShown() = _uiState.update { it.copy(actionError = null) }
}

@StringRes
private fun Throwable.expenseMessageRes(): Int = when ((this as? ExpenseException)?.error) {
    ExpenseError.NotSignedIn -> R.string.error_profile_signed_out
    ExpenseError.Network -> R.string.error_network
    ExpenseError.Unknown, null -> R.string.error_unknown
}

private fun ExpenseCategory.promptName(): String = when (this) {
    ExpenseCategory.Food -> "Yemek-içmek"
    ExpenseCategory.Transport -> "Şehir içi ulaşım"
    ExpenseCategory.Stay -> "Konaklama"
    ExpenseCategory.Activity -> "Aktiviteler ve giriş ücretleri"
    ExpenseCategory.Shopping -> "Alışveriş"
    ExpenseCategory.Other -> "Diğer harcamalar"
}
