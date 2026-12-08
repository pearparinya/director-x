package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject

internal object SocialThaiBenchmark {
    val topics=listOf("เงินเดือนกับรายจ่าย: มุกหักมุม","เพื่อนร่วมงานโยนงาน: ประชดมีชั้นเชิง","แม่รอลูกกลับบ้าน: ความรู้สึกร่วม")
    val prompt="เขียนข้อความภาษาไทยธรรมชาติ 3 ข้อ ตามโจทย์และลำดับนี้: "+topics.joinToString(" / ")+
        " แต่ละข้อไม่เกิน 120 ตัวอักษร ไม่ชวนกดไลก์หรือแชร์ ไม่กล่าวอ้างเหตุการณ์จริง ใช้มุกหรือความรู้สึกที่มีเหตุผล ส่ง JSON samples เป็น array ของข้อความ 3 ข้อเท่านั้น"
    fun schema()=JSONObject().put("type","object").put("properties",JSONObject().put("samples",
        JSONObject().put("type","array").put("items",JSONObject().put("type","string")))).put("required",JSONArray(listOf("samples")))
    fun suiteId()=IntelligenceBenchmark.suiteId(prompt,schema())
    fun validate(result:JSONObject):JSONArray {
        val values=result.getJSONArray("samples")
        require(values.length()==topics.size)
        val seen=mutableSetOf<String>()
        for(i in topics.indices) {
            val raw=values.opt(i)
            require(raw is String && raw.trim().length in 5..120 && raw.any { it in '\u0E01'..'\u0E5B' })
            require(seen.add(raw.trim()))
        }
        return values
    }
}
