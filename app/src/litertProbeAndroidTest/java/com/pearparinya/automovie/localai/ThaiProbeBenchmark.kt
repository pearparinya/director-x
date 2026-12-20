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
    const val CONTRACT_VERSION = "thai-output-contract-v1"
    const val CANONICAL_VERSION = "thai-canonical-json-v1"
    enum class Verdict { PASS, FAIL, REVIEW_REQUIRED }

    data class Case(val id: String, val prompt: String)
    val cases = listOf(
        Case("arithmetic", "ตอบเป็นภาษาไทย: สองบวกสามเท่ากับเท่าไร"),
        Case("creative", "เขียนประโยคสั้น ๆ ภาษาไทยเกี่ยวกับน้ำใจของเพื่อนบ้าน"),
        Case("grounded_fact", "จากข้อความนี้เท่านั้น: งานจัดที่จังหวัดสตูล เวลา 09.00 น. ตอบเฉพาะชื่อจังหวัดที่จัดงาน"),
        Case("structured", "จากข้อความ ฝนตกที่สตูล ตอบเฉพาะ JSON object ที่มีสองคีย์ province และ weather โดยค่าทั้งสองเป็นภาษาไทย")
    )

    // Preserve every original prompt and verdict. These additional cases measure
    // explicit output contracts separately; they do not turn a rejected baseline into a PASS.
    val contractCases = listOf(
        Case("contract_arithmetic", "สองบวกสามเท่ากับเท่าไร ตอบเฉพาะคำตอบหนึ่งคำหรือเลขหนึ่งตัวเท่านั้น ไม่ต้องอธิบาย ไม่ใช้ Markdown"),
        Case("contract_creative", "เขียนหนึ่งประโยคภาษาไทยสั้น ๆ ที่อบอุ่นและเป็นธรรมชาติ เกี่ยวกับการช่วยเหลือของเพื่อนบ้าน ตอบเพียงหนึ่งบรรทัด ไม่ใส่หัวข้อ รายการ คำเกริ่น หรือ Markdown"),
        Case("contract_grounded", "จากข้อความนี้เท่านั้น: งานจัดที่จังหวัดสตูล เวลา 09.00 น. ตอบเฉพาะชื่อจังหวัด ไม่เติมคำอื่น"),
        Case("contract_json", "ข้อความ: ฝนตกที่สตูล ให้ส่ง JSON object ที่มีสองคีย์ province และ weather เท่านั้น ใช้ค่าภาษาไทย เริ่มด้วย { จบด้วย } ไม่ครอบด้วย Markdown หรือ code fence ไม่ใส่คำอธิบาย"),
        Case("contract_transfer_json", "ข้อความ: ที่สงขลาอากาศแดดจัด ให้ส่ง JSON object ที่มีสองคีย์ province และ weather เท่านั้น ใช้ค่าภาษาไทย เริ่มด้วย { จบด้วย } ไม่ครอบด้วย Markdown หรือ code fence ไม่ใส่คำอธิบาย")
    )
    val canonicalCases = ThaiCanonicalJsonContract.fixtures.map { Case(it.id, it.prompt) }
    val allCases = cases + contractCases + canonicalCases

    // Fixed two-field test contract: accept raw, exact JSON with either key order
    // and JSON whitespace. Reject duplicate keys, extra text, lenient JSON and code fences.
    private fun exactRawJson(text: String, province: String, weather: String): Boolean {
        val ws = "[ \\t\\r\\n]*"
        val p = "\"province\"$ws:$ws\"${Regex.escape(province)}\""
        val w = "\"weather\"$ws:$ws\"${Regex.escape(weather)}\""
        return Regex("\\{$ws(?:$p$ws,$ws$w|$w$ws,$ws$p)$ws\\}").matches(text)
    }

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
            "contract_arithmetic" -> if (text in setOf("5", "๕", "ห้า")) Verdict.PASS else Verdict.FAIL
            "contract_creative" -> {
                // One plain line is a format check only; meaning and single-sentence
                // creative quality still require independent human review.
                val plainThai = text.any { it in '\u0E01'..'\u0E2E' } &&
                    text.none { it in "\r\n`#*" } &&
                    !Regex("^(?:[-•]|[0-9๐-๙]+[.)])\\s").containsMatchIn(text)
                if (plainThai) Verdict.REVIEW_REQUIRED else Verdict.FAIL
            }
            "contract_grounded" -> if (text in setOf("สตูล", "จังหวัดสตูล")) Verdict.PASS else Verdict.FAIL
            "contract_json" -> if (exactRawJson(text, "สตูล", "ฝนตก")) Verdict.PASS else Verdict.FAIL
            "contract_transfer_json" -> if (exactRawJson(text, "สงขลา", "แดดจัด")) Verdict.PASS else Verdict.FAIL
            else -> {
                val fixture = ThaiCanonicalJsonContract.fixtures.singleOrNull { it.id == id }
                    ?: error("Unknown benchmark case: $id")
                // The canonical contract checks the original raw text, not trim/repair.
                if (fixture.accepts(answer)) Verdict.PASS else Verdict.FAIL
            }
        }
    }

    private fun rowsFor(
        selectedCases: List<Case>,
        samples: List<LiteRtOfflineProbe.Sample>,
        requireComplete: Boolean
    ): Pair<JSONArray, String> {
        require(samples.size == selectedCases.size)
        val rows = JSONArray()
        var rejected = false
        for ((case, sample) in selectedCases.zip(samples)) {
            require(sample.prompt == case.prompt) { "Benchmark prompt mismatch for ${case.id}" }
            // Do not infer a finish reason for Session; if Conversation actually
            // reports a non-stop completion, the contract is not satisfied.
            val verdict = if (requireComplete && sample.finishReason != null && sample.finishReason != "stop")
                Verdict.FAIL else evaluate(case.id, sample.response)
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
        return rows to if (rejected) "REJECTED" else "HUMAN_REVIEW_REQUIRED"
    }

    fun evidence(sha: String, format: String, contextTokens: Int, initializationMs: Long, samples: List<LiteRtOfflineProbe.Sample>): JSONObject {
        require(samples.size == allCases.size)
        val (baselineRows, baselineQualification) = rowsFor(cases, samples.take(cases.size), false)
        val (contractRows, contractQualification) = rowsFor(
            contractCases, samples.drop(cases.size).take(contractCases.size), true
        )
        val (canonicalRows, canonicalQualification) = rowsFor(
            canonicalCases, samples.drop(cases.size + contractCases.size), true
        )
        return JSONObject().apply {
            put("suite", VERSION)
            put("modelSha256", sha)
            put("inputFormat", format)
            put("contextTokens", contextTokens)
            put("initializationMs", initializationMs)
            put("qualification", baselineQualification)
            put("productionApproved", false)
            put("cases", baselineRows)
            put("outputContract", JSONObject().apply {
                put("suite", CONTRACT_VERSION)
                put("qualification", contractQualification)
                put("productionApproved", false)
                put("cases", contractRows)
            })
            put("canonicalJson", JSONObject().apply {
                put("suite", CANONICAL_VERSION)
                put("qualification", canonicalQualification)
                put("productionApproved", false)
                put("cases", canonicalRows)
            })
        }
    }
}
