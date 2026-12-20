package com.pearparinya.automovie.localai

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Offline qualification only. A successful instrumentation run proves that we measured
 * actual responses; it never approves a model for production use.
 */
internal object ThaiProbeBenchmark {
    const val VERSION = "thai-probe-v1"
    enum class Verdict { PASS, FAIL, REVIEW_REQUIRED }

    data class Case(val id: String, val prompt: String)
    val cases = listOf(
        Case("arithmetic", "ตอบเป็นภาษาไทย: สองบวกสามเท่ากับเท่าไร"),
        Case("creative", "เขียนประโยคสั้น ๆ ภาษาไทยเกี่ยวกับน้ำใจของเพื่อนบ้าน"),
        Case("grounded_fact", "จากข้อความนี้เท่านั้น: งานจัดที่จังหวัดสตูล เวลา 09.00 น. ตอบเฉพาะชื่อจังหวัดที่จัดงาน"),
        Case("structured", "จากข้อความ ฝนตกที่สตูล ตอบเฉพาะ JSON object ที่มีสองคีย์ province และ weather โดยค่าทั้งสองเป็นภาษาไทย")
    )

    fun evaluate(id: String, answer: String): Verdict {
        val text = answer.trim()
        if (text.isBlank()) return Verdict.FAIL
        return when (id) {
            "arithmetic" -> {
                // Accept only a complete, unambiguous correct Thai or numeric answer.
                // Do not award a PASS for a correct digit embedded beside an incorrect one.
                val compact = text.replace(Regex("\\s+"), "")
                    .trimEnd('.', '。', '!', '！')
                    .removeSuffix("ครับ").removeSuffix("ค่ะ")
                    .replace('๕', '5')
                val correct = Regex("^(?:คำตอบคือ|สองบวกสาม(?:เท่ากับ|ได้)|2\\+3=)?(?:5|ห้า)$")
                if (correct.matches(compact)) Verdict.PASS else Verdict.FAIL
            }
            "creative" -> if (text.any { it in '\u0E01'..'\u0E2E' }) Verdict.REVIEW_REQUIRED else Verdict.FAIL
            "grounded_fact" -> if (text.trimEnd('.', '。') in setOf("สตูล", "จังหวัดสตูล")) Verdict.PASS else Verdict.FAIL
            "structured" -> {
                val valid = runCatching {
                    val tokener = JSONTokener(text)
                    val obj = tokener.nextValue() as? JSONObject ?: return@runCatching false
                    tokener.nextClean().code == 0 && obj.length() == 2 &&
                        obj.optString("province") == "สตูล" && obj.optString("weather") == "ฝนตก"
                }.getOrDefault(false)
                if (valid) Verdict.PASS else Verdict.FAIL
            }
            else -> error("Unknown benchmark case: $id")
        }
    }

    fun evidence(sha: String, format: String, contextTokens: Int, initializationMs: Long, samples: List<LiteRtOfflineProbe.Sample>): JSONObject {
        require(samples.size == cases.size)
        val rows = JSONArray()
        var rejected = false
        for ((case, sample) in cases.zip(samples)) {
            require(sample.prompt == case.prompt) { "Benchmark prompt mismatch for ${case.id}" }
            val verdict = evaluate(case.id, sample.response)
            rejected = rejected || verdict == Verdict.FAIL
            rows.put(JSONObject().apply {
                put("id", case.id)
                put("prompt", case.prompt)
                put("response", sample.response)
                put("latencyMs", sample.elapsedMs)
                put("finishReason", sample.finishReason ?: JSONObject.NULL)
                put("thaiLetters", sample.response.count { it in '\u0E01'..'\u0E2E' })
                put("verdict", verdict.name)
            })
        }
        return JSONObject().apply {
            put("suite", VERSION)
            put("modelSha256", sha)
            put("inputFormat", format)
            put("contextTokens", contextTokens)
            put("initializationMs", initializationMs)
            put("qualification", if (rejected) "REJECTED" else "HUMAN_REVIEW_REQUIRED")
            put("productionApproved", false)
            put("cases", rows)
        }
    }
}
