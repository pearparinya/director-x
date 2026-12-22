package com.pearparinya.automovie.localai

import android.os.Looper
import java.io.File
import java.util.concurrent.locks.ReentrantLock

/** Linked only into opt-in debug and signed internal variants. No model downloads. */
internal object GemmaRuntimeFactory {
    const val available = true
    private val inferenceLock = ReentrantLock()
    fun create(model: File): GemmaStoryShadow? {
        if (!model.isFile || !model.canRead() || model.length() != GemmaModelStore.MODEL_BYTES) return null
        return GemmaStoryShadow { prompt ->
            check(Looper.myLooper() != Looper.getMainLooper())
            check(inferenceLock.tryLock()) { "Gemma runtime busy" }
            try {
                val sha = GemmaModelStore.digest(model)
                require(sha == GemmaStoryShadow.MODEL_SHA256) { "Unqualified Gemma model" }
                val result = LiteRtOfflineProbe.run(model, listOf(prompt),
                    LiteRtOfflineProbe.InputFormat.GEMMA4_E2B_CONVERSATION).samples.single()
                GemmaStoryShadow.NativeAnswer(result.response, result.finishReason)
            } finally {
                inferenceLock.unlock()
            }
        }
    }
}
