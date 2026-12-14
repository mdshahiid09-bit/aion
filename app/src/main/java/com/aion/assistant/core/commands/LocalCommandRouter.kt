package com.aion.assistant.core.commands

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.aion.assistant.core.device.DeviceHealthMonitor
import java.util.Locale

data class CommandExecutionResult(
    val handled: Boolean,
    val response: String
)

object LocalCommandRouter {

    fun tryExecute(context: Context, input: String): CommandExecutionResult {
        val raw = input.trim()
        val lower = raw.lowercase(Locale.ROOT)

        return when {
            lower == "/battery" || lower.contains("battery status") -> {
                val h = DeviceHealthMonitor.readSnapshot(context)
                CommandExecutionResult(true, "Offline Device Info — Battery: ${h.batteryPercent}% (${if (h.isCharging) "Charging" else "Not Charging"})")
            }
            lower == "/storage" || lower.contains("storage status") -> {
                val h = DeviceHealthMonitor.readSnapshot(context)
                CommandExecutionResult(true, "Offline Device Info — Free Storage: ${"%.1f".format(h.freeStorageGb)} GB / ${"%.1f".format(h.totalStorageGb)} GB | Free RAM: ${h.availableRamMb} MB")
            }
            lower == "/time" || lower == "/date" -> {
                val h = DeviceHealthMonitor.readSnapshot(context)
                CommandExecutionResult(true, "Current Local Time: ${h.currentTimeFormatted}")
            }
            lower == "/open settings" -> {
                openSettings(context, Settings.ACTION_SETTINGS)
                CommandExecutionResult(true, "Opened Android Settings (100% Offline).")
            }
            lower == "/open wifi" -> {
                openSettings(context, Settings.ACTION_WIFI_SETTINGS)
                CommandExecutionResult(true, "Opened Wi-Fi Settings.")
            }
            lower == "/open bluetooth" -> {
                openSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS)
                CommandExecutionResult(true, "Opened Bluetooth Settings.")
            }
            lower.startsWith("/open ") -> {
                val appQuery = raw.removePrefix("/open ").trim()
                val launched = launchAppByName(context, appQuery)
                if (launched != null) {
                    CommandExecutionResult(true, "Launched app: $launched")
                } else {
                    CommandExecutionResult(true, "No installed app found matching '$appQuery'.")
                }
            }
            lower.startsWith("/remind ") -> {
                // Format: /remind 5 Drink water
                val parts = raw.removePrefix("/remind ").trim().split(" ", limit = 2)
                val mins = parts.getOrNull(0)?.toIntOrNull()
                val msg = parts.getOrNull(1)?.trim()
                if (mins != null && mins > 0 && !msg.isNullOrBlank()) {
                    scheduleReminder(context, mins, msg)
                    CommandExecutionResult(true, "Offline Reminder set for $mins min(s): "$msg"")
                } else {
                    CommandExecutionResult(true, "Usage: /remind <minutes> <message> (Example: /remind 10 Take a break)")
                }
            }
            else -> CommandExecutionResult(false, "")
        }
    }

    fun openSettings(context: Context, action: String) {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun launchAppByName(context: Context, query: String): String? {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().contains(query, ignoreCase = true)
        } ?: return null
        val launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return match.loadLabel(pm).toString()
    }

    fun scheduleReminder(context: Context, minutes: Int, message: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("reminder_text", message)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (System.currentTimeMillis() % 100000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + minutes * 60_000L
        am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }
}
