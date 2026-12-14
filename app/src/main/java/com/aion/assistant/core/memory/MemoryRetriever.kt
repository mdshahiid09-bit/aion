package com.aion.assistant.core.memory

import com.aion.assistant.data.db.MemoryDao
import com.aion.assistant.data.db.MemoryEntity
import java.util.Locale

object MemoryRetriever {

    private val stopWords = setOf(
        "the", "is", "am", "are", "was", "were", "a", "an", "and", "or", "to", "of", "in", "on", "for",
        "mein", "hai", "hain", "ho", "ka", "ki", "ke", "ko", "se", "aur", "kya", "mera", "meri", "mere"
    )

    fun extractKeywords(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9\u0900-\u097F]+"))
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()
    }

    suspend fun retrieveRelevant(memoryDao: MemoryDao, query: String, limit: Int = 5): List<MemoryEntity> {
        val all = memoryDao.getAll()
        if (all.isEmpty()) return emptyList()
        val queryKeys = extractKeywords(query)

        return all.map { mem ->
            val memKeys = extractKeywords(mem.content + " " + mem.keywords + " " + mem.category)
            val overlap = queryKeys.intersect(memKeys).size
            val score = (overlap * 5.0) + (mem.importance * 1.2)
            mem to score
        }.sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun autoExtractAndSave(memoryDao: MemoryDao, userMessage: String): String? {
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val triggers = listOf(
            "my name is " to "Profile",
            "mera naam " to "Profile",
            "remember that " to "Fact",
            "yaad rakhna " to "Fact",
            "i live in " to "Profile",
            "main rehta hoon " to "Profile",
            "i am working on " to "Project",
            "i like " to "Preference"
        )
        val matched = triggers.firstOrNull { lower.contains(it.first) } ?: return null
        val cleanContent = userMessage.trim().take(240)
        val existing = memoryDao.getAll()
        val newKeys = extractKeywords(cleanContent)
        val duplicate = existing.firstOrNull {
            val oldKeys = extractKeywords(it.content)
            oldKeys.isNotEmpty() && newKeys.intersect(oldKeys).size.toFloat() / oldKeys.size >= 0.7f
        }
        if (duplicate != null) {
            memoryDao.update(duplicate.copy(content = cleanContent, updatedAt = System.currentTimeMillis()))
            return "Memory updated: $cleanContent"
        } else {
            memoryDao.insert(
                MemoryEntity(
                    category = matched.second,
                    content = cleanContent,
                    keywords = newKeys.joinToString(","),
                    importance = 4
                )
            )
            return "Saved to Long-Term Memory: $cleanContent"
        }
    }
}
