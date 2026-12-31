package com.ted.wifimonitor.ui.channels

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ted.wifimonitor.data.network.*

@Composable
fun ChannelAnalyzerScreen() {
    val context = LocalContext.current
    val analyzer = remember { WifiChannelAnalyzer(context) }
    var analysis by remember { mutableStateOf(ChannelAnalysisResult()) }
    var selectedBand by remember { mutableStateOf(WifiBand.BAND_24) }
    var scanMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        analyzer.observeScans().collect { res ->
            analysis = res
            scanMessage = if (res.isThrottled) "Android limitó el escaneo (máx. 4 cada 2 min). Mostrando caché." else null
        }
    }

    val currentStats = if (selectedBand == WifiBand.BAND_24) analysis.stats24 else analysis.stats5
    val bestChannel = if (selectedBand == WifiBand.BAND_24) analysis.bestChannel24 else analysis.bestChannel5
    val bandNetworks = analysis.networks.filter { it.band == selectedBand }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("ANALIZADOR DE CANALES", color = Color.Gray, fontSize = 12.sp)
                Text("${bandNetworks.size} redes en ${selectedBand.label}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    val ok = analyzer.triggerScan()
                    scanMessage = if (!ok) "Límite de escaneo alcanzado, espera unos segundos." else "Escaneando..."
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Refrescar", fontWeight = FontWeight.Bold) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WifiBand.entries.forEach { band ->
                val active = selectedBand == band
                OutlinedButton(
                    onClick = { selectedBand = band },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) Color(0xFF00E676) else Color(0xFF2A2F3A)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (active) Color(0xFF00E676).copy(alpha = 0.15f) else Color(0xFF1A1D24)
                    )
                ) { Text(band.label, color = if (active) Color(0xFF00E676) else Color.LightGray, fontWeight = FontWeight.Bold) }
            }
        }

        if (scanMessage != null) Text(scanMessage!!, color = Color(0xFFFFD600), fontSize = 12.sp)

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF14291E)),
            border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.5f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("CANAL RECOMENDADO (${selectedBand.label})", color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Configura tu módem en el Canal $bestChannel", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("Ch $bestChannel", color = Color(0xFF00E676), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { Text("Saturación por canal", color = Color.LightGray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            items(currentStats, key = { "${it.band}_${it.channel}" }) { ChannelBarRow(it) }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Redes vecinas detectadas", color = Color.LightGray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            items(bandNetworks, key = { it.bssid + it.frequencyMhz }) { NeighborRow(it) }
        }
    }
}

@Composable
private fun ChannelBarRow(stat: ChannelStat) {
    val barColor = when {
        stat.saturationScore < 30 -> Color(0xFF00E676)
        stat.saturationScore < 65 -> Color(0xFFFFD600)
        else -> Color(0xFFFF5252)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)),
        border = if (stat.isRecommended) BorderStroke(1.dp, Color(0xFF00E676)) else null,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Ch ${stat.channel}", color = if (stat.isRecommended) Color(0xFF00E676) else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.width(46.dp))
            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF2A2F3A))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((stat.saturationScore / 100f).coerceAtLeast(0.03f)).clip(RoundedCornerShape(5.dp)).background(barColor))
            }
            Text("${stat.networkCount} red${if (stat.networkCount == 1) "" else "es"}", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.width(56.dp))
        }
    }
}

@Composable
private fun NeighborRow(net: NeighborNetwork) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF161920)).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(net.ssid, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text("Canal ${net.channel} · ${net.frequencyMhz} MHz", color = Color.Gray, fontSize = 11.sp)
        }
        Text("${net.rssiDbm} dBm", color = if (net.rssiDbm >= -65) Color(0xFFFF5252) else Color.LightGray, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
