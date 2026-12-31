package com.ted.wifimonitor.ui.scanner

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ted.wifimonitor.data.local.DeviceTrustStore
import com.ted.wifimonitor.data.local.TrustStatus
import com.ted.wifimonitor.data.network.LanScanner
import com.ted.wifimonitor.data.network.NetworkDevice
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class UiNetworkDevice(
    val device: NetworkDevice,
    val trustStatus: TrustStatus,
    val customAlias: String?
)

data class ScannerUiState(
    val isScanning: Boolean = false,
    val devices: List<UiNetworkDevice> = emptyList()
) {
    val intruderCount: Int get() = devices.count { it.trustStatus == TrustStatus.INTRUDER }
    val knownCount: Int get() = devices.count { it.trustStatus == TrustStatus.KNOWN }
}

class LanScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = LanScanner(application)
    private val trustStore = DeviceTrustStore(application)
    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()
    private var scanJob: Job? = null

    fun startScan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, devices = emptyList()) }
            scanner.scanNetwork()
                .catch { _uiState.update { it.copy(isScanning = false) } }
                .onCompletion { _uiState.update { it.copy(isScanning = false) } }
                .collect { raw ->
                    val mapped = raw.map { dev ->
                        val tag = trustStore.getTag(dev.ip)
                        UiNetworkDevice(dev, tag.status, tag.alias)
                    }.sortedWith(
                        compareBy {
                            when (it.trustStatus) {
                                TrustStatus.INTRUDER -> 0
                                TrustStatus.UNKNOWN -> 1
                                TrustStatus.KNOWN -> 2
                            }
                        }
                    )
                    _uiState.update { it.copy(devices = mapped) }
                }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        _uiState.update { it.copy(isScanning = false) }
    }

    fun markDevice(ip: String, status: TrustStatus, alias: String? = null) {
        val currentAlias = alias ?: trustStore.getTag(ip).alias
        trustStore.setTag(ip, status, currentAlias)
        _uiState.update { state ->
            state.copy(devices = state.devices.map {
                if (it.device.ip == ip) it.copy(trustStatus = status, customAlias = currentAlias) else it
            })
        }
    }
}
