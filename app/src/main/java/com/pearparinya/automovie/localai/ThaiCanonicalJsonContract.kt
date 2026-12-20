package com.pearparinya.automovie.localai

import org.json.JSONObject

/**
 * Shared two-field raw JSON contract for bounded Thai extraction.
 * Not a general creative generation or model approval contract. The expected
 * values are never injected as a separate answer into the prompt. Nothing rewrites or repairs the model output.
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

    val weather = Schema(
        Field("province", "ชื่อจังหวัดเท่านั้น ตัดคำนำหน้า จังหวัด หรือ ที่"),
        Field("weather", "คัดเฉพาะคำบอกสภาพอากาศ ตัดคำนำหน้า อากาศ หรือ มี ไม่เติมหรือเปลี่ยนคำ")
    )
    val scene = Schema(
        Field("location", "ชื่อสถานที่เท่านั้น ตัดคำนำหน้า อยู่ที่ หรือ ที่"),
        Field("action", "คัดเฉพาะคำกริยาและส่วนขยายของการกระทำ ตัดคำนำหน้า กำลัง ไม่เติมหรือเปลี่ยนคำ")
    )

}
