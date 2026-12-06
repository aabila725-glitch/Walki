package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.LocalPrefsStore
import com.example.data.UserRepository
import com.example.data.resolveFirestore
import com.example.service.WalkieRadioRuntime
import com.example.ui.IdLoginScreen
import com.example.ui.OwnerDashboardScreen
import com.example.ui.OwnerDashboardViewModel
import com.example.ui.WalkieScreen
import com.example.ui.WalkieViewModel
import com.example.ui.theme.WalkieNetTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WalkieNetTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsStore = remember(context) { LocalPrefsStore(context.applicationContext) }
    val prefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(initialValue = null)
    val auth = remember { Firebase.auth }

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            try {
                auth.signInAnonymously().await()
            } catch (_: Exception) {}
        }
    }

    val currentPrefs = prefs
    if (currentPrefs == null) {
        return
    }

    if (currentPrefs.operatorId.isBlank()) {
        IdLoginScreen(
            onLoginSuccess = { operatorId, fullName ->
                scope.launch {
                    prefsStore.setOperatorId(operatorId, fullName)
                }
            }
        )
    } else {
        val opId = currentPrefs.operatorId
        val uid = "op_$opId"
        val displayName = currentPrefs.fullName.ifBlank { opId }
        val email = "$opId@walkienet.local"
        val isVerified = true

        key(uid) {
            var showOwnerDashboard by remember { mutableStateOf(false) }

            val walkieViewModel: WalkieViewModel = viewModel(
                key = "walkie_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        WalkieViewModel(
                            runtime = WalkieRadioRuntime.getInstance(app.applicationContext)
                        )
                    }
                }
            )

            val walkieState by walkieViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uid) {
                val repo = UserRepository(context.applicationContext)
                val existingCallsign = walkieState.callsign.takeIf { it.isNotBlank() && it != "Radio" } ?: opId
                repo.syncSignedInUser(callsign = existingCallsign)
            }

            if (showOwnerDashboard) {
                val ownerViewModel: OwnerDashboardViewModel = viewModel(
                    key = "owner_$uid",
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val db = resolveFirestore(app)
                            OwnerDashboardViewModel(
                                repository = UserRepository(db),
                                currentUserId = uid,
                                currentUserEmail = email,
                                isEmailVerified = isVerified
                            )
                        }
                    }
                )
                OwnerDashboardScreen(
                    viewModel = ownerViewModel,
                    currentUid = uid,
                    currentEmail = email,
                    isEmailVerified = isVerified,
                    onBack = { showOwnerDashboard = false }
                )
            } else {
                WalkieScreen(
                    viewModel = walkieViewModel,
                    userUid = uid,
                    userDisplayName = displayName,
                    userEmail = email,
                    userPhotoUrl = null,
                    isEmailVerified = isVerified,
                    onOpenOwnerDashboard = { showOwnerDashboard = true },
                    onSwitchId = {
                        scope.launch {
                            prefsStore.clearOperatorId()
                        }
                    },
                    onSignOut = {}
                )
            }
        }
    }
}
