package com.aion.assistant.core.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceHealthSnapshot(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowMemory: Boolean,
    val freeStorageGb: Double,
    val totalStorageGb: Double,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isOnline: Boolean,
    val recommendedTier: String,
    val cpuCores: Int,
    val currentTimeFormatted: String
)

object DeviceHealthMonitor {
    fun readSnapshot(context: Context): DeviceHealthSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val totalStorageGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        val tier = when {
            totalRamMb <= 4500 -> "Tier 1 Safe (360M - 1B Q4_K_M)"
            totalRamMb <= 6500 -> "Tier 2 Balanced (1B - 1.5B Q4_K_M)"
            else -> "Tier 3 High-RAM (1.5B - 3B+ Q4_K_M)"
        }

        val timeStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        return DeviceHealthSnapshot(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowMemory = memInfo.lowMemory,
            freeStorageGb = freeStorageGb,
            totalStorageGb = totalStorageGb,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isOnline = online,
            recommendedTier = tier,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            currentTimeFormatted = timeStr
        )
    }
}
