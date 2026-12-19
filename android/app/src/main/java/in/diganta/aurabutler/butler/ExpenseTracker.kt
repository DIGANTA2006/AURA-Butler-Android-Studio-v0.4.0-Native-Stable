package `in`.diganta.aurabutler.butler

import android.content.Context
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.MemoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Quick expense and shopping tracker - log expenses, shopping items, and budgets
 * with voice or text input. Stored as tagged memories for easy retrieval.
 */
object ExpenseTracker {
    private const val EXPENSE_TAG = "[EXPENSE]"
    private const val SHOPPING_TAG = "[SHOPPING]"
    private const val BUDGET_TAG = "[BUDGET]"

    enum class ExpenseCategory(val icon: String, val keywords: List<String>) {
        FOOD("🍽️", listOf("food", "restaurant", "cafe", "lunch", "dinner", "breakfast", "coffee", "groceries", "supermarket")),
        TRANSPORT("🚌", listOf("uber", "taxi", "bus", "train", "metro", "fuel", "gas", "parking", "flight")),
        SHOPPING("🛍️", listOf("amazon", "shopping", "clothes", "electronics", "books", "gifts")),
        HEALTH("🏥", listOf("pharmacy", "doctor", "hospital", "medicine", "dental", "therapy", "gym", "fitness")),
        ENTERTAINMENT("🎮", listOf("movie", "netflix", "spotify", "game", "concert", "theater", "subscription")),
        UTILITIES("💡", listOf("electricity", "water", "internet", "phone", "rent", "insurance", "bill")),
        EDUCATION("📚", listOf("course", "book", "training", "certification", "workshop", "udemy", "coursera")),
        OTHER("📦", emptyList())
    }

    data class ExpenseEntry(
        val id: String = UUID.randomUUID().toString(),
        val amount: Double,
        val currency: String = "USD",
        val description: String,
        val category: ExpenseCategory,
        val dateEpochMs: Long = System.currentTimeMillis(),
        val isRecurring: Boolean = false,
        val tags: Set<String> = emptySet()
    )

    data class ShoppingItem(
        val id: String = UUID.randomUUID().toString(),
        val name: String,
        val quantity: String = "1",
        val estimatedPrice: Double? = null,
        val category: ExpenseCategory = ExpenseCategory.OTHER,
        val purchased: Boolean = false,
        val dateEpochMs: Long = System.currentTimeMillis(),
        val tags: Set<String> = emptySet()
    )

    data class BudgetSummary(
        val totalThisMonth: Double,
        val byCategory: Map<ExpenseCategory, Double>,
        val topExpenses: List<ExpenseEntry>,
        val dailyAverage: Double
    )

    /**
     * Logs an expense from natural language text (e.g., "spent $25 on lunch" or "paid 500 rupees for uber").
     */
    suspend fun logExpense(context: Context, text: String): ExpenseEntry = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()

        // Parse amount and description from text
        val (amount, currency, description) = parseExpenseText(text)
        val category = categorizeExpense(description)
        val tags = extractTags(text)

        val entry = ExpenseEntry(
            amount = amount,
            currency = currency,
            description = description,
            category = category,
            tags = tags
        )

        // Store as memory
        val label = "$EXPENSE_TAG ${formatCurrency(amount, currency)} - $description ${tags.joinToString(" ")}"
        val memory = MemoryItem(
            id = entry.id,
            label = label,
            value = entry.description,
            createdAtEpochMs = entry.dateEpochMs
        )

        store.saveMemoriesBlocking(memories + memory)
        entry
    }

    /**
     * Adds a shopping list item.
     */
    suspend fun addShoppingItem(
        context: Context,
        name: String,
        quantity: String = "1",
        estimatedPrice: Double? = null,
        category: ExpenseCategory = ExpenseCategory.OTHER
    ): ShoppingItem = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()

        val item = ShoppingItem(
            name = name,
            quantity = quantity,
            estimatedPrice = estimatedPrice,
            category = category
        )

        val tags = mutableSetOf<String>()
        tags += "#shopping"
        category.keywords.forEach { tags += "#$it" }

        val priceText = item.estimatedPrice?.let { formatCurrency(it, "USD") } ?: ""
        val label = "$SHOPPING_TAG ${item.quantity}x ${item.name} $priceText ${tags.joinToString(" ")}"
        val memory = MemoryItem(
            id = item.id,
            label = label,
            value = item.name,
            createdAtEpochMs = item.dateEpochMs
        )

        store.saveMemoriesBlocking(memories + memory)
        item
    }

    /**
     * Marks a shopping item as purchased (moves it to expenses).
     */
    suspend fun markShoppingItemPurchased(
        context: Context,
        itemId: String,
        actualPrice: Double? = null
    ): ExpenseEntry? = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()

        val shoppingMemory = memories.firstOrNull { it.id == itemId && it.label.startsWith(SHOPPING_TAG) }
        if (shoppingMemory == null) return@withContext null

        val itemName = shoppingMemory.value
        val price = actualPrice ?: shoppingMemory.label
            .split(" ")
            .firstOrNull { it.startsWith("$") || it.startsWith("€") || it.startsWith("₹") }
            ?.removePrefix("$")?.removePrefix("€")?.removePrefix("₹")
            ?.toDoubleOrNull() ?: 0.0

        // Remove shopping item
        val updatedMemories = memories.filterNot { it.id == itemId }

        // Add as expense
        val entry = logExpense(context, "bought $itemName for ${formatCurrency(price, "USD")}")

        // Update memories list with the new expense
        // (logExpense already saves, but we need to remove the shopping item)
        val finalMemories = store.loadMemoriesBlocking().filterNot { it.id == itemId }
        store.saveMemoriesBlocking(finalMemories)

        entry
    }

    /**
     * Gets all shopping list items (unpurchased).
     */
    suspend fun getShoppingList(context: Context): List<ShoppingItem> = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()
        memories
            .filter { it.label.startsWith(SHOPPING_TAG) }
            .sortedByDescending { it.createdAtEpochMs }
            .map { memory ->
                val parts = memory.label.removePrefix(SHOPPING_TAG).trim().split(" ")
                val quantity = parts.firstOrNull { it.endsWith("x") }?.removeSuffix("x")?.toIntOrNull() ?: 1
                val priceStr = parts.firstOrNull { it.startsWith("$") || it.startsWith("€") || it.startsWith("₹") }
                val estimatedPrice = priceStr?.removePrefix("$")?.removePrefix("€")?.removePrefix("₹")?.toDoubleOrNull()
                val name = memory.value
                val category = categorizeExpense(name)
                ShoppingItem(
                    id = memory.id,
                    name = name,
                    quantity = quantity.toString(),
                    estimatedPrice = estimatedPrice,
                    category = category,
                    dateEpochMs = memory.createdAtEpochMs
                )
            }
    }

    /**
     * Gets all expenses for the current month.
     */
    suspend fun getMonthlyExpenses(context: Context): List<ExpenseEntry> = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val monthStart = now.withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0).withNano(0)
        val monthStartEpoch = monthStart.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        memories
            .filter { it.label.startsWith(EXPENSE_TAG) && it.createdAtEpochMs >= monthStartEpoch }
            .sortedByDescending { it.createdAtEpochMs }
            .map { memory ->
                parseExpenseMemory(memory)
            }
            .filterNotNull()
    }

    /**
     * Gets budget summary for current month.
     */
    suspend fun getBudgetSummary(context: Context): BudgetSummary = withContext(Dispatchers.IO) {
        val expenses = getMonthlyExpenses(context)
        val total = expenses.sumOf { it.amount }
        val byCategory = expenses.groupBy { it.category }.mapValues { (_, list) -> list.sumOf { it.amount } }
        val topExpenses = expenses.sortedByDescending { it.amount }.take(5)
        val daysInMonth = LocalDateTime.now(ZoneId.systemDefault()).dayOfMonth
        val dailyAverage = if (daysInMonth > 0) total / daysInMonth else 0.0

        BudgetSummary(
            totalThisMonth = total,
            byCategory = byCategory,
            topExpenses = topExpenses,
            dailyAverage = dailyAverage
        )
    }

    /**
     * Formats budget summary for display.
     */
    fun formatBudgetSummary(summary: BudgetSummary): String {
        val sb = StringBuilder()
        sb.appendLine("💰 Budget Summary (This Month)")
        sb.appendLine("Total: ${formatCurrency(summary.totalThisMonth)}")
        sb.appendLine("Daily avg: ${formatCurrency(summary.dailyAverage)}")
        sb.appendLine("")

        if (summary.byCategory.isNotEmpty()) {
            sb.appendLine("By category:")
            summary.byCategory.entries
                .sortedByDescending { it.value }
                .forEach { (cat, amount) ->
                    val pct = if (summary.totalThisMonth > 0) (amount / summary.totalThisMonth * 100).toInt() else 0
                    sb.appendLine("  ${cat.icon} ${cat.name}: ${formatCurrency(amount)} ($pct%)")
                }
            sb.appendLine("")
        }

        if (summary.topExpenses.isNotEmpty()) {
            sb.appendLine("Top expenses:")
            summary.topExpenses.forEach { exp ->
                sb.appendLine("  ${exp.category.icon} ${formatCurrency(exp.amount)} - ${exp.description}")
            }
        }

        return sb.toString().trim()
    }

    /**
     * Formats shopping list for display.
     */
    fun formatShoppingList(items: List<ShoppingItem>): String {
        if (items.isEmpty()) return "🛒 Shopping list is empty. Add items with \"add milk to shopping list\""
        return items.mapIndexed { index, item ->
            val status = if (item.purchased) "✅" else "☐"
            val price = item.estimatedPrice?.let { " (~${formatCurrency(it)})" } ?: ""
            "$status ${index + 1}. ${item.quantity}x ${item.name}$price [${item.category.icon} ${item.category.name}]"
        }.joinToString("\n")
    }

    private fun parseExpenseText(text: String): Triple<Double, String, String> {
        val lower = text.lowercase(Locale.ROOT)

        // Extract currency and amount
        var currency = "USD"
        var amount = 0.0
        var remainingText = text

        // Match $XX.XX, ₹XX.XX, €XX.XX, XX dollars, XX rupees
        val currencyPatterns = listOf(
            Regex("""([$€₹£])\s*(\d+(?:[.,]\d+)?)\b"""),
            Regex("""\b(\d+(?:[.,]\d+)?)\s*(dollars?|rupees?|euros?|pounds?)\b""", RegexOption.IGNORE_CASE)
        )

        for (pattern in currencyPatterns) {
            val match = pattern.find(text)
            if (match != null) {
                val groups = match.groupValues
                if (groups.size >= 3) {
                    currency = when (groups[1]) {
                        "$" -> "USD"
                        "€" -> "EUR"
                        "₹" -> "INR"
                        "£" -> "GBP"
                        else -> groups[1].lowercase(Locale.ROOT).take(3).uppercase(Locale.ROOT)
                    }
                    amount = groups[2].replace(",", "").toDoubleOrNull() ?: 0.0
                    remainingText = text.substring(0, match.range.first) + text.substring(match.range.last)
                    break
                } else if (groups.size >= 2) {
                    amount = groups[1].replace(",", "").toDoubleOrNull() ?: 0.0
                    currency = when (groups[2].lowercase(Locale.ROOT)) {
                        "dollar", "dollars" -> "USD"
                        "rupee", "rupees" -> "INR"
                        "euro", "euros" -> "EUR"
                        "pound", "pounds" -> "GBP"
                        else -> "USD"
                    }
                    remainingText = text.substring(0, match.range.first) + text.substring(match.range.last)
                    break
                }
            }
        }

        // Clean up description
        val description = remainingText
            .replace(Regex("(?i)\\b(spent|paid|bought|cost|for|on|at)\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(200)
            .ifBlank { "Expense" }

        return Triple(amount, currency, description)
    }

    private fun categorizeExpense(description: String): ExpenseCategory {
        val lower = description.lowercase(Locale.ROOT)
        return ExpenseCategory.values().firstOrNull { cat ->
            cat.keywords.any { lower.contains(it) }
        } ?: ExpenseCategory.OTHER
    }

    private fun extractTags(text: String): Set<String> {
        val tags = mutableSetOf<String>()
        Regex("#\\w+").findAll(text).forEach { tags += it.value.lowercase(Locale.ROOT) }
        Regex("@\\w+").findAll(text).forEach { tags += it.value.lowercase(Locale.ROOT) }
        return tags
    }

    private fun parseExpenseMemory(memory: MemoryItem): ExpenseEntry? {
        try {
            val label = memory.label.removePrefix(EXPENSE_TAG).trim()
            val parts = label.split(" - ")
            if (parts.size < 2) return null
            val amountStr = parts[0].trim()
            val currency = when {
                amountStr.startsWith("$") -> "USD"
                amountStr.startsWith("€") -> "EUR"
                amountStr.startsWith("₹") -> "INR"
                amountStr.startsWith("£") -> "GBP"
                else -> "USD"
            }
            val amount = amountStr.removePrefix("$").removePrefix("€").removePrefix("₹").removePrefix("£").toDoubleOrNull() ?: 0.0
            val description = parts[1]
            val category = categorizeExpense(description)
            val tags = parts.drop(2).flatMap { it.split(" ") }.filter { it.startsWith("#") || it.startsWith("@") }.toSet()

            return ExpenseEntry(
                id = memory.id,
                amount = amount,
                currency = currency,
                description = description,
                category = category,
                dateEpochMs = memory.createdAtEpochMs,
                tags = tags
            )
        } catch (_: Exception) {
            return null
        }
    }

    internal fun formatCurrency(amount: Double, currency: String = "USD"): String {
        val symbol = when (currency) {
            "USD" -> "$"
            "EUR" -> "€"
            "INR" -> "₹"
            "GBP" -> "£"
            else -> currency
        }
        return String.format(Locale.US, "%s%.2f", symbol, amount)
    }

    internal fun formatCurrency(amount: Double): String = formatCurrency(amount, "USD")
}