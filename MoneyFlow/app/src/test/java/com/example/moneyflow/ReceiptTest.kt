package com.example.moneyflow

import org.junit.Assert.*
import org.junit.Test

class ReceiptTest {
    private val categories = listOf(Category(1,"Продукты","🛒",false), Category(2,"Кафе","☕",false),
        Category(3,"Продукты","🛒",true))

    @Test fun extractsPricesAndTotalAndSuggestsExpenseCategory() {
        val receipt = parseReceipt("""
            СУПЕРМАРКЕТ
            4601234567890 Молоко 19,50
            Хлеб
            1 х 6.50 = 6.50
            ИТОГО:
            26.00 TJS
            Наличными 30.00
            Сдача 4.00
        """.trimIndent(), categories)
        assertEquals("Молоко — 19.50\nХлеб — 6.50", receipt.comment())
        assertEquals(2600L, receipt.total)
        assertEquals(1L, receipt.categoryId)
    }

    @Test fun leavesUncertainFieldsForReview() {
        val receipt = parseReceipt("Позиция А 1 260,50\nПодытог 1260.50", categories)
        assertEquals("Позиция А — 1260.50", receipt.comment())
        assertNull(receipt.total)
        assertNull(receipt.categoryId)
    }
}
