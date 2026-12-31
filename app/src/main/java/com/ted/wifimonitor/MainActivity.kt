package com.ted.wifimonitor

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.ted.wifimonitor.ui.channels.ChannelAnalyzerScreen
import com.ted.wifimonitor.ui.dashboard.WifiSignalScreen
import com.ted.wifimonitor.ui.scanner.LanScannerScreen
import com.ted.wifimonitor.ui.speedtest.SpeedTestScreen

private enum class AppTab(val label: String, val icon: ImageVector) {
    SIGNAL("Señal", Icons.Rounded.Wifi),
    SCANNER("Equipos", Icons.Rounded.Devices),
    CHANNELS("Canales", Icons.Rounded.BarChart),
    SPEED("Velocidad", Icons.Rounded.Speed)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF00E676), background = Color(0xFF0F1115), surface = Color(0xFF1A1D24))) {
                WifiMonitorApp()
            }
        }
    }
}

@Composable
private fun WifiMonitorApp() {
    var selectedTab by remember { mutableStateOf(AppTab.SIGNAL) }
    val permissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) { launcher.launch(permissions) }

    Scaffold(
        containerColor = Color(0xFF0F1115),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF161920), contentColor = Color.White) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF00E676),
                            selectedTextColor = Color(0xFF00E676),
                            indicatorColor = Color(0xFF00E676).copy(alpha = 0.15f),
                            unselectedIconColor = Color.Gray,
                            unselectedTextColor = Color.Gray
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (selectedTab) {
                AppTab.SIGNAL -> WifiSignalScreen()
                AppTab.SCANNER -> LanScannerScreen()
                AppTab.CHANNELS -> ChannelAnalyzerScreen()
                AppTab.SPEED -> SpeedTestScreen()
            }
        }
    }
}
