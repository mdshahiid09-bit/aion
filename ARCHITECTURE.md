# AION Architecture
- Native Layer: `app/src/main/cpp/llama_jni.cpp` + pinned `llama.cpp` (`b3800`, `arm64-v8a`)
- AI Engine: `LlamaEngine.kt`, `ChatTemplateFormatter.kt` (ChatML & Llama-3)
- Model Manager: `ModelDownloadManager.kt` (HTTP Range Resume, GGUF magic validation, SHA-256)
- Data Layer: Room (`conversations`, `messages`, `memories`) + Jetpack DataStore
- Commands & Voice: `LocalCommandRouter.kt`, `ReminderReceiver.kt`, `OfflineVoiceController.kt`
- Recovery & Updates: `BackupManager.kt` (SAF), `InAppUpdater.kt` (GitHub Releases + FileProvider)
