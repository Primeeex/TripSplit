package me.preonic.tripsplit

import me.preonic.tripsplit.data.Expense
import me.preonic.tripsplit.data.ExpenseCategory
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.Settlement
import me.preonic.tripsplit.data.SplitMode
import me.preonic.tripsplit.data.TripMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettleWayEngineTest {

    private val alice = TripMember(id = "a", name = "Alice", initials = "AL", selfMember = true)
    private val bob = TripMember(id = "b", name = "Bob", initials = "BO")
    private val carol = TripMember(id = "c", name = "Carol", initials = "CA")
    private val members = listOf(alice, bob, carol)

    @Test
    fun equalSplit_distributesRemainderPenniesExactly() {
        val (shares, error) = SettleWayEngine.computeExpenseShares(
            amountCents = 1000L, // $10.00 split 3 ways
            currencyCode = "USD",
            splitMode = SplitMode.EQUAL,
            memberIds = listOf("a", "b", "c"),
            includedMemberIds = setOf("a", "b", "c"),
            rawInputs = emptyMap()
        )
        assertNull(error)
        assertEquals(1000L, shares.values.sum())
        assertEquals(334L, shares["a"])
        assertEquals(333L, shares["b"])
        assertEquals(333L, shares["c"])
    }

    @Test
    fun exactSplit_validatesMismatchAndExactMatch() {
        val (_, mismatchError) = SettleWayEngine.computeExpenseShares(
            amountCents = 10000L,
            currencyCode = "EUR",
            splitMode = SplitMode.EXACT,
            memberIds = listOf("a", "b"),
            includedMemberIds = setOf("a", "b"),
            rawInputs = mapOf("a" to "40", "b" to "50")
        )
        assertNotNull(mismatchError)

        val (shares, okError) = SettleWayEngine.computeExpenseShares(
            amountCents = 10000L,
            currencyCode = "EUR",
            splitMode = SplitMode.EXACT,
            memberIds = listOf("a", "b"),
            includedMemberIds = setOf("a", "b"),
            rawInputs = mapOf("a" to "37.50", "b" to "62.50")
        )
        assertNull(okError)
        assertEquals(3750L, shares["a"])
        assertEquals(6250L, shares["b"])
    }

    @Test
    fun sharesAndPercent_allocateToExactTotal() {
        val (pctShares, pctError) = SettleWayEngine.computeExpenseShares(
            amountCents = 20000L,
            currencyCode = "USD",
            splitMode = SplitMode.PERCENT,
            memberIds = listOf("a", "b", "c"),
            includedMemberIds = setOf("a", "b", "c"),
            rawInputs = mapOf("a" to "50", "b" to "30", "c" to "20")
        )
        assertNull(pctError)
        assertEquals(10000L, pctShares["a"])
        assertEquals(6000L, pctShares["b"])
        assertEquals(4000L, pctShares["c"])

        val (ratioShares, ratioError) = SettleWayEngine.computeExpenseShares(
            amountCents = 10000L,
            currencyCode = "USD",
            splitMode = SplitMode.SHARES,
            memberIds = listOf("a", "b", "c"),
            includedMemberIds = setOf("a", "b", "c"),
            rawInputs = mapOf("a" to "2", "b" to "1", "c" to "1")
        )
        assertNull(ratioError)
        assertEquals(5000L, ratioShares["a"])
        assertEquals(2500L, ratioShares["b"])
        assertEquals(2500L, ratioShares["c"])
    }

    @Test
    fun multiCurrencyBalancesAndMinimalTransfers_sumToZero() {
        // Expense 1: Alice pays €100.00 at 1.10 -> $110.00 base, split Bob $66, Carol $44
        val e1 = Expense(
            id = "e1",
            title = "Dinner",
            category = ExpenseCategory.FOOD.name,
            currency = "EUR",
            amountCents = 10000L,
            fxRateToBase = 1.10,
            baseAmountCents = 11000L,
            paidByMemberId = "a",
            splitMode = SplitMode.EXACT.name,
            shares = mapOf("b" to 6000L, "c" to 4000L),
            baseShares = SettleWayEngine.convertSharesToBase(11000L, mapOf("b" to 6000L, "c" to 4000L))
        )
        // Settlement: Bob pays Alice $66.00 -> Bob should be settled, Carol still owes Alice $44.00
        val s1 = Settlement(
            id = "s1",
            fromMemberId = "b",
            toMemberId = "a",
            currency = "USD",
            amountCents = 6600L,
            fxRateToBase = 1.0,
            baseAmountCents = 6600L
        )
        val balances = SettleWayEngine.computeBalances(members, listOf(e1), listOf(s1))
        assertEquals(0L, balances.sumOf { it.netBaseCents })

        val transfers = SettleWayEngine.computeSettlementPlan(balances)
        assertEquals(1, transfers.size)
        assertEquals("c", transfers[0].fromMember.id)
        assertEquals("a", transfers[0].toMember.id)
        assertEquals(4400L, transfers[0].amountBaseCents)
    }

    @Test
    fun iranToman_formatsConvertsAndParsesLargeAmounts() {
        val cents = SettleWayEngine.parseAmountToCents("25000000", "IRT")
        assertEquals(2_500_000_000L, cents)
        assertEquals("IRT 25,000,000", SettleWayEngine.formatMoney(cents!!, "IRT"))

        val irtToUsd = 1.0 / 70000.0
        val formattedRate = SettleWayEngine.formatFxRate(irtToUsd)
        assertEquals("0.00001429", formattedRate)

        val usdCents = SettleWayEngine.convertToBaseCents(cents, irtToUsd)
        assertEquals(35714L, usdCents) // ~$357.14
    }
}
