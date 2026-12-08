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

    /** The source is explicitly user-supplied; it is not a verified API response. */
    fun importReference(raw: String, recordedAt: Long): JSONObject {
        require(raw.length in 1..8192)
        val samples=SocialThaiBenchmark.validate(JSONObject(raw))
        return record(JSONObject().put("provider","ChatGPT (ผู้ใช้ระบุ)")
            .put("model","ไม่ยืนยันรุ่น").put("provenance","user_supplied_reference")
            .put("recordedAt",recordedAt).put("samples",samples),SocialThaiBenchmark.suiteId(),samples)
    }

    fun comparison(a: JSONObject,b: JSONObject): String {
        if(!comparable(a,b)) return "ชุดทดสอบไม่ตรงกัน"
        val left=a.optInt("humanScore",-1)
        val right=b.optInt("humanScore",-1)
        if(a.optString("humanReview")!="manual" || b.optString("humanReview")!="manual" ||
            left !in 0..100 || right !in 0..100) return "ชุดทดสอบตรงกัน • รอคะแนนผู้ใช้ทั้งสองผล"
        return "คะแนนผู้ใช้: $left เทียบกับ $right /100 • ผลต่าง ${left-right} คะแนน (ไม่ใช่การรับรองความเทียบเท่า)"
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
