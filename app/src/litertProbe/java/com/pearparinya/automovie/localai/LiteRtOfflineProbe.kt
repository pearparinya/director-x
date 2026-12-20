package com.pearparinya.automovie.localai

import android.os.Looper
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Role
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.SessionConfig
import java.io.File

/**
 * Debug-only compatibility probe. No provider router, API credentials, history or persistent jobs.
 * A new conversation or session per prompt makes samples independent. Call on a worker thread.
 */
internal object LiteRtOfflineProbe {
    // Gemma 4 E2B's pinned model has prefill_1024 and a 512-token sliding window.
    // The KV cache must accommodate both (LiteRT-LM issue #2018).
    enum class InputFormat(val contextTokens: Int) {
        GEMMA4_E2B_CONVERSATION(1024 + 512),
        QWEN2_CHATML(512)
    }

    data class Sample(
        val prompt: String,
        val response: String,
        val elapsedMs: Long,
        val finishReason: String?
    )

    data class Result(val initializationMs: Long, val samples: List<Sample>)

    fun run(model: File, prompts: List<String>, inputFormat: InputFormat): Result {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Inference must not run on the UI thread" }
        require(model.isFile && model.canRead() && model.length() > 0 &&
            model.extension == "litertlm") { "A readable local .litertlm model is required" }
        require(prompts.isNotEmpty() && prompts.all { it.isNotBlank() })
        val engine = Engine(
            EngineConfig(
                modelPath = model.absolutePath,
                backend = Backend.CPU(threadCount = 2),
                maxNumTokens = inputFormat.contextTokens,
                cacheDir = ":nocache"
            )
        )
        val start = SystemClock.elapsedRealtime()
        // initialize can throw; an uninitialized engine must not be closed.
        engine.initialize()
        val initialization = SystemClock.elapsedRealtime() - start
        try {
            val samples = prompts.map { prompt ->
                when (inputFormat) {
                    InputFormat.QWEN2_CHATML -> generateQwen2Fixture(engine, prompt)
                    InputFormat.GEMMA4_E2B_CONVERSATION -> engine.createConversation(
                        ConversationConfig(thinkingConfig = ThinkingConfig(enableThinking = false))
                    ).use { conversation ->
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
            }
            return Result(initialization, samples)
        } finally {
            engine.close()
        }
    }

    /**
     * This fixture's legacy tokenizer template concatenates strings, whereas the current
     * Conversation API supplies structured content. Render the verified Qwen2 ChatML text once
     * and run the native Session with automatic template rendering disabled. No fallback on error.
     * Only select this format for the explicitly identified Qwen2 test fixture.
     */
    internal fun qwen2Prompt(prompt: String): String {
        require(prompt.isNotBlank() && "<|im_start|>" !in prompt && "<|im_end|>" !in prompt &&
            "<|endoftext|>" !in prompt) { "Invalid Qwen2 fixture prompt" }
        return "<|im_start|>system\nYou are a helpful assistant.<|im_end|>\n" +
            "<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n"
    }

    private fun generateQwen2Fixture(engine: Engine, prompt: String): Sample {
        val started = SystemClock.elapsedRealtime()
        val text = engine.createSession(SessionConfig(maxOutputTokens = 64, applyPromptTemplate = false))
            .use { session -> session.generateContent(listOf(InputData.Text(qwen2Prompt(prompt)))) }
            .trim()
        check(text.isNotBlank()) { "LiteRT-LM native session returned no model text" }
        // Session does not expose a structured finish reason. Never fabricate one.
        return Sample(prompt, text, SystemClock.elapsedRealtime() - started, null)
    }
}
