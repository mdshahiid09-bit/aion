package com.aion.assistant.core.backup

import android.content.Context
import android.net.Uri
import com.aion.assistant.data.db.AionDatabase
import com.aion.assistant.data.db.ConversationEntity
import com.aion.assistant.data.db.MemoryEntity
import com.aion.assistant.data.db.MessageEntity
import com.aion.assistant.data.prefs.UserPrefsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupPreview(
    val version: Int,
    val exportedAt: Long,
    val conversationsCount: Int,
    val messagesCount: Int,
    val memoriesCount: Int,
    val rawJson: String
)

object BackupManager {
    private const val BACKUP_FORMAT_VERSION = 1

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        db: AionDatabase,
        prefs: UserPrefsRepository
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val profile = prefs.getSnapshot()
            val conversations = db.chatDao().getAllConversations()
            val messages = db.chatDao().getAllMessages()
            val memories = db.memoryDao().getAll()

            val root = JSONObject().apply {
                put("app", "AION")
                put("formatVersion", BACKUP_FORMAT_VERSION)
                put("exportedAt", System.currentTimeMillis())
                put("profile", JSONObject().apply {
                    put("userName", profile.userName)
                    put("languageMode", profile.languageMode)
                    put("responseTone", profile.responseTone)
                    put("customInstructions", profile.customInstructions)
                })
                put("conversations", JSONArray().apply {
                    conversations.forEach { c ->
                        put(JSONObject().apply {
                            put("id", c.id)
                            put("title", c.title)
                            put("createdAt", c.createdAt)
                            put("updatedAt", c.updatedAt)
                        })
                    }
                })
                put("messages", JSONArray().apply {
                    messages.forEach { m ->
                        put(JSONObject().apply {
                            put("conversationId", m.conversationId)
                            put("role", m.role)
                            put("content", m.content)
                            put("modelName", m.modelName)
                            put("timestamp", m.timestamp)
                        })
                    }
                })
                put("memories", JSONArray().apply {
                    memories.forEach { mem ->
                        put(JSONObject().apply {
                            put("category", mem.category)
                            put("content", mem.content)
                            put("keywords", mem.keywords)
                            put("importance", mem.importance)
                            put("createdAt", mem.createdAt)
                            put("updatedAt", mem.updatedAt)
                        })
                    }
                })
            }

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Cannot write to selected backup location.")

            "Exported ${conversations.size} chats, ${messages.size} messages, ${memories.size} memories."
        }
    }

    suspend fun inspectBackupUri(context: Context, uri: Uri): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Cannot read backup file.")
            val json = JSONObject(text)
            if (json.optString("app") != "AION") error("Not a valid AION backup file.")
            val ver = json.optInt("formatVersion", -1)
            if (ver <= 0) error("Corrupt or unsupported backup version.")
            BackupPreview(
                version = ver,
                exportedAt = json.optLong("exportedAt", 0L),
                conversationsCount = json.optJSONArray("conversations")?.length() ?: 0,
                messagesCount = json.optJSONArray("messages")?.length() ?: 0,
                memoriesCount = json.optJSONArray("memories")?.length() ?: 0,
                rawJson = text
            )
        }
    }

    suspend fun restoreFromPreview(
        preview: BackupPreview,
        db: AionDatabase,
        prefs: UserPrefsRepository
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(preview.rawJson)
            json.optJSONObject("profile")?.let { p ->
                prefs.updateProfile(
                    name = p.optString("userName", "User"),
                    language = p.optString("languageMode", "Hinglish"),
                    tone = p.optString("responseTone", "Friendly & Direct"),
                    instructions = p.optString("customInstructions", "")
                )
            }

            db.chatDao().clearAllConversations()
            db.memoryDao().clearAll()

            val idMap = mutableMapOf<Long, Long>()
            val convArr = json.optJSONArray("conversations") ?: JSONArray()
            for (i in 0 until convArr.length()) {
                val o = convArr.getJSONObject(i)
                val oldId = o.getLong("id")
                val newId = db.chatDao().insertConversation(
                    ConversationEntity(
                        title = o.optString("title", "Restored Chat"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
                idMap[oldId] = newId
            }

            val msgArr = json.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until msgArr.length()) {
                val o = msgArr.getJSONObject(i)
                val mappedConv = idMap[o.optLong("conversationId", -1L)] ?: continue
                db.chatDao().insertMessage(
                    MessageEntity(
                        conversationId = mappedConv,
                        role = o.optString("role", "user"),
                        content = o.optString("content", ""),
                        modelName = o.optString("modelName", ""),
                        timestamp = o.optLong("timestamp", System.currentTimeMillis())
                    )
                )
            }

            val memArr = json.optJSONArray("memories") ?: JSONArray()
            for (i in 0 until memArr.length()) {
                val o = memArr.getJSONObject(i)
                db.memoryDao().insert(
                    MemoryEntity(
                        category = o.optString("category", "General"),
                        content = o.optString("content", ""),
                        keywords = o.optString("keywords", ""),
                        importance = o.optInt("importance", 3),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }

            "Restore complete: ${convArr.length()} chats & ${memArr.length()} memories restored."
        }
    }
}
