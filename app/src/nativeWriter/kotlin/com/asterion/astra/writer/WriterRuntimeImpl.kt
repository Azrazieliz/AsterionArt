package com.asterion.astra.writer

import android.content.Context
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File

/** Pinned actual llama.cpp/ARM64 donor. CPU evidence only, not a trained specialist claim. */
internal object WriterRuntimeImpl : WriterRuntime {
    override val available = true
    override suspend fun generate(context: Context, model: File, contextTokens: Int, segmentTokens: Int,
        system: String, prompt: String, onChunk: suspend (String) -> Unit) {
        val engine = AiChat.getInferenceEngine(context.applicationContext)
        engine.state.first { it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error ||
            it is InferenceEngine.State.ModelReady }
        try {
            if (engine.state.value !is InferenceEngine.State.Initialized) engine.cleanUp()
            engine.loadModel(model.absolutePath, contextTokens)
            engine.configureSampler(.80f, .90f, .05f, 1.12f, -1)
            engine.setSystemPrompt(system)
            engine.sendUserPrompt(prompt, segmentTokens).collect { onChunk(it) }
        } finally {
            // Lease ownership is retained until native memory is released.
            withContext(NonCancellable + Dispatchers.IO) {
                if (engine.state.value !is InferenceEngine.State.Initialized) engine.cleanUp()
            }
        }
    }
}
