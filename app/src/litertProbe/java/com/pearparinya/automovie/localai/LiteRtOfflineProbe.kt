package com.pearparinya.automovie.localai

import android.os.Looper
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Role
import java.io.File

/**
 * Debug-only compatibility probe. No provider router, API credentials, history or persistent jobs.
 * A new conversation per prompt makes quality samples independent. Call on a worker thread.
 */
internal object LiteRtOfflineProbe {
    data class Sample(
        val prompt: String,
        val response: String,
        val elapsedMs: Long,
        val finishReason: String?
    )

    data class Result(val initializationMs: Long, val samples: List<Sample>)

    fun run(model: File, prompts: List<String>): Result {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Inference must not run on the UI thread" }
        require(model.isFile && model.canRead() && model.length() > 0 &&
            model.extension == "litertlm") { "A readable local .litertlm model is required" }
        require(prompts.isNotEmpty() && prompts.all { it.isNotBlank() })
        val engine = Engine(
            EngineConfig(
                modelPath = model.absolutePath,
                backend = Backend.CPU(threadCount = 2),
                maxNumTokens = 512,
                cacheDir = ":nocache"
            )
        )
        val start = SystemClock.elapsedRealtime()
        // initialize can throw; an uninitialized engine must not be closed.
        engine.initialize()
        val initialization = SystemClock.elapsedRealtime() - start
        try {
            val samples = prompts.map { prompt ->
                engine.createConversation().use { conversation ->
                    val started = SystemClock.elapsedRealtime()
                    val message = conversation.sendMessage(prompt, maxOutputToken = 64)
                    val text = message.contents.contents.filterIsInstance<Content.Text>()
                        .joinToString("") { it.text }.trim()
                    check(message.role == Role.MODEL && text.isNotBlank()) {
                        "LiteRT-LM returned no model text"
                    }
                    Sample(prompt, text, SystemClock.elapsedRealtime() - started, message.finishReason)
                }
            }
            return Result(initialization, samples)
        } finally {
            engine.close()
        }
    }
}
