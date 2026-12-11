package com.roamly.app.domain.repository

import com.roamly.app.model.CategoryBudget
import com.roamly.app.model.ExpenseCategory
import com.roamly.app.model.NewExpense
import com.roamly.app.model.TripExpense

interface ExpenseRepository {
    /** The trip's expenses, newest first. */
    suspend fun getExpenses(tripId: String): Result<List<TripExpense>>

    suspend fun addExpense(tripId: String, expense: NewExpense): Result<TripExpense>

    suspend fun deleteExpense(id: String): Result<Unit>

    suspend fun getBudgets(tripId: String): Result<List<CategoryBudget>>

    /** Creates or replaces the budget of [budget]'s category for the trip. */
    suspend fun setBudget(tripId: String, budget: CategoryBudget): Result<Unit>

    suspend fun clearBudget(tripId: String, category: ExpenseCategory): Result<Unit>
}
