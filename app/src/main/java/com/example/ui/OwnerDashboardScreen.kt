package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.auth.OwnerConfig
import com.example.data.UserAccount
import com.example.ui.theme.ChassisDark
import com.example.ui.theme.ChassisDeep
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalRed
import com.example.ui.theme.TextMuted
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerDashboardScreen(
    viewModel: OwnerDashboardViewModel,
    currentUid: String,
    currentEmail: String?,
    isEmailVerified: Boolean,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        containerColor = ChassisDeep,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PanelSurface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("owner_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.owner_dashboard_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (viewModel.isOwnerVerified) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "Owner Terverifikasi",
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "Owner: ${OwnerConfig.OWNER_DISPLAY_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalOrange
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(ChassisDeep, ChassisDark, ChassisDeep)))
                .padding(innerPadding)
        ) {
            when (val ui = state) {
                OwnerDashboardUiState.AccessDenied -> {
                    OwnerAccessDeniedView(
                        currentUid = currentUid,
                        currentEmail = currentEmail,
                        isEmailVerified = isEmailVerified,
                        onCopyText = { label, value ->
                            copyToClipboard(context, label, value)
                            scope.launch {
                                snackbarHostState.showSnackbar("$label disalin ke clipboard")
                            }
                        }
                    )
                }

                OwnerDashboardUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = SignalOrange)
                            Text(
                                text = "Memuat data pengguna dari Firestore…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is OwnerDashboardUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = PanelSurface,
                            border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.6f)),
                            modifier = Modifier.widthIn(max = 460.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = SignalRed,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Gagal Memuat Owner Dashboard",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = ui.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is OwnerDashboardUiState.Success -> {
                    OwnerDashboardContent(
                        state = ui,
                        onSearchChange = viewModel::updateSearchQuery,
                        onFilterChange = viewModel::setFilter,
                        onCopyUid = { uid ->
                            copyToClipboard(context, "Firebase UID", uid)
                            scope.launch {
                                snackbarHostState.showSnackbar("UID pengguna disalin")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OwnerAccessDeniedView(
    currentUid: String,
    currentEmail: String?,
    isEmailVerified: Boolean,
    onCopyText: (label: String, value: String) -> Unit
) {
    val isConfigured = OwnerConfig.isConfigured()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = PanelSurface,
            border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("owner_access_denied_card")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = SignalRed.copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = SignalRed
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Akses Ditolak",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SignalRed
                        )
                        Text(
                            text = "Hanya Owner ${OwnerConfig.OWNER_DISPLAY_NAME}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "Dashboard ini diverifikasi secara ketat menggunakan Email Google terverifikasi dan Firebase UID (bukan sekadar nama tampilan), serta dijaga oleh Firestore Security Rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = PanelBorder)

                Text(
                    text = "IDENTITAS AKUN ANDA SAAT INI",
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalOrange
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PanelElevated,
                    border = BorderStroke(1.dp, PanelBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Email: ${currentEmail ?: "-"} (${if (isEmailVerified) "Terverifikasi" else "Belum verifikasi"})",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Firebase UID:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                                Text(
                                    text = currentUid,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = SignalEmerald
                                )
                            }
                            IconButton(
                                onClick = { onCopyText("Firebase UID", currentUid) },
                                modifier = Modifier.testTag("denied_copy_uid_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Salin Firebase UID",
                                    tint = SignalOrange
                                )
                            }
                        }
                    }
                }

                if (!isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SignalAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Owner UID Belum Ditetapkan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = SignalAmber
                            )
                            Text(
                                text = "Salin Firebase UID Anda di atas, lalu masukkan Email Gmail dan UID tersebut ke:\n1. OwnerConfig.kt (OWNER_EMAIL & OWNER_UID)\n2. firestore.rules (ownerEmail() & ownerUid()), lalu deploy rules.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerDashboardContent(
    state: OwnerDashboardUiState.Success,
    onSearchChange: (String) -> Unit,
    onFilterChange: (OwnerUserFilter) -> Unit,
    onCopyUid: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OwnerKpiCard(
                    title = "Total Terdaftar",
                    value = state.totalUsers.toString(),
                    accent = SignalOrange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_total_users")
                )
                OwnerKpiCard(
                    title = "Pengguna Aktif",
                    value = state.activeUsersCount.toString(),
                    accent = SignalEmerald,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_active_users")
                )
                OwnerKpiCard(
                    title = "Offline",
                    value = state.offlineUsersCount.toString(),
                    accent = TextMuted,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_offline_users")
                )
            }
        }

        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Cari berdasarkan nama atau Gmail…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = SignalOrange
                    )
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Hapus pencarian"
                            )
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalOrange,
                    unfocusedBorderColor = PanelBorder,
                    focusedContainerColor = PanelSurface,
                    unfocusedContainerColor = PanelSurface
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_search_input")
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = state.filter == OwnerUserFilter.ALL,
                    onClick = { onFilterChange(OwnerUserFilter.ALL) },
                    label = { Text("Semua (${state.totalUsers})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SignalOrange.copy(alpha = 0.2f),
                        selectedLabelColor = SignalOrange
                    ),
                    modifier = Modifier.testTag("filter_all_users")
                )
                FilterChip(
                    selected = state.filter == OwnerUserFilter.ACTIVE,
                    onClick = { onFilterChange(OwnerUserFilter.ACTIVE) },
                    label = { Text("Aktif (${state.activeUsersCount})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SignalEmerald.copy(alpha = 0.2f),
                        selectedLabelColor = SignalEmerald
                    ),
                    modifier = Modifier.testTag("filter_active_users")
                )
            }
        }

        if (state.filteredUsers.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = PanelSurface,
                    border = BorderStroke(1.dp, PanelBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonOff,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = if (state.searchQuery.isNotBlank()) {
                                "Tidak ada pengguna yang cocok dengan \"${state.searchQuery}\"."
                            } else {
                                "Belum ada pengguna terdaftar pada kategori ini."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.filteredUsers, key = { it.uid.ifBlank { it.id } }) { user ->
                UserAccountCard(
                    user = user,
                    onCopyUid = { onCopyUid(user.uid) }
                )
            }
        }
    }
}

@Composable
private fun OwnerKpiCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UserAccountCard(
    user: UserAccount,
    onCopyUid: () -> Unit
) {
    val isActive = user.isActiveStatus
    val statusColor = if (isActive) SignalEmerald else TextMuted
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, if (isActive) SignalEmerald.copy(alpha = 0.35f) else PanelBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("user_card_${user.uid}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UserAvatar(
                    photoUrl = user.photoUrl,
                    displayName = user.displayName,
                    sizeDp = 48
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = user.displayName.ifBlank { "Pengguna" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!user.callsign.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SignalOrange.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = user.callsign,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SignalOrange,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Email,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = user.email.ifBlank { "-" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = if (isActive) "AKTIF" else "OFFLINE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PanelElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "UID: ${user.uid}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onCopyUid,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Salin UID",
                            tint = SignalOrange,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TimestampColumn(
                    label = "Pertama Login",
                    timestamp = user.firstLoginAt,
                    dateFormat = dateFormat,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TimestampColumn(
                    label = "Login Terakhir",
                    timestamp = user.lastLoginAt,
                    dateFormat = dateFormat,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TimestampColumn(
    label: String,
    timestamp: Timestamp?,
    dateFormat: SimpleDateFormat,
    modifier: Modifier = Modifier
) {
    val formatted = remember(timestamp) {
        timestamp?.toDate()?.let { dateFormat.format(it) } ?: "Menunggu sinkron…"
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        Text(
            text = formatted,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun UserAvatar(
    photoUrl: String?,
    displayName: String,
    sizeDp: Int = 44
) {
    val initial = remember(displayName) {
        displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
    }
    if (!photoUrl.isNullOrBlank()) {
        SubcomposeAsyncImage(
            model = photoUrl,
            contentDescription = "Foto profil $displayName",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape),
            loading = {
                InitialAvatarFallback(initial = initial, sizeDp = sizeDp)
            },
            error = {
                InitialAvatarFallback(initial = initial, sizeDp = sizeDp)
            }
        )
    } else {
        InitialAvatarFallback(initial = initial, sizeDp = sizeDp)
    }
}

@Composable
private fun InitialAvatarFallback(initial: String, sizeDp: Int) {
    Surface(
        shape = CircleShape,
        color = SignalOrange.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, SignalOrange.copy(alpha = 0.6f)),
        modifier = Modifier.size(sizeDp.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = SignalOrange
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}
