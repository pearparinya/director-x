package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

/** Writes the local outline and scene checkpoints consumed by the existing story engine. */
internal class KotlinStoryAuthor(
    private val spec: JSONObject,
    private val episodes: Int,
    private val scenesPerEpisode: Int,
    private val cast: List<JSONObject>,
    private val factual: Boolean
) {
    private data class Beat(val action: String, val result: String, val dialogue: String)

    private val situation = spec.optString("story_situation").trim().ifBlank {
        spec.optString("premise").lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(100)
    }.ifBlank { "เรื่องที่ยังค้างใจ" }
    private val facts = spec.optString("local_verified_facts").split(Regex("[\\n.!?]+"))
        .map(String::trim).filter(String::isNotEmpty)
    private val total = episodes * scenesPerEpisode
    private val title = if (factual) "ข้อเท็จจริงที่ควรรู้" else "เมื่อถึงเวลาตัดสินใจ"

    init {
        require(cast.isNotEmpty()) { "กรุณาเลือกตัวละครจากคลัง MASTER" }
        require(!factual || facts.isNotEmpty()) { "กรุณาระบุข้อมูลจริงที่ตรวจสอบแล้ว" }
    }

    private fun beat(index: Int): Beat {
        if (factual) {
            val fact = facts[minOf(index * facts.size / total, facts.lastIndex)]
            return Beat("ทบทวนข้อมูลที่ผู้ใช้ยืนยัน: $fact", "แยกข้อมูลยืนยันออกจากข้อสงสัย",
                if (index == 0) "เรามาดูข้อมูลที่ยืนยันแล้ว" else "")
        }
        return when (index) {
            0 -> Beat("หยุดสิ่งที่กำลังทำเมื่อเกิดเหตุ: $situation", "เห็นว่ามีเรื่องที่ต้องตัดสินใจ", "ขอฟังให้ครบก่อนนะ")
            total - 1 -> Beat("บอกการตัดสินใจและลงมือรับผลต่อหน้าทุกคน", "ข้อขัดแย้งคลี่คลาย", "คราวนี้เรารับผิดชอบด้วยกัน")
            else -> when (minOf(3, index * 4 / total)) {
                0 -> Beat("ขอให้คนที่อยู่ในเหตุการณ์อธิบายสิ่งที่เห็น", "รู้ว่ามีข้อมูลที่ยังขาด", "ตอนนั้นคุณเห็นอะไร")
                1 -> Beat("ตรวจสิ่งที่ได้ยินเทียบกับเหตุการณ์ตรงหน้า", "พบว่าการด่วนสรุปทำให้เข้าใจผิด", "เราคิดเร็วไปหรือเปล่า")
                2 -> Beat("ยอมรับส่วนที่ตนเข้าใจผิดและเปิดให้คนอื่นเสนอทางออก", "มีทางเลือกที่ทุกฝ่ายพิจารณาได้", "ฟังทางของเขาบ้างเถอะ")
                else -> Beat("เลือกทางออกที่แก้ผลกระทบและอธิบายเหตุผลให้คนอื่นฟัง", "พร้อมยืนยันทางออกต่อทุกคน", "ตกลงแบบนี้ได้ไหม")
            }
        }
    }

    fun outline(): JSONObject = JSONObject().put("title", title)
        .put("tagline", if (factual) "ทบทวนข้อมูลที่ตรวจสอบแล้ว" else "คำตอบอยู่ที่การฟังกันให้ครบ")
        .put("episodes", JSONArray().apply {
            repeat(episodes) { index ->
                val first = beat(index * scenesPerEpisode)
                val last = beat((index + 1) * scenesPerEpisode - 1)
                put(JSONObject().put("ep", index + 1).put("title", "ตอนที่ ${index + 1}")
                    .put("tagline", last.result).put("synopsis", situation.take(160))
                    .put("cover_incident", first.action.take(120)).put("ending", last.result))
            }
        })

    fun batch(episode: Int, start: Int, size: Int): JSONObject = JSONObject()
        .put("scenes", JSONArray().apply {
            repeat(size) { offset -> put(scene(episode, start + offset)) }
        })

    private fun scene(episode: Int, number: Int): JSONObject {
        val index = (episode - 1) * scenesPerEpisode + number - 1
        val beat = beat(index)
        val actors = listOf(cast[index % cast.size], cast[(index + 1) % cast.size]).distinct()
        val speaker = actors.first().optString("name")
        val speech = beat.dialogue.takeIf { index == 0 || it != beat(index - 1).dialogue }.orEmpty()
        val people = JSONArray()
        val descriptions = actors.mapIndexed { i, actor ->
            val position = if (i == 0) "left foreground" else "right midground"
            val outfit = actor.optString("signature_outfit").takeIf {
                runCatching { AutoDirectorWardrobe.parts(it) }.isSuccess
            } ?: "Top: cotton shirt shade=cream #E9DFC8 sleeves=long-sleeve; Bottom: straight trousers shade=navy #253149; Shoes: flat sneakers shade=black #252525; Accessories: none"
            val appearance = actor.optString("visual_description").ifBlank { "exact appearance from the registered MASTER" }
            val performance = JSONObject()
            PerformanceDirection.fields.forEach { field ->
                performance.put(field, when (field) {
                    "voice" -> if (i == 0 && speech.isNotEmpty()) "natural measured Thai" else "silent"
                    "thai_direction" -> "ตั้งใจฟัง มองคู่สนทนาและตอบตามจังหวะ"
                    else -> "attentive, natural and restrained"
                })
            }
            val person = JSONObject().put("name", actor.getString("name")).put("master", actor.getString("master"))
                .put("outfit", outfit).put("visual_description", appearance)
                .put("screen_position", position).put("performance", performance)
            if (actor.has("character_age")) person.put("character_age", actor.get("character_age"))
            people.put(person)
            "${actor.getString("name")} (${actor.getString("master")}): $appearance; $position; $outfit"
        }
        val location = if (factual) "quiet indoor presentation area" else "quiet indoor meeting area"
        val before = if (index == 0) "เรื่องยังไม่เริ่มคลี่คลาย" else beat(index - 1).result
        val action = "$speaker ${beat.action}"
        val description = descriptions.joinToString(" | ")
        val image = "Vertical 9:16, 1080 x 1920, neutral white light. $location. $description. $action"
        return JSONObject().put("scene", number).put("duration_seconds", 8)
            .put("characters", people).put("mentioned_characters", JSONArray()).put("offscreen_characters", JSONArray())
            .put("story_day", "DAY01").put("story_time", "14.00 afternoon").put("time_transition", "normal")
            .put("activity", "meeting").put("wardrobe_event", "DAY01_MEETING").put("continuity_group", "DAY01_MEETING")
            .put("location", location).put("start_state", before).put("end_state", beat.result)
            .put("action", action).put("flow_action", "Hold on the speaker and show the listener's reaction.")
            .put("speaker", speaker.takeIf { speech.isNotEmpty() }.orEmpty())
            .put("dialogue", speech).put("narration", "").put("dialogue_turns", JSONArray())
            .put("sound_design", JSONObject().put("ambience", "quiet room tone").put("sfx", "soft clothing movement").put("music", "none"))
            .put("image_prompt", image).put("flow_prompt", "8 seconds. Locked camera. $image. " +
                if (speech.isEmpty()) "No speech. Mouths closed." else "$speaker speaks exactly: $speech")
    }
}
