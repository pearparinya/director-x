package com.pearparinya.automovie.localai

import org.json.JSONObject

/**
 * Shared two-field raw JSON contract for offline qualification, not a production
 * model router. The prompt never receives the expected answers. Only the
 * independent evaluator sees them. Nothing rewrites or repairs the model output.
 */
internal object ThaiCanonicalJsonContract {
    data class Field(val name: String, val instruction: String)

    data class Schema(val first: Field, val second: Field) {
        init {
            require(first.name != second.name)
            require(listOf(first, second).all {
                it.name.matches(Regex("[a-z][a-z_]*")) && it.instruction.isNotBlank()
            })
        }

        fun prompt(source: String, focus: String): String {
            require(source.isNotBlank() && focus.isNotBlank())
            return "สกัดข้อมูลจากข้อความเท่านั้น: $source\n" +
                "เลือกเฉพาะข้อมูลที่เกี่ยวกับ$focus ไม่เดาหรือเติมข้อมูล\n" +
                "ตอบ JSON ดิบหนึ่งออบเจ็กต์ มีสองคีย์ ${first.name} และ ${second.name} เท่านั้น\n" +
                "${first.name}: ${first.instruction}\n" +
                "${second.name}: ${second.instruction}\n" +
                "ใช้ค่าเป็นสตริงภาษาไทย ใส่เครื่องหมายคำพูดตาม JSON ไม่ใช้ Markdown ไม่ใส่คำอธิบาย"
        }

        // Both field orders and JSON whitespace are valid. Values must be exact,
        // not paraphrases, prefixes, hallucinations, duplicate keys or extra fields.
        fun matches(raw: String, firstValue: String, secondValue: String): Boolean {
            val ws = "[ \\t\\r\\n]*"
            fun field(name: String, value: String): String =
                Regex.escape(JSONObject.quote(name)) + ws + ":" + ws + Regex.escape(JSONObject.quote(value))
            val a = field(first.name, firstValue)
            val b = field(second.name, secondValue)
            return Regex("$ws\\{$ws(?:$a$ws,$ws$b|$b$ws,$ws$a)$ws\\}$ws").matches(raw)
        }
    }

    private val weather = Schema(
        Field("province", "ชื่อจังหวัดเท่านั้น ตัดคำนำหน้า จังหวัด หรือ ที่"),
        Field("weather", "คัดเฉพาะคำบอกสภาพอากาศ ตัดคำนำหน้า อากาศ หรือ มี ไม่เติมหรือเปลี่ยนคำ")
    )
    private val scene = Schema(
        Field("location", "ชื่อสถานที่เท่านั้น ตัดคำนำหน้า อยู่ที่ หรือ ที่"),
        Field("action", "คัดเฉพาะคำกริยาและส่วนขยายของการกระทำ ตัดคำนำหน้า กำลัง ไม่เติมหรือเปลี่ยนคำ")
    )

    data class Fixture(
        val id: String,
        val schema: Schema,
        val source: String,
        val focus: String,
        val expectedFirst: String,
        val expectedSecond: String
    ) {
        val prompt: String get() = schema.prompt(source, focus)
        fun accepts(raw: String): Boolean = schema.matches(raw, expectedFirst, expectedSecond)
    }

    val fixtures = listOf(
        // Reproduce the known transfer failure with an explicit field contract.
        Fixture("canonical_sunny", weather, "ที่สงขลาอากาศแดดจัด", "ข้อความที่กำหนด", "สงขลา", "แดดจัด"),
        // New context with a distractor and a different weather value.
        Fixture("canonical_weather_unseen", weather,
            "วันนี้ที่จังหวัดตรังมีฝนตกหนัก ส่วนเมื่อวานที่จังหวัดกระบี่มีหมอก",
            "วันนี้", "ตรัง", "ฝนตกหนัก"),
        // Application-relevant extraction with previous/current scene continuity.
        Fixture("canonical_scene_unseen", scene,
            "ฉากก่อนมะลิอยู่ที่สวน ฉากปัจจุบันมะลิอยู่ที่ตลาด กำลังเลือกผัก",
            "ฉากปัจจุบัน", "ตลาด", "เลือกผัก"),
        Fixture("canonical_scene_transfer", scene,
            "ฉากก่อนสมชายอยู่ที่ริมคลอง กำลังเดินเล่น ฉากปัจจุบันสมชายอยู่ที่ร้านกาแฟ กำลังอ่านหนังสือ",
            "ฉากปัจจุบัน", "ร้านกาแฟ", "อ่านหนังสือ")
    )
}
