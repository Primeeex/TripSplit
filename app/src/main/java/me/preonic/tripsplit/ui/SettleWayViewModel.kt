package me.preonic.tripsplit.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import me.preonic.tripsplit.data.Expense
import me.preonic.tripsplit.data.ExpenseCategory
import me.preonic.tripsplit.data.FxQuoteResult
import me.preonic.tripsplit.data.FxRateService
import me.preonic.tripsplit.data.MemberBalance
import me.preonic.tripsplit.data.SettleWayEngine
import me.preonic.tripsplit.data.SettleWayRepository
import me.preonic.tripsplit.data.Settlement
import me.preonic.tripsplit.data.SplitMode
import me.preonic.tripsplit.data.SuggestedTransfer
import me.preonic.tripsplit.data.Trip
import me.preonic.tripsplit.data.TripMember
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ActiveTripSnapshot(
    val trip: Trip,
    val members: List<TripMember>,
    val expenses: List<Expense>,
    val settlements: List<Settlement>,
    val balances: List<MemberBalance>,
    val transfers: List<SuggestedTransfer>,
    val totalBaseCents: Long,
    val totalSettledBaseCents: Long,
    val currenciesUsed: List<String>
)

@OptIn(ExperimentalCoroutinesApi::class)
class SettleWayViewModel(
    private val repository: SettleWayRepository,
    private val fxRateService: FxRateService,
    val currentUserId: String,
    val userDisplayName: String,
    val userEmail: String
) : ViewModel() {

    private val _selectedTripId = MutableStateFlow<String?>(null)
    val selectedTripId: StateFlow<String?> = _selectedTripId.asStateFlow()

    private val _fxQuotes = MutableStateFlow<FxQuoteResult?>(null)
    val fxQuotes: StateFlow<FxQuoteResult?> = _fxQuotes.asStateFlow()

    private val _isRefreshingFx = MutableStateFlow(false)
    val isRefreshingFx: StateFlow<Boolean> = _isRefreshingFx.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val tripsState: StateFlow<UiState<List<Trip>>> = repository.observeTrips(currentUserId)
        .map<List<Trip>, UiState<List<Trip>>> { trips ->
            if (_selectedTripId.value == null && trips.isNotEmpty()) {
                _selectedTripId.value = trips.first().id
            } else if (_selectedTripId.value != null && trips.none { it.id == _selectedTripId.value }) {
                _selectedTripId.value = trips.firstOrNull()?.id
            }
            UiState.Success(trips)
        }
        .catch { error ->
            val firestoreError = unwrapFirestoreError(error)
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing trips", root)
            emit(UiState.Error(root.message ?: "Unable to load trips"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val selectedTrip: StateFlow<Trip?> = combine(tripsState, _selectedTripId) { state, id ->
        val trips = (state as? UiState.Success)?.data ?: return@combine null
        trips.firstOrNull { it.id == id } ?: trips.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val activeTripState: StateFlow<UiState<ActiveTripSnapshot?>> = selectedTrip
        .flatMapLatest { trip ->
            if (trip == null || trip.id.isBlank()) {
                flowOf<UiState<ActiveTripSnapshot?>>(UiState.Success(null))
            } else {
                refreshFxForBase(trip.baseCurrency, force = false)
                combine<List<TripMember>, List<Expense>, List<Settlement>, UiState<ActiveTripSnapshot?>>(
                    repository.observeMembers(currentUserId, trip.id),
                    repository.observeExpenses(currentUserId, trip.id),
                    repository.observeSettlements(currentUserId, trip.id)
                ) { members, expenses, settlements ->
                    val balances = SettleWayEngine.computeBalances(members, expenses, settlements)
                    val transfers = SettleWayEngine.computeSettlementPlan(balances)
                    val totalBase = expenses.sumOf { it.baseAmountCents }
                    val totalSettled = settlements.sumOf { it.baseAmountCents }
                    val currencies = expenses.map { it.currency }.distinct()
                    UiState.Success(
                        ActiveTripSnapshot(
                            trip = trip,
                            members = members,
                            expenses = expenses,
                            settlements = settlements,
                            balances = balances,
                            transfers = transfers,
                            totalBaseCents = totalBase,
                            totalSettledBaseCents = totalSettled,
                            currenciesUsed = currencies
                        )
                    )
                }.catch { error ->
                    val firestoreError = unwrapFirestoreError(error)
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    Log.w(TAG, "Error observing active trip", root)
                    emit(UiState.Error(root.message ?: "Unable to load trip ledger"))
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private var lastLoadedFxBase: String? = null

    fun selectTrip(tripId: String) {
        _selectedTripId.value = tripId
    }

    fun refreshFxForBase(baseCurrency: String, force: Boolean = true) {
        val normalized = baseCurrency.uppercase()
        if (!force && lastLoadedFxBase == normalized && _fxQuotes.value != null) return
        lastLoadedFxBase = normalized
        viewModelScope.launch {
            _isRefreshingFx.value = true
            try {
                val quotes = fxRateService.fetchRatesForBase(normalized, forceRefresh = force)
                _fxQuotes.value = quotes
                if (force) {
                    val msg = if (quotes.isLive) {
                        "Updated live $normalized rates"
                    } else {
                        "Using offline reference rates"
                    }
                    _snackbarEvents.tryEmit(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isRefreshingFx.value = false
            }
        }
    }

    fun rateToBase(fromCurrency: String, baseCurrency: String): Double {
        return fxRateService.rateToBase(fromCurrency, baseCurrency, _fxQuotes.value)
    }

    fun createTrip(
        name: String,
        baseCurrency: String,
        coverKey: String,
        dateLabel: String,
        companionNames: List<String>,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.createTripWithMembers(
                name = name,
                baseCurrency = baseCurrency,
                coverKey = coverKey,
                dateLabel = dateLabel,
                memberNames = companionNames,
                selfDisplayName = userDisplayName.ifBlank { "You" }
            )
            result.onSuccess { tripId ->
                _selectedTripId.value = tripId
                _snackbarEvents.tryEmit("Created \"$name\"")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not create trip")
            }
        }
    }

    fun updateTrip(
        tripId: String,
        name: String,
        baseCurrency: String,
        coverKey: String,
        dateLabel: String,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.updateTrip(tripId, name, baseCurrency, coverKey, dateLabel)
            result.onSuccess {
                refreshFxForBase(baseCurrency, force = false)
                _snackbarEvents.tryEmit("Trip updated")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not update trip")
            }
        }
    }

    fun deleteTrip(tripId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteTrip(tripId)
            result.onSuccess {
                _selectedTripId.value = null
                _snackbarEvents.tryEmit("Trip deleted")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not delete trip")
            }
        }
    }

    fun addMember(tripId: String, name: String, colorHex: String) {
        viewModelScope.launch {
            val result = repository.addMember(tripId, name, colorHex)
            result.onSuccess {
                _snackbarEvents.tryEmit("Added $name")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not add traveler")
            }
        }
    }

    fun updateMember(tripId: String, memberId: String, name: String, colorHex: String) {
        viewModelScope.launch {
            val result = repository.updateMember(tripId, memberId, name, colorHex)
            result.onSuccess {
                _snackbarEvents.tryEmit("Updated $name")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not update traveler")
            }
        }
    }

    fun deleteMember(tripId: String, member: TripMember) {
        viewModelScope.launch {
            val result = repository.deleteMember(tripId, member.id)
            result.onSuccess {
                _snackbarEvents.tryEmit("Removed ${member.name}")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not remove traveler")
            }
        }
    }

    fun saveExpense(
        tripId: String,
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
        expenseDateMillis: Long,
        onDone: () -> Unit
    ) {
        val baseAmountCents = SettleWayEngine.convertToBaseCents(amountCents, fxRateToBase)
        val baseShares = SettleWayEngine.convertSharesToBase(baseAmountCents, shares)
        viewModelScope.launch {
            val result = repository.saveExpense(
                tripId = tripId,
                expenseId = expenseId,
                title = title,
                category = category,
                currency = currency,
                amountCents = amountCents,
                fxRateToBase = fxRateToBase,
                baseAmountCents = baseAmountCents,
                paidByMemberId = paidByMemberId,
                splitMode = splitMode,
                shares = shares,
                baseShares = baseShares,
                rawSplits = rawSplits,
                note = note,
                expenseDateMillis = expenseDateMillis
            )
            result.onSuccess {
                _snackbarEvents.tryEmit(if (expenseId == null) "Expense added" else "Expense updated")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not save expense")
            }
        }
    }

    fun deleteExpense(tripId: String, expenseId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteExpense(tripId, expenseId)
            result.onSuccess {
                _snackbarEvents.tryEmit("Expense deleted")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not delete expense")
            }
        }
    }

    fun recordSettlement(
        tripId: String,
        fromMemberId: String,
        toMemberId: String,
        currency: String,
        amountCents: Long,
        fxRateToBase: Double,
        note: String,
        onDone: () -> Unit
    ) {
        val baseAmountCents = SettleWayEngine.convertToBaseCents(amountCents, fxRateToBase)
        viewModelScope.launch {
            val result = repository.recordSettlement(
                tripId = tripId,
                fromMemberId = fromMemberId,
                toMemberId = toMemberId,
                currency = currency,
                amountCents = amountCents,
                fxRateToBase = fxRateToBase,
                baseAmountCents = baseAmountCents,
                note = note,
                settledDateMillis = System.currentTimeMillis()
            )
            result.onSuccess {
                _snackbarEvents.tryEmit("Settlement recorded")
                onDone()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not record settlement")
            }
        }
    }

    fun deleteSettlement(tripId: String, settlementId: String) {
        viewModelScope.launch {
            val result = repository.deleteSettlement(tripId, settlementId)
            result.onSuccess {
                _snackbarEvents.tryEmit("Settlement removed")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not remove settlement")
            }
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private companion object {
        const val TAG = "SettleWayVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
