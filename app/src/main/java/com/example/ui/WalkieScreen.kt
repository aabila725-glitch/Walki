package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ChannelMember
import com.example.data.PublicGroupSummary
import com.example.data.SavedGroup
import com.example.data.TransmissionLogItem
import com.example.data.UserRepository
import com.example.network.BrokerConnectionState
import com.example.ui.theme.ChassisDark
import com.example.ui.theme.ChassisDeep
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeGlow
import com.example.ui.theme.SignalRed
import com.example.ui.theme.TextMuted
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

@Composable
fun WalkieScreen(
    viewModel: WalkieViewModel,
    userUid: String = "",
    userDisplayName: String = "",
    userEmail: String = "",
    userPhotoUrl: String? = null,
    isEmailVerified: Boolean = false,
    onOpenOwnerDashboard: () -> Unit = {},
    onSignOut: () -> Unit = {}
) {
    val data by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val userRepository = remember(context) { UserRepository(context.applicationContext) }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Izin mikrofon diperlukan untuk berbicara.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasAudioPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.stopTalking()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var askedNotificationOnce by remember { mutableStateOf(false) }
    LaunchedEffect(data.isRegistered, data.activeGroup?.channelCode, data.backgroundStandbyEnabled) {
        if (
            data.isRegistered &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotificationPermission &&
            !askedNotificationOnce &&
            data.activeGroup != null &&
            data.backgroundStandbyEnabled
        ) {
            askedNotificationOnce = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val onToggleStandbyWithPermission: () -> Unit = {
        val turningOn = !data.backgroundStandbyEnabled
        viewModel.toggleBackgroundStandby()
        if (turningOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var showGroupSheet by remember { mutableStateOf(false) }
    var initialSheetTab by remember { mutableIntStateOf(0) }
    var showCallsignDialog by remember { mutableStateOf(false) }
    var showManageGroupDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(data.errorMessage, data.statusMessage) {
        val msg = data.errorMessage ?: data.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerMessages()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(ChassisDeep, ChassisDark, ChassisDeep)
                    )
                )
                .padding(innerPadding)
        ) {
            if (!data.isReady) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SignalOrange)
                }
            } else if (!data.isRegistered) {
                RegistrationScreen(
                    initialFullName = data.fullName.ifBlank { userDisplayName },
                    initialCallsign = if (data.callsign == "Radio") "" else data.callsign,
                    initialPhoneNumber = data.phoneNumber,
                    initialUnitOrCity = data.unitOrCity,
                    onOpenSettings = if (userUid.isNotBlank()) {
                        { showSettingsSheet = true }
                    } else null,
                    onSubmitRegistration = { fullName, callsign, phoneNumber, unitOrCity ->
                        viewModel.completeRegistration(fullName, callsign, phoneNumber, unitOrCity)
                        if (userUid.isNotBlank()) {
                            scope.launch {
                                userRepository.updateUserCallsign(callsign)
                            }
                        }
                    }
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isExpanded = maxWidth >= 720.dp
                    if (isExpanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                TopRadioHeader(
                                    callsign = data.callsign,
                                    connectionState = data.connectionState,
                                    brokerLabel = data.brokerLabel,
                                    rogerBeepEnabled = data.rogerBeepEnabled,
                                    speakerphoneEnabled = data.speakerphoneEnabled,
                                    backgroundStandbyEnabled = data.backgroundStandbyEnabled,
                                    hasActiveGroup = data.activeGroup != null,
                                    onEditCallsign = { showCallsignDialog = true },
                                    onReconnect = viewModel::reconnectInternet,
                                    onToggleRogerBeep = viewModel::toggleRogerBeep,
                                    onToggleSpeaker = viewModel::toggleSpeakerphone,
                                    onToggleBackgroundStandby = onToggleStandbyWithPermission,
                                    onOpenSettings = { showSettingsSheet = true }
                                )
                                QuickChannelStrip(
                                    channels = data.savedGroups,
                                    activeChannelCode = data.activeGroup?.channelCode,
                                    onSelectChannel = viewModel::selectGroup,
                                    onOpenCreateGroup = {
                                        initialSheetTab = 2
                                        showGroupSheet = true
                                    }
                                )
                                ActiveGroupCard(
                                    group = data.activeGroup,
                                    publicGroups = data.publicGroups,
                                    selfClientId = data.clientId,
                                    selfCallsign = data.callsign,
                                    members = data.groupMembers,
                                    activeSpeakerCallsign = data.activeSpeakerCallsign,
                                    isTransmitting = data.radioStatus == RadioStatus.TRANSMITTING,
                                    onOpenCreate = {
                                        initialSheetTab = 2
                                        showGroupSheet = true
                                    },
                                    onOpenJoin = {
                                        initialSheetTab = 1
                                        showGroupSheet = true
                                    },
                                    onOpenSwitcher = {
                                        initialSheetTab = 0
                                        showGroupSheet = true
                                    },
                                    onJoinPublicGroup = viewModel::joinPublicGroup,
                                    onCopyCode = { code ->
                                        copyGroupCode(context, code)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Kode grup $code disalin!")
                                        }
                                    },
                                    onShareInvite = { shareGroupInvite(context, it) },
                                    onManageGroup = { showManageGroupDialog = true }
                                )
                                TransmissionHistoryCard(logs = data.transmissionLogs)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                TacticalLcdDisplay(data = data)
                                Spacer(Modifier.weight(1f))
                                PttConsoleButton(
                                    status = data.radioStatus,
                                    hasAudioPermission = hasAudioPermission,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onPressStart = viewModel::startTalking,
                                    onPressRelease = viewModel::stopTalking
                                )
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 560.dp)
                                .align(Alignment.Center)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TopRadioHeader(
                                callsign = data.callsign,
                                connectionState = data.connectionState,
                                brokerLabel = data.brokerLabel,
                                rogerBeepEnabled = data.rogerBeepEnabled,
                                speakerphoneEnabled = data.speakerphoneEnabled,
                                backgroundStandbyEnabled = data.backgroundStandbyEnabled,
                                hasActiveGroup = data.activeGroup != null,
                                onEditCallsign = { showCallsignDialog = true },
                                onReconnect = viewModel::reconnectInternet,
                                onToggleRogerBeep = viewModel::toggleRogerBeep,
                                onToggleSpeaker = viewModel::toggleSpeakerphone,
                                onToggleBackgroundStandby = onToggleStandbyWithPermission,
                                onOpenSettings = { showSettingsSheet = true }
                            )

                            QuickChannelStrip(
                                channels = data.savedGroups,
                                activeChannelCode = data.activeGroup?.channelCode,
                                onSelectChannel = viewModel::selectGroup,
                                onOpenCreateGroup = {
                                    initialSheetTab = 2
                                    showGroupSheet = true
                                }
                            )

                            ActiveGroupCard(
                                group = data.activeGroup,
                                publicGroups = data.publicGroups,
                                selfClientId = data.clientId,
                                selfCallsign = data.callsign,
                                members = data.groupMembers,
                                activeSpeakerCallsign = data.activeSpeakerCallsign,
                                isTransmitting = data.radioStatus == RadioStatus.TRANSMITTING,
                                onOpenCreate = {
                                    initialSheetTab = 2
                                    showGroupSheet = true
                                },
                                onOpenJoin = {
                                    initialSheetTab = 1
                                    showGroupSheet = true
                                },
                                onOpenSwitcher = {
                                    initialSheetTab = 0
                                    showGroupSheet = true
                                },
                                onJoinPublicGroup = viewModel::joinPublicGroup,
                                onCopyCode = { code ->
                                    copyGroupCode(context, code)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Kode grup $code disalin!")
                                    }
                                },
                                onShareInvite = { shareGroupInvite(context, it) },
                                onManageGroup = { showManageGroupDialog = true }
                            )

                            TacticalLcdDisplay(data = data)

                            if (!hasAudioPermission) {
                                Surface(
                                    color = SignalOrange.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, SignalOrange.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = null,
                                            tint = SignalOrange
                                        )
                                        Text(
                                            text = stringResource(R.string.mic_rationale),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        ) {
                                            Text("Izinkan", color = SignalOrange)
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                PttConsoleButton(
                                    status = data.radioStatus,
                                    hasAudioPermission = hasAudioPermission,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onPressStart = viewModel::startTalking,
                                    onPressRelease = viewModel::stopTalking
                                )
                            }

                            TransmissionHistoryCard(logs = data.transmissionLogs)
                        }
                    }

                    if (showGroupSheet) {
                        GroupManagerBottomSheet(
                            savedGroups = data.savedGroups,
                            publicGroups = data.publicGroups,
                            activeGroupCode = data.activeGroup?.channelCode,
                            initialTab = initialSheetTab,
                            isJoiningGroup = data.isJoiningGroup,
                            joinLookupFailedCode = data.joinLookupFailedCode,
                            onSelectGroup = viewModel::selectGroup,
                            onCreateGroup = viewModel::createGroup,
                            onJoinGroupByCode = viewModel::joinGroupByCode,
                            onJoinPublicGroup = viewModel::joinPublicGroup,
                            onClearLookupError = viewModel::clearJoinLookupError,
                            onDismiss = { showGroupSheet = false }
                        )
                    }

                    data.newlyCreatedGroup?.let { created ->
                        GroupCreatedSuccessDialog(
                            group = created,
                            onCopyCode = { code ->
                                copyGroupCode(context, code)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Kode grup $code disalin!")
                                }
                            },
                            onShareInvite = { shareGroupInvite(context, it) },
                            onDismiss = viewModel::dismissCreatedGroupDialog
                        )
                    }

                    if (showManageGroupDialog && data.activeGroup != null) {
                        val active = data.activeGroup!!
                        val allMembersCount = remember(data.groupMembers, data.clientId) {
                            (data.groupMembers.map { it.clientId } + data.clientId).distinct().size
                        }
                        ManageGroupDialog(
                            group = active,
                            isAdmin = active.creatorId == data.clientId,
                            memberCount = allMembersCount,
                            onRenameGroup = viewModel::renameActiveGroup,
                            onLeaveGroup = viewModel::leaveActiveGroup,
                            onDissolveGroup = viewModel::dissolveActiveGroup,
                            onDismiss = { showManageGroupDialog = false }
                        )
                    }

                    if (showCallsignDialog) {
                        OperatorProfileDialog(
                            fullName = data.fullName,
                            callsign = data.callsign,
                            phoneNumber = data.phoneNumber,
                            unitOrCity = data.unitOrCity,
                            onSaveProfile = { fullName, callsign, phoneNumber, unitOrCity ->
                                viewModel.completeRegistration(fullName, callsign, phoneNumber, unitOrCity)
                                if (userUid.isNotBlank()) {
                                    scope.launch {
                                        userRepository.updateUserCallsign(callsign)
                                    }
                                }
                            },
                            onResetRegistration = {
                                showGroupSheet = false
                                showManageGroupDialog = false
                                viewModel.resetRegistration()
                            },
                            onDismiss = { showCallsignDialog = false }
                        )
                    }
                }
            }

            if (showSettingsSheet) {
                SettingsBottomSheet(
                    userUid = userUid,
                    userName = userDisplayName.ifBlank { data.fullName.ifBlank { data.callsign } },
                    userEmail = userEmail,
                    userPhotoUrl = userPhotoUrl,
                    isEmailVerified = isEmailVerified,
                    onCopyUid = { uid ->
                        copyText(context, "Firebase UID", uid)
                        scope.launch {
                            snackbarHostState.showSnackbar("Firebase UID disalin ke clipboard!")
                        }
                    },
                    onOpenOperatorProfile = { showCallsignDialog = true },
                    onOpenOwnerDashboard = onOpenOwnerDashboard,
                    onSignOut = {
                        viewModel.stopTalking()
                        onSignOut()
                    },
                    onDismiss = { showSettingsSheet = false }
                )
            }
        }
    }
}

@Composable
private fun TopRadioHeader(
    callsign: String,
    connectionState: BrokerConnectionState,
    brokerLabel: String,
    rogerBeepEnabled: Boolean,
    speakerphoneEnabled: Boolean,
    backgroundStandbyEnabled: Boolean,
    hasActiveGroup: Boolean,
    onEditCallsign: () -> Unit,
    onReconnect: () -> Unit,
    onToggleRogerBeep: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleBackgroundStandby: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val connColor = when (connectionState) {
        BrokerConnectionState.CONNECTED -> SignalEmerald
        BrokerConnectionState.CONNECTING -> SignalAmber
        BrokerConnectionState.DISCONNECTED -> SignalRed
    }
    val connText = when (connectionState) {
        BrokerConnectionState.CONNECTED -> "ONLINE • ${brokerLabel.ifBlank { "INTERNET" }}"
        BrokerConnectionState.CONNECTING -> "MENYAMBUNG…"
        BrokerConnectionState.DISCONNECTED -> "TERPUTUS • KETUK ULANG"
    }
    val connIcon = when (connectionState) {
        BrokerConnectionState.CONNECTED -> Icons.Rounded.CloudDone
        BrokerConnectionState.CONNECTING -> Icons.Rounded.CloudSync
        BrokerConnectionState.DISCONNECTED -> Icons.Rounded.CloudOff
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, PanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onEditCallsign)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("edit_callsign_trigger")
                    ) {
                        Text(
                            text = callsign,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.edit_callsign),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onReconnect)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("connection_status_chip")
                    ) {
                        Icon(
                            imageVector = connIcon,
                            contentDescription = connText,
                            tint = connColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = connText,
                            style = MaterialTheme.typography.labelSmall,
                            color = connColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        onClick = onToggleSpeaker,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (speakerphoneEnabled) SignalEmerald.copy(alpha = 0.16f) else PanelElevated,
                            contentColor = if (speakerphoneEnabled) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("speaker_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (speakerphoneEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Hearing,
                            contentDescription = stringResource(
                                if (speakerphoneEnabled) R.string.speaker_mode else R.string.earpiece_mode
                            )
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onToggleRogerBeep,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (rogerBeepEnabled) SignalOrange.copy(alpha = 0.16f) else PanelElevated,
                            contentColor = if (rogerBeepEnabled) SignalOrange else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("roger_beep_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (rogerBeepEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            contentDescription = stringResource(R.string.roger_beep)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onOpenSettings,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = PanelElevated,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings_menu)
                        )
                    }
                }
            }

            HorizontalDivider(color = PanelBorder.copy(alpha = 0.7f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleBackgroundStandby)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("background_standby_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = stringResource(
                            if (backgroundStandbyEnabled) R.string.background_standby_on else R.string.background_standby_off
                        ),
                        tint = if (backgroundStandbyEnabled) SignalEmerald else TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (backgroundStandbyEnabled) {
                                stringResource(R.string.background_standby_on)
                            } else {
                                stringResource(R.string.background_standby_off)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (backgroundStandbyEnabled) SignalEmerald else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                backgroundStandbyEnabled && hasActiveGroup ->
                                    "Aktif • Suara grup tetap masuk walau keluar aplikasi"
                                backgroundStandbyEnabled ->
                                    "Siaga • Aktif otomatis saat masuk grup"
                                else ->
                                    "Radio berhenti saat Anda keluar aplikasi"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = backgroundStandbyEnabled,
                    onCheckedChange = { onToggleBackgroundStandby() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ChassisDeep,
                        checkedTrackColor = SignalEmerald,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = PanelElevated,
                        uncheckedBorderColor = PanelBorder
                    ),
                    modifier = Modifier.testTag("background_standby_switch")
                )
            }
        }
    }
}

@Composable
private fun QuickChannelStrip(
    channels: List<SavedGroup>,
    activeChannelCode: String?,
    onSelectChannel: (String) -> Unit,
    onOpenCreateGroup: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PILIH CHANNEL CEPAT (SAMAKAN ANTAR HP)",
                style = MaterialTheme.typography.labelSmall,
                color = SignalEmerald
            )
            Text(
                text = "+ Grup Kustom",
                style = MaterialTheme.typography.labelSmall,
                color = SignalOrange,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenCreateGroup)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("quick_add_group_link")
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(channels, key = { it.channelCode }) { item ->
                val isSelected = item.channelCode == activeChannelCode
                val accent = if (item.builtInChannel) SignalEmerald else SignalOrange
                val shortLabel = if (item.builtInChannel) {
                    item.channelCode
                } else {
                    item.name.take(12)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) accent.copy(alpha = 0.2f) else PanelSurface,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else PanelBorder
                    ),
                    modifier = Modifier
                        .clickable { onSelectChannel(item.channelCode) }
                        .testTag("quick_channel_${item.channelCode}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (!item.builtInChannel) {
                            Icon(
                                imageVector = if (item.publicGroup) Icons.Rounded.Public else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = shortLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveGroupCard(
    group: SavedGroup?,
    publicGroups: List<PublicGroupSummary>,
    selfClientId: String,
    selfCallsign: String,
    members: List<ChannelMember>,
    activeSpeakerCallsign: String,
    isTransmitting: Boolean,
    onOpenCreate: () -> Unit,
    onOpenJoin: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onJoinPublicGroup: (PublicGroupSummary) -> Unit,
    onCopyCode: (String) -> Unit,
    onShareInvite: (SavedGroup) -> Unit,
    onManageGroup: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, PanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (group == null) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Grup Walkie-Talkie",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Buat grup untuk tim atau keluarga Anda, lalu bagikan kode undangan agar semua bisa langsung bicara bersama.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenCreate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalOrange,
                            contentColor = ChassisDeep
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_create_group_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buat Grup")
                    }
                    OutlinedButton(
                        onClick = onOpenJoin,
                        border = BorderStroke(1.dp, SignalOrange),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_join_group_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Login,
                            contentDescription = null,
                            tint = SignalOrange,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Gabung Kode", color = SignalOrange)
                    }
                }

                if (publicGroups.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "GRUP PUBLIK TERSEDIA",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalEmerald
                        )
                        publicGroups.take(3).forEach { pub ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PanelElevated,
                                border = BorderStroke(1.dp, PanelBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJoinPublicGroup(pub) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pub.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${pub.channelCode} • ${pub.creatorCallsign}",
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
        } else {
            val isAdmin = !group.builtInChannel && group.creatorId == selfClientId
            val roster = remember(members, selfClientId, selfCallsign, isAdmin) {
                val remotes = members.filterNot { it.clientId == selfClientId }
                listOf(
                    ChannelMember(
                        clientId = selfClientId,
                        callsign = selfCallsign,
                        online = true,
                        admin = isAdmin,
                        lastSeenMs = System.currentTimeMillis()
                    )
                ) + remotes
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (group.publicGroup || group.builtInChannel) Icons.Rounded.Public else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (group.publicGroup || group.builtInChannel) SignalEmerald else SignalOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (group.builtInChannel) {
                                    "CHANNEL // ${group.channelCode}"
                                } else {
                                    "KODE // ${group.channelCode}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (group.builtInChannel) SignalEmerald else SignalOrange
                            )
                            IconButton(
                                onClick = { onCopyCode(group.channelCode) },
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("copy_group_code_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.copy_code),
                                    tint = SignalOrange,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { onShareInvite(group) },
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("share_group_invite_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.share_invite),
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = onOpenSwitcher,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, PanelBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("switch_group_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Grup")
                        }
                        IconButton(
                            onClick = onManageGroup,
                            modifier = Modifier.testTag("manage_group_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.manage_group),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    roster.forEach { member ->
                        val isSelf = member.clientId == selfClientId
                        val isSpeaking = if (isSelf) isTransmitting else {
                            activeSpeakerCallsign.isNotBlank() && member.callsign == activeSpeakerCallsign
                        }
                        MemberChip(
                            member = member,
                            isSelf = isSelf,
                            isSpeaking = isSpeaking
                        )
                    }
                }
                if (group.builtInChannel && roster.size <= 1) {
                    Text(
                        text = "Pilih ${group.channelCode} di HP kedua untuk langsung berbicara bersama tanpa perlu membuat grup.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberChip(
    member: ChannelMember,
    isSelf: Boolean,
    isSpeaking: Boolean
) {
    val bgColor = when {
        isSpeaking -> SignalOrange.copy(alpha = 0.22f)
        member.online && isSelf -> SignalEmerald.copy(alpha = 0.14f)
        member.online -> PanelElevated
        else -> ChassisDark
    }
    val borderColor = when {
        isSpeaking -> SignalOrange
        member.online && isSelf -> SignalEmerald.copy(alpha = 0.6f)
        member.online -> PanelBorder
        else -> PanelBorder.copy(alpha = 0.5f)
    }
    val dotColor = when {
        isSpeaking -> SignalOrange
        member.online -> SignalEmerald
        else -> TextMuted
    }
    val roleSuffix = buildString {
        if (isSelf) append(" (Anda)")
        if (member.admin) append(" ★")
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSpeaking) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = SignalOrange,
                    modifier = Modifier.size(13.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = "${member.callsign}$roleSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = if (member.online) MaterialTheme.colorScheme.onSurface else TextMuted
            )
        }
    }
}

@Composable
private fun TacticalLcdDisplay(data: WalkieConsoleUiState) {
    val statusColor by animateColorAsState(
        targetValue = when (data.radioStatus) {
            RadioStatus.TRANSMITTING -> SignalOrange
            RadioStatus.RECEIVING -> SignalEmerald
            RadioStatus.BUSY -> SignalRed
            RadioStatus.STANDBY -> SignalEmerald
            RadioStatus.OFFLINE -> SignalAmber
            RadioStatus.NO_CHANNEL -> TextMuted
        },
        label = "lcdStatusColor"
    )

    val statusLabel = when (data.radioStatus) {
        RadioStatus.NO_CHANNEL -> "OFFLINE • PILIH ATAU BUAT GRUP"
        RadioStatus.OFFLINE -> "MENYAMBUNG KE INTERNET…"
        RadioStatus.STANDBY -> "SIAGA • FREKUENSI GRUP TERBUKA"
        RadioStatus.TRANSMITTING -> "ON AIR • MENGIRIM KE GRUP"
        RadioStatus.RECEIVING -> "RX • ${data.activeSpeakerCallsign.uppercase()}"
        RadioStatus.BUSY -> "SIBUK • ${data.activeSpeakerCallsign.uppercase()} BICARA"
    }

    val activeLevel = when (data.radioStatus) {
        RadioStatus.TRANSMITTING -> data.micLevel
        RadioStatus.RECEIVING -> data.speakerLevel
        else -> 0f
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ChassisDeep,
        border = BorderStroke(1.5.dp, statusColor.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                }

                if (data.radioStatus == RadioStatus.TRANSMITTING) {
                    val secs = data.txElapsedMillis / 1000.0
                    Text(
                        text = String.format(Locale.US, "%04.1fs / 22s", secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalOrangeGlow
                    )
                } else {
                    Text(
                        text = "16kHz AES-GCM",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            AudioSpectrumCanvas(
                level = activeLevel,
                barColor = statusColor,
                isActive = data.radioStatus == RadioStatus.TRANSMITTING ||
                    data.radioStatus == RadioStatus.RECEIVING ||
                    data.radioStatus == RadioStatus.BUSY
            )
        }
    }
}

@Composable
private fun AudioSpectrumCanvas(
    level: Float,
    barColor: Color,
    isActive: Boolean
) {
    val smoothed by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "spectrumLevel"
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        val barCount = 28
        val spacing = 4.dp.toPx()
        val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)
        val centerY = size.height / 2f

        for (i in 0 until barCount) {
            val phase = (i - barCount / 2f) / (barCount / 2f)
            val envelope = (1f - phase * phase * 0.65f).coerceIn(0.25f, 1f)
            val harmonic = 0.65f + 0.35f * sin(i * 1.15f + smoothed * 9f)
            val fraction = if (isActive) {
                (0.14f + smoothed * 0.86f * envelope * harmonic).coerceIn(0.10f, 1f)
            } else {
                0.08f
            }
            val barHeight = size.height * fraction
            val x = i * (barWidth + spacing)
            val y = centerY - barHeight / 2f
            drawRoundRect(
                color = if (isActive) barColor else PanelBorder,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun PttConsoleButton(
    status: RadioStatus,
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPressStart: () -> Unit,
    onPressRelease: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentStatus by rememberUpdatedState(status)
    val currentHasAudioPermission by rememberUpdatedState(hasAudioPermission)
    val currentOnRequestPermission by rememberUpdatedState(onRequestPermission)
    val currentOnPressStart by rememberUpdatedState(onPressStart)
    val currentOnPressRelease by rememberUpdatedState(onPressRelease)
    val isTransmitting = status == RadioStatus.TRANSMITTING

    val scale by animateFloatAsState(
        targetValue = if (isTransmitting) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pttScale"
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            !hasAudioPermission -> SignalAmber
            status == RadioStatus.TRANSMITTING -> SignalOrange
            status == RadioStatus.RECEIVING -> SignalEmerald
            status == RadioStatus.BUSY -> SignalRed
            status == RadioStatus.OFFLINE -> SignalAmber
            status == RadioStatus.NO_CHANNEL -> PanelBorder
            else -> SignalOrange.copy(alpha = 0.7f)
        },
        label = "pttRingColor"
    )

    val buttonLabel = when {
        !hasAudioPermission -> stringResource(R.string.ptt_mic_permission_needed)
        status == RadioStatus.TRANSMITTING -> stringResource(R.string.ptt_transmitting)
        status == RadioStatus.RECEIVING -> stringResource(R.string.ptt_receiving)
        status == RadioStatus.BUSY -> stringResource(R.string.ptt_channel_busy)
        status == RadioStatus.OFFLINE -> "MENUNGGU INTERNET…"
        status == RadioStatus.NO_CHANNEL -> "BUAT ATAU GABUNG GRUP"
        else -> stringResource(R.string.ptt_hold_to_talk)
    }

    val buttonIcon = when {
        !hasAudioPermission -> Icons.Rounded.MicNone
        status == RadioStatus.TRANSMITTING -> Icons.Rounded.Mic
        status == RadioStatus.RECEIVING -> Icons.Rounded.PhoneInTalk
        else -> Icons.Rounded.Radio
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(216.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ringColor.copy(alpha = if (isTransmitting) 0.34f else 0.16f),
                            ChassisDeep
                        )
                    )
                )
                .border(
                    width = if (isTransmitting) 4.dp else 2.dp,
                    color = ringColor,
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()

                        if (!currentHasAudioPermission) {
                            currentOnRequestPermission()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            return@awaitEachGesture
                        }

                        if (currentStatus != RadioStatus.STANDBY) {
                            currentOnPressStart()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            return@awaitEachGesture
                        }

                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnPressStart()
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                event.changes.forEach { it.consume() }
                                if (event.changes.none { it.pressed }) {
                                    break
                                }
                            }
                        } finally {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnPressRelease()
                        }
                    }
                }
                .testTag("ptt_button")
        ) {
            Surface(
                shape = CircleShape,
                color = if (isTransmitting) SignalOrange else PanelElevated,
                border = BorderStroke(2.dp, if (isTransmitting) SignalOrangeGlow else PanelBorder),
                modifier = Modifier.size(168.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = buttonIcon,
                        contentDescription = buttonLabel,
                        tint = if (isTransmitting) ChassisDeep else ringColor,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isTransmitting) "ON AIR" else "PTT",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isTransmitting) ChassisDeep else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Text(
            text = buttonLabel,
            style = MaterialTheme.typography.labelLarge,
            color = ringColor
        )
    }
}

@Composable
private fun TransmissionHistoryCard(logs: List<TransmissionLogItem>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PanelSurface,
        border = BorderStroke(1.dp, PanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.recent_transmissions_title),
                style = MaterialTheme.typography.titleMedium
            )
            AnimatedVisibility(visible = logs.isEmpty()) {
                Text(
                    text = "Belum ada transmisi suara di sesi ini. Tahan tombol PTT untuk mengirim suara ke grup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (logs.isNotEmpty()) {
                val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    logs.take(5).forEach { log ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (log.selfTransmission) SignalOrange else SignalEmerald)
                                )
                                Text(
                                    text = if (log.selfTransmission) "${log.senderCallsign} (Keluar)" else "${log.senderCallsign} (Masuk)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.1fs • %s",
                                    log.durationMillis / 1000.0,
                                    timeFmt.format(Date(log.timestampMillis))
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun copyGroupCode(context: Context, code: String) {
    copyText(context, "Kode Grup WalkieNet", code)
}

private fun copyText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareGroupInvite(context: Context, group: SavedGroup) {
    val inviteText = "Gabung ke grup WalkieNet \"${group.name}\"!\nKode Grup: ${group.channelCode}\nBuka aplikasi WalkieNet -> Gabung Kode -> masukkan ${group.channelCode}."
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Undangan Grup WalkieNet: ${group.name}")
        putExtra(Intent.EXTRA_TEXT, inviteText)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan Undangan Grup"))
}
