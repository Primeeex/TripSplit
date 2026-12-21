package me.preonic.tripsplit.data

import android.content.Context
import me.preonic.tripsplit.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SettleWayRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing trips.")
    }

    private fun tripsCollection(uid: String) =
        db.collection("users").document(uid).collection("trips")

    private fun membersCollection(uid: String, tripId: String) =
        tripsCollection(uid).document(tripId).collection("members")

    private fun expensesCollection(uid: String, tripId: String) =
        tripsCollection(uid).document(tripId).collection("expenses")

    private fun settlementsCollection(uid: String, tripId: String) =
        tripsCollection(uid).document(tripId).collection("settlements")

    fun observeTrips(userId: String): Flow<List<Trip>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/trips"
        emitAll(
            tripsCollection(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Trip::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMembers(userId: String, tripId: String): Flow<List<TripMember>> = flow {
        require(userId.isNotBlank() && tripId.isNotBlank())
        val path = "users/$userId/trips/$tripId/members"
        emitAll(
            membersCollection(userId, tripId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(TripMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<TripMember> { it.selfMember }
                                .thenBy { it.createdAt?.toDate()?.time ?: 0L }
                        )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeExpenses(userId: String, tripId: String): Flow<List<Expense>> = flow {
        require(userId.isNotBlank() && tripId.isNotBlank())
        val path = "users/$userId/trips/$tripId/expenses"
        emitAll(
            expensesCollection(userId, tripId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Expense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<Expense> { it.expenseDateMillis }
                                .thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
                        )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeSettlements(userId: String, tripId: String): Flow<List<Settlement>> = flow {
        require(userId.isNotBlank() && tripId.isNotBlank())
        val path = "users/$userId/trips/$tripId/settlements"
        emitAll(
            settlementsCollection(userId, tripId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Settlement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<Settlement> { it.settledDateMillis }
                                .thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
                        )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun createTripWithMembers(
        name: String,
        baseCurrency: String,
        coverKey: String,
        dateLabel: String,
        memberNames: List<String>,
        selfDisplayName: String
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Trip name is required." }
            val cleanCurrency = baseCurrency.uppercase().take(3)
            val cleanCover = if (coverKey == "city") "city" else "coast"
            val cleanDate = dateLabel.trim().take(40)

            val tripRef = tripsCollection(uid).document()
            docPath = tripRef.path
            val tripPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "name" to cleanName,
                "baseCurrency" to cleanCurrency,
                "coverKey" to cleanCover,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanDate.isNotEmpty()) {
                tripPayload["dateLabel"] = cleanDate
            }
            tripRef.set(tripPayload).await()

            val orderedNames = mutableListOf<Pair<String, Boolean>>()
            val selfName = selfDisplayName.trim().ifBlank { "You" }.take(40)
            orderedNames.add(selfName to true)
            for (raw in memberNames) {
                val trimmed = raw.trim().take(40)
                if (trimmed.isNotEmpty() && !trimmed.equals(selfName, ignoreCase = true)) {
                    orderedNames.add(trimmed to false)
                }
            }

            orderedNames.forEachIndexed { index, (memberName, isSelf) ->
                val memberRef = membersCollection(uid, tripRef.id).document()
                val memberPayload = mapOf<String, Any>(
                    "userId" to uid,
                    "tripId" to tripRef.id,
                    "name" to memberName,
                    "initials" to SettleWayEngine.initialsFor(memberName),
                    "colorHex" to MemberColorPalette[index % MemberColorPalette.size],
                    "selfMember" to isSelf,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                memberRef.set(memberPayload).await()
            }
            Result.success(tripRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTrip(
        tripId: String,
        name: String,
        baseCurrency: String,
        coverKey: String,
        dateLabel: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId"
        return try {
            val uid = requireUserId()
            require(tripId.isNotBlank())
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Trip name is required." }
            val cleanCover = if (coverKey == "city") "city" else "coast"
            val docRef = tripsCollection(uid).document(tripId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "baseCurrency" to baseCurrency.uppercase().take(3),
                    "coverKey" to cleanCover,
                    "dateLabel" to dateLabel.trim().take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTrip(tripId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId"
        return try {
            val uid = requireUserId()
            require(tripId.isNotBlank())
            val tripRef = tripsCollection(uid).document(tripId)
            docPath = tripRef.path

            // Delete subcollections first so no orphaned documents remain
            for (sub in listOf("expenses", "settlements", "members")) {
                val snap = tripRef.collection(sub).get().await()
                for (doc in snap.documents) {
                    doc.reference.delete().await()
                }
            }
            tripRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addMember(tripId: String, name: String, colorHex: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/members"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(40)
            require(cleanName.isNotEmpty()) { "Traveler name is required." }
            val memberRef = membersCollection(uid, tripId).document()
            docPath = memberRef.path
            memberRef.set(
                mapOf(
                    "userId" to uid,
                    "tripId" to tripId,
                    "name" to cleanName,
                    "initials" to SettleWayEngine.initialsFor(cleanName),
                    "colorHex" to colorHex,
                    "selfMember" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMember(tripId: String, memberId: String, name: String, colorHex: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/members/$memberId"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(40)
            require(cleanName.isNotEmpty()) { "Traveler name is required." }
            val ref = membersCollection(uid, tripId).document(memberId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "initials" to SettleWayEngine.initialsFor(cleanName),
                    "colorHex" to colorHex,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMember(tripId: String, memberId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/members/$memberId"
        return try {
            val uid = requireUserId()
            val ref = membersCollection(uid, tripId).document(memberId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveExpense(
        tripId: String,
        expenseId: String?,
        title: String,
        category: ExpenseCategory,
        currency: String,
        amountCents: Long,
        fxRateToBase: Double,
        baseAmountCents: Long,
        paidByMemberId: String,
        splitMode: SplitMode,
        shares: Map<String, Long>,
        baseShares: Map<String, Long>,
        rawSplits: Map<String, Double>,
        note: String,
        expenseDateMillis: Long
    ): Result<Unit> {
        val isCreate = expenseId.isNullOrBlank()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/expenses"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Expense title is required." }
            require(amountCents > 0L) { "Amount must be greater than zero." }
            require(fxRateToBase > 0.0) { "Exchange rate must be positive." }
            require(shares.isNotEmpty() && baseShares.isNotEmpty()) { "Select at least one person to split with." }
            val cleanNote = note.trim().take(240)
            val cleanDate = if (expenseDateMillis > 0L) expenseDateMillis else System.currentTimeMillis()

            val col = expensesCollection(uid, tripId)
            val ref = if (isCreate) col.document() else col.document(expenseId!!)
            docPath = ref.path

            val fields = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "category" to category.name,
                "currency" to currency.uppercase().take(3),
                "amountCents" to amountCents,
                "fxRateToBase" to fxRateToBase,
                "baseAmountCents" to baseAmountCents,
                "paidByMemberId" to paidByMemberId,
                "splitMode" to splitMode.name,
                "shares" to shares,
                "baseShares" to baseShares,
                "rawSplits" to rawSplits,
                "note" to cleanNote,
                "expenseDateMillis" to cleanDate,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isCreate) {
                fields["userId"] = uid
                fields["tripId"] = tripId
                fields["createdAt"] = FieldValue.serverTimestamp()
                if (cleanNote.isEmpty()) fields.remove("note")
                ref.set(fields).await()
            } else {
                ref.update(fields).await()
            }

            // Touch trip updatedAt so it sorts to the top
            tripsCollection(uid).document(tripId)
                .update("updatedAt", FieldValue.serverTimestamp())
                .await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isCreate) OperationType.CREATE else OperationType.UPDATE,
                docPath
            )
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(tripId: String, expenseId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            val ref = expensesCollection(uid, tripId).document(expenseId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordSettlement(
        tripId: String,
        fromMemberId: String,
        toMemberId: String,
        currency: String,
        amountCents: Long,
        fxRateToBase: Double,
        baseAmountCents: Long,
        note: String,
        settledDateMillis: Long
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/settlements"
        return try {
            val uid = requireUserId()
            require(fromMemberId != toMemberId) { "Payer and recipient must be different people." }
            require(amountCents > 0L && baseAmountCents > 0L) { "Settlement amount must be greater than zero." }
            val cleanNote = note.trim().take(200)
            val ref = settlementsCollection(uid, tripId).document()
            docPath = ref.path
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "tripId" to tripId,
                "fromMemberId" to fromMemberId,
                "toMemberId" to toMemberId,
                "currency" to currency.uppercase().take(3),
                "amountCents" to amountCents,
                "fxRateToBase" to fxRateToBase,
                "baseAmountCents" to baseAmountCents,
                "settledDateMillis" to (if (settledDateMillis > 0L) settledDateMillis else System.currentTimeMillis()),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanNote.isNotEmpty()) payload["note"] = cleanNote
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSettlement(tripId: String, settlementId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trips/$tripId/settlements/$settlementId"
        return try {
            val uid = requireUserId()
            val ref = settlementsCollection(uid, tripId).document(settlementId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        uid: String,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
