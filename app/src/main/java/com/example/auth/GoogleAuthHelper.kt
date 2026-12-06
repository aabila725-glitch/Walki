package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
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
import java.security.MessageDigest

private const val TAG = "GoogleAuthHelper"

data class AppSigningDiagnostics(
    val packageName: String,
    val sha1: String?,
    val sha256: String?
)

fun readAppSigningDiagnostics(context: Context): AppSigningDiagnostics {
    val pkg = context.packageName
    val signatures: Array<Signature>? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = context.packageManager.getPackageInfo(
                pkg,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                null
            }
        } else {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unable to read APK signing certificates: ${e.message}")
        null
    }
    val certBytes = signatures?.firstOrNull()?.toByteArray()
    return AppSigningDiagnostics(
        packageName = pkg,
        sha1 = certBytes?.let { digestHex(it, "SHA-1") },
        sha256 = certBytes?.let { digestHex(it, "SHA-256") }
    )
}

private fun digestHex(bytes: ByteArray, algorithm: String): String? = try {
    MessageDigest.getInstance(algorithm)
        .digest(bytes)
        .joinToString(":") { "%02X".format(it) }
} catch (_: Exception) {
    null
}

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

private fun isCertHashOrConfigError(error: Throwable): Boolean {
    if (error is FirebaseAuthException && error.errorCode == "ERROR_INVALID_CERT_HASH") return true
    val msg = error.message.orEmpty().lowercase()
    return msg.contains("package certificate hash") ||
        msg.contains("invalid_cert_hash") ||
        msg.contains("developer_error") ||
        msg.contains("10:") ||
        msg.contains("no credentials available") ||
        msg.contains("cannot find a matching credential")
}

private fun formatAuthError(primaryError: Throwable?, finalError: Throwable): String {
    val raw = finalError.localizedMessage ?: finalError.message.orEmpty()
    val lower = raw.lowercase()
    val primaryRaw = primaryError?.localizedMessage ?: primaryError?.message.orEmpty()
    return when {
        isCertHashOrConfigError(finalError) ->
            "Sertifikat SHA APK ini belum cocok atau belum terdaftar di Firebase Console (lihat Info Sertifikat APK di bawah untuk menyalin SHA-1 & SHA-256 ke Firebase Console -> Project Settings -> Android App, lalu unduh ulang google-services.json)."
        lower.contains("network") || lower.contains("timeout") || lower.contains("unable to resolve host") ->
            "Koneksi internet bermasalah. Periksa jaringan Anda lalu coba lagi."
        lower.contains("operation_not_allowed") || lower.contains("provider is not enabled") ->
            "Provider Login Google belum diaktifkan di Firebase Console -> Authentication -> Sign-in method."
        raw.isNotBlank() && primaryRaw.isNotBlank() && primaryRaw != raw ->
            "Login Google gagal: $raw (Detail Play Services: $primaryRaw)"
        raw.isNotBlank() ->
            "Login Google gagal: $raw"
        else ->
            "Login Google gagal. Periksa koneksi internet dan SHA-1/SHA-256 Firebase Anda."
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
        var primaryCredentialError: Throwable? = null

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
                primaryCredentialError = e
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
                if (primaryCredentialError == null) primaryCredentialError = e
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
                onAuthError(formatAuthError(primaryCredentialError, e))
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
                onAuthError(formatAuthError(null, e))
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
