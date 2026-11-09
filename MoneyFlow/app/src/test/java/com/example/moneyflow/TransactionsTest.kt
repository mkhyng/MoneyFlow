package com.example.moneyflow

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TransactionsTest {
    @Test fun journalGroupsByDateAndKeepsEveryRecordAndComment() {
        val records=(1L..12L).map { Transaction(it,1,123,"2026-11-${if(it%2L==0L) "09" else "10"}","Комментарий $it") }
        val groups=transactionsByDay(records)
        assertEquals(listOf("2026-11-10","2026-11-09"),groups.keys.toList())
        assertEquals(listOf(11L,9L,7L,5L,3L,1L),groups.values.first().map {it.id})
        assertEquals(records.toSet(),groups.values.flatten().toSet())
    }
    @Test fun detailsUseCategoryIdNotNameAndSelectedMonth() {
        val records=listOf(Transaction(1,1,123,"2026-11-10","Подарок маме"),Transaction(2,2,500,"2026-11-10","Доход"),Transaction(3,1,222,"2026-10-10"))
        assertEquals(listOf(records.first()),categoryTransactions(records,1,"2026-11"))
        val edited=records.first().copy(categoryId=2,amountCents=200,date="2026-12-01",note="Изменён")
        assertTrue(categoryTransactions(listOf(edited),1,"2026-11").isEmpty())
        assertEquals(listOf(edited),categoryTransactions(listOf(edited),2,"2026-12"))
    }
    @Test fun amountValidationDoesNotRoundOrOverflow() {
        assertEquals(12345L,parseAmountCents("123,45"))
        assertEquals(1L,parseAmountCents("0.01"))
        assertEquals(Long.MAX_VALUE,parseAmountCents("92233720368547758.07"))
        listOf("", "0", "-5", "1.001", "1e100", "92233720368547758.08").forEach { assertNull(it,parseAmountCents(it)) }
    }
    @Test fun dayTitlesDistinguishYearsAndRelativeDays() {
        val today=LocalDate.of(2026,11,10)
        assertTrue(dayTitle("2026-11-10",today).startsWith("Сегодня"))
        assertTrue(dayTitle("2026-11-09",today).startsWith("Вчера"))
        assertTrue(dayTitle("2025-11-10",today).contains("2025"))
    }
}
