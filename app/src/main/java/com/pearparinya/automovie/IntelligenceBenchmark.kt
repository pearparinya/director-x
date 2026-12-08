package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Reproducible comparison metadata; human scores are not inferred from format checks. */
internal object IntelligenceBenchmark {
    fun suiteId(prompt: String, schema: JSONObject): String =
        MessageDigest.getInstance("SHA-256").digest((prompt+"\n"+schema.toString()).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun record(row: JSONObject, suite: String, samples: JSONArray): JSONObject {
        require(suite.isNotBlank() && samples.length()>0)
        return row.put("suiteId",suite).put("sampleCount",samples.length())
            .put("structuralValidation","passed").put("humanReview","pending")
    }

    fun comparable(a: JSONObject,b: JSONObject): Boolean {
        val suite=a.optString("suiteId")
        return suite.isNotBlank() && suite==b.optString("suiteId") &&
            a.optInt("sampleCount",0)>0 && a.optInt("sampleCount")==b.optInt("sampleCount") &&
            a.optString("structuralValidation")=="passed" && b.optString("structuralValidation")=="passed"
    }

    fun summary(row: JSONObject): String {
        val structure=if(row.optString("structuralValidation")=="passed") "ผ่านรูปแบบ" else "ไม่มีหลักฐานรูปแบบตามมาตรฐานใหม่"
        val score=row.optInt("humanScore",-1)
        val review=if(row.optString("humanReview")=="manual" && score in 0..100) "ผู้ใช้ประเมิน $score/100" else "รอผู้ใช้ประเมิน"
        return "$structure • $review\nชุดทดสอบ: "+row.optString("suiteId").take(12).ifBlank { "ไม่ระบุ (ผลเดิม)" }+
            "\nผลนี้ไม่ใช่หลักฐานว่าเทียบเท่า ChatGPT"
    }
}
