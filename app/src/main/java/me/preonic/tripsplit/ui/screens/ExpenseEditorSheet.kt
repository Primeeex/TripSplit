package me.preonic.tripsplit.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.preonic.tripsplit.data.CurrencyCatalog
import me.preonic.tripsplit.data.Expense
import me.preonic.tripsplit.data.ExpenseCategory
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.SplitMode
import me.preonic.tripsplit.data.Trip
import me.preonic.tripsplit.data.TripMember
import me.preonic.tripsplit.ui.components.CurrencyPickerModal
import me.preonic.tripsplit.ui.components.CurrencyPillButton
import me.preonic.tripsplit.ui.components.MemberAvatar
import me.preonic.tripsplit.ui.components.categoryIcon
import me.preonic.tripsplit.ui.theme.MonoFontFamily
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditorSheet(
    trip: Trip,
    members: List<TripMember>,
    existingExpense: Expense?,
    isRefreshingFx: Boolean,
    rateLookup: (fromCurrency: String, baseCurrency: String) -> Double,
    onRefreshFx: () -> Unit,
    onSave: (
        expenseId: String?,
        title: String,
        category: ExpenseCategory,
        currency: String,
        amountCents: Long,
        fxRateToBase: Double,
        paidByMemberId: String,
        splitMode: SplitMode,
        shares: Map<String, Long>,
        rawSplits: Map<String, Double>,
        note: String,
        expenseDateMillis: Long
    ) -> Unit,
    onDelete: ((expenseId: String) -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val baseCurrency = trip.baseCurrency

    var title by remember { mutableStateOf(existingExpense?.title.orEmpty()) }
    var note by remember { mutableStateOf(existingExpense?.note.orEmpty()) }
    var category by remember { mutableStateOf(existingExpense?.categoryEnum() ?: ExpenseCategory.FOOD) }
    var currency by remember { mutableStateOf(existingExpense?.currency ?: baseCurrency) }
    var amountText by remember {
        mutableStateOf(
            existingExpense?.let { SettleWayEngine.formatCentsPlain(it.amountCents, it.currency) }.orEmpty()
        )
    }
    var fxRateText by remember {
        val initialRate = existingExpense?.fxRateToBase ?: rateLookup(currency, baseCurrency)
        mutableStateOf(SettleWayEngine.formatFxRate(initialRate))
    }
    var fxEditedManually by remember { mutableStateOf(existingExpense != null) }
    var paidByMemberId by remember {
        mutableStateOf(
            existingExpense?.paidByMemberId?.takeIf { id -> members.any { it.id == id } }
                ?: members.firstOrNull { it.selfMember }?.id
                ?: members.firstOrNull()?.id.orEmpty()
        )
    }
    var splitMode by remember { mutableStateOf(existingExpense?.splitModeEnum() ?: SplitMode.EQUAL) }
    var expenseDateMillis by remember {
        mutableLongStateOf(existingExpense?.expenseDateMillis?.takeIf { it > 0L } ?: System.currentTimeMillis())
    }

    val includedIds = remember {
        mutableStateOf(
            if (existingExpense != null && existingExpense.shares.isNotEmpty()) {
                existingExpense.shares.keys
            } else {
                members.map { it.id }.toSet()
            }
        )
    }
    val rawInputs = remember {
        mutableStateMapOf<String, String>().apply {
            val initMode = existingExpense?.splitModeEnum() ?: SplitMode.EQUAL
            members.forEach { member ->
                val saved = existingExpense?.rawSplits?.get(member.id)
                put(
                    member.id,
                    when {
                        saved != null && initMode == SplitMode.EXACT ->
                            SettleWayEngine.formatCentsPlain((saved * 100.0).toLong(), currency)
                        saved != null && initMode == SplitMode.PERCENT ->
                            String.format(Locale.US, "%.1f", saved).removeSuffix(".0")
                        saved != null && initMode == SplitMode.SHARES ->
                            if (saved % 1.0 == 0.0) saved.toInt().toString() else saved.toString()
                        initMode == SplitMode.SHARES -> "1"
                        else -> ""
                    }
                )
            }
        }
    }

    var showCurrencyPicker by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val amountCents = remember(amountText, currency) {
        SettleWayEngine.parseAmountToCents(amountText, currency) ?: 0L
    }
    val fxRate = remember(fxRateText, currency, baseCurrency) {
        if (currency.equals(baseCurrency, ignoreCase = true)) 1.0
        else fxRateText.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: rateLookup(currency, baseCurrency)
    }
    val baseAmountCents = remember(amountCents, fxRate) {
        SettleWayEngine.convertToBaseCents(amountCents, fxRate)
    }

    val memberIds = remember(members) { members.map { it.id } }
    val (computedShares, splitError) = remember(
        amountCents, currency, splitMode, memberIds, includedIds.value, rawInputs.toMap()
    ) {
        SettleWayEngine.computeExpenseShares(
            amountCents = amountCents,
            currencyCode = currency,
            splitMode = splitMode,
            memberIds = memberIds,
            includedMemberIds = includedIds.value,
            rawInputs = rawInputs.toMap()
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingExpense == null) "Log Shared Expense" else "Edit Expense",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (existingExpense != null && onDelete != null) {
                    IconButton(
                        onClick = { onDelete(existingExpense.id) },
                        modifier = Modifier.testTag("delete_expense_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete expense",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Amount + Currency Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { next ->
                        if (next.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                            amountText = next
                            formError = null
                        }
                    },
                    label = { Text("Amount") },
                    placeholder = { Text(if (CurrencyCatalog.get(currency).decimals == 0) "0" else "0.00") },
                    prefix = {
                        Text(
                            text = CurrencyCatalog.get(currency).symbol,
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expense_amount_input")
                )
                CurrencyPillButton(
                    currencyCode = currency,
                    onClick = { showCurrencyPicker = true },
                    testTag = "expense_currency_button"
                )
            }

            // Live FX Conversion Strip (shown for foreign currencies)
            if (!currency.equals(baseCurrency, ignoreCase = true)) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CurrencyExchange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Locked FX Rate → $baseCurrency",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            TextButton(
                                onClick = {
                                    fxEditedManually = false
                                    onRefreshFx()
                                    fxRateText = SettleWayEngine.formatFxRate(rateLookup(currency, baseCurrency))
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                if (isRefreshingFx) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Live")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = fxRateText,
                                onValueChange = { next ->
                                    if (next.matches(Regex("^\\d*(\\.\\d{0,8})?$"))) {
                                        fxRateText = next
                                        fxEditedManually = true
                                    }
                                },
                                prefix = { Text("1 $currency = ", style = MaterialTheme.typography.bodySmall) },
                                suffix = { Text(baseCurrency, style = MaterialTheme.typography.bodySmall) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "CONVERTED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                )
                                Text(
                                    text = SettleWayEngine.formatMoney(baseAmountCents, baseCurrency),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Title & Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(80)
                        formError = null
                    },
                    label = { Text("Description") },
                    placeholder = { Text("e.g. Trattoria dinner, Rail pass") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expense_title_input")
                )
                Surface(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = expenseDateMillis }
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val picked = Calendar.getInstance().apply {
                                    set(y, m, d, 12, 0, 0)
                                }
                                expenseDateMillis = picked.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = "Pick date", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = SettleWayEngine.formatDateLabel(expenseDateMillis).substringAfter(", "),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Category chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ExpenseCategory.entries) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        leadingIcon = {
                            Icon(
                                imageVector = categoryIcon(cat),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(cat.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Paid By Selector
            Text(
                text = "Paid by",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(members, key = { it.id }) { member ->
                    val selected = member.id == paidByMemberId
                    Surface(
                        onClick = { paidByMemberId = member.id },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberAvatar(member = member, size = 28.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (member.selfMember) "${member.name} (You)" else member.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(16.dp))

            // Unequal Split Studio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Split Method",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (splitMode == SplitMode.PERCENT || splitMode == SplitMode.EXACT) {
                    TextButton(
                        onClick = {
                            if (splitMode == SplitMode.PERCENT && members.isNotEmpty()) {
                                val pct = 100.0 / members.size
                                members.forEachIndexed { idx, m ->
                                    val v = if (idx == members.lastIndex) {
                                        100.0 - (pct * (members.size - 1))
                                    } else pct
                                    rawInputs[m.id] = String.format(Locale.US, "%.1f", v)
                                }
                            } else if (splitMode == SplitMode.EXACT && amountCents > 0L) {
                                val even = SettleWayEngine.distributeByWeights(
                                    amountCents,
                                    members.associate { it.id to 1.0 }
                                )
                                members.forEach { m ->
                                    rawInputs[m.id] = SettleWayEngine.formatCentsPlain(even[m.id] ?: 0L, currency)
                                }
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Split evenly")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))

            // Segmented mode pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SplitMode.entries.forEach { mode ->
                    val selected = splitMode == mode
                    Surface(
                        onClick = {
                            splitMode = mode
                            formError = null
                            if (mode == SplitMode.SHARES) {
                                members.forEach { m ->
                                    if (rawInputs[m.id].isNullOrBlank()) rawInputs[m.id] = "1"
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("split_mode_${mode.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Live Allocation Status Pill
            if (amountCents > 0L) {
                val isOk = splitError == null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isOk) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (isOk) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = splitError ?: "Balanced • ${SettleWayEngine.formatMoney(amountCents, currency)} assigned",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = if (isOk) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Per-member Split Rows
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach { member ->
                    val shareCents = computedShares[member.id] ?: 0L
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberAvatar(member = member, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (member.selfMember) "${member.name} (You)" else member.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = SettleWayEngine.formatMoney(shareCents, currency),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            when (splitMode) {
                                SplitMode.EQUAL -> {
                                    Checkbox(
                                        checked = member.id in includedIds.value,
                                        onCheckedChange = { checked ->
                                            includedIds.value = if (checked) {
                                                includedIds.value + member.id
                                            } else {
                                                includedIds.value - member.id
                                            }
                                        },
                                        modifier = Modifier.testTag("split_check_${member.id}")
                                    )
                                }

                                SplitMode.EXACT -> {
                                    OutlinedTextField(
                                        value = rawInputs[member.id].orEmpty(),
                                        onValueChange = { next ->
                                            if (next.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                                rawInputs[member.id] = next
                                            }
                                        },
                                        prefix = {
                                            Text(
                                                CurrencyCatalog.get(currency).symbol.trim(),
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                                            )
                                        },
                                        placeholder = { Text("0") },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            textAlign = TextAlign.End
                                        ),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .width(124.dp)
                                            .testTag("exact_input_${member.id}")
                                    )
                                }

                                SplitMode.PERCENT -> {
                                    OutlinedTextField(
                                        value = rawInputs[member.id].orEmpty(),
                                        onValueChange = { next ->
                                            if (next.matches(Regex("^\\d*(\\.\\d{0,1})?$"))) {
                                                rawInputs[member.id] = next
                                            }
                                        },
                                        suffix = {
                                            Text(
                                                "%",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                                            )
                                        },
                                        placeholder = { Text("0") },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            textAlign = TextAlign.End
                                        ),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .width(110.dp)
                                            .testTag("percent_input_${member.id}")
                                    )
                                }

                                SplitMode.SHARES -> {
                                    val currentVal = rawInputs[member.id]?.toDoubleOrNull()?.toInt() ?: 0
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                rawInputs[member.id] = (currentVal - 1).coerceAtLeast(0).toString()
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Remove,
                                                contentDescription = "Decrease shares for ${member.name}",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = "${currentVal}x",
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                            modifier = Modifier.width(34.dp),
                                            textAlign = TextAlign.Center
                                        )
                                        IconButton(
                                            onClick = {
                                                rawInputs[member.id] = (currentVal + 1).coerceAtMost(20).toString()
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Add,
                                                contentDescription = "Increase shares for ${member.name}",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(240) },
                label = { Text("Note (optional)") },
                placeholder = { Text("Receipt ref, wine ordered, tip details...") },
                singleLine = false,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (formError != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = formError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isEmpty()) {
                        formError = "Enter a short description for this expense."
                        return@Button
                    }
                    if (amountCents <= 0L) {
                        formError = "Enter an amount greater than 0."
                        return@Button
                    }
                    if (splitError != null || computedShares.isEmpty()) {
                        formError = splitError ?: "Fix the split allocation before saving."
                        return@Button
                    }
                    if (paidByMemberId.isBlank()) {
                        formError = "Choose who paid for this expense."
                        return@Button
                    }
                    val rawMap = mutableMapOf<String, Double>()
                    if (splitMode != SplitMode.EQUAL) {
                        members.forEach { m ->
                            val parsed = rawInputs[m.id]?.replace(",", ".")?.toDoubleOrNull()
                            if (parsed != null && parsed > 0.0) {
                                rawMap[m.id] = parsed
                            }
                        }
                    }
                    onSave(
                        existingExpense?.id,
                        cleanTitle,
                        category,
                        currency,
                        amountCents,
                        if (currency.equals(baseCurrency, ignoreCase = true)) 1.0 else fxRate,
                        paidByMemberId,
                        splitMode,
                        computedShares,
                        rawMap,
                        note.trim(),
                        expenseDateMillis
                    )
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_expense_button")
            ) {
                Text(
                    text = if (existingExpense == null) "Save Expense" else "Update Expense",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currency,
            onSelect = { selected ->
                currency = selected.code
                if (!fxEditedManually || selected.code.equals(baseCurrency, ignoreCase = true)) {
                    fxRateText = SettleWayEngine.formatFxRate(rateLookup(selected.code, baseCurrency))
                }
            },
            onDismiss = { showCurrencyPicker = false }
        )
    }
}
