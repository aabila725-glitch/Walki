package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.data.UserRepository
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAuthHelper"

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveWebClientId(context: Context): String? {
    for (name in listOf("default_web_client_id", "custom_web_client_id")) {
        val resId = context.resources.getIdentifier(name, "string", context.packageName)
        if (resId != 0) {
            val value = try {
                context.getString(resId).trim()
            } catch (_: Exception) {
                ""
            }
            if (value.isNotEmpty()) return value
        }
    }
    return null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val auth = Firebase.auth
    if (auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    scope.launch {
        try {
            val pendingTask = auth.pendingAuthResult
            if (pendingTask != null) {
                val pendingResult = pendingTask.await()
                if (pendingResult.user != null) {
                    onAuthSuccess()
                    return@launch
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pending web OAuth result ignored: ${e.message}")
        }

        val clientId = resolveWebClientId(context)
        if (clientId == null) {
            onUnauthenticated()
            return@launch
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        try {
            val activityContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

private suspend fun signInWithCredentialOption(
    activity: Activity,
    credentialManager: CredentialManager,
    request: GetCredentialRequest
): Boolean {
    val cred = credentialManager.getCredential(activity, request).credential
    if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        return true
    }
    return false
}

private suspend fun signInWithGoogleWebProvider(activity: Activity) {
    val auth = Firebase.auth
    val pending = auth.pendingAuthResult
    if (pending != null) {
        pending.await()
        if (auth.currentUser != null) return
    }
    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()
    auth.startActivityForSignInWithProvider(activity, provider).await()
}

private fun isWebFlowCancelled(error: Throwable): Boolean {
    if (error is GetCredentialCancellationException) return true
    if (error is FirebaseAuthException && error.errorCode == "ERROR_WEB_CONTEXT_CANCELED") return true
    val msg = error.message.orEmpty().lowercase()
    return msg.contains("canceled by the user") ||
        msg.contains("cancelled by the user") ||
        msg.contains("web_context_canceled")
}

private fun formatAuthError(error: Throwable): String {
    val raw = error.localizedMessage ?: error.message.orEmpty()
    val lower = raw.lowercase()
    return when {
        lower.contains("network") || lower.contains("timeout") || lower.contains("unable to resolve host") ->
            "Koneksi internet bermasalah. Periksa jaringan Anda lalu coba lagi."
        lower.contains("operation_not_allowed") || lower.contains("provider is not enabled") ->
            "Provider Login Google belum diaktifkan di Firebase Console -> Authentication -> Sign-in method."
        lower.contains("developer_error") || lower.contains("10:") ->
            "SHA-1 sertifikat APK belum terdaftar di Firebase Console. Coba tombol 'Masuk Google lewat Browser' di bawah."
        raw.isNotBlank() ->
            "Login Google gagal: $raw"
        else ->
            "Login Google gagal. Silakan coba tombol 'Masuk Google lewat Browser'."
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Activity Android tidak ditemukan untuk membuka jendela login Google.")
        return
    }
    val clientId = resolveWebClientId(context)

    scope.launch {
        if (clientId != null) {
            // 1) Try native Google Sign-In sheet via Credential Manager
            val signInRequest = GetCredentialRequest.Builder()
                .addCredentialOption(
                    GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                )
                .build()
            try {
                if (signInWithCredentialOption(activity, credentialManager, signInRequest)) {
                    onAuthSuccess()
                    return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Native Google Sign-In cancelled: ${e.message}")
                onAuthCancelled()
                return@launch
            } catch (e: Exception) {
                Log.w(TAG, "Primary CredentialManager sign-in failed, trying GoogleIdOption fallback", e)
            }

            // 2) Try GetGoogleIdOption (works on devices where GetSignInWithGoogleOption fails)
            val idRequest = GetCredentialRequest.Builder()
                .addCredentialOption(
                    GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setAutoSelectEnabled(false)
                        .setServerClientId(clientId)
                        .build()
                )
                .build()
            try {
                if (signInWithCredentialOption(activity, credentialManager, idRequest)) {
                    onAuthSuccess()
                    return@launch
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Fallback GoogleIdOption cancelled: ${e.message}")
                onAuthCancelled()
                return@launch
            } catch (e: Exception) {
                Log.w(TAG, "CredentialManager fallback failed, switching to Web OAuth flow", e)
            }
        }

        // 3) Universal Web OAuth fallback (same Google OAuth flow as browser)
        try {
            signInWithGoogleWebProvider(activity)
            if (Firebase.auth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthError("Akun Google tidak terdeteksi setelah login. Silakan coba lagi.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isWebFlowCancelled(e)) {
                onAuthCancelled()
            } else {
                Log.e(TAG, "Google Web OAuth sign-in failed", e)
                onAuthError(formatAuthError(e))
            }
        }
    }
}

fun onGoogleSignInWebClicked(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Activity Android tidak ditemukan untuk membuka login Google lewat browser.")
        return
    }
    scope.launch {
        try {
            signInWithGoogleWebProvider(activity)
            if (Firebase.auth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthError("Login Google via browser belum selesai. Silakan coba lagi.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isWebFlowCancelled(e)) {
                onAuthCancelled()
            } else {
                Log.e(TAG, "Direct Google Web OAuth sign-in failed", e)
                onAuthError(formatAuthError(e))
            }
        }
    }
}

fun signOutGoogle(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    val appContext = context.applicationContext
    scope.launch {
        withContext(NonCancellable) {
            try {
                UserRepository(appContext).markSignedOut()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to mark user offline before signOut: ${e.message}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
