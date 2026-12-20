package com.pearparinya.automovie.localai

import android.os.Looper
import java.io.File
import java.security.MessageDigest

/** Only compiled into the explicitly opted-in debug build. No model downloads. */
internal object GemmaRuntimeFactory {
    fun create(model: File): GemmaStoryShadow? {
        if (!model.isFile || !model.canRead()) return null
        return GemmaStoryShadow { prompt ->
            check(Looper.myLooper() != Looper.getMainLooper())
            val digest = MessageDigest.getInstance("SHA-256")
            model.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            require(sha == GemmaStoryShadow.MODEL_SHA256) { "Unqualified Gemma model" }
            val result = LiteRtOfflineProbe.run(model, listOf(prompt),
                LiteRtOfflineProbe.InputFormat.GEMMA4_E2B_CONVERSATION).samples.single()
            GemmaStoryShadow.NativeAnswer(result.response, result.finishReason)
        }
    }
}
