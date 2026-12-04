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
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.auth.signOutGoogle
import com.example.data.UserRepository
import com.example.service.WalkieRadioRuntime
import com.example.ui.GoogleSignInScreen
import com.example.ui.OwnerDashboardScreen
import com.example.ui.OwnerDashboardViewModel
import com.example.ui.WalkieScreen
import com.example.ui.WalkieViewModel
import com.example.ui.theme.WalkieNetTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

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
    val auth = remember { Firebase.auth }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        GoogleSignInScreen(
            onAuthSuccess = { /* AuthStateListener emits updated FirebaseUser */ }
        )
    } else {
        val uid = user.uid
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
                val existingCallsign = walkieState.callsign.takeIf { it.isNotBlank() && it != "Radio" }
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
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            OwnerDashboardViewModel(
                                repository = UserRepository(db),
                                currentUserId = uid,
                                currentUserEmail = user.email,
                                isEmailVerified = user.isEmailVerified
                            )
                        }
                    }
                )
                OwnerDashboardScreen(
                    viewModel = ownerViewModel,
                    currentUid = uid,
                    currentEmail = user.email,
                    isEmailVerified = user.isEmailVerified,
                    onBack = { showOwnerDashboard = false }
                )
            } else {
                WalkieScreen(
                    viewModel = walkieViewModel,
                    userUid = uid,
                    userDisplayName = user.displayName.orEmpty(),
                    userEmail = user.email.orEmpty(),
                    userPhotoUrl = user.photoUrl?.toString(),
                    isEmailVerified = user.isEmailVerified,
                    onOpenOwnerDashboard = { showOwnerDashboard = true },
                    onSignOut = {
                        showOwnerDashboard = false
                        walkieViewModel.stopTalking()
                        signOutGoogle(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    }
                )
            }
        }
    }
}
