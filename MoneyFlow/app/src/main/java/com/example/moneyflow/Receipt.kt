package com.example.moneyflow

import java.math.BigDecimal
import java.util.Locale

internal data class ReceiptItem(val name: String, val price: Long)
internal data class Receipt(val items: List<ReceiptItem>, val total: Long?, val categoryId: Long?) {
    fun comment() = items.joinToString("\n") {
        "${it.name} — ${BigDecimal.valueOf(it.price, 2).toPlainString()}"
    }
}

private val priceAtEnd = Regex("""(?<![\d.,-])(\d+(?:[ \u00A0]\d{3})*[.,]\d{2})\s*(?:TJS|RUB|USD|сомони|сом\.?|руб\.?|₽|\$)?\s*$""", RegexOption.IGNORE_CASE)
private val totalLabel = Regex("""^(?:итого|к оплате|всего(?: к оплате)?|ҳамагӣ|маблағи умумӣ|ҷамъ|grand total|amount due|total)(?=\s|:|=|$)""", RegexOption.IGNORE_CASE)
private val metadata = Regex("""^(?:и[нн]н|н[дд]с|андоз|чек|касс[аи]|сдача|наличными|безналич|оплата|покупатель|продавец|терминал|карт[аой]|скидка|подытог|сумма|cash|change|card|tax|vat|discount|subtotal|receipt|payment)(?=\b|:|$)""", RegexOption.IGNORE_CASE)
private val letters = Regex("""\p{L}""")
private val barcode = Regex("""^\s*\d{8,14}\s+""")

internal fun parseReceipt(text: String, categories: List<Category>): Receipt {
    val items = mutableListOf<ReceiptItem>()
    var total: Long? = null
    var pendingTotal = false
    var nameOnPreviousLine: String? = null
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val match = priceAtEnd.find(line)
        val price = match?.groupValues?.get(1)?.replace(" ", "")?.replace("\u00A0", "")?.let(::parseAmountCents)
        if (pendingTotal && match?.range?.first == 0 && price != null) total = price
        pendingTotal = false
        if (totalLabel.containsMatchIn(line)) {
            if (price != null) total = price else pendingTotal = true
            nameOnPreviousLine = null
            continue
        }
        if (metadata.containsMatchIn(line)) {
            nameOnPreviousLine = null
            continue
        }
        if (price == null || match == null) {
            nameOnPreviousLine = line.takeIf { letters.containsMatchIn(it) && it.length in 3..100 }
            continue
        }
        if (total == null) {
            val label = line.substring(0, match.range.first).replace(barcode, "").trim(' ', '=', ':', '-', '·')
            val name = label.takeIf { letters.containsMatchIn(it) }
                ?: nameOnPreviousLine?.takeIf { label.isEmpty() || label.any(Char::isDigit) }
            if (name != null) items += ReceiptItem(name, price)
        }
        nameOnPreviousLine = null
    }
    return Receipt(items, total, suggestReceiptCategory(text, items, categories))
}

private data class ReceiptRule(val categoryWords: List<String>, val clues: List<String>)
private val receiptRules = listOf(
    ReceiptRule(listOf("продукт", "супермаркет", "grocer", "хӯроквор"), listOf("молоко", "хлеб", "сыр", "яблок", "банан", "яйц", "кефир", "масло", "супермаркет", "шир", "нон", "milk", "bread", "eggs")),
    ReceiptRule(listOf("кафе", "ресторан", "кофе", "dining"), listOf("кафе", "ресторан", "кофе", "латте", "пицца", "шаурма", "бариста", "cafe", "coffee", "pizza")),
    ReceiptRule(listOf("здоров", "аптек", "лекар", "health", "дорухона"), listOf("аптека", "таблет", "парацетамол", "ибупрофен", "дорухона", "pharmacy")),
    ReceiptRule(listOf("транспорт", "топливо", "такси", "авто", "transport"), listOf("бензин", "дизель", "топливо", "такси", "аи-95", "fuel", "taxi", "сӯзишворӣ")),
    ReceiptRule(listOf("одежд", "обув", "clothing"), listOf("футболка", "джинсы", "куртка", "ботинки", "кроссовки", "shirt", "jeans"))
)

private fun suggestReceiptCategory(text: String, items: List<ReceiptItem>, categories: List<Category>): Long? {
    val expenses = categories.filterNot { it.income }
    val searchable = text.lowercase(Locale.ROOT)
    val names = items.joinToString(" ") { it.name }.lowercase(Locale.ROOT)
    val ranked = expenses.map { category ->
        val label = category.name.lowercase(Locale.ROOT).trim()
        val direct = if (label.length >= 4 && names.contains(label)) 4 else 0
        val ruleScore = receiptRules.filter { rule -> rule.categoryWords.any(label::contains) }
            .maxOfOrNull { rule -> rule.clues.sumOf { clue -> (if (names.contains(clue)) 3 else 0) + (if (searchable.contains(clue)) 1 else 0) } } ?: 0
        category.id to maxOf(direct, ruleScore)
    }.sortedByDescending { it.second }
    val best = ranked.firstOrNull()?.takeIf { it.second > (ranked.getOrNull(1)?.second ?: 0) }
    return best?.first
}
