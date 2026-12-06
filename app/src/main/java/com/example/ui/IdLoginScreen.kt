package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalRed

@Composable
fun IdLoginScreen(
    onLoginSuccess: (operatorId: String, fullName: String) -> Unit
) {
    var operatorIdInput by remember { mutableStateOf("") }
    var fullNameInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = PanelSurface
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                shape = RoundedCornerShape(24.dp),
                color = PanelElevated,
                border = BorderStroke(1.dp, PanelBorder),
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = SignalEmerald.copy(alpha = 0.15f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Radio,
                                contentDescription = null,
                                tint = SignalEmerald,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    Text(
                        text = "WalkieNet ID Login",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Masukkan ID Operator atau Callsign Anda. ID ini menjaga fitur, riwayat, dan grup Anda tetap tersimpan dan tidak hilang di perangkat apa pun.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(4.dp))

                    OutlinedTextField(
                        value = operatorIdInput,
                        onValueChange = {
                            operatorIdInput = it
                            errorMessage = null
                        },
                        label = { Text("ID Operator / Callsign (Contoh: Alpha01)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        leadingIcon = {
                            Icon(Icons.Rounded.Badge, contentDescription = null, tint = SignalEmerald)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("operator_id_input")
                    )

                    OutlinedTextField(
                        value = fullNameInput,
                        onValueChange = {
                            fullNameInput = it
                            errorMessage = null
                        },
                        label = { Text("Nama Lengkap Operator (Opsional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        leadingIcon = {
                            Icon(Icons.Rounded.Login, contentDescription = null, tint = SignalOrange)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("operator_name_input")
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalRed,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = {
                            val cleanId = operatorIdInput.trim()
                            val cleanName = fullNameInput.trim().ifBlank { cleanId }
                            if (cleanId.length < 2) {
                                errorMessage = "ID Operator minimal harus 2 karakter."
                                return@Button
                            }
                            if (!cleanId.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                                errorMessage = "ID hanya boleh berisi huruf, angka, underscore, atau tanda hubung."
                                return@Button
                            }
                            onLoginSuccess(cleanId, cleanName)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("login_submit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Login,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Masuk / Hubungkan ID",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
    }
}
