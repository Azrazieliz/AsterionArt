package com.asterion.astra.writer

import android.content.Context
import java.io.File

/** The development build reports actual backend availability; no synthesized fallback prose. */
internal interface WriterRuntime {
    val available: Boolean
    suspend fun generate(context: Context, model: File, contextTokens: Int, segmentTokens: Int,
        system: String, prompt: String, onChunk: suspend (String) -> Unit)
}
