package com.pearparinya.automovie

import org.json.JSONObject

/** Public metadata only. Internal MASTER/cast identifiers are intentionally not changed. */
internal object PublicContentPolicy {
    const val guidance="ชื่อเรื่องและแคปชั่นต้องเป็นภาษาไทยธรรมชาติ ตั้งจากเหตุการณ์ ไม่ประกอบชื่อผู้ใช้กับสิ่งของหรือสัตว์ ห้ามใส่ชื่อเจ้าของ MASTER ชื่อช่อง ชื่อผู้ใช้ หรือแฮชแท็กชื่อบุคคลโดยอัตโนมัติ ใช้ PIA เป็นรหัสอ้างอิงตัวละครภายในเท่านั้น ไม่ใช้เป็นชื่อเรื่องหรือข้อความสาธารณะ ห้ามเปลี่ยนใบหน้า ตัวละคร หรือบทที่ถูกต้อง"
    private val tag=Regex("#[\\p{L}\\p{M}\\p{N}_]+")
    private val owner=Regex("นาย\\s*เปีย|เปีย\\s*บ้าน\\s*คลอง\\s*ขุด|(?<![A-Za-z])PIA(?![A-Za-z])",RegexOption.IGNORE_CASE)
    // Avoid treating a word such as ผมเปีย or ข้าวเปียก as a personal name.
    private val titlePrefix=Regex("^\\s*[\"“‘']?เปีย\\s*(?:กับ|และ|ที่|จะ|ไป|มา|โดน|ถูก|ชิง|แย่ง|เจอ|กิน|ทำ|เห็น|พา|ใน|ของ|:)")

    fun isOwnerTag(value:String):Boolean {
        val name=value.removePrefix("#").replace(Regex("[\\s_]"),"")
        return name in setOf("เปีย","นายเปีย","เปียบ้านคลองขุด","นายเปียบ้านคลองขุด") || name.equals("PIA",true)
    }
    fun withoutOwnerTags(value:String):String =
        if(tag.findAll(value).any { isOwnerTag(it.value) })
            tag.replace(value) { if(isOwnerTag(it.value)) "" else it.value }
                .replace(Regex("[ \\t]{2,}")," ").trim() else value
    fun issue(field:String,value:String):Boolean =
        owner.containsMatchIn(value) || (field=="title" && titlePrefix.containsMatchIn(value)) ||
            tag.findAll(value).any { isOwnerTag(it.value) }

    internal class MetadataFailure(val fields:List<String>):IllegalArgumentException(
        "ชื่อผู้ใช้ในข้อมูลสาธารณะ: "+fields.joinToString(", "))

    fun normalize(stage:String,draft:JSONObject) {
        val keys=when(stage) {
            "short" -> listOf("caption")
            "post" -> listOf("caption","hashtags","facebook","tiktok","youtube","instagram")
            else -> emptyList()
        }
        for(key in keys) {
            val value=draft.opt(key) as? String ?: continue
            val filtered=withoutOwnerTags(value)
            if(filtered!=value) draft.put(key,if(key=="hashtags" && filtered.isBlank()) "#ภาพโพสต์" else filtered)
        }
    }
    // Focused short-content subject forms; do not reject ordinary words like เปียก or ผมเปีย.
    private val shortOwnerAction=Regex("""^\s*["“‘']?เปีย\s*(?:ต่อสู้|มาขู่|เดิน|วิ่ง|พยายาม|พุ่ง|ยืน|นั่ง|หยิบ|ขู่|แย่ง|ต่อรอง|ตกใจ|สู้)""")
    fun fields(stage:String):List<String> = when(stage) {
            "short" -> listOf("title","caption")
            "post" -> listOf("title","quote","caption","hashtags","facebook","tiktok","youtube","instagram")
            "seo" -> listOf("text")
            else -> emptyList()
        }
    fun requireValid(stage:String,draft:JSONObject,expandedShort:Boolean=true) {
        val failures=fields(stage).filter { field ->
            val value=draft.optString(field)
            issue(field,value) || (stage=="short" && expandedShort &&
                (shortOwnerAction.containsMatchIn(value) || (field=="caption" && titlePrefix.containsMatchIn(value))))
        }
        if(failures.isNotEmpty()) throw MetadataFailure(failures)
    }
    // Only remove an explicit standalone attribution, never rewrite narrative content or MASTER.
    private val attribution=Regex("""^\s*(?:ชื่อช่อง|ช่อง|channel|ชื่อผู้ใช้|username)\s*[:：]\s*@?(?:นาย\s*เปีย(?:\s*บ้าน\s*คลอง\s*ขุด)?|เปีย\s*บ้าน\s*คลอง\s*ขุด|PIA)\s*$""",RegexOption.IGNORE_CASE)
    fun repairPostLocally(draft:JSONObject) {
        for(field in fields("post")) {
            val value=draft.opt(field) as? String ?: continue
            if(!issue(field,value)) continue
            val cleaned=withoutOwnerTags(value).lineSequence().filterNot { attribution.matches(it) }.joinToString("\n")
            // A quote is also embedded in the image prompt. Leave it for explicit repair;
            // never silently change a visual instruction or empty a required field.
            if(field!="quote" && cleaned.isNotBlank() && !issue(field,cleaned)) {
                val candidate=JSONObject(draft.toString()).put(field,cleaned)
                // Repair only this field; the final gate still validates every field.
                if(CreativeSocial.postSchemaIssues(candidate).none { it.field==field }) draft.put(field,cleaned)
            }
        }
    }
    // Only replace offending public fields. New content still requires the original validator/reviewer.
    fun repairShort(previous:JSONObject,response:JSONObject,fields:List<String>):JSONObject = repairFields("short",previous,response,fields)
    fun repairFields(stage:String,previous:JSONObject,response:JSONObject,fields:List<String>):JSONObject =
        JSONObject(previous.toString()).apply {
            for(field in fields.filter { it in PublicContentPolicy.fields(stage) }) {
                val value=response.opt(field)
                if(value is String && value.isNotBlank()) {
                    if(stage=="post" && field=="quote" && value!=optString("quote")) {
                        val old=optString("quote")
                        val prompt=optString("image_prompt")
                        // Update the exact quoted text only when its location is unambiguous.
                        if(old.isNotBlank() && prompt.indexOf(old)>=0 && prompt.indexOf(old)==prompt.lastIndexOf(old))
                            put("image_prompt",prompt.replaceFirst(old,value))
                    }
                    put(field,value)
                }
            }
        }
}
