package com.roamly.app.ui.expenses

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.roamly.app.R
import com.roamly.app.domain.repository.ExpenseRepository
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
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val tripId: String = savedStateHandle.toRoute<RoamlyRoute.Expenses>().tripId

    private val _uiState = MutableStateFlow(ExpensesUiState())
    val uiState: StateFlow<ExpensesUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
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
