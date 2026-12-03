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

    @Test fun parsesTajikRestaurantLayoutAndTranslatesKnownTerms() {
        val receipt = parseReceipt("""
            РАСИДИ ФИСКАЛӢ
            Оши 1п
            52,00 * 1.000 = 52,00
            Мол
            Комбо Ош стан/г 1порс
            49,00 * 2.000 = 98,00
            Мол
            Графин компот
            17,00 * 1.000 = 17,00
            Мол
            Обслуживание 10%
            16,70 * 1.000 = 16,70
            Хизматрасонӣ
            НАҚДӢ: 183,70
            ҒАЙРИНАҚДӢ: 0,00
            БАҚИЯ: 0,00
            ҲАМАГӢ: 183,70
            МАБЛАҒИ ААИ: 12,85
        """.trimIndent(), categories)
        assertEquals(listOf(5200L, 9800L, 1700L, 1670L), receipt.items.map { it.price })
        assertEquals(18370L, receipt.total)
        assertEquals(2L, receipt.categoryId)
        assertTrue(receipt.comment().startsWith("Плов 1п"))
        assertEquals("Апельсиновый сок", translateReceiptName("Orange juice"))
    }
    @Test fun leavesUncertainFieldsForReview() {
        val receipt = parseReceipt("Позиция А 1 260,50\nПодытог 1260.50", categories)
        assertEquals("Позиция А — 1260.50", receipt.comment())
        assertNull(receipt.total)
        assertNull(receipt.categoryId)
    }
}
