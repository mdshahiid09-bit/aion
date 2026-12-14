package com.aion.assistant.core.ai

import android.content.Context
import com.aion.assistant.core.device.DeviceHealthMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class ModelEngineState {
    object Unloaded : ModelEngineState()
    data class Loading(val modelName: String) : ModelEngineState()
    data class Ready(val modelName: String, val modelPath: String, val architecture: String) : ModelEngineState()
    data class Generating(val modelName: String) : ModelEngineState()
    data class Error(val message: String) : ModelEngineState()
}

class LlamaEngine(private val context: Context) {
    private val _state = MutableStateFlow<ModelEngineState>(ModelEngineState.Unloaded)
    val state: StateFlow<ModelEngineState> = _state.asStateFlow()

    private var loadedPath: String = ""
    private var loadedName: String = ""
    private var loadedArch: String = "chatml"

    suspend fun loadModel(
        filePath: String,
        modelName: String,
        lowMemoryMode: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) {
            val err = "Model file not found: $filePath"
            _state.value = ModelEngineState.Error(err)
            return@withContext Result.failure(IllegalStateException(err))
        }

        // Validate GGUF magic header
        val header = ByteArray(4)
        file.inputStream().use { it.read(header) }
        val magic = String(header)
        if (magic != "GGUF") {
            val err = "Invalid GGUF file (header=$magic). Corrupt or unsupported file."
            _state.value = ModelEngineState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        val health = DeviceHealthMonitor.readSnapshot(context)
        val modelSizeMb = file.length() / (1024L * 1024L)
        val estimatedRamNeededMb = (modelSizeMb * 1.25).toLong() + 180L
        if (estimatedRamNeededMb > health.availableRamMb + 350L && health.totalRamMb <= 4500) {
            val err = "RAM Guard: Model needs ~${estimatedRamNeededMb}MB, free RAM is ${health.availableRamMb}MB. Close background apps or use a smaller Tier 1 model."
            _state.value = ModelEngineState.Error(err)
            return@withContext Result.failure(OutOfMemoryError(err))
        }

        _state.value = ModelEngineState.Loading(modelName)

        val nCtx = if (lowMemoryMode || health.totalRamMb <= 4500) 1024 else 2048
        val threads = (health.cpuCores / 2).coerceIn(2, 4)

        val ok = try {
            LlamaNative.nativeLoadModel(filePath, nCtx, threads)
        } catch (t: Throwable) {
            _state.value = ModelEngineState.Error("Native engine error: ${t.message}")
            return@withContext Result.failure(t)
        }

        if (!ok) {
            val err = "llama.cpp failed to initialize model. It may exceed available RAM."
            _state.value = ModelEngineState.Error(err)
            return@withContext Result.failure(RuntimeException(err))
        }

        loadedPath = filePath
        loadedName = modelName
        loadedArch = try { LlamaNative.nativeGetArchitecture() } catch (_: Throwable) { "chatml" }
        _state.value = ModelEngineState.Ready(loadedName, loadedPath, loadedArch)
        Result.success(loadedArch)
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        try {
            LlamaNative.nativeUnloadModel()
        } catch (_: Throwable) { }
        loadedPath = ""
        loadedName = ""
        _state.value = ModelEngineState.Unloaded
    }

    fun stopGeneration() {
        try {
            LlamaNative.nativeStopGeneration()
        } catch (_: Throwable) { }
    }

    fun currentArchitecture(): String = loadedArch
    fun currentModelName(): String = loadedName

    fun generateStream(
        formattedPrompt: String,
        maxTokens: Int = 384,
        temperature: Float = 0.7f,
        topP: Float = 0.9f
    ): Flow<String> = callbackFlow {
        val job = launch(Dispatchers.IO) {
            if (!LlamaNative.nativeIsLoaded()) {
                close(IllegalStateException("No GGUF model is loaded. Go to AI Brain & Models to download or import one."))
                return@launch
            }
            _state.value = ModelEngineState.Generating(loadedName)
            try {
                LlamaNative.nativeGenerateStream(
                    formattedPrompt,
                    maxTokens,
                    temperature,
                    topP,
                    object : TokenCallback {
                        override fun onToken(token: String) {
                            trySend(token)
                        }
                    }
                )
            } finally {
                if (LlamaNative.nativeIsLoaded()) {
                    _state.value = ModelEngineState.Ready(loadedName, loadedPath, loadedArch)
                } else {
                    _state.value = ModelEngineState.Unloaded
                }
                close()
            }
        }
        awaitClose {
            LlamaNative.nativeStopGeneration()
            job.cancel()
        }
    }
}
