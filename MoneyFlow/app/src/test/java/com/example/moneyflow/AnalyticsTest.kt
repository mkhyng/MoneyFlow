package com.example.moneyflow
import org.junit.Assert.*
import org.junit.Test
class AnalyticsTest {
    @Test fun decemberStartsWithNovemberBalance() {
        val categories = listOf(Category(1,"Доход","",true), Category(2,"Расход","",false)).associateBy { it.id }
        val entries = listOf(Transaction(1,1,10000,"2026-11-30"), Transaction(2,2,7000,"2026-11-30"),
            Transaction(3,2,500,"2026-12-02"))
        assertEquals(HomeTotals(3000,0,0), homeTotals(entries,categories,java.time.LocalDate.of(2026,12,1)))
        assertEquals(HomeTotals(2500,0,500), homeTotals(entries,categories,java.time.LocalDate.of(2026,12,2)))
        assertEquals(HomeTotals(2500,0,0), homeTotals(entries,categories,java.time.LocalDate.of(2027,1,1)))
    }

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
