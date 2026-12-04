package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.OwnerConfig
import com.example.data.UserAccount
import com.example.data.UserRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

enum class OwnerUserFilter {
    ALL,
    ACTIVE
}

sealed interface OwnerDashboardUiState {
    data object AccessDenied : OwnerDashboardUiState
    data object Loading : OwnerDashboardUiState
    data class Success(
        val totalUsers: Int,
        val activeUsersCount: Int,
        val offlineUsersCount: Int,
        val filteredUsers: List<UserAccount>,
        val searchQuery: String,
        val filter: OwnerUserFilter
    ) : OwnerDashboardUiState

    data class Error(val message: String) : OwnerDashboardUiState
}

class OwnerDashboardViewModel(
    private val repository: UserRepository,
    private val currentUserId: String,
    private val currentUserEmail: String?,
    private val isEmailVerified: Boolean
) : ViewModel() {

    val isOwnerVerified: Boolean = OwnerConfig.isVerifiedOwner(
        uid = currentUserId,
        email = currentUserEmail,
        isEmailVerified = isEmailVerified
    )

    private val _searchQuery = MutableStateFlow("")
    private val _filter = MutableStateFlow(OwnerUserFilter.ALL)

    val uiState: StateFlow<OwnerDashboardUiState> = if (!isOwnerVerified) {
        MutableStateFlow<OwnerDashboardUiState>(OwnerDashboardUiState.AccessDenied)
    } else {
        combine(
            repository.observeAllUsers(),
            _searchQuery,
            _filter
        ) { users, query, filter ->
            val activeCount = users.count { it.isActiveStatus }
            val offlineCount = users.size - activeCount
            val cleanQuery = query.trim().lowercase()

            val filtered = users.filter { user ->
                val matchesFilter = when (filter) {
                    OwnerUserFilter.ALL -> true
                    OwnerUserFilter.ACTIVE -> user.isActiveStatus
                }
                val matchesQuery = if (cleanQuery.isEmpty()) {
                    true
                } else {
                    user.displayName.lowercase().contains(cleanQuery) ||
                        user.email.lowercase().contains(cleanQuery) ||
                        (user.callsign?.lowercase()?.contains(cleanQuery) == true)
                }
                matchesFilter && matchesQuery
            }

            OwnerDashboardUiState.Success(
                totalUsers = users.size,
                activeUsersCount = activeCount,
                offlineUsersCount = offlineCount,
                filteredUsers = filtered,
                searchQuery = query,
                filter = filter
            ) as OwnerDashboardUiState
        }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing users for Owner Dashboard", rootError)
                emit(
                    OwnerDashboardUiState.Error(
                        rootError.localizedMessage ?: "Gagal memuat daftar pengguna dari Firestore."
                    )
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = OwnerDashboardUiState.Loading
            )
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: OwnerUserFilter) {
        _filter.value = filter
    }

    private companion object {
        const val TAG = "OwnerDashboardVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
