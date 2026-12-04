package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LocalPrefsStore
import com.example.ui.theme.ChassisDark
import com.example.ui.theme.ChassisDeep
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeGlow
import com.example.ui.theme.SignalRed
import com.example.ui.theme.TextMuted

@Composable
fun RegistrationScreen(
    initialFullName: String = "",
    initialCallsign: String = "",
    initialPhoneNumber: String = "",
    initialUnitOrCity: String = "",
    onOpenSettings: (() -> Unit)? = null,
    onSubmitRegistration: (
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var fullName by remember(initialFullName) { mutableStateOf(initialFullName) }
    var callsign by remember(initialCallsign) { mutableStateOf(initialCallsign) }
    var callsignEditedManually by remember(initialCallsign) {
        mutableStateOf(initialCallsign.isNotBlank())
    }
    var phoneNumber by remember(initialPhoneNumber) { mutableStateOf(initialPhoneNumber) }
    var unitOrCity by remember(initialUnitOrCity) { mutableStateOf(initialUnitOrCity) }
    var agreedToTerms by remember { mutableStateOf(false) }
    var triedSubmit by remember { mutableStateOf(false) }

    val nameValid = LocalPrefsStore.isValidFullName(fullName)
    val callsignValid = LocalPrefsStore.isValidCallsign(callsign)
    val phoneValid = LocalPrefsStore.isValidPhoneNumber(phoneNumber)
    val formValid = nameValid && callsignValid && phoneValid && agreedToTerms

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SignalOrange,
        unfocusedBorderColor = PanelBorder,
        errorBorderColor = SignalRed,
        focusedLabelColor = SignalOrange,
        cursorColor = SignalOrange
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ChassisDeep, ChassisDark, ChassisDeep)))
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (onOpenSettings != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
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
            } else {
                Spacer(Modifier.height(4.dp))
            }

            // Tactical Operator Badge Header
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(SignalOrange.copy(alpha = 0.28f), PanelSurface)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = PanelElevated,
                    border = BorderStroke(2.dp, SignalOrange.copy(alpha = 0.85f)),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Badge,
                            contentDescription = null,
                            tint = SignalOrange,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SignalEmerald.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = SignalEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.reg_badge_required),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = SignalEmerald
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.reg_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.reg_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Registration Form Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, PanelBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { input ->
                            val clamped = input.take(40)
                            fullName = clamped
                            if (!callsignEditedManually) {
                                val firstToken = clamped.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                                callsign = firstToken.take(24)
                            }
                        },
                        label = { Text("Nama Lengkap *") },
                        placeholder = { Text("Mis. Budi Santoso") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = SignalOrange)
                        },
                        singleLine = true,
                        isError = triedSubmit && !nameValid,
                        supportingText = {
                            if (triedSubmit && !nameValid) {
                                Text("Nama lengkap wajib diisi (2-40 karakter).", color = SignalRed)
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_fullname_input")
                    )

                    OutlinedTextField(
                        value = callsign,
                        onValueChange = { input ->
                            callsignEditedManually = true
                            callsign = input.take(24)
                        },
                        label = { Text("Callsign / Nama Panggilan Radio *") },
                        placeholder = { Text("Mis. Budi-01 atau Elang") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Radio, contentDescription = null, tint = SignalOrange)
                        },
                        singleLine = true,
                        isError = triedSubmit && !callsignValid,
                        supportingText = {
                            if (triedSubmit && !callsignValid) {
                                Text("Callsign wajib diisi (2-24 karakter).", color = SignalRed)
                            } else {
                                Text(
                                    "Ditampilkan ke anggota lain saat Anda berbicara.",
                                    color = TextMuted
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_callsign_input")
                    )

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { input ->
                            val filtered = buildString {
                                input.forEachIndexed { index, c ->
                                    if (c.isDigit() || (index == 0 && c == '+')) {
                                        append(c)
                                    }
                                }
                            }.take(16)
                            phoneNumber = filtered
                        },
                        label = { Text("Nomor HP / WhatsApp *") },
                        placeholder = { Text("Contoh: 081234567890") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Phone, contentDescription = null, tint = SignalOrange)
                        },
                        singleLine = true,
                        isError = triedSubmit && !phoneValid,
                        supportingText = {
                            if (triedSubmit && !phoneValid) {
                                Text("Masukkan nomor HP valid (9-15 digit).", color = SignalRed)
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next
                        ),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_phone_input")
                    )

                    OutlinedTextField(
                        value = unitOrCity,
                        onValueChange = { unitOrCity = it.take(32) },
                        label = { Text("Tim / Komunitas / Kota (Opsional)") },
                        placeholder = { Text("Mis. Touring Bandung / Tim Lapangan") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Groups, contentDescription = null, tint = SignalEmerald)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { focusManager.clearFocus() }
                        ),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_unit_input")
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (agreedToTerms) SignalEmerald.copy(alpha = 0.10f) else PanelElevated,
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                triedSubmit && !agreedToTerms -> SignalRed
                                agreedToTerms -> SignalEmerald.copy(alpha = 0.6f)
                                else -> PanelBorder
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { agreedToTerms = !agreedToTerms }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = agreedToTerms,
                                onCheckedChange = { agreedToTerms = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = SignalEmerald,
                                    uncheckedColor = TextMuted,
                                    checkmarkColor = ChassisDeep
                                ),
                                modifier = Modifier.testTag("reg_agree_checkbox")
                            )
                            Text(
                                text = stringResource(R.string.reg_agree_terms),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Button(
                        onClick = {
                            triedSubmit = true
                            focusManager.clearFocus()
                            if (formValid) {
                                onSubmitRegistration(fullName, callsign, phoneNumber, unitOrCity)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (formValid) SignalOrange else SignalOrangeGlow.copy(alpha = 0.45f),
                            contentColor = ChassisDeep
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("reg_submit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.reg_submit_button),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
