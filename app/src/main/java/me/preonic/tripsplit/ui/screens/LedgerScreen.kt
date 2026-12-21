package me.preonic.tripsplit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.preonic.tripsplit.R
import me.preonic.tripsplit.data.CurrencyCatalog
import me.preonic.tripsplit.data.Expense
import me.preonic.tripsplit.data.ExpenseCategory
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.SplitMode
import me.preonic.tripsplit.data.TripMember
import me.preonic.tripsplit.ui.ActiveTripSnapshot
import me.preonic.tripsplit.ui.components.CategoryBadge
import me.preonic.tripsplit.ui.components.IllustratedEmptyCard
import me.preonic.tripsplit.ui.components.tripCoverRes
import me.preonic.tripsplit.ui.theme.MonoFontFamily

@Composable
fun LedgerScreen(
    snapshot: ActiveTripSnapshot,
    allTripsCount: Int,
    onSwitchTripClick: () -> Unit,
    onAddExpenseClick: () -> Unit,
    onEditExpenseClick: (Expense) -> Unit,
    onOpenSettleClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val memberById = remember(snapshot.members) {
        snapshot.members.associateBy { it.id }
    }
    val selfMember = remember(snapshot.members) {
        snapshot.members.firstOrNull { it.selfMember } ?: snapshot.members.firstOrNull()
    }
    val selfBalance = remember(snapshot.balances, selfMember) {
        snapshot.balances.firstOrNull { it.member.id == selfMember?.id }
    }

    val filteredExpenses = remember(snapshot.expenses, selectedCategory, searchQuery) {
        snapshot.expenses.filter { exp ->
            val catOk = selectedCategory == null || exp.categoryEnum() == selectedCategory
            val q = searchQuery.trim()
            val queryOk = q.isEmpty() ||
                exp.title.contains(q, ignoreCase = true) ||
                exp.note.contains(q, ignoreCase = true) ||
                exp.currency.contains(q, ignoreCase = true) ||
                (memberById[exp.paidByMemberId]?.name?.contains(q, ignoreCase = true) == true)
            catOk && queryOk
        }
    }

    val groupedByDate = remember(filteredExpenses) {
        filteredExpenses.groupBy { SettleWayEngine.formatDateLabel(it.expenseDateMillis) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Editorial Hero Card
        item(key = "hero_card") {
            TripHeroLedgerCard(
                snapshot = snapshot,
                selfNetCents = selfBalance?.netBaseCents ?: 0L,
                allTripsCount = allTripsCount,
                onSwitchTripClick = onSwitchTripClick,
                onOpenSettleClick = onOpenSettleClick,
                onToggleSearch = {
                    searchVisible = !searchVisible
                    if (!searchVisible) searchQuery = ""
                }
            )
        }

        // Expandable search bar
        item(key = "search_bar") {
            AnimatedVisibility(visible = searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search meals, notes, currency, or payer") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_search_input")
                )
            }
        }

        // Category Filter Row
        if (snapshot.expenses.isNotEmpty()) {
            item(key = "category_filters") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All (${snapshot.expenses.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    items(ExpenseCategory.entries) { category ->
                        val count = snapshot.expenses.count { it.categoryEnum() == category }
                        if (count > 0) {
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = {
                                    selectedCategory = if (selectedCategory == category) null else category
                                },
                                label = { Text("${category.label} ($count)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }

        // Empty State or Grouped Expense Feed
        if (snapshot.expenses.isEmpty()) {
            item(key = "empty_expenses") {
                Spacer(Modifier.height(4.dp))
                IllustratedEmptyCard(
                    imageRes = tripCoverRes(snapshot.trip.coverKey),
                    imageDescription = "${snapshot.trip.name} cover artwork",
                    title = "Ready for your first bill",
                    subtitle = "Log a shared meal, hotel night, or taxi in any currency and split it equally or unequally.",
                    action = {
                        Button(
                            onClick = onAddExpenseClick,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("empty_add_expense_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add First Expense")
                        }
                    }
                )
            }
        } else if (filteredExpenses.isEmpty()) {
            item(key = "no_filter_matches") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "No matching expenses",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Try clearing your search or category filter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            groupedByDate.forEach { (dateHeader, dayExpenses) ->
                item(key = "date_$dateHeader") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dateHeader.uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val dayTotal = dayExpenses.sumOf { it.baseAmountCents }
                        Text(
                            text = SettleWayEngine.formatMoney(dayTotal, snapshot.trip.baseCurrency),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(dayExpenses, key = { it.id }) { expense ->
                    ExpenseRowCard(
                        expense = expense,
                        baseCurrency = snapshot.trip.baseCurrency,
                        payer = memberById[expense.paidByMemberId],
                        selfMemberId = selfMember?.id,
                        onClick = { onEditExpenseClick(expense) }
                    )
                }
            }
        }

        // Bottom breathing room for FAB
        item(key = "bottom_spacer") {
            Spacer(Modifier.height(86.dp))
        }
    }
}

@Composable
private fun TripHeroLedgerCard(
    snapshot: ActiveTripSnapshot,
    selfNetCents: Long,
    allTripsCount: Int,
    onSwitchTripClick: () -> Unit,
    onOpenSettleClick: () -> Unit,
    onToggleSearch: () -> Unit
) {
    val base = snapshot.trip.baseCurrency
    val baseInfo = CurrencyCatalog.get(base)
    val foreignCurrencies = snapshot.currenciesUsed.filter { !it.equals(base, ignoreCase = true) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            // Illustrated Banner Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
            ) {
                Image(
                    painter = painterResource(id = tripCoverRes(snapshot.trip.coverKey)),
                    contentDescription = "${snapshot.trip.name} cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onSwitchTripClick,
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.42f),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("switch_trip_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${baseInfo.flag} $base",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = Color.White
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Switch trip ($allTripsCount trips)",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleSearch,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .testTag("toggle_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search expenses",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = snapshot.trip.name,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("${snapshot.members.size} travelers")
                            if (snapshot.trip.dateLabel.isNotBlank()) {
                                append("  •  ${snapshot.trip.dateLabel}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }

            // Financial Summary Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "TOTAL TRIP SPEND",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = SettleWayEngine.formatMoney(snapshot.totalBaseCents, base),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                val isOwedToYou = selfNetCents > 1L
                val youOwe = selfNetCents < -1L
                val pillBg = when {
                    isOwedToYou -> MaterialTheme.colorScheme.secondaryContainer
                    youOwe -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                }
                val pillFg = when {
                    isOwedToYou -> MaterialTheme.colorScheme.onSecondaryContainer
                    youOwe -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    onClick = onOpenSettleClick,
                    shape = RoundedCornerShape(14.dp),
                    color = pillBg,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hero_balance_pill")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = when {
                                isOwedToYou -> "YOU GET BACK"
                                youOwe -> "YOU OWE"
                                else -> "ALL EVEN"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = pillFg.copy(alpha = 0.85f)
                        )
                        Text(
                            text = SettleWayEngine.formatMoney(kotlin.math.abs(selfNetCents), base),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = pillFg
                        )
                    }
                }
            }

            if (foreignCurrencies.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CurrencyExchange,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Converted to $base from ${foreignCurrencies.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpenseRowCard(
    expense: Expense,
    baseCurrency: String,
    payer: TripMember?,
    selfMemberId: String?,
    onClick: () -> Unit
) {
    val isForeign = !expense.currency.equals(baseCurrency, ignoreCase = true)
    val payerName = when {
        payer == null -> "Someone"
        payer.id == selfMemberId -> "You"
        else -> payer.name
    }
    val splitMode = expense.splitModeEnum()
    val splitLabel = when (splitMode) {
        SplitMode.EQUAL -> "Split ${expense.shares.size} ways"
        SplitMode.EXACT -> "Exact split"
        SplitMode.PERCENT -> "% split"
        SplitMode.SHARES -> "Share ratio"
    }

    val selfImpactBase: Long? = if (selfMemberId != null) {
        val paid = if (expense.paidByMemberId == selfMemberId) expense.baseAmountCents else 0L
        val owed = expense.baseShares[selfMemberId] ?: 0L
        if (paid == 0L && owed == 0L) null else paid - owed
    } else null

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("expense_card_${expense.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryBadge(category = expense.categoryEnum())
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "$payerName paid  •  $splitLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isForeign) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "FX 1 ${expense.currency} = ${SettleWayEngine.formatFxRate(expense.fxRateToBase)} $baseCurrency",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = SettleWayEngine.formatMoney(expense.amountCents, expense.currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isForeign) {
                    Text(
                        text = "≈ ${SettleWayEngine.formatMoney(expense.baseAmountCents, baseCurrency)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selfImpactBase != null && kotlin.math.abs(selfImpactBase) > 1L) {
                    val color = if (selfImpactBase > 0L) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    }
                    Text(
                        text = if (selfImpactBase > 0L) {
                            "lent ${SettleWayEngine.formatMoney(selfImpactBase, baseCurrency)}"
                        } else {
                            "owe ${SettleWayEngine.formatMoney(-selfImpactBase, baseCurrency)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = color
                    )
                }
            }
        }
    }
}
