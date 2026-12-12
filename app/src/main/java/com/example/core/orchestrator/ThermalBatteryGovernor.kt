package com.example.core.orchestrator

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

data class GovernorRecommendation(
    val shouldDownshiftToBuiltIn: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalStatusLabel: String,
    val reason: String? = null
)

/**
 * Monitors device battery & thermal headroom (Snapdragon 685 / Redmi 15) and recommends
 * unloading or downshifting heavy neural models before thermal throttling freezes the UI.
 */
class ThermalBatteryGovernor(private val context: Context) {

    fun evaluate(): GovernorRecommendation {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val thermalCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.currentThermalStatus ?: 0
            }.getOrDefault(0)
        } else 0

        val thermalLabel = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalCode == PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalCode == PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalCode == PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalCode >= PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            else -> "Nominal"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalCode >= PowerManager.THERMAL_STATUS_SEVERE) {
            return GovernorRecommendation(
                shouldDownshiftToBuiltIn = true,
                batteryPercent = batteryPct,
                isCharging = isCharging,
                thermalStatusLabel = thermalLabel,
                reason = "Device thermal status is $thermalLabel; downshifted heavy model to protect stability."
            )
        }

        if (!isCharging && batteryPct in 1..14) {
            return GovernorRecommendation(
                shouldDownshiftToBuiltIn = true,
                batteryPercent = batteryPct,
                isCharging = false,
                thermalStatusLabel = thermalLabel,
                reason = "Battery at $batteryPct% (not charging); downshifted heavy model to save power."
            )
        }

        return GovernorRecommendation(
            shouldDownshiftToBuiltIn = false,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            thermalStatusLabel = thermalLabel
        )
    }

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
