package com.ted.wifimonitor.ui.scanner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ted.wifimonitor.data.local.TrustStatus

@Composable
fun LanScannerScreen(viewModel: LanScannerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var deviceToRename by remember { mutableStateOf<UiNetworkDevice?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("DISPOSITIVOS EN RED", color = Color.Gray, fontSize = 12.sp)
                Text("${state.devices.size} encontrados", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { if (state.isScanning) viewModel.stopScan() else viewModel.startScan() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isScanning) Color(0xFFFF5252) else Color(0xFF00E676),
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (state.isScanning) "Detener" else "Escanear", fontWeight = FontWeight.Bold)
            }
        }

        if (state.isScanning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = Color(0xFF00E676),
                trackColor = Color(0xFF1A1D24)
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryBadge("Conocidos: ${state.knownCount}", Color(0xFF00E676), Modifier.weight(1f))
            SummaryBadge("Intrusos: ${state.intruderCount}", Color(0xFFFF5252), Modifier.weight(1f))
        }

        if (state.devices.isEmpty() && !state.isScanning) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Toca \"Escanear\" para barrer tu red WiFi", color = Color.Gray, fontSize = 15.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(state.devices, key = { it.device.ip }) { item ->
                    DeviceCard(
                        item = item,
                        onMarkKnown = { deviceToRename = item },
                        onMarkIntruder = { viewModel.markDevice(item.device.ip, TrustStatus.INTRUDER) },
                        onResetUnknown = { viewModel.markDevice(item.device.ip, TrustStatus.UNKNOWN, null) }
                    )
                }
            }
        }
    }

    deviceToRename?.let { target ->
        var aliasText by remember(target.device.ip) {
            mutableStateOf(target.customAlias ?: target.device.hostname.takeIf { it != "Desconocido" }.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { deviceToRename = null },
            containerColor = Color(0xFF1A1D24),
            title = { Text("Marcar como conocido", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("IP: ${target.device.ip}", color = Color.Gray, fontSize = 13.sp)
                    OutlinedTextField(
                        value = aliasText,
                        onValueChange = { aliasText = it },
                        label = { Text("Nombre o apodo (ej. Módem, TV)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF00E676),
                            unfocusedBorderColor = Color.Gray
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.markDevice(target.device.ip, TrustStatus.KNOWN, aliasText)
                    deviceToRename = null
                }) { Text("Guardar", color = Color(0xFF00E676), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deviceToRename = null }) { Text("Cancelar", color = Color.Gray) }
            }
        )
    }
}

@Composable
private fun DeviceCard(
    item: UiNetworkDevice,
    onMarkKnown: () -> Unit,
    onMarkIntruder: () -> Unit,
    onResetUnknown: () -> Unit
) {
    val dev = item.device
    val accentColor = when (item.trustStatus) {
        TrustStatus.KNOWN -> Color(0xFF00E676)
        TrustStatus.INTRUDER -> Color(0xFFFF5252)
        TrustStatus.UNKNOWN -> Color(0xFFFFD600)
    }
    val statusLabel = when (item.trustStatus) {
        TrustStatus.KNOWN -> "CONOCIDO"
        TrustStatus.INTRUDER -> "INTRUSO"
        TrustStatus.UNKNOWN -> "SIN REVISAR"
    }
    val displayName = item.customAlias?.takeIf { it.isNotBlank() } ?: dev.hostname

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)),
        border = BorderStroke(
            width = if (item.trustStatus == TrustStatus.INTRUDER) 1.5.dp else 1.dp,
            color = accentColor.copy(alpha = if (item.trustStatus == TrustStatus.INTRUDER) 0.8f else 0.25f)
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(displayName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${dev.ip} · ${if (dev.latencyMs >= 0) "${dev.latencyMs} ms" else "--"}", color = Color.LightGray, fontSize = 13.sp)
                }
                Surface(color = accentColor.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                    Text(statusLabel, color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            if (!dev.ssdpServer.isNullOrBlank()) {
                Text("UPnP: ${dev.ssdpServer}", color = Color.Gray, fontSize = 12.sp)
            }
            val meta = buildList {
                if (dev.discoverySources.isNotEmpty()) add("Vía: ${dev.discoverySources.joinToString(", ")}")
                if (dev.openPorts.isNotEmpty()) add("Puertos: ${dev.openPorts.joinToString(", ")}")
            }.joinToString(" | ")
            if (meta.isNotEmpty()) Text(meta, color = Color(0xFF8A94A6), fontSize = 11.sp)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onMarkKnown,
                    border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) { Text("Conocido", color = Color(0xFF00E676), fontSize = 13.sp) }

                OutlinedButton(
                    onClick = onMarkIntruder,
                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) { Text("Intruso", color = Color(0xFFFF5252), fontSize = 13.sp) }

                if (item.trustStatus != TrustStatus.UNKNOWN) {
                    TextButton(onClick = onResetUnknown, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                        Text("Limpiar", color = Color.Gray, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = color.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}
