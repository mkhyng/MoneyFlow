package com.example.moneyflow

import java.math.BigDecimal
import java.util.Locale
import java.util.regex.Pattern

internal data class ReceiptItem(val name: String, val price: Long)
internal data class Receipt(val items: List<ReceiptItem>, val total: Long?, val categoryId: Long?) {
    fun comment() = items.joinToString("\n") {
        "${translateReceiptName(it.name)} — ${BigDecimal.valueOf(it.price, 2).toPlainString()}"
    }
}

private val priceAtEnd = Regex("""(?<![\d.,-])(\d+(?:[ \u00A0]\d{3})*[.,]\d{2})\s*(?:TJS|RUB|USD|сомони|сом\.?|руб\.?|₽|\$)?\s*$""", RegexOption.IGNORE_CASE)
private val totalLabel = Regex("""^(?:итого|к оплате|всего(?: к оплате)?|[ҳх](?:амаг|анаг)[ӣиі]|маблағи умумӣ|ҷамъ|grand total|amount due|total)(?=\s|:|=|$)""", RegexOption.IGNORE_CASE)
private val metadata = Regex("""^(?:инн|ндс|андоз|(?:на[қк]д[ӣи]|накля|ная)|[ғг]айри(?:на[қк]д[ӣи]|накля|ная)|[бр]а[қк]ия|меъ[ёе]ри|мабла[ғг]и|расиди|хазинадор|таърих|амали[ёе]т|мол|хизматрасон[ӣи]|чек|касс[аи]|сдача|наличными|безналич|оплата|покупатель|продавец|терминал|карт[аой]|скидка|подытог|сумма|cash|change|card|tax|vat|discount|subtotal|receipt|payment)(?=\b|:|$)""", RegexOption.IGNORE_CASE)
private val paymentLine = Regex("""^(?:на[қк]д[ӣи]|накля|ная|наличными|cash|[ғг]айрина[қк][дй][ӣи]|[бр]а[қк]ия)\s*[:,;]""", RegexOption.IGNORE_CASE)
private val letters = Regex("""\p{L}""")
private val numericValue = Regex("""\d+[.,]\d{2}""")
private val quantityLine = Regex("""^(?:\d+[.,]\d{2}\s*[*×xх]|[*×xх]\s*\d|\d+\s*[xх×]\s*\d)""", RegexOption.IGNORE_CASE)
private val barcode = Regex("""^\s*\d{8,14}\s+""")

internal fun parseReceipt(text: String, categories: List<Category>): Receipt {
    val items = mutableListOf<ReceiptItem>()
    var total: Long? = null
    val paymentValues = mutableSetOf<Long>()
    var paymentSection = false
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
        if (paymentLine.containsMatchIn(line)) {
            paymentSection = true
        }
        if (paymentSection && price != null) paymentValues += price
        if (metadata.containsMatchIn(line)) {
            nameOnPreviousLine = null
            continue
        }
        if (price == null || match == null) {
            nameOnPreviousLine = line.takeIf { letters.containsMatchIn(it) && it.length in 3..100 }
            continue
        }
        if (total == null && !paymentSection) {
            val label = line.substring(0, match.range.first).replace(barcode, "").trim(' ', '=', ':', '-', '·')
            val isQuantity = quantityLine.containsMatchIn(label) ||
                ('=' in line && numericValue.containsMatchIn(label))
            val name = label.takeIf { letters.containsMatchIn(it) && !isQuantity }
                ?: nameOnPreviousLine?.takeIf { label.isEmpty() || label.any(Char::isDigit) }
            if (name != null) items += ReceiptItem(name, price)
        }
        nameOnPreviousLine = null
    }
    val checkedTotal = total ?: items.sumOf { it.price }.takeIf { it in paymentValues }
    return Receipt(items, checkedTotal, suggestReceiptCategory(text, items, categories))
}

private data class ReceiptRule(val categoryWords: List<String>, val clues: List<String>)
private val receiptRules = listOf(
    ReceiptRule(listOf("продукт", "супермаркет", "grocer", "хӯроквор"), listOf("молоко", "хлеб", "сыр", "яблок", "банан", "яйц", "кефир", "масло", "супермаркет", "шир", "нон", "milk", "bread", "eggs")),
    ReceiptRule(listOf("кафе", "ресторан", "кофе", "dining"), listOf("кафе", "ресторан", "кофе", "латте", "пицца", "шаурма", "бариста", "cafe", "coffee", "pizza", "комбо", "обслуживание", "компот", "оши", "ошхона", "тарабхона", "service charge")),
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


private val receiptTranslations = mapOf(
    "оши тоҷики" to "таджикский плов", "оши тоҷикӣ" to "таджикский плов",
    "оши" to "плов", "ош" to "плов", "хизматрасонӣ" to "обслуживание",
    "шир" to "молоко", "нон" to "хлеб", "тухм" to "яйца", "панир" to "сыр",
    "шакар" to "сахар", "намак" to "соль", "биринҷ" to "рис", "равған" to "масло",
    "гӯшт" to "мясо", "мурғ" to "курица", "моҳӣ" to "рыба", "себ" to "яблоко",
    "картошка" to "картофель", "пиёз" to "лук", "об" to "вода", "чой" to "чай",
    "қаҳва" to "кофе", "шарбат" to "сок", "яхмос" to "мороженое", "шӯрбо" to "суп",
    "service charge" to "обслуживание", "mineral water" to "минеральная вода",
    "orange juice" to "апельсиновый сок", "french fries" to "картофель фри",
    "ice cream" to "мороженое", "whole milk" to "цельное молоко",
    "milk" to "молоко", "bread" to "хлеб", "eggs" to "яйца", "cheese" to "сыр",
    "butter" to "масло", "sugar" to "сахар", "salt" to "соль", "rice" to "рис",
    "chicken" to "курица", "beef" to "говядина", "fish" to "рыба",
    "apple" to "яблоко", "apples" to "яблоки", "banana" to "банан",
    "water" to "вода", "tea" to "чай", "coffee" to "кофе", "latte" to "латте",
    "pizza" to "пицца", "burger" to "бургер", "combo" to "комбо",
    "soup" to "суп", "salad" to "салат", "juice" to "сок", "fuel" to "топливо"
)
private val receiptTerms = Regex(
    receiptTranslations.keys.sortedByDescending(String::length).joinToString("|", "(?<![\\p{L}])(?:", ")(?![\\p{L}])") { Pattern.quote(it) },
    RegexOption.IGNORE_CASE
)

internal fun translateReceiptName(name: String): String = receiptTerms.replace(name) {
    receiptTranslations.getValue(it.value.lowercase(Locale.ROOT))
}.replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru")) }
