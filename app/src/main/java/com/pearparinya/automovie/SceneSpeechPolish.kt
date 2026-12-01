package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

internal object SceneSpeechPolish {
    fun request(generate: () -> String): String? =
        runCatching { generate().trim() }.getOrNull()?.takeIf { it.isNotBlank() }

    fun confirm(scene: JSONObject, field: String, value: String, save: () -> Unit) {
        require(field == "dialogue" || field == "narration")
        require(value.isNotBlank()) { "กรุณาระบุบทหรือเลือกใช้บทเดิม" }
        val turns = ProductionCommandCheck.dialogueTurns(scene)
        val lines = value.lines().map { it.trim() }
        require(turns.isEmpty() || (lines.size == turns.size && lines.none { it.isBlank() })) {
            "กรุณารักษาจำนวนและลำดับบทพูดเดิม หนึ่งบรรทัดต่อหนึ่งช่วง"
        }
        val assessment = EightSecondDialoguePlanner.assess(if (turns.isEmpty())
            listOf(EightSecondDialoguePlanner.Turn(scene.optString("speaker"), value))
            else turns.mapIndexed { index, turn -> EightSecondDialoguePlanner.Turn(turn.speaker, lines[index]) })
        require(assessment.fits) { assessment.warning.orEmpty() }
        val previous = JSONObject(scene.toString())
        try {
            if (turns.isEmpty()) scene.put(field, value) else {
                val updated = JSONArray(previous.getJSONArray("dialogue_turns").toString())
                lines.forEachIndexed { index, line -> updated.getJSONObject(index).put("text", line) }
                scene.put("dialogue_turns", updated)
            }
            scene.put("user_review", "needs_revision")
            scene.remove("flow_image_revision")
            save()
        } catch (failure: Exception) {
            for (key in listOf(field, "dialogue_turns", "user_review", "flow_image_revision")) {
                if (previous.has(key)) scene.put(key, previous.get(key)) else scene.remove(key)
            }
            throw IllegalStateException("บันทึกข้อเสนอไม่ได้ • ใช้บทเดิม", failure)
        }
    }
}
