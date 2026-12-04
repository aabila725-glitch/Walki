package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

internal fun resolveFirestore(context: Context): FirebaseFirestore {
    val dbId = context.applicationContext.getString(R.string.firestore_database_id).trim()
    return if (dbId.isEmpty() || dbId == "(default)") {
        Firebase.firestore
    } else {
        FirebaseFirestore.getInstance(dbId)
    }
}

class UserRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(resolveFirestore(context))

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus login Google terlebih dahulu.")
    }

    suspend fun syncSignedInUser(callsign: String? = null): Result<Unit> {
        val currentUid = auth.currentUser?.uid
        val path = "users/${currentUid ?: "unauthenticated"}"
        return try {
            val user = auth.currentUser
                ?: error("Pengguna harus login Google sebelum menyimpan data.")
            val uid = user.uid
            val email = user.email?.trim()?.take(254).orEmpty()
            require(email.length >= 3) { "Email Google tidak tersedia pada akun ini." }

            val displayName = (
                user.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: email.substringBefore("@").ifBlank { "Pengguna WalkieNet" }
                ).take(100)
            val photoUrl = user.photoUrl?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(1000)
            val cleanCallsign = callsign?.trim()?.takeIf { it.isNotEmpty() }?.take(40)

            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()

            if (!snapshot.exists()) {
                val createPayload = buildMap<String, Any> {
                    put("uid", uid)
                    put("displayName", displayName)
                    put("email", email)
                    if (photoUrl != null) put("photoUrl", photoUrl)
                    if (cleanCallsign != null) put("callsign", cleanCallsign)
                    put("firstLoginAt", FieldValue.serverTimestamp())
                    put("lastLoginAt", FieldValue.serverTimestamp())
                    put("status", STATUS_ACTIVE)
                }
                docRef.set(createPayload).await()
            } else {
                val updatePayload = buildMap<String, Any> {
                    put("displayName", displayName)
                    put("lastLoginAt", FieldValue.serverTimestamp())
                    put("status", STATUS_ACTIVE)
                    if (photoUrl != null) put("photoUrl", photoUrl)
                    if (cleanCallsign != null) put("callsign", cleanCallsign)
                }
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserCallsign(callsign: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val clean = callsign.trim().take(40)
        if (clean.isBlank()) return Result.success(Unit)
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "callsign" to clean,
                        "status" to STATUS_ACTIVE
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markSignedOut(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid)
                .update(mapOf("status" to STATUS_OFFLINE))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeAllUsers(): Flow<List<UserAccount>> =
        db.collection("users")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    UserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { user ->
                    user.lastLoginAt ?: user.firstLoginAt ?: Timestamp(0, 0)
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser != null) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, "users")
                }
                throw error
            }

    companion object {
        const val STATUS_ACTIVE = "active"
        const val STATUS_OFFLINE = "offline"
    }
}
