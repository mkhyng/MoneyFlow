package com.example.moneyflow
import org.junit.Assert.*
import org.junit.Test
class AnalyticsTest {
    @Test fun totalsSeparateTypeMonthAndCategory() {
        val categories=listOf(Category(1,"Долг","💳",false),Category(2,"Зарплата","💼",true),Category(3,"Еда","🛒",false))
        val tx=listOf(Transaction(1,1,1000,"2026-11-01"),Transaction(2,1,500,"2026-11-02"),Transaction(3,2,3000,"2026-11-01"),Transaction(4,1,9000,"2026-10-01"),Transaction(5,3,2000,"2026-11-01"))
        val expense=categoryTotals(tx,categories,"2026-11",false)
        assertEquals(listOf(3L,1L),expense.map {it.category.id})
        assertEquals(listOf(2000L,1500L),expense.map {it.cents})
        assertEquals(3000L,categoryTotals(tx,categories,"2026-11",true).single().cents)
        assertTrue(categoryTotals(tx,categories,"2025-01",false).isEmpty())
    }
}
