package com.ted.wifimonitor.ui.speedtest

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ted.wifimonitor.data.network.SpeedTestPhase
import com.ted.wifimonitor.data.network.SpeedTestState
import com.ted.wifimonitor.data.network.SpeedTester
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun SpeedTestScreen() {
    val scope = rememberCoroutineScope()
    val tester = remember { SpeedTester() }
    var state by remember { mutableStateOf(SpeedTestState()) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    val isRunning = state.phase in listOf(SpeedTestPhase.PING, SpeedTestPhase.DOWNLOAD, SpeedTestPhase.UPLOAD)

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("TEST DE VELOCIDAD", color = Color.Gray, fontSize = 12.sp)
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val phaseText = when (state.phase) {
                    SpeedTestPhase.IDLE -> "Listo para medir"
                    SpeedTestPhase.PING -> "Midiendo Ping y Jitter..."
                    SpeedTestPhase.DOWNLOAD -> "Midiendo Descarga..."
                    SpeedTestPhase.UPLOAD -> "Midiendo Subida..."
                    SpeedTestPhase.DONE -> "Prueba completada"
                    SpeedTestPhase.ERROR -> state.errorMessage ?: "Error"
                }
                Text(phaseText, color = if (state.phase == SpeedTestPhase.ERROR) Color(0xFFFF5252) else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().height(8.dp), color = Color(0xFF00E676), trackColor = Color(0xFF2A2F3A))
                Button(
                    onClick = {
                        if (isRunning) { testJob?.cancel(); state = SpeedTestState() }
                        else { testJob = scope.launch { tester.runTest().collect { state = it } } }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isRunning) Color(0xFFFF5252) else Color(0xFF00E676), contentColor = Color.Black),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (isRunning) "Cancelar" else "Iniciar Test", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SpeedMetricCard("Descarga", "%.1f Mbps".format(state.downloadMbps), Color(0xFF00E676), Modifier.weight(1f))
            SpeedMetricCard("Subida", "%.1f Mbps".format(state.uploadMbps), Color(0xFF40C4FF), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SpeedMetricCard("Ping", "%.0f ms".format(state.pingMs), Color(0xFFFFD600), Modifier.weight(1f))
            SpeedMetricCard("Jitter", "%.1f ms".format(state.jitterMs), Color(0xFFFFAB40), Modifier.weight(1f))
        }
    }
}

@Composable
private fun SpeedMetricCard(title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)), shape = RoundedCornerShape(14.dp), modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Color.Gray, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
