package com.roamly.app.data.repository

import com.roamly.app.domain.repository.ExpenseRepository
import com.roamly.app.model.CategoryBudget
import com.roamly.app.model.ExpenseCategory
import com.roamly.app.model.ExpenseCurrency
import com.roamly.app.model.ExpenseError
import com.roamly.app.model.ExpenseException
import com.roamly.app.model.NewExpense
import com.roamly.app.model.TripExpense
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val EXPENSES_TABLE = "trip_expenses"
private const val BUDGETS_TABLE = "trip_budgets"
private val SESSION_ERROR_CODES = setOf("PGRST301", "PGRST302", "PGRST303")

/**
 * Reads and writes public.trip_expenses. RLS already limits every row to its owner; the queries also
 * filter on the session's user id, and the owner written on insert is always the session's.
 */
class ExpenseRepositoryImpl @Inject constructor(
    private val auth: Auth,
    private val postgrest: Postgrest,
) : ExpenseRepository {

    override suspend fun getExpenses(tripId: String): Result<List<TripExpense>> = runCatchingExpense {
        val userId = currentUserId()
        postgrest.from(EXPENSES_TABLE)
            .select {
                filter {
                    eq("trip_id", tripId)
                    eq("user_id", userId)
                }
                order("spent_on", Order.DESCENDING)
                order("created_at", Order.DESCENDING)
            }
            .decodeList<ExpenseDto>()
            .map { it.toExpense() }
    }

    override suspend fun addExpense(tripId: String, expense: NewExpense): Result<TripExpense> = runCatchingExpense {
        val userId = currentUserId()
        postgrest.from(EXPENSES_TABLE)
            .insert(
                ExpenseInsertDto(
                    tripId = tripId,
                    userId = userId,
                    amount = expense.amount,
                    currency = expense.currency.code,
                    category = expense.category.value,
                    note = expense.note,
                    spentOn = LocalDate.now().toString(),
                ),
            ) { select() }
            .decodeSingle<ExpenseDto>()
            .toExpense()
    }

    override suspend fun deleteExpense(id: String): Result<Unit> = runCatchingExpense {
        val userId = currentUserId()
        postgrest.from(EXPENSES_TABLE).delete {
            filter {
                eq("id", id)
                eq("user_id", userId)
            }
        }
        Unit
    }

    override suspend fun getBudgets(tripId: String): Result<List<CategoryBudget>> = runCatchingExpense {
        postgrest.from(BUDGETS_TABLE)
            .select { filter { eq("trip_id", tripId) } }
            .decodeList<BudgetDto>()
            .map {
                CategoryBudget(
                    ExpenseCategory.fromValue(it.category),
                    ExpenseCurrency.fromCode(it.currency) ?: ExpenseCurrency.TRY,
                    it.amount,
                )
            }
    }

    override suspend fun setBudget(tripId: String, budget: CategoryBudget): Result<Unit> = runCatchingExpense {
        val userId = currentUserId()
        postgrest.from(BUDGETS_TABLE).upsert(
            BudgetDto(tripId, userId, budget.category.value, budget.currency.code, budget.amount),
        )
        Unit
    }

    override suspend fun clearBudget(tripId: String, category: ExpenseCategory): Result<Unit> = runCatchingExpense {
        postgrest.from(BUDGETS_TABLE).delete {
            filter {
                eq("trip_id", tripId)
                eq("category", category.value)
            }
        }
        Unit
    }

    private fun currentUserId(): String =
        auth.currentUserOrNull()?.id ?: throw ExpenseException(ExpenseError.NotSignedIn)

    private inline fun <T> runCatchingExpense(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ExpenseException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ExpenseException(e.toExpenseError(), e))
    }
}

private fun Exception.toExpenseError(): ExpenseError = when (this) {
    is PostgrestRestException ->
        if (code in SESSION_ERROR_CODES) ExpenseError.NotSignedIn else ExpenseError.Unknown
    is IOException -> ExpenseError.Network
    else -> ExpenseError.Unknown
}

@Serializable
private data class ExpenseDto(
    val id: String,
    @SerialName("trip_id") val tripId: String,
    val amount: Double,
    val currency: String,
    val category: String,
    val note: String? = null,
    @SerialName("spent_on") val spentOn: String,
) {
    fun toExpense() = TripExpense(
        id = id,
        tripId = tripId,
        amount = amount,
        currency = ExpenseCurrency.fromCode(currency) ?: ExpenseCurrency.TRY,
        category = ExpenseCategory.fromValue(category),
        note = note,
        spentOn = LocalDate.parse(spentOn),
    )
}

/** No defaults: a missing note is sent as null. id and created_at are left to the database. */
@Serializable
private data class ExpenseInsertDto(
    @SerialName("trip_id") val tripId: String,
    @SerialName("user_id") val userId: String,
    val amount: Double,
    val currency: String,
    val category: String,
    val note: String?,
    @SerialName("spent_on") val spentOn: String,
)

@Serializable
private data class BudgetDto(
    @SerialName("trip_id") val tripId: String,
    @SerialName("user_id") val userId: String? = null,
    val category: String,
    val currency: String,
    val amount: Double,
)
