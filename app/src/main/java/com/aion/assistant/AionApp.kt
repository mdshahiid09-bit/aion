package com.aion.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.aion.assistant.core.ai.LlamaEngine
import com.aion.assistant.core.models.ModelDownloadManager
import com.aion.assistant.data.db.AionDatabase
import com.aion.assistant.data.prefs.UserPrefsRepository

class AionApp : Application() {
    val database: AionDatabase by lazy { AionDatabase.getInstance(this) }
    val prefs: UserPrefsRepository by lazy { UserPrefsRepository(this) }
    val llamaEngine: LlamaEngine by lazy { LlamaEngine(this) }
    val modelManager: ModelDownloadManager by lazy { ModelDownloadManager(this) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    REMINDER_CHANNEL_ID,
                    "AION Offline Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    companion object {
        const val REMINDER_CHANNEL_ID = "aion_reminders"
    }
}
