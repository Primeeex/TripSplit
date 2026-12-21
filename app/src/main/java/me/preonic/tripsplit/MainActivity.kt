package me.preonic.tripsplit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import me.preonic.tripsplit.data.Expense
import me.preonic.tripsplit.data.FxRateService
import me.preonic.tripsplit.data.SettleWayRepository
import me.preonic.tripsplit.ui.AuthScreen
import me.preonic.tripsplit.ui.SettleWayViewModel
import me.preonic.tripsplit.ui.UiState
import me.preonic.tripsplit.ui.components.IllustratedEmptyCard
import me.preonic.tripsplit.ui.screens.CreateTripSheet
import me.preonic.tripsplit.ui.screens.ExpenseEditorSheet
import me.preonic.tripsplit.ui.screens.GroupScreen
import me.preonic.tripsplit.ui.screens.LedgerScreen
import me.preonic.tripsplit.ui.screens.SettleUpScreen
import me.preonic.tripsplit.ui.screens.TripsSwitcherSheet
import me.preonic.tripsplit.ui.signOutUser
import me.preonic.tripsplit.ui.theme.SettleWayTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettleWayTheme {
                AppContent()
            }
        }
    }
}

private enum class SettleWayTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    LEDGER("Ledger", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_ledger"),
    SETTLE("Settle Up", Icons.Rounded.Balance, Icons.Outlined.Balance, "nav_settle"),
    GROUP("Group", Icons.Rounded.Groups, Icons.Outlined.Groups, "nav_group")
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        val displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "You"
        val email = user.email.orEmpty()
        key(uid) {
            val viewModel: SettleWayViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        SettleWayViewModel(
                            repository = SettleWayRepository(db),
                            fxRateService = FxRateService(),
                            currentUserId = uid,
                            userDisplayName = displayName,
                            userEmail = email
                        )
                    }
                }
            )
            SettleWayHomeShell(viewModel = viewModel)
        }
    }
}

@Composable
private fun SettleWayHomeShell(viewModel: SettleWayViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val tripsState by viewModel.tripsState.collectAsStateWithLifecycle()
    val activeTripState by viewModel.activeTripState.collectAsStateWithLifecycle()
    val fxQuotes by viewModel.fxQuotes.collectAsStateWithLifecycle()
    val isRefreshingFx by viewModel.isRefreshingFx.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(SettleWayTab.LEDGER) }
    var showCreateTrip by remember { mutableStateOf(false) }
    var showTripSwitcher by remember { mutableStateOf(false) }
    var showExpenseEditor by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back press from secondary tabs returns to Ledger
    BackHandler(enabled = currentTab != SettleWayTab.LEDGER) {
        currentTab = SettleWayTab.LEDGER
    }

    val allTrips = (tripsState as? UiState.Success)?.data.orEmpty()
    val activeSnapshot = (activeTripState as? UiState.Success)?.data

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (activeSnapshot != null && currentTab == SettleWayTab.LEDGER) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingExpense = null
                            showExpenseEditor = true
                        },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Add Expense") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_expense_fab")
                    )
                }
            },
            bottomBar = {
                if (!isWide && activeSnapshot != null) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        SettleWayTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide && activeSnapshot != null) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Spacer(Modifier.height(16.dp))
                        SettleWayTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when {
                        tripsState is UiState.Loading || activeTripState is UiState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        tripsState is UiState.Error -> {
                            ErrorBannerState(
                                message = (tripsState as UiState.Error).message,
                                onSignOut = { signOutUser(credentialManager, scope) }
                            )
                        }

                        activeSnapshot == null -> {
                            // First-time / zero-trips warm onboarding state
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 540.dp)
                                    .padding(20.dp)
                                    .navigationBarsPadding(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IllustratedEmptyCard(
                                    imageRes = R.drawable.img_trip_coast,
                                    imageDescription = "Coastal trip cover art",
                                    title = "Start your first trip",
                                    subtitle = "Create a shared travel ledger, invite your companions, and split multi-currency bills without hassle.",
                                    action = {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Button(
                                                onClick = { showCreateTrip = true },
                                                shape = RoundedCornerShape(16.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(52.dp)
                                                    .testTag("first_create_trip_button")
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Create Trip")
                                            }
                                            TextButton(
                                                onClick = { signOutUser(credentialManager, scope) }
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.Logout,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Sign out (${viewModel.userDisplayName})")
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        else -> {
                            val contentModifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 720.dp)
                            when (currentTab) {
                                SettleWayTab.LEDGER -> {
                                    LedgerScreen(
                                        snapshot = activeSnapshot,
                                        allTripsCount = allTrips.size,
                                        onSwitchTripClick = { showTripSwitcher = true },
                                        onAddExpenseClick = {
                                            editingExpense = null
                                            showExpenseEditor = true
                                        },
                                        onEditExpenseClick = { exp ->
                                            editingExpense = exp
                                            showExpenseEditor = true
                                        },
                                        onOpenSettleClick = { currentTab = SettleWayTab.SETTLE },
                                        modifier = contentModifier
                                    )
                                }

                                SettleWayTab.SETTLE -> {
                                    SettleUpScreen(
                                        snapshot = activeSnapshot,
                                        rateLookup = { from, base -> viewModel.rateToBase(from, base) },
                                        onRecordSettlement = { fromId, toId, currency, amountCents, fxRate, note ->
                                            viewModel.recordSettlement(
                                                tripId = activeSnapshot.trip.id,
                                                fromMemberId = fromId,
                                                toMemberId = toId,
                                                currency = currency,
                                                amountCents = amountCents,
                                                fxRateToBase = fxRate,
                                                note = note,
                                                onDone = {}
                                            )
                                        },
                                        onDeleteSettlement = { settlementId ->
                                            viewModel.deleteSettlement(activeSnapshot.trip.id, settlementId)
                                        },
                                        modifier = contentModifier
                                    )
                                }

                                SettleWayTab.GROUP -> {
                                    GroupScreen(
                                        snapshot = activeSnapshot,
                                        fxQuotes = fxQuotes,
                                        isRefreshingFx = isRefreshingFx,
                                        userDisplayName = viewModel.userDisplayName,
                                        userEmail = viewModel.userEmail,
                                        onAddMember = { name, color ->
                                            viewModel.addMember(activeSnapshot.trip.id, name, color)
                                        },
                                        onUpdateMember = { memberId, name, color ->
                                            viewModel.updateMember(activeSnapshot.trip.id, memberId, name, color)
                                        },
                                        onDeleteMember = { member ->
                                            viewModel.deleteMember(activeSnapshot.trip.id, member)
                                        },
                                        onUpdateTrip = { name, baseCurr, cover, date ->
                                            viewModel.updateTrip(activeSnapshot.trip.id, name, baseCurr, cover, date)
                                        },
                                        onDeleteTrip = {
                                            viewModel.deleteTrip(activeSnapshot.trip.id) {
                                                currentTab = SettleWayTab.LEDGER
                                            }
                                        },
                                        onRefreshFx = {
                                            viewModel.refreshFxForBase(activeSnapshot.trip.baseCurrency, force = true)
                                        },
                                        onSwitchTripClick = { showTripSwitcher = true },
                                        onSignOutClick = { signOutUser(credentialManager, scope) },
                                        modifier = contentModifier
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTripSwitcher) {
        TripsSwitcherSheet(
            trips = allTrips,
            activeTripId = activeSnapshot?.trip?.id,
            onSelectTrip = { id -> viewModel.selectTrip(id) },
            onCreateTripClick = { showCreateTrip = true },
            onDismiss = { showTripSwitcher = false }
        )
    }

    if (showCreateTrip) {
        CreateTripSheet(
            userDisplayName = viewModel.userDisplayName,
            onCreate = { name, baseCurrency, coverKey, dateLabel, companions ->
                viewModel.createTrip(
                    name = name,
                    baseCurrency = baseCurrency,
                    coverKey = coverKey,
                    dateLabel = dateLabel,
                    companionNames = companions,
                    onDone = {
                        showCreateTrip = false
                        currentTab = SettleWayTab.LEDGER
                    }
                )
            },
            onDismiss = { showCreateTrip = false }
        )
    }

    if (showExpenseEditor && activeSnapshot != null) {
        ExpenseEditorSheet(
            trip = activeSnapshot.trip,
            members = activeSnapshot.members,
            existingExpense = editingExpense,
            isRefreshingFx = isRefreshingFx,
            rateLookup = { from, base -> viewModel.rateToBase(from, base) },
            onRefreshFx = { viewModel.refreshFxForBase(activeSnapshot.trip.baseCurrency, force = true) },
            onSave = { expId, title, category, currency, amountCents, fxRate, paidBy, splitMode, shares, rawSplits, note, dateMillis ->
                viewModel.saveExpense(
                    tripId = activeSnapshot.trip.id,
                    expenseId = expId,
                    title = title,
                    category = category,
                    currency = currency,
                    amountCents = amountCents,
                    fxRateToBase = fxRate,
                    paidByMemberId = paidBy,
                    splitMode = splitMode,
                    shares = shares,
                    rawSplits = rawSplits,
                    note = note,
                    expenseDateMillis = dateMillis,
                    onDone = {
                        showExpenseEditor = false
                        editingExpense = null
                    }
                )
            },
            onDelete = { expenseId ->
                viewModel.deleteExpense(activeSnapshot.trip.id, expenseId) {
                    showExpenseEditor = false
                    editingExpense = null
                }
            },
            onDismiss = {
                showExpenseEditor = false
                editingExpense = null
            }
        )
    }
}

@Composable
private fun ErrorBannerState(
    message: String,
    onSignOut: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier
            .padding(24.dp)
            .widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Could not load your ledger",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            TextButton(onClick = onSignOut) {
                Text("Sign out and try again")
            }
        }
    }
}
