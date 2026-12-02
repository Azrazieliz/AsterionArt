package com.asterion.astra.writer
import android.content.Context
import java.io.File

internal object WriterRuntimeImpl : WriterRuntime {
    override val available = false
    override suspend fun generate(context: Context, model: File, contextTokens: Int, segmentTokens: Int,
        system: String, prompt: String, onChunk: suspend (String) -> Unit) {
        throw IllegalStateException("This diagnostic build has no native Writer backend")
    }
}
