package me.preonic.tripsplit.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.preonic.tripsplit.data.CurrencyCatalog
import me.preonic.tripsplit.data.FxQuoteResult
import me.preonic.tripsplit.data.MemberColorPalette
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.TripMember
import me.preonic.tripsplit.ui.ActiveTripSnapshot
import me.preonic.tripsplit.ui.components.CurrencyPickerModal
import me.preonic.tripsplit.ui.components.CurrencyPillButton
import me.preonic.tripsplit.ui.components.MemberAvatar
import me.preonic.tripsplit.ui.components.parseMemberColor
import me.preonic.tripsplit.ui.theme.MonoFontFamily

@Composable
fun GroupScreen(
    snapshot: ActiveTripSnapshot,
    fxQuotes: FxQuoteResult?,
    isRefreshingFx: Boolean,
    userDisplayName: String,
    userEmail: String,
    onAddMember: (name: String, colorHex: String) -> Unit,
    onUpdateMember: (memberId: String, name: String, colorHex: String) -> Unit,
    onDeleteMember: (TripMember) -> Unit,
    onUpdateTrip: (name: String, baseCurrency: String, coverKey: String, dateLabel: String) -> Unit,
    onDeleteTrip: () -> Unit,
    onRefreshFx: () -> Unit,
    onSwitchTripClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trip = snapshot.trip
    val referencedMemberIds = remember(snapshot.expenses, snapshot.settlements) {
        buildSet {
            snapshot.expenses.forEach { e ->
                add(e.paidByMemberId)
                addAll(e.shares.keys)
            }
            snapshot.settlements.forEach { s ->
                add(s.fromMemberId)
                add(s.toMemberId)
            }
        }
    }

    var showAddMemberDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<TripMember?>(null) }
    var showTripSettingsDialog by remember { mutableStateOf(false) }
    var showDeleteTripConfirm by remember { mutableStateOf(false) }
    var showFxPicker by remember { mutableStateOf(false) }
    var previewCurrency by remember {
        mutableStateOf(if (trip.baseCurrency == "EUR") "USD" else "EUR")
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "group_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Group & Settings",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = trip.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onSwitchTripClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trips")
                }
            }
        }

        // Travelers Section
        item(key = "members_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Travelers (${snapshot.members.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Button(
                    onClick = { showAddMemberDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("add_traveler_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        items(snapshot.members, key = { it.id }) { member ->
            val inUse = member.id in referencedMemberIds
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MemberAvatar(member = member, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (member.selfMember) "${member.name} (You)" else member.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (inUse) "Linked to trip expenses" else "No expenses yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { editingMember = member }) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit ${member.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (!member.selfMember && !inUse) {
                        IconButton(onClick = { onDeleteMember(member) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove ${member.name}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Live FX Reference Card
        item(key = "fx_card") {
            val base = trip.baseCurrency
            val unitsOfPreviewPerBase = fxQuotes?.unitsPerBase?.get(previewCurrency)
                ?: CurrencyCatalog.fallbackRate(base, previewCurrency)
            val isLive = fxQuotes?.isLive == true

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CurrencyExchange,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Exchange Rates",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isLive) {
                                        "Live • ${fxQuotes?.asOfDate ?: "Updated"}"
                                    } else {
                                        "Offline reference rates"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isLive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefreshFx,
                            enabled = !isRefreshingFx,
                            modifier = Modifier.testTag("refresh_fx_button")
                        ) {
                            if (isRefreshingFx) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh live FX rates")
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "1 $base = ${SettleWayEngine.formatFxRate(unitsOfPreviewPerBase)} $previewCurrency",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        CurrencyPillButton(
                            currencyCode = previewCurrency,
                            onClick = { showFxPicker = true },
                            testTag = "fx_preview_currency_button"
                        )
                    }
                }
            }
        }

        // Trip Settings Card
        item(key = "trip_settings") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Trip Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Base currency: ${CurrencyCatalog.get(trip.baseCurrency).flag} ${trip.baseCurrency}  •  Cover: ${if (trip.coverKey == "city") "City Lights" else "Coastal"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { showTripSettingsDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Trip")
                        }
                        OutlinedButton(
                            onClick = { showDeleteTripConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }

        // Signed-in Account Card
        item(key = "account_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = "Google account",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName.ifBlank { "Google Account" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (userEmail.isNotBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = onSignOutClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Sign out")
                    }
                }
            }
        }

        item(key = "group_bottom_space") {
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAddMemberDialog) {
        MemberEditorDialog(
            title = "Add Traveler",
            initialName = "",
            initialColorHex = MemberColorPalette[snapshot.members.size % MemberColorPalette.size],
            onSave = { name, color ->
                onAddMember(name, color)
                showAddMemberDialog = false
            },
            onDismiss = { showAddMemberDialog = false }
        )
    }

    editingMember?.let { member ->
        MemberEditorDialog(
            title = "Edit Traveler",
            initialName = member.name,
            initialColorHex = member.colorHex,
            onSave = { name, color ->
                onUpdateMember(member.id, name, color)
                editingMember = null
            },
            onDismiss = { editingMember = null }
        )
    }

    if (showTripSettingsDialog) {
        EditTripDialog(
            initialName = trip.name,
            initialDate = trip.dateLabel,
            initialCurrency = trip.baseCurrency,
            initialCover = trip.coverKey,
            onSave = { name, curr, cover, date ->
                onUpdateTrip(name, curr, cover, date)
                showTripSettingsDialog = false
            },
            onDismiss = { showTripSettingsDialog = false }
        )
    }

    if (showDeleteTripConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteTripConfirm = false },
            title = { Text("Delete \"${trip.name}\"?") },
            text = { Text("All expenses, travelers, and settlement records for this trip will be permanently removed.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteTripConfirm = false
                        onDeleteTrip()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete Trip")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteTripConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showFxPicker) {
        CurrencyPickerModal(
            selectedCode = previewCurrency,
            onSelect = { previewCurrency = it.code },
            onDismiss = { showFxPicker = false }
        )
    }
}

@Composable
private fun MemberEditorDialog(
    title: String,
    initialName: String,
    initialColorHex: String,
    onSave: (name: String, colorHex: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var colorHex by remember { mutableStateOf(initialColorHex) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(40)
                        errorText = null
                    },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Maya Chen") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Avatar color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MemberColorPalette.take(6).forEach { hex ->
                        val selected = hex.equals(colorHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(parseMemberColor(hex, MaterialTheme.colorScheme.primary))
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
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
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        errorText = "Enter a name."
                        return@Button
                    }
                    onSave(trimmed, colorHex)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditTripDialog(
    initialName: String,
    initialDate: String,
    initialCurrency: String,
    initialCover: String,
    onSave: (name: String, baseCurrency: String, coverKey: String, dateLabel: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var dateLabel by remember { mutableStateOf(initialDate) }
    var currency by remember { mutableStateOf(initialCurrency) }
    var coverKey by remember { mutableStateOf(initialCover) }
    var showCurrencyPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Trip name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dateLabel,
                    onValueChange = { dateLabel = it.take(40) },
                    label = { Text("Dates (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Base currency", style = MaterialTheme.typography.bodyMedium)
                    CurrencyPillButton(
                        currencyCode = currency,
                        onClick = { showCurrencyPicker = true }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { coverKey = "coast" },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (coverKey == "coast") "✓ Coastal" else "Coastal")
                    }
                    OutlinedButton(
                        onClick = { coverKey = "city" },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (coverKey == "city") "✓ City" else "City")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(trimmed, currency, coverKey, dateLabel.trim())
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currency,
            onSelect = { currency = it.code },
            onDismiss = { showCurrencyPicker = false }
        )
    }
}
