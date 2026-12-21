package me.preonic.tripsplit.data

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

object SettleWayEngine {

    /** Converts amountCents (always scaled x100) using fxRateToBase to base currency cents. */
    fun convertToBaseCents(amountCents: Long, fxRateToBase: Double): Long {
        if (amountCents <= 0L || fxRateToBase <= 0.0 || fxRateToBase.isNaN()) return 0L
        return (amountCents.toDouble() * fxRateToBase).roundToLong()
    }

    /**
     * Distributes [totalCents] proportionally to [weights] using largest-remainder rounding,
     * guaranteeing the sum of returned cents ALWAYS equals [totalCents] exactly.
     */
    fun distributeByWeights(totalCents: Long, weights: Map<String, Double>): Map<String, Long> {
        val positive = weights.filterValues { it > 0.0 && !it.isNaN() }
        if (positive.isEmpty() || totalCents <= 0L) return emptyMap()

        val sumWeights = positive.values.sum()
        if (sumWeights <= 0.0) return emptyMap()

        data class Bucket(val id: String, val floorCents: Long, val remainder: Double)

        val buckets = positive.entries.sortedBy { it.key }.map { (id, w) ->
            val exact = totalCents.toDouble() * (w / sumWeights)
            val floored = floor(exact).toLong()
            Bucket(id, floored, exact - floored)
        }

        var remaining = totalCents - buckets.sumOf { it.floorCents }
        val result = buckets.associate { it.id to it.floorCents }.toMutableMap()

        val sortedByRemainder = buckets.sortedWith(
            compareByDescending<Bucket> { it.remainder }.thenBy { it.id }
        )
        var idx = 0
        while (remaining > 0L && sortedByRemainder.isNotEmpty()) {
            val target = sortedByRemainder[idx % sortedByRemainder.size].id
            result[target] = (result[target] ?: 0L) + 1L
            remaining--
            idx++
        }
        return result.filterValues { it > 0L }
    }

    /**
     * Computes exact expense-currency shares for any [SplitMode].
     * Returns an error message string if validation fails (e.g., EXACT sum mismatch or PERCENT != 100).
     */
    fun computeExpenseShares(
        amountCents: Long,
        currencyCode: String,
        splitMode: SplitMode,
        memberIds: List<String>,
        includedMemberIds: Set<String>,
        rawInputs: Map<String, String>
    ): Pair<Map<String, Long>, String?> {
        if (amountCents <= 0L) return emptyMap<String, Long>() to "Enter an amount greater than 0."
        if (memberIds.isEmpty()) return emptyMap<String, Long>() to "Add at least one traveler."

        return when (splitMode) {
            SplitMode.EQUAL -> {
                val active = memberIds.filter { it in includedMemberIds }
                if (active.isEmpty()) {
                    emptyMap<String, Long>() to "Select at least one person to split with."
                } else {
                    val weights = active.associateWith { 1.0 }
                    distributeByWeights(amountCents, weights) to null
                }
            }

            SplitMode.EXACT -> {
                val parsed = mutableMapOf<String, Long>()
                for (id in memberIds) {
                    val raw = rawInputs[id]?.trim().orEmpty()
                    if (raw.isEmpty()) continue
                    val cents = parseAmountToCents(raw, currencyCode)
                    if (cents == null || cents < 0L) {
                        return emptyMap<String, Long>() to "Check the exact amount values."
                    }
                    if (cents > 0L) parsed[id] = cents
                }
                val sum = parsed.values.sum()
                if (parsed.isEmpty()) {
                    emptyMap<String, Long>() to "Enter at least one exact amount."
                } else if (sum != amountCents) {
                    val diff = amountCents - sum
                    val hint = if (diff > 0L) {
                        "${formatMoney(diff, currencyCode)} left to assign"
                    } else {
                        "${formatMoney(-diff, currencyCode)} over total"
                    }
                    parsed to hint
                } else {
                    parsed to null
                }
            }

            SplitMode.PERCENT -> {
                val weights = mutableMapOf<String, Double>()
                for (id in memberIds) {
                    val raw = rawInputs[id]?.trim().orEmpty()
                    if (raw.isEmpty()) continue
                    val pct = raw.replace(",", ".").toDoubleOrNull()
                    if (pct == null || pct < 0.0 || pct > 100.0) {
                        return emptyMap<String, Long>() to "Percentages must be between 0 and 100."
                    }
                    if (pct > 0.0) weights[id] = pct
                }
                val sum = weights.values.sum()
                if (weights.isEmpty()) {
                    emptyMap<String, Long>() to "Enter percentages totaling 100%."
                } else if (abs(sum - 100.0) > 0.05) {
                    val diff = 100.0 - sum
                    val label = if (diff > 0) {
                        String.format(Locale.US, "%.1f%% remaining", diff)
                    } else {
                        String.format(Locale.US, "%.1f%% over 100%%", -diff)
                    }
                    distributeByWeights(amountCents, weights) to label
                } else {
                    distributeByWeights(amountCents, weights) to null
                }
            }

            SplitMode.SHARES -> {
                val weights = mutableMapOf<String, Double>()
                for (id in memberIds) {
                    val raw = rawInputs[id]?.trim().orEmpty()
                    val value = raw.replace(",", ".").toDoubleOrNull() ?: 0.0
                    if (value < 0.0) {
                        return emptyMap<String, Long>() to "Shares cannot be negative."
                    }
                    if (value > 0.0) weights[id] = value
                }
                if (weights.isEmpty()) {
                    emptyMap<String, Long>() to "Assign at least 1 share."
                } else {
                    distributeByWeights(amountCents, weights) to null
                }
            }
        }
    }

    /** Maps expense-currency shares into trip base-currency cents, summing exactly to [baseAmountCents]. */
    fun convertSharesToBase(
        baseAmountCents: Long,
        expenseShares: Map<String, Long>
    ): Map<String, Long> {
        val weights = expenseShares.mapValues { it.value.toDouble() }
        return distributeByWeights(baseAmountCents, weights)
    }

    /** Computes net balance for every traveler in base currency cents. */
    fun computeBalances(
        members: List<TripMember>,
        expenses: List<Expense>,
        settlements: List<Settlement>
    ): List<MemberBalance> {
        val paidMap = mutableMapOf<String, Long>()
        val owedMap = mutableMapOf<String, Long>()
        val settledOutMap = mutableMapOf<String, Long>()
        val settledInMap = mutableMapOf<String, Long>()

        for (expense in expenses) {
            paidMap[expense.paidByMemberId] =
                (paidMap[expense.paidByMemberId] ?: 0L) + expense.baseAmountCents
            for ((memberId, shareBaseCents) in expense.baseShares) {
                owedMap[memberId] = (owedMap[memberId] ?: 0L) + shareBaseCents
            }
        }

        for (settlement in settlements) {
            settledOutMap[settlement.fromMemberId] =
                (settledOutMap[settlement.fromMemberId] ?: 0L) + settlement.baseAmountCents
            settledInMap[settlement.toMemberId] =
                (settledInMap[settlement.toMemberId] ?: 0L) + settlement.baseAmountCents
        }

        return members.map { member ->
            val paid = paidMap[member.id] ?: 0L
            val owed = owedMap[member.id] ?: 0L
            val out = settledOutMap[member.id] ?: 0L
            val incoming = settledInMap[member.id] ?: 0L
            // Paying expenses or sending a settlement increases net credit; owing or receiving decreases it.
            val net = (paid - owed) + (out - incoming)
            MemberBalance(
                member = member,
                paidBaseCents = paid,
                owedBaseCents = owed,
                settledOutBaseCents = out,
                settledInBaseCents = incoming,
                netBaseCents = net
            )
        }.sortedByDescending { it.netBaseCents }
    }

    /**
     * Greedy minimum-transfer debt simplification: matches largest debtor with largest creditor.
     * Guarantees at most N-1 transfers to bring all balances to zero.
     */
    fun computeSettlementPlan(balances: List<MemberBalance>): List<SuggestedTransfer> {
        data class Entry(val member: TripMember, var remaining: Long)

        val debtors = balances.filter { it.netBaseCents < -1L }
            .map { Entry(it.member, -it.netBaseCents) }
            .sortedByDescending { it.remaining }
            .toMutableList()

        val creditors = balances.filter { it.netBaseCents > 1L }
            .map { Entry(it.member, it.netBaseCents) }
            .sortedByDescending { it.remaining }
            .toMutableList()

        val transfers = mutableListOf<SuggestedTransfer>()

        while (debtors.isNotEmpty() && creditors.isNotEmpty()) {
            debtors.sortByDescending { it.remaining }
            creditors.sortByDescending { it.remaining }

            val debtor = debtors.first()
            val creditor = creditors.first()
            val amount = minOf(debtor.remaining, creditor.remaining)
            if (amount > 1L) {
                transfers.add(
                    SuggestedTransfer(
                        fromMember = debtor.member,
                        toMember = creditor.member,
                        amountBaseCents = amount
                    )
                )
            }
            debtor.remaining -= amount
            creditor.remaining -= amount
            if (debtor.remaining <= 1L) debtors.removeAt(0)
            if (creditor.remaining <= 1L) creditors.removeAt(0)
        }
        return transfers
    }

    fun formatMoney(
        amountCents: Long,
        currencyCode: String,
        showSign: Boolean = false
    ): String {
        val info = CurrencyCatalog.get(currencyCode)
        val absValue = abs(amountCents).toDouble() / 100.0
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = info.decimals
            maximumFractionDigits = info.decimals
        }
        val formatted = nf.format(absValue)
        val sign = when {
            amountCents < 0L -> "-"
            showSign && amountCents > 0L -> "+"
            else -> ""
        }
        return "$sign${info.symbol}$formatted"
    }

    fun formatCentsPlain(amountCents: Long, currencyCode: String): String {
        val info = CurrencyCatalog.get(currencyCode)
        val value = amountCents.toDouble() / 100.0
        return if (info.decimals == 0) {
            value.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    fun parseAmountToCents(input: String, currencyCode: String): Long? {
        val cleaned = input.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value.isNaN() || value.isInfinite() || value < 0.0) return null
        val maxUnits = 1_000_000_000.0
        if (value > maxUnits) return null
        val info = CurrencyCatalog.get(currencyCode)
        val roundedUnits = if (info.decimals == 0) {
            value.roundToLong().toDouble()
        } else {
            (value * 100.0).roundToLong() / 100.0
        }
        return (roundedUnits * 100.0).roundToLong()
    }

    fun formatFxRate(rate: Double): String {
        return when {
            rate >= 100.0 -> String.format(Locale.US, "%.2f", rate)
            rate >= 10.0 -> String.format(Locale.US, "%.3f", rate)
            rate >= 0.01 -> String.format(Locale.US, "%.4f", rate)
            else -> String.format(Locale.US, "%.8f", rate).trimEnd('0').trimEnd('.')
        }
    }

    fun formatDateLabel(epochMillis: Long): String {
        if (epochMillis <= 0L) return "Today"
        val formatter = SimpleDateFormat("EEE, MMM d", Locale.US)
        return formatter.format(Date(epochMillis))
    }

    fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.US)
            else -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.US)
        }
    }

    fun buildShareSummaryText(
        trip: Trip,
        expenses: List<Expense>,
        balances: List<MemberBalance>,
        transfers: List<SuggestedTransfer>
    ): String {
        val totalBase = expenses.sumOf { it.baseAmountCents }
        val sb = StringBuilder()
        sb.appendLine("${trip.name} — Settle-Up Summary")
        if (trip.dateLabel.isNotBlank()) sb.appendLine(trip.dateLabel)
        sb.appendLine("Total spent: ${formatMoney(totalBase, trip.baseCurrency)} (${expenses.size} items)")
        sb.appendLine()
        sb.appendLine("Balances (${trip.baseCurrency}):")
        for (b in balances) {
            val status = when {
                b.netBaseCents > 1L -> "gets back ${formatMoney(b.netBaseCents, trip.baseCurrency)}"
                b.netBaseCents < -1L -> "owes ${formatMoney(-b.netBaseCents, trip.baseCurrency)}"
                else -> "settled"
            }
            sb.appendLine("• ${b.member.name}: $status")
        }
        sb.appendLine()
        if (transfers.isEmpty()) {
            sb.appendLine("All settled up! No payments needed.")
        } else {
            sb.appendLine("Suggested transfers:")
            for (t in transfers) {
                sb.appendLine("→ ${t.fromMember.name} pays ${t.toMember.name} ${formatMoney(t.amountBaseCents, trip.baseCurrency)}")
            }
        }
        sb.appendLine()
        sb.append("Shared via SettleWay")
        return sb.toString()
    }
}
