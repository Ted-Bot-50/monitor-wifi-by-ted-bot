package com.ted.wifimonitor.data.local

import android.content.Context

enum class TrustStatus { UNKNOWN, KNOWN, INTRUDER }

data class DeviceTag(
    val status: TrustStatus = TrustStatus.UNKNOWN,
    val alias: String? = null
)

class DeviceTrustStore(context: Context) {
    private val prefs = context.getSharedPreferences("wifi_trust_store", Context.MODE_PRIVATE)

    fun getTag(ip: String): DeviceTag {
        val statusName = prefs.getString("status_$ip", TrustStatus.UNKNOWN.name)
        val status = runCatching { TrustStatus.valueOf(statusName ?: "") }.getOrDefault(TrustStatus.UNKNOWN)
        return DeviceTag(status = status, alias = prefs.getString("alias_$ip", null))
    }

    fun setTag(ip: String, status: TrustStatus, alias: String? = null) {
        prefs.edit().apply {
            putString("status_$ip", status.name)
            if (alias.isNullOrBlank()) remove("alias_$ip") else putString("alias_$ip", alias.trim())
            apply()
        }
    }
}
