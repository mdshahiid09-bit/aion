package com.aion.assistant.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aion_prefs")

data class UserProfileSettings(
    val userName: String = "User",
    val languageMode: String = "Hinglish",
    val responseTone: String = "Friendly & Direct",
    val customInstructions: String = "Always answer clearly, honestly, and concisely.",
    val darkTheme: Boolean = true,
    val lowMemoryMode: Boolean = true,
    val reducedMotion: Boolean = false,
    val autoSpeakReplies: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val selectedVoiceName: String = "",
    val activeModelPath: String = "",
    val activeModelName: String = "",
    val githubOwner: String = "",
    val githubRepo: String = "aion",
    val lastLoadCrashed: Boolean = false
)

class UserPrefsRepository(private val context: Context) {
    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val LANGUAGE = stringPreferencesKey("language_mode")
        val TONE = stringPreferencesKey("response_tone")
        val CUSTOM_INSTRUCTIONS = stringPreferencesKey("custom_instructions")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LOW_MEMORY = booleanPreferencesKey("low_memory_mode")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val ACTIVE_MODEL_PATH = stringPreferencesKey("active_model_path")
        val ACTIVE_MODEL_NAME = stringPreferencesKey("active_model_name")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val LAST_LOAD_CRASHED = booleanPreferencesKey("last_load_crashed")
    }

    val settingsFlow: Flow<UserProfileSettings> = context.dataStore.data.map { p ->
        UserProfileSettings(
            userName = p[Keys.USER_NAME] ?: "User",
            languageMode = p[Keys.LANGUAGE] ?: "Hinglish",
            responseTone = p[Keys.TONE] ?: "Friendly & Direct",
            customInstructions = p[Keys.CUSTOM_INSTRUCTIONS] ?: "Always answer clearly, honestly, and concisely.",
            darkTheme = p[Keys.DARK_THEME] ?: true,
            lowMemoryMode = p[Keys.LOW_MEMORY] ?: true,
            reducedMotion = p[Keys.REDUCED_MOTION] ?: false,
            autoSpeakReplies = p[Keys.AUTO_SPEAK] ?: false,
            ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
            ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
            selectedVoiceName = p[Keys.VOICE_NAME] ?: "",
            activeModelPath = p[Keys.ACTIVE_MODEL_PATH] ?: "",
            activeModelName = p[Keys.ACTIVE_MODEL_NAME] ?: "",
            githubOwner = p[Keys.GITHUB_OWNER] ?: "",
            githubRepo = p[Keys.GITHUB_REPO] ?: "aion",
            lastLoadCrashed = p[Keys.LAST_LOAD_CRASHED] ?: false
        )
    }

    suspend fun getSnapshot(): UserProfileSettings = settingsFlow.first()

    suspend fun updateProfile(name: String, language: String, tone: String, instructions: String) {
        context.dataStore.edit {
            it[Keys.USER_NAME] = name
            it[Keys.LANGUAGE] = language
            it[Keys.TONE] = tone
            it[Keys.CUSTOM_INSTRUCTIONS] = instructions
        }
    }

    suspend fun setTheme(dark: Boolean) { context.dataStore.edit { it[Keys.DARK_THEME] = dark } }
    suspend fun setLowMemory(enabled: Boolean) { context.dataStore.edit { it[Keys.LOW_MEMORY] = enabled } }
    suspend fun setReducedMotion(enabled: Boolean) { context.dataStore.edit { it[Keys.REDUCED_MOTION] = enabled } }
    suspend fun setAutoSpeak(enabled: Boolean) { context.dataStore.edit { it[Keys.AUTO_SPEAK] = enabled } }
    suspend fun setVoiceConfig(voiceName: String, speed: Float, pitch: Float) {
        context.dataStore.edit {
            it[Keys.VOICE_NAME] = voiceName
            it[Keys.TTS_SPEED] = speed
            it[Keys.TTS_PITCH] = pitch
        }
    }
    suspend fun setActiveModel(path: String, name: String) {
        context.dataStore.edit {
            it[Keys.ACTIVE_MODEL_PATH] = path
            it[Keys.ACTIVE_MODEL_NAME] = name
        }
    }
    suspend fun setGithubRepo(owner: String, repo: String) {
        context.dataStore.edit {
            it[Keys.GITHUB_OWNER] = owner.trim()
            it[Keys.GITHUB_REPO] = repo.trim().ifEmpty { "aion" }
        }
    }
    suspend fun setLastLoadCrashed(crashed: Boolean) {
        context.dataStore.edit { it[Keys.LAST_LOAD_CRASHED] = crashed }
    }
}
