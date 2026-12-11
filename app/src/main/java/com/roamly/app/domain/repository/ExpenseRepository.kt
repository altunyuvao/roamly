package com.roamly.app.domain.repository

import com.roamly.app.model.NewExpense
import com.roamly.app.model.TripExpense

interface ExpenseRepository {
    /** The trip's expenses, newest first. */
    suspend fun getExpenses(tripId: String): Result<List<TripExpense>>

    suspend fun addExpense(tripId: String, expense: NewExpense): Result<TripExpense>

    suspend fun deleteExpense(id: String): Result<Unit>
}
