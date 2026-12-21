package me.preonic.tripsplit.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class Trip(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val baseCurrency: String = "USD",
    val coverKey: String = "coast",
    val dateLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TripMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tripId: String = "",
    val name: String = "",
    val initials: String = "",
    val colorHex: String = "#0F4C45",
    val selfMember: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tripId: String = "",
    val title: String = "",
    val category: String = ExpenseCategory.FOOD.name,
    val currency: String = "USD",
    val amountCents: Long = 0L,
    val fxRateToBase: Double = 1.0,
    val baseAmountCents: Long = 0L,
    val paidByMemberId: String = "",
    val splitMode: String = SplitMode.EQUAL.name,
    val shares: Map<String, Long> = emptyMap(),
    val baseShares: Map<String, Long> = emptyMap(),
    val rawSplits: Map<String, Double> = emptyMap(),
    val note: String = "",
    val expenseDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): ExpenseCategory =
        enumValues<ExpenseCategory>().firstOrNull { it.name == category } ?: ExpenseCategory.OTHER

    fun splitModeEnum(): SplitMode =
        enumValues<SplitMode>().firstOrNull { it.name == splitMode } ?: SplitMode.EQUAL
}

@Keep
@IgnoreExtraProperties
data class Settlement(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tripId: String = "",
    val fromMemberId: String = "",
    val toMemberId: String = "",
    val currency: String = "USD",
    val amountCents: Long = 0L,
    val fxRateToBase: Double = 1.0,
    val baseAmountCents: Long = 0L,
    val note: String = "",
    val settledDateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class ExpenseCategory(val label: String) {
    FOOD("Dining"),
    STAY("Stay"),
    TRANSIT("Transit"),
    ACTIVITY("Activity"),
    SHOPPING("Shopping"),
    OTHER("Other")
}

enum class SplitMode(val label: String, val shortHint: String) {
    EQUAL("Equal", "Toggle who joined"),
    EXACT("Exact", "Enter exact amounts"),
    PERCENT("Percent", "Allocate to 100%"),
    SHARES("Shares", "Weight by ratio")
}

data class CurrencyInfo(
    val code: String,
    val symbol: String,
    val name: String,
    val flag: String,
    val decimals: Int,
    /** Baseline fallback rate: how many units of this currency equal 1 USD. */
    val unitsPerUsdFallback: Double
)

object CurrencyCatalog {
    val all: List<CurrencyInfo> = listOf(
        CurrencyInfo("USD", "$", "US Dollar", "🇺🇸", 2, 1.0),
        CurrencyInfo("EUR", "€", "Euro", "🇪🇺", 2, 0.92),
        CurrencyInfo("GBP", "£", "British Pound", "🇬🇧", 2, 0.79),
        CurrencyInfo("JPY", "¥", "Japanese Yen", "🇯🇵", 0, 152.0),
        CurrencyInfo("CAD", "CA$", "Canadian Dollar", "🇨🇦", 2, 1.38),
        CurrencyInfo("AUD", "A$", "Australian Dollar", "🇦🇺", 2, 1.52),
        CurrencyInfo("CHF", "CHF ", "Swiss Franc", "🇨🇭", 2, 0.88),
        CurrencyInfo("MXN", "MX$", "Mexican Peso", "🇲🇽", 2, 19.6),
        CurrencyInfo("THB", "฿", "Thai Baht", "🇹🇭", 2, 34.2),
        CurrencyInfo("KRW", "₩", "South Korean Won", "🇰🇷", 0, 1380.0),
        CurrencyInfo("INR", "₹", "Indian Rupee", "🇮🇳", 2, 84.1),
        CurrencyInfo("BRL", "R$", "Brazilian Real", "🇧🇷", 2, 5.75),
        CurrencyInfo("SGD", "S$", "Singapore Dollar", "🇸🇬", 2, 1.33),
        CurrencyInfo("NZD", "NZ$", "New Zealand Dollar", "🇳🇿", 2, 1.66),
        CurrencyInfo("SEK", "kr", "Swedish Krona", "🇸🇪", 2, 10.65),
        CurrencyInfo("IRT", "IRT ", "Iranian Toman", "🇮🇷", 0, 70000.0),
    )

    private val byCode = all.associateBy { it.code }

    fun get(code: String): CurrencyInfo = byCode[code.uppercase()] ?: all.first()

    /**
     * Converts 1 unit of [from] into [to] using optional live rates keyed by [baseCurrency].
     * When [ratesPerBase] gives units of currency per 1 unit of [rateBase], computes cross rate cleanly.
     */
    fun fallbackRate(from: String, to: String): Double {
        if (from.equals(to, ignoreCase = true)) return 1.0
        val f = get(from).unitsPerUsdFallback
        val t = get(to).unitsPerUsdFallback
        return if (f > 0.0) t / f else 1.0
    }
}

val MemberColorPalette = listOf(
    "#0F4C45", // Pine Teal
    "#C95534", // Terracotta
    "#256D85", // Adriatic Blue
    "#B87D14", // Warm Ochre
    "#6B4E71", // Dusk Plum
    "#2E7D5B", // Cypress Green
    "#9E3E52", // Fig Berry
    "#4E6E5D"  // Olive Sage
)

data class MemberBalance(
    val member: TripMember,
    val paidBaseCents: Long,
    val owedBaseCents: Long,
    val settledOutBaseCents: Long,
    val settledInBaseCents: Long,
    /** Positive = owed money to this member; negative = this member owes the group. */
    val netBaseCents: Long
)

data class SuggestedTransfer(
    val fromMember: TripMember,
    val toMember: TripMember,
    val amountBaseCents: Long
)
