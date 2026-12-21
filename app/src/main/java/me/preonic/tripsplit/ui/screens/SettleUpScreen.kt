package me.preonic.tripsplit.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.preonic.tripsplit.R
import me.preonic.tripsplit.data.MemberBalance
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.Settlement
import me.preonic.tripsplit.data.SuggestedTransfer
import me.preonic.tripsplit.data.TripMember
import me.preonic.tripsplit.ui.ActiveTripSnapshot
import me.preonic.tripsplit.ui.components.CurrencyPickerModal
import me.preonic.tripsplit.ui.components.CurrencyPillButton
import me.preonic.tripsplit.ui.components.MemberAvatar
import me.preonic.tripsplit.ui.theme.MonoFontFamily
import kotlin.math.abs

@Composable
fun SettleUpScreen(
    snapshot: ActiveTripSnapshot,
    rateLookup: (fromCurrency: String, baseCurrency: String) -> Double,
    onRecordSettlement: (
        fromMemberId: String,
        toMemberId: String,
        currency: String,
        amountCents: Long,
        fxRateToBase: Double,
        note: String
    ) -> Unit,
    onDeleteSettlement: (settlementId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val base = snapshot.trip.baseCurrency
    val memberById = remember(snapshot.members) { snapshot.members.associateBy { it.id } }
    val maxAbsNet = remember(snapshot.balances) {
        snapshot.balances.maxOfOrNull { abs(it.netBaseCents) }?.coerceAtLeast(1L) ?: 1L
    }

    var activeTransferDialog by remember { mutableStateOf<SuggestedTransfer?>(null) }
    var showCustomSettleDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row with Share Summary
        item(key = "settle_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settle Up",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${snapshot.trip.name} • Base currency $base",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        val summary = SettleWayEngine.buildShareSummaryText(
                            trip = snapshot.trip,
                            expenses = snapshot.expenses,
                            balances = snapshot.balances,
                            transfers = snapshot.transfers
                        )
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${snapshot.trip.name} Settle-Up Summary")
                            putExtra(Intent.EXTRA_TEXT, summary)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share settle-up summary"))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("share_summary_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }

        // Settled / Minimum Transfers Hero Card
        item(key = "transfer_plan") {
            if (snapshot.transfers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_settle_clear),
                            contentDescription = "All balances settled",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(18.dp))
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Everyone is all settled",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (snapshot.expenses.isEmpty()) {
                                "Once you log shared costs, we'll compute the fewest transfers needed."
                            } else {
                                "All ${SettleWayEngine.formatMoney(snapshot.totalBaseCents, base)} across ${snapshot.expenses.size} expenses is balanced."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "SIMPLIFIED PLAN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${snapshot.transfers.size} transfer${if (snapshot.transfers.size == 1) "" else "s"} to settle all",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (snapshot.members.size >= 2) {
                                TextButton(
                                    onClick = { showCustomSettleDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Custom")
                                }
                            }
                        }

                        snapshot.transfers.forEachIndexed { idx, transfer ->
                            TransferPlanRow(
                                transfer = transfer,
                                baseCurrency = base,
                                onSettleClick = { activeTransferDialog = transfer },
                                testTag = "record_transfer_$idx"
                            )
                        }
                    }
                }
            }
        }

        // Member Balance Breakdown Bars
        item(key = "balances_header") {
            Text(
                text = "Net Balances",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp)
            )
        }

        items(snapshot.balances, key = { it.member.id }) { balance ->
            MemberBalanceCard(
                balance = balance,
                maxAbsNet = maxAbsNet,
                baseCurrency = base
            )
        }

        // Recorded Settlements History
        if (snapshot.settlements.isNotEmpty()) {
            item(key = "settlements_header") {
                Text(
                    text = "Recorded Payments (${snapshot.settlements.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                )
            }
            items(snapshot.settlements, key = { it.id }) { settlement ->
                SettlementHistoryRow(
                    settlement = settlement,
                    baseCurrency = base,
                    fromMember = memberById[settlement.fromMemberId],
                    toMember = memberById[settlement.toMemberId],
                    onDelete = { onDeleteSettlement(settlement.id) }
                )
            }
        }

        item(key = "settle_bottom_space") {
            Spacer(Modifier.height(24.dp))
        }
    }

    activeTransferDialog?.let { transfer ->
        RecordSettlementDialog(
            members = snapshot.members,
            baseCurrency = base,
            initialFrom = transfer.fromMember,
            initialTo = transfer.toMember,
            initialAmountBaseCents = transfer.amountBaseCents,
            rateLookup = rateLookup,
            onConfirm = { fromId, toId, currency, amountCents, fxRate, note ->
                onRecordSettlement(fromId, toId, currency, amountCents, fxRate, note)
                activeTransferDialog = null
            },
            onDismiss = { activeTransferDialog = null }
        )
    }

    if (showCustomSettleDialog && snapshot.members.size >= 2) {
        RecordSettlementDialog(
            members = snapshot.members,
            baseCurrency = base,
            initialFrom = snapshot.members.last(),
            initialTo = snapshot.members.first(),
            initialAmountBaseCents = 0L,
            rateLookup = rateLookup,
            onConfirm = { fromId, toId, currency, amountCents, fxRate, note ->
                onRecordSettlement(fromId, toId, currency, amountCents, fxRate, note)
                showCustomSettleDialog = false
            },
            onDismiss = { showCustomSettleDialog = false }
        )
    }
}

@Composable
private fun TransferPlanRow(
    transfer: SuggestedTransfer,
    baseCurrency: String,
    onSettleClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MemberAvatar(member = transfer.fromMember, size = 34.dp)
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "pays",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            MemberAvatar(member = transfer.toMember, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${transfer.fromMember.name} → ${transfer.toMember.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = SettleWayEngine.formatMoney(transfer.amountBaseCents, baseCurrency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Button(
                onClick = onSettleClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag)
            ) {
                Text("Settle", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MemberBalanceCard(
    balance: MemberBalance,
    maxAbsNet: Long,
    baseCurrency: String
) {
    val isPositive = balance.netBaseCents > 1L
    val isNegative = balance.netBaseCents < -1L
    val fraction = (abs(balance.netBaseCents).toFloat() / maxAbsNet.toFloat()).coerceIn(0f, 1f)
    val accentColor = when {
        isPositive -> MaterialTheme.colorScheme.secondary
        isNegative -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(member = balance.member, size = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (balance.member.selfMember) "${balance.member.name} (You)" else balance.member.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Paid ${SettleWayEngine.formatMoney(balance.paidBaseCents, baseCurrency)}  •  Share ${SettleWayEngine.formatMoney(balance.owedBaseCents, baseCurrency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = SettleWayEngine.formatMoney(balance.netBaseCents, baseCurrency, showSign = true),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = accentColor
                    )
                    Text(
                        text = when {
                            isPositive -> "gets back"
                            isNegative -> "owes"
                            else -> "settled"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                if (fraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettlementHistoryRow(
    settlement: Settlement,
    baseCurrency: String,
    fromMember: TripMember?,
    toMember: TripMember?,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Settled payment",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${fromMember?.name ?: "Member"} paid ${toMember?.name ?: "Member"}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = buildString {
                        append(SettleWayEngine.formatDateLabel(settlement.settledDateMillis))
                        if (settlement.note.isNotBlank()) append(" • ${settlement.note}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = SettleWayEngine.formatMoney(settlement.amountCents, settlement.currency),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!settlement.currency.equals(baseCurrency, ignoreCase = true)) {
                    Text(
                        text = "≈ ${SettleWayEngine.formatMoney(settlement.baseAmountCents, baseCurrency)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove settlement record",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun RecordSettlementDialog(
    members: List<TripMember>,
    baseCurrency: String,
    initialFrom: TripMember,
    initialTo: TripMember,
    initialAmountBaseCents: Long,
    rateLookup: (String, String) -> Double,
    onConfirm: (fromId: String, toId: String, currency: String, amountCents: Long, fxRate: Double, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var fromMember by remember { mutableStateOf(initialFrom) }
    var toMember by remember { mutableStateOf(initialTo) }
    var currency by remember { mutableStateOf(baseCurrency) }
    var amountText by remember {
        mutableStateOf(
            if (initialAmountBaseCents > 0L) {
                SettleWayEngine.formatCentsPlain(initialAmountBaseCents, baseCurrency)
            } else ""
        )
    }
    var note by remember { mutableStateOf("") }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val fxRate = remember(currency, baseCurrency) { rateLookup(currency, baseCurrency) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Payments, contentDescription = null) },
        title = { Text("Record Payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${fromMember.name} → ${toMember.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (members.size > 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                val nextIdx = (members.indexOfFirst { it.id == fromMember.id } + 1) % members.size
                                val candidate = members[nextIdx]
                                fromMember = candidate
                                if (candidate.id == toMember.id) {
                                    toMember = members[(nextIdx + 1) % members.size]
                                }
                            }
                        ) { Text("Swap payer") }
                        TextButton(
                            onClick = {
                                val nextIdx = (members.indexOfFirst { it.id == toMember.id } + 1) % members.size
                                val candidate = members[nextIdx]
                                toMember = candidate
                                if (candidate.id == fromMember.id) {
                                    fromMember = members[(nextIdx + 1) % members.size]
                                }
                            }
                        ) { Text("Swap payee") }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            if (it.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                amountText = it
                                errorText = null
                            }
                        },
                        label = { Text("Amount") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier.weight(1f)
                    )
                    CurrencyPillButton(
                        currencyCode = currency,
                        onClick = { showCurrencyPicker = true }
                    )
                }
                if (!currency.equals(baseCurrency, ignoreCase = true)) {
                    val cents = SettleWayEngine.parseAmountToCents(amountText, currency) ?: 0L
                    val converted = SettleWayEngine.convertToBaseCents(cents, fxRate)
                    Text(
                        text = "FX 1 $currency = ${SettleWayEngine.formatFxRate(fxRate)} $baseCurrency (≈ ${SettleWayEngine.formatMoney(converted, baseCurrency)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text("Note (optional)") },
                    placeholder = { Text("e.g. Wise transfer, cash") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText != null) {
                    Text(
                        text = errorText ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cents = SettleWayEngine.parseAmountToCents(amountText, currency) ?: 0L
                    if (cents <= 0L) {
                        errorText = "Enter an amount greater than 0."
                        return@Button
                    }
                    if (fromMember.id == toMember.id) {
                        errorText = "Choose two different travelers."
                        return@Button
                    }
                    onConfirm(fromMember.id, toMember.id, currency, cents, fxRate, note.trim())
                },
                modifier = Modifier.testTag("confirm_settlement_button")
            ) {
                Text("Save Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currency,
            onSelect = { selected ->
                currency = selected.code
                if (initialAmountBaseCents > 0L) {
                    val rateToBase = rateLookup(selected.code, baseCurrency)
                    val foreignCents = if (rateToBase > 0.0) {
                        (initialAmountBaseCents.toDouble() / rateToBase).toLong()
                    } else initialAmountBaseCents
                    amountText = SettleWayEngine.formatCentsPlain(foreignCents, selected.code)
                }
            },
            onDismiss = { showCurrencyPicker = false }
        )
    }
}
