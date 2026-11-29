package com.pearparinya.automovie

import org.json.JSONObject

/** Repair only mechanical production metadata; never invent story content. */
internal object LocalSceneRecovery {
    fun repair(scene: JSONObject, issue: String): JSONObject? {
        val result = JSONObject(scene.toString())
        if (issue.contains("ซีนต้องใช้ 8 วินาที")) result.put("duration_seconds", 8)
        if (issue.contains("การเคลื่อนกล้องไม่รองรับ")) result.put("camera_movement", "locked")
        if (issue.contains("บทสนทนาหลายคนต้องไม่ใช้ร่วมกับบทเดี่ยวหรือบรรยาย"))
            ProductionCommandCheck.normalizeDuplicateSpeech(result)
        return result.takeIf { it.toString() != scene.toString() }
    }
}
