package com.aion.assistant.core.ai

interface TokenCallback {
    fun onToken(token: String)
}

object LlamaNative {
    init {
        System.loadLibrary("aion_llama")
    }

    external fun nativeLoadModel(path: String, nCtx: Int, nThreads: Int): Boolean
    external fun nativeUnloadModel()
    external fun nativeIsLoaded(): Boolean
    external fun nativeStopGeneration()
    external fun nativeGetArchitecture(): String
    external fun nativeGenerateStream(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        callback: TokenCallback
    ): Int
}
