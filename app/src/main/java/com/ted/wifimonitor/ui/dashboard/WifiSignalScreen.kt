package com.ted.wifimonitor.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ted.wifimonitor.data.network.WifiSignalMonitor
import com.ted.wifimonitor.data.network.WifiSignalSnapshot

@Composable
fun WifiSignalScreen() {
    val context = LocalContext.current
    val monitor = remember { WifiSignalMonitor(context) }
    var current by remember { mutableStateOf(WifiSignalSnapshot()) }
    val history = remember { mutableStateListOf<Int>() }

    LaunchedEffect(Unit) {
        monitor.observeSignal(1000L).collect { snap ->
            current = snap
            history.add(snap.rssiDbm)
            if (history.size > 60) history.removeAt(0)
        }
    }

    val signalColor = when {
        current.rssiDbm >= -60 -> Color(0xFF00E676)
        current.rssiDbm >= -75 -> Color(0xFFFFD600)
        else -> Color(0xFFFF5252)
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("RED ACTUAL", color = Color.Gray, fontSize = 12.sp)
                Text(current.ssid, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Surface(color = signalColor.copy(alpha = 0.18f), shape = RoundedCornerShape(12.dp)) {
                Text(
                    current.qualityLabel, color = signalColor, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${current.rssiDbm}", color = signalColor, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" dBm", color = Color.LightGray, fontSize = 18.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                Spacer(modifier = Modifier.height(12.dp))
                LiveSignalGraph(history.toList(), signalColor, Modifier.fillMaxWidth().height(180.dp))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("-100 dBm (Mala)", color = Color.Gray, fontSize = 11.sp)
                    Text("Últimos 60s", color = Color.Gray, fontSize = 11.sp)
                    Text("-30 dBm (Tope)", color = Color.Gray, fontSize = 11.sp)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("Banda / Canal", "${current.band} · Ch ${current.channel}", Modifier.weight(1f))
            MetricCard("Frecuencia", "${current.frequencyMhz} MHz", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("Enlace (Link)", "${current.linkSpeedMbps} Mbps", Modifier.weight(1f))
            MetricCard("RX / TX", "${current.rxLinkSpeedMbps} / ${current.txLinkSpeedMbps} Mbps", Modifier.weight(1f))
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D24)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = Color.Gray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LiveSignalGraph(samples: List<Int>, lineColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val minDbm = -100f; val maxDbm = -30f; val range = maxDbm - minDbm
        listOf(-50f, -70f, -90f).forEach { ref ->
            val y = size.height * (1f - ((ref - minDbm) / range))
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        if (samples.size < 2) return@Canvas
        val stepX = size.width / 59f
        val linePath = Path(); val fillPath = Path()
        samples.forEachIndexed { idx, dbm ->
            val x = idx * stepX
            val y = size.height * (1f - ((dbm.toFloat().coerceIn(minDbm, maxDbm) - minDbm) / range))
            if (idx == 0) { linePath.moveTo(x, y); fillPath.moveTo(x, size.height); fillPath.lineTo(x, y) }
            else { linePath.lineTo(x, y); fillPath.lineTo(x, y) }
        }
        fillPath.lineTo((samples.size - 1) * stepX, size.height)
        fillPath.close()
        drawPath(fillPath, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(linePath, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}
