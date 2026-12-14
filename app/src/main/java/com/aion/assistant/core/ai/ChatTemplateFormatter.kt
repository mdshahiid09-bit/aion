package com.aion.assistant.core.ai

import com.aion.assistant.data.db.MemoryEntity
import com.aion.assistant.data.db.MessageEntity
import com.aion.assistant.data.prefs.UserProfileSettings

object ChatTemplateFormatter {

    fun buildPrompt(
        architecture: String,
        modelName: String,
        profile: UserProfileSettings,
        memories: List<MemoryEntity>,
        history: List<MessageEntity>,
        userMessage: String
    ): String {
        val systemBlock = buildString {
            append("You are AION, a personal offline Android AI assistant running locally on-device. ")
            append("User name: ${profile.userName}. ")
            append("Preferred language: ${profile.languageMode}. ")
            append("Tone: ${profile.responseTone}. ")
            if (profile.customInstructions.isNotBlank()) {
                append(profile.customInstructions.trim()).append(" ")
            }
            if (memories.isNotEmpty()) {
                append("\nKnown facts about the user:\n")
                memories.take(5).forEach { m ->
                    append("- [${m.category}] ${m.content}\n")
                }
            }
        }

        // Strict context budget: keep last 6 messages (~600 tokens) for 4GB RAM speed
        val recentHistory = history.takeLast(6)
        val isLlama3 = modelName.contains("llama-3", ignoreCase = true) ||
            modelName.contains("llama3", ignoreCase = true) ||
            architecture.contains("llama", ignoreCase = true) && !modelName.contains("smol", ignoreCase = true)

        return if (isLlama3) {
            buildString {
                append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n")
                append(systemBlock)
                append("<|eot_id|>")
                recentHistory.forEach { msg ->
                    val role = if (msg.role == "user") "user" else "assistant"
                    append("<|start_header_id|>$role<|end_header_id|>\n\n${msg.content}<|eot_id|>")
                }
                append("<|start_header_id|>user<|end_header_id|>\n\n$userMessage<|eot_id|>")
                append("<|start_header_id|>assistant<|end_header_id|>\n\n")
            }
        } else {
            // ChatML (Qwen2.5, SmolLM2, standard GGUF)
            buildString {
                append("<|im_start|>system\n")
                append(systemBlock)
                append("<|im_end|>\n")
                recentHistory.forEach { msg ->
                    val role = if (msg.role == "user") "user" else "assistant"
                    append("<|im_start|>$role\n${msg.content}<|im_end|>\n")
                }
                append("<|im_start|>user\n$userMessage<|im_end|>\n")
                append("<|im_start|>assistant\n")
            }
        }
    }
}
