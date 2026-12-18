package com.roamly.app.model

import com.roamly.app.util.greetingFor
import com.roamly.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class ModelsTest {

    @Test fun `veritabaninda saklanan degerler dogru eslesir`() {
        assertEquals(Interest.Food, Interest.fromKey("food"))
        assertNull(Interest.fromKey("yok"))
        assertNull(Interest.fromKey(null))
        assertEquals(TripBudget.Medium, TripBudget.fromValue("medium"))
        assertNull(TripBudget.fromValue("pahali"))
        assertEquals(ExpenseCurrency.EUR, ExpenseCurrency.fromCode("EUR"))
        assertNull(ExpenseCurrency.fromCode("JPY"))
    }

    @Test fun `bilinmeyen gider kategorisi Diger olur`() {
        assertEquals(ExpenseCategory.Other, ExpenseCategory.fromValue("bilinmeyen"))
        assertEquals(ExpenseCategory.Other, ExpenseCategory.fromValue(null))
        assertEquals(ExpenseCategory.Food, ExpenseCategory.fromValue("food"))
    }

    @Test fun `ilgi alani anahtarlari benzersiz`() {
        assertEquals(Interest.entries.size, Interest.entries.map { it.key }.toSet().size)
    }

    @Test fun `selamlama gunun saatine gore degisir`() {
        assertEquals(R.string.greeting_morning, greetingFor(LocalTime.of(5, 0)))
        assertEquals(R.string.greeting_morning, greetingFor(LocalTime.of(11, 59)))
        assertEquals(R.string.greeting_afternoon, greetingFor(LocalTime.of(12, 0)))
        assertEquals(R.string.greeting_afternoon, greetingFor(LocalTime.of(17, 59)))
        assertEquals(R.string.greeting_evening, greetingFor(LocalTime.of(18, 0)))
        assertEquals(R.string.greeting_evening, greetingFor(LocalTime.of(2, 0)))
    }
}
