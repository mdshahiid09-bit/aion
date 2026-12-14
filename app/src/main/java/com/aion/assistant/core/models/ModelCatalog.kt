package com.aion.assistant.core.models

data class CatalogModel(
    val id: String,
    val name: String,
    val family: String,
    val quantization: String,
    val sizeMb: Int,
    val minRamMb: Int,
    val license: String,
    val languages: String,
    val description: String,
    val fileName: String,
    val downloadUrl: String,
    val sourceRepo: String
)

object ModelCatalog {
    val models = listOf(
        CatalogModel(
            id = "smollm2-360m-q8",
            name = "SmolLM2 360M Instruct",
            family = "SmolLM2 (ChatML)",
            quantization = "Q8_0",
            sizeMb = 386,
            minRamMb = 2500,
            license = "Apache 2.0",
            languages = "English",
            description = "Ultra-lightweight and fastest model for 4GB RAM phones. Ideal for instant offline replies.",
            fileName = "SmolLM2-360M-Instruct-Q8_0.gguf",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q8_0.gguf",
            sourceRepo = "huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF"
        ),
        CatalogModel(
            id = "qwen25-05b-q4km",
            name = "Qwen 2.5 0.5B Instruct",
            family = "Qwen2.5 (ChatML)",
            quantization = "Q4_K_M",
            sizeMb = 491,
            minRamMb = 3000,
            license = "Apache 2.0",
            languages = "English, Hindi, Hinglish, Multilingual",
            description = "Recommended Tier 1 model for Vivo Y28s 5G (4GB RAM). Strong Hinglish + coding + assistant quality.",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sourceRepo = "huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF"
        ),
        CatalogModel(
            id = "llama32-1b-q4km",
            name = "Llama 3.2 1B Instruct",
            family = "Llama 3.2",
            quantization = "Q4_K_M",
            sizeMb = 808,
            minRamMb = 3800,
            license = "Llama 3.2 Community",
            languages = "English, Hindi, Multilingual",
            description = "Best intelligence-to-RAM ratio on 4GB RAM devices. Keep Low-Memory Mode ON for smooth stability.",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sourceRepo = "huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF"
        ),
        CatalogModel(
            id = "qwen25-15b-q4km",
            name = "Qwen 2.5 1.5B Instruct",
            family = "Qwen2.5 (ChatML)",
            quantization = "Q4_K_M",
            sizeMb = 1120,
            minRamMb = 4200,
            license = "Apache 2.0",
            languages = "English, Hindi, Hinglish, Multilingual",
            description = "High-capability model. Warning: Tight fit on 4GB RAM — close background apps before loading.",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            sourceRepo = "huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF"
        )
    )
}
