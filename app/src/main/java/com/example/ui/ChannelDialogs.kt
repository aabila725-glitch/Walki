package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.LocalPrefsStore
import com.example.data.PublicGroupSummary
import com.example.data.SavedGroup
import com.example.ui.theme.ChassisDeep
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupManagerBottomSheet(
    savedGroups: List<SavedGroup>,
    publicGroups: List<PublicGroupSummary>,
    activeGroupCode: String?,
    initialTab: Int = if (savedGroups.isEmpty()) 2 else 0,
    isJoiningGroup: Boolean,
    joinLookupFailedCode: String?,
    onSelectGroup: (String) -> Unit,
    onCreateGroup: (name: String, code: String, isPublic: Boolean) -> Unit,
    onJoinGroupByCode: (code: String, forceIfMissing: Boolean, onSuccess: () -> Unit) -> Unit,
    onJoinPublicGroup: (PublicGroupSummary) -> Unit,
    onClearLookupError: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var createName by remember { mutableStateOf("") }
    var createCode by remember { mutableStateOf(WalkieViewModel.generateChannelCode()) }
    var createPublic by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = {
            onClearLookupError()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = PanelSurface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Grup Walkie-Talkie",
                style = MaterialTheme.typography.titleLarge
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = PanelElevated,
                contentColor = SignalOrange
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Daftar Grup") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Gabung Kode") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Buat Grup") }
                )
            }

            when (selectedTab) {
                0 -> {
                    val customGroups = remember(savedGroups) { savedGroups.filterNot { it.builtInChannel } }
                    val builtInList = remember(savedGroups) { savedGroups.filter { it.builtInChannel } }
                    val discoveredPublic = remember(publicGroups, savedGroups) {
                        val savedCodes = savedGroups.map { it.channelCode }.toSet()
                        publicGroups.filterNot { it.channelCode in savedCodes }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                    ) {
                        if (customGroups.isNotEmpty()) {
                            item {
                                Text(
                                    text = "GRUP SAYA (${customGroups.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            items(customGroups, key = { "saved_${it.channelCode}" }) { group ->
                                val isActive = group.channelCode == activeGroupCode
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isActive) SignalOrange.copy(alpha = 0.14f) else PanelElevated,
                                    border = BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) SignalOrange else PanelBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectGroup(group.channelCode)
                                            onDismiss()
                                        }
                                        .testTag("group_row_${group.channelCode}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (group.publicGroup) Icons.Rounded.Public else Icons.Rounded.Lock,
                                                    contentDescription = null,
                                                    tint = if (group.publicGroup) SignalEmerald else SignalOrange,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = group.name,
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                            }
                                            Text(
                                                text = "KODE: ${group.channelCode}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = SignalOrange
                                            )
                                        }
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Grup aktif",
                                                tint = SignalEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (builtInList.isNotEmpty()) {
                            item {
                                if (customGroups.isNotEmpty()) Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "CHANNEL LANGSUNG (${builtInList.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SignalEmerald
                                )
                            }
                            items(builtInList, key = { "builtin_${it.channelCode}" }) { ch ->
                                val isActive = ch.channelCode == activeGroupCode
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isActive) SignalEmerald.copy(alpha = 0.14f) else PanelElevated,
                                    border = BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) SignalEmerald else PanelBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectGroup(ch.channelCode)
                                            onDismiss()
                                        }
                                        .testTag("channel_row_${ch.channelCode}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ch.name,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                text = "CHANNEL ${ch.channelCode} • Bebas pakai antar HP",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Channel aktif",
                                                tint = SignalEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }

                            if (discoveredPublic.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "GRUP PUBLIK ONLINE (${discoveredPublic.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SignalEmerald
                                    )
                                }
                                items(discoveredPublic, key = { "pub_${it.channelCode}" }) { pub ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = PanelElevated,
                                        border = BorderStroke(1.dp, PanelBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onJoinPublicGroup(pub)
                                                onDismiss()
                                            }
                                            .testTag("public_group_row_${pub.channelCode}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pub.name,
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                                Text(
                                                    text = "KODE: ${pub.channelCode} • Oleh ${pub.creatorCallsign}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = "GABUNG",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = SignalEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }
                }

                1 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = joinCode,
                            onValueChange = { input ->
                                onClearLookupError()
                                joinCode = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
                            },
                            label = { Text("Kode Undangan Grup (mis. ALFA01)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("join_code_input")
                        )

                        if (joinLookupFailedCode != null) {
                            Surface(
                                color = SignalAmber.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Info grup $joinLookupFailedCode belum terdeteksi di server.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SignalAmber
                                    )
                                    Text(
                                        text = "Pastikan pembuat grup sudah membuat grup ini, atau langsung masuk ke frekuensi $joinLookupFailedCode.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onJoinGroupByCode(joinLookupFailedCode, true) {
                                                onDismiss()
                                            }
                                        },
                                        border = BorderStroke(1.dp, SignalAmber),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("force_join_button")
                                    ) {
                                        Text("Tetap Gabung Frekuensi $joinLookupFailedCode", color = SignalAmber)
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                onJoinGroupByCode(joinCode, false) {
                                    onDismiss()
                                }
                            },
                            enabled = !isJoiningGroup && joinCode.length >= 4,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalOrange,
                                contentColor = ChassisDeep
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("confirm_join_button")
                        ) {
                            if (isJoiningGroup) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = ChassisDeep,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Mencari Grup…")
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Gabung ke Grup")
                            }
                        }
                    }
                }

                2 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = createName,
                            onValueChange = { createName = it.take(32) },
                            label = { Text("Nama Grup (mis. Tim Touring)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_name_input")
                        )
                        OutlinedTextField(
                            value = createCode,
                            onValueChange = { input ->
                                createCode = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
                            },
                            label = { Text("Kode Undangan Grup (4-12 huruf/angka)") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = { createCode = WalkieViewModel.generateChannelCode() },
                                    modifier = Modifier.testTag("regenerate_code_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Acak kode baru",
                                        tint = SignalOrange
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_code_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterChip(
                                selected = !createPublic,
                                onClick = { createPublic = false },
                                label = { Text("Privat (Kode)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SignalOrange.copy(alpha = 0.2f),
                                    selectedLabelColor = SignalOrange
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("privacy_private_chip")
                            )
                            FilterChip(
                                selected = createPublic,
                                onClick = { createPublic = true },
                                label = { Text("Publik (Terbuka)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SignalEmerald.copy(alpha = 0.2f),
                                    selectedLabelColor = SignalEmerald
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("privacy_public_chip")
                            )
                        }

                        Button(
                            onClick = {
                                onCreateGroup(createName, createCode, createPublic)
                                onDismiss()
                            },
                            enabled = createName.trim().length >= 2 && WalkieViewModel.isValidChannelCode(createCode),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalOrange,
                                contentColor = ChassisDeep
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("confirm_create_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Buat Grup Sekarang")
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun GroupCreatedSuccessDialog(
    group: SavedGroup,
    onCopyCode: (String) -> Unit,
    onShareInvite: (SavedGroup) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelSurface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Radio,
                contentDescription = null,
                tint = SignalEmerald,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text("Grup Berhasil Dibuat!")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Bagikan kode ini ke teman agar mereka bisa gabung ke grup \"${group.name}\" dan langsung berbicara.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PanelElevated,
                    border = BorderStroke(1.dp, SignalOrange.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "KODE GRUP",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = group.channelCode,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = SignalOrange
                            )
                        }
                        IconButton(
                            onClick = { onCopyCode(group.channelCode) },
                            modifier = Modifier.testTag("created_copy_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Salin Kode",
                                tint = SignalOrange
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onShareInvite(group)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalOrange,
                    contentColor = ChassisDeep
                ),
                modifier = Modifier.testTag("created_share_invite_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Bagikan Undangan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Mulai Bicara", color = SignalEmerald)
            }
        }
    )
}

@Composable
fun ManageGroupDialog(
    group: SavedGroup,
    isAdmin: Boolean,
    memberCount: Int,
    onRenameGroup: (String) -> Unit,
    onLeaveGroup: () -> Unit,
    onDissolveGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    var groupName by remember(group.channelCode) { mutableStateOf(group.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelSurface,
        title = { Text(if (group.builtInChannel) "Info Channel" else "Kelola Grup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (group.builtInChannel) {
                        "Channel: ${group.channelCode} • Publik Langsung • $memberCount anggota terdeteksi"
                    } else {
                        "Kode: ${group.channelCode} • ${if (group.publicGroup) "Publik" else "Privat"} • $memberCount anggota terdeteksi"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (group.builtInChannel) SignalEmerald else SignalOrange
                )
                if (group.builtInChannel) {
                    Text(
                        text = "Channel bawaan ini siap langsung dipakai tanpa membuat grup. Pastikan HP lain juga memilih channel ${group.channelCode}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (isAdmin) {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it.take(32) },
                        label = { Text("Nama Grup") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_group_input")
                    )
                    OutlinedButton(
                        onClick = {
                            onDissolveGroup()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, SignalRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dissolve_group_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = SignalRed)
                        Spacer(Modifier.width(6.dp))
                        Text("Bubarkan Grup", color = SignalRed)
                    }
                } else {
                    Text(
                        text = "Dibuat oleh: ${group.creatorCallsign.ifBlank { "Admin" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            onLeaveGroup()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, SignalRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_leave_group_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, tint = SignalRed)
                        Spacer(Modifier.width(6.dp))
                        Text("Keluar dari Grup", color = SignalRed)
                    }
                }
            }
        },
        confirmButton = {
            if (!group.builtInChannel && isAdmin) {
                Button(
                    onClick = {
                        onRenameGroup(groupName)
                        onDismiss()
                    },
                    enabled = groupName.trim().length >= 2 && groupName.trim() != group.name,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalOrange,
                        contentColor = ChassisDeep
                    ),
                    modifier = Modifier.testTag("save_group_name_button")
                ) {
                    Text("Simpan Nama")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }
        },
        dismissButton = {
            if (isAdmin) {
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }
        }
    )
}

@Composable
fun EditCallsignDialog(
    currentCallsign: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(currentCallsign) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelSurface,
        title = { Text("Ubah Callsign Radio") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(24) },
                label = { Text("Nama Panggilan (2-24 karakter)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("callsign_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(value)
                    onDismiss()
                },
                enabled = value.trim().length in 2..24,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalOrange,
                    contentColor = ChassisDeep
                ),
                modifier = Modifier.testTag("save_callsign_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun OperatorProfileDialog(
    fullName: String,
    callsign: String,
    phoneNumber: String,
    unitOrCity: String,
    onSaveProfile: (
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) -> Unit,
    onResetRegistration: () -> Unit,
    onDismiss: () -> Unit
) {
    var nameValue by remember(fullName) { mutableStateOf(fullName) }
    var callsignValue by remember(callsign) { mutableStateOf(callsign) }
    var phoneValue by remember(phoneNumber) { mutableStateOf(phoneNumber) }
    var unitValue by remember(unitOrCity) { mutableStateOf(unitOrCity) }

    val valid = LocalPrefsStore.isValidFullName(nameValue) &&
        LocalPrefsStore.isValidCallsign(callsignValue) &&
        LocalPrefsStore.isValidPhoneNumber(phoneValue)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelSurface,
        title = { Text("Profil Operator") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameValue,
                    onValueChange = { nameValue = it.take(40) },
                    label = { Text("Nama Lengkap *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_fullname_input")
                )
                OutlinedTextField(
                    value = callsignValue,
                    onValueChange = { callsignValue = it.take(24) },
                    label = { Text("Callsign Radio *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("callsign_input")
                )
                OutlinedTextField(
                    value = phoneValue,
                    onValueChange = { input ->
                        phoneValue = buildString {
                            input.forEachIndexed { idx, c ->
                                if (c.isDigit() || (idx == 0 && c == '+')) append(c)
                            }
                        }.take(16)
                    },
                    label = { Text("Nomor HP / WhatsApp *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_phone_input")
                )
                OutlinedTextField(
                    value = unitValue,
                    onValueChange = { unitValue = it.take(32) },
                    label = { Text("Tim / Komunitas / Kota") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_unit_input")
                )
                OutlinedButton(
                    onClick = {
                        onResetRegistration()
                        onDismiss()
                    },
                    border = BorderStroke(1.dp, SignalRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_registration_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, tint = SignalRed)
                    Spacer(Modifier.width(6.dp))
                    Text("Daftar Ulang (Ganti Operator)", color = SignalRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveProfile(nameValue, callsignValue, phoneValue, unitValue)
                    onDismiss()
                },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalOrange,
                    contentColor = ChassisDeep
                ),
                modifier = Modifier.testTag("save_callsign_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
