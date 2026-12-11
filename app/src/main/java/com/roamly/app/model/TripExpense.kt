package com.roamly.app.model

import java.time.LocalDate

/** [code] is what is stored in trip_expenses.currency (the column allows only these values). */
enum class ExpenseCurrency(val code: String, val symbol: String) {
    TRY("TRY", "₺"),
    EUR("EUR", "€"),
    USD("USD", "$"),
    GBP("GBP", "£"),
    ;

    companion object {
        fun fromCode(code: String?): ExpenseCurrency? = entries.firstOrNull { it.code == code }
    }
}

/** [value] is what is stored in trip_expenses.category (the column allows only these values). */
enum class ExpenseCategory(val value: String) {
    Food("food"),
    Transport("transport"),
    Stay("stay"),
    Activity("activity"),
    Shopping("shopping"),
    Other("other"),
    ;

    companion object {
        fun fromValue(value: String?): ExpenseCategory = entries.firstOrNull { it.value == value } ?: Other
    }
}

data class TripExpense(
    val id: String,
    val tripId: String,
    val amount: Double,
    val currency: ExpenseCurrency,
    val category: ExpenseCategory,
    val note: String?,
    val spentOn: LocalDate,
)

/** What the user fills in; the id, owner and date are set by the repository and the database. */
data class NewExpense(
    val amount: Double,
    val currency: ExpenseCurrency,
    val category: ExpenseCategory,
    val note: String?,
)

/** What the user plans to spend on one [category] of the trip, e.g. 50 EUR for food. */
data class CategoryBudget(
    val category: ExpenseCategory,
    val currency: ExpenseCurrency,
    val amount: Double,
)

enum class ExpenseError { NotSignedIn, Network, Unknown }

class ExpenseException(val error: ExpenseError, cause: Throwable? = null) : Exception(error.name, cause)
