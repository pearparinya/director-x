package com.pearparinya.automovie.localai

import com.pearparinya.automovie.CreativeMode
import com.pearparinya.automovie.AiStatusMonitor
import com.pearparinya.automovie.AiStatusLedger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

/**
 * Bounded, read-only shadow of the freshly validated HYBRID story path.
 * Never writes a draft, replaces a validator, influences provider routing,
 * or consumes an external API budget. The normal signed release has no runtime.
 */
internal class GemmaStoryShadow(private val infer: (String) -> NativeAnswer) {
    data class NativeAnswer(val text: String, val finishReason: String?)
    enum class Verdict { SKIPPED, MATCH, REJECTED, UNAVAILABLE }
    data class Evidence(val verdict: Verdict, val elapsedMs: Long = 0,
                        val response: String? = null, val finishReason: String? = null)
    internal fun creativeAnswer(prompt: String): NativeAnswer = infer(prompt)
    private var attempted = false

    // At most one inference per engine instance. Restrict to declarative Thai
    // metadata; do not send dialogue, identities, MASTERs or surrounding history.
    fun observe(rows: JSONArray, cancelled: () -> Boolean): Evidence {
        if (cancelled()) throw CancellationException()
        if (attempted || rows.length() < 2) return Evidence(Verdict.SKIPPED)
        val previous = rows.optJSONObject(0) ?: return Evidence(Verdict.SKIPPED)
        val current = rows.optJSONObject(1) ?: return Evidence(Verdict.SKIPPED)
        val priorNumber = previous.optInt("scene", -1)
        if (priorNumber < 1 || current.optInt("scene", -1) != priorNumber + 1)
            return Evidence(Verdict.SKIPPED)
        fun field(row: JSONObject, name: String, limit: Int): String? =
            (row.opt(name) as? String)?.takeIf {
                it == it.trim() && it.length in 2..limit &&
                    it.matches(Regex("[ก-๙ ]+")) && it.any { c -> c in 'ก'..'ฮ' }
            }
        val priorLocation = field(previous, "location", 45) ?: return Evidence(Verdict.SKIPPED)
        val priorAction = field(previous, "action", 80) ?: return Evidence(Verdict.SKIPPED)
        val location = field(current, "location", 45) ?: return Evidence(Verdict.SKIPPED)
        val action = field(current, "action", 80) ?: return Evidence(Verdict.SKIPPED)
        // The existing Kotlin data is the independent oracle. Raw output must
        // match it exactly; no Markdown stripping, repair or model self-rating.
        val source = "ฉากก่อนอยู่ที่$priorLocation กำลัง$priorAction ฉากปัจจุบันอยู่ที่$location กำลัง$action"
        val schema = ThaiCanonicalJsonContract.scene
        val prompt = schema.prompt(source, "ฉากปัจจุบัน")
        if (prompt.length > 900) return Evidence(Verdict.SKIPPED)
        if (cancelled()) throw CancellationException()
        attempted = true
        return AiStatusMonitor.observeResult("Gemma 4 E2B • Shadow", AiStatusLedger.Work.GENERAL, AiStatusLedger.Stage.INFERENCE, { evidence: Evidence ->
            when(evidence.verdict) {
                Verdict.MATCH -> AiStatusLedger.Outcome.MATCH
                Verdict.REJECTED -> AiStatusLedger.Outcome.REJECTED
                Verdict.UNAVAILABLE, Verdict.SKIPPED -> AiStatusLedger.Outcome.UNAVAILABLE
            }
        }) { inferObserved(prompt, cancelled, location, action) }
    }

    private fun inferObserved(prompt: String, cancelled: () -> Boolean, location: String, action: String): Evidence {
        val schema = ThaiCanonicalJsonContract.scene
        val start = System.nanoTime()
        val native = try {
            if (cancelled()) throw CancellationException()
            infer(prompt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Local AI interrupted")
        } catch (e: Exception) {
            if (cancelled()) throw CancellationException()
            return Evidence(Verdict.UNAVAILABLE)
        } catch (e: LinkageError) {
            if (cancelled()) throw CancellationException()
            return Evidence(Verdict.UNAVAILABLE)
        }
        if (cancelled()) throw CancellationException()
        val matches = native.finishReason == "stop" && schema.matches(native.text, location, action)
        return Evidence(if (matches) Verdict.MATCH else Verdict.REJECTED,
            (System.nanoTime() - start) / 1_000_000L, native.text, native.finishReason)
    }

    companion object {
        const val MODEL_SHA256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"

        fun forStory(storageRoot: File, spec: JSONObject): GemmaStoryShadow? {
            if (spec.optString(CreativeMode.KEY) != CreativeMode.HYBRID ||
                spec.optBoolean("kotlin_story") || !spec.optBoolean("intelligent_hybrid")) return null
            if (!GemmaRuntimeFactory.available) return null
            val store = GemmaModelStore(storageRoot)
            if (!store.enabled()) return null
            return GemmaRuntimeFactory.create(store.model)
        }
    }
}
