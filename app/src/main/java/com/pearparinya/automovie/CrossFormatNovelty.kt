package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Deterministic cross-format novelty evidence, not an embedding model.
 * A match needs substantial text overlap or an explicit multi-part concept.
 * Only public creative fields from this channel are indexed; no MASTER data.
 */
internal object CrossFormatNovelty {
    const val FAILURE="แนวคิดหรือเหตุการณ์ซ้ำกับผลงานอีกประเภท"
    private val patterns=linkedMapOf(
        "rain-laughter-comfort" to listOf("ฝน|rain","หัวเราะ|เสียงขำ|laughter|laugh","ความสุข|รอยยิ้ม|ยิ้ม|กำลังใจ|ใจอุ่น|ใจร้อน|แสงสว่าง|ผ่านพายุ|เดินต่อ|ไม่อั้น|ไม่หยุด|ยังคงไหล|comfort|hope"),
        "rain-leaking-shelter" to listOf("ฝน|rain","หลบ|shelter|ร้าน|กันฝน","รั่ว|หยด|leak"),
        "cat-steals-food" to listOf("แมว|\\bcat\\b","ขโมย|แย่ง|คาบ|steal|snatch|grab","ข้าว|อาหาร|ปลา|ชาม|food|rice|bowl"),
        "unpaid-home-repair" to listOf("ซื้อบ้าน|เจ้าของบ้าน|homeowner|bought a house","ช่าง|ซ่อม|plumb|repair","เงินเดือน|ค่าจ้าง|ไม่ได้เงิน|unpaid|salary"),
        "time-unrecoverable" to listOf("เวลา|วันคืน|time","คืนไม่ได้|ย้อนกลับไม่ได้|ไม่มีวันได้คืน|cannot return|never get back"),
        "words-versus-actions" to listOf("คำพูด|คำสัญญา|promise","ลงมือ|ทำจริง|การกระทำ|action","ไม่ใช่|ดีกว่า|สำคัญ|พิสูจน์|prove|rather than"),
        "rest-then-continue" to listOf("เหนื่อย|หมดแรง|ล้า|tired","พัก|หยุดพัก|rest","เริ่มใหม่|ไปต่อ|เดินต่อ|continue|start again"),
        "lost-phone-in-hand" to listOf("โทรศัพท์|มือถือ|phone","ตามหา|หาโทรศัพท์|หามือถือ|หาย|search|lost","อยู่ในมือ|ถืออยู่|in his hand|in her hand"),
        "salary-spent-on-bills" to listOf("เงินเดือน|salary|payday","ค่าใช้จ่าย|บิล|หนี้|bills|debt","หมด|ไม่เหลือ|gone|nothing left")
    ).mapValues { (_,parts)->parts.map { Regex(it,RegexOption.IGNORE_CASE) } }

    private fun compact(text:String)=Normalizer.normalize(text,Normalizer.Form.NFC)
        .lowercase(Locale.ROOT).replace(Regex("[\\p{P}\\p{Z}\\s]+"),"")
    private fun segments(row:JSONObject,source:SharedSocialContext.Source):List<String> {
        val fields=mutableListOf(row.optString("caption"))
        if(source==SharedSocialContext.Source.POST) fields.add(row.optString("quote"))
        else if(source==SharedSocialContext.Source.STORY) {
            row.optJSONArray("episodes")?.let { episodes ->
                for(i in 0 until episodes.length()) episodes.optJSONObject(i)?.let { ep ->
                    for(field in listOf("synopsis","cover_incident","ending")) fields.add(ep.optString(field))
                }
            }
        } else {
            row.optJSONObject("storyBible")?.let { fields.add(it.optString("idea")); fields.add(it.optString("ending")) }
            row.optJSONObject("writerInput")?.let { input ->
                for(i in 1..4) { fields.add(input.optString("beat$i")); fields.add(input.optString("speech$i")) }
                fields.add(input.optString("end4"))
            }
            row.optJSONArray("scenes")?.let { scenes ->
                for(i in 0 until minOf(scenes.length(),4)) scenes.optJSONObject(i)?.let { scene ->
                    fields.add(scene.optString("action"))
                    fields.add(scene.optString("end_state"))
                }
            }
        }
        return fields.map { it.trim().take(420) }.filter { it.isNotBlank() }.distinct()
    }
    private fun concepts(text:String)=patterns.filterValues { parts->parts.all { it.containsMatchIn(text) } }.keys
    fun rainComfort(row:JSONObject):Boolean =
        "rain-laughter-comfort" in concepts(row.optString("quote")+" "+row.optString("caption"))

    fun repeatsRainComfort(a:JSONObject,b:JSONObject):Boolean = rainComfort(a) && rainComfort(b)

    // Same recognized concept IDs as the hard gate. Give the writer the actual
    // forbidden concepts rather than guessing from a few recent captions.
    private val conceptLabels=mapOf(
        "rain-laughter-comfort" to "เสียงหัวเราะหรือรอยยิ้มเป็นกำลังใจท่ามกลางฝน",
        "rain-leaking-shelter" to "หลบฝนแต่ที่กำบังกลับมีน้ำรั่ว",
        "cat-steals-food" to "แมวแย่งหรือขโมยอาหาร",
        "unpaid-home-repair" to "ซื้อบ้านแล้วต้องซ่อมเองโดยไม่ได้ค่าจ้าง",
        "time-unrecoverable" to "เวลาที่ไม่สามารถย้อนคืน",
        "words-versus-actions" to "คำพูดเทียบกับการลงมือทำ",
        "rest-then-continue" to "พักเมื่อเหนื่อยแล้วกลับมาเดินต่อ",
        "lost-phone-in-hand" to "ตามหาโทรศัพท์ทั้งที่ถืออยู่ในมือ",
        "salary-spent-on-bills" to "เงินเดือนหมดไปกับรายจ่าย"
    )

    /** Only bounded, known labels from the already scoped, frozen snapshot.
     * Do not send arbitrary historic user content, IDs or MASTER references.
     */
    fun writingGuidance(source:SharedSocialContext.Source,history:JSONArray?):String {
        if(history==null) return ""
        val used=linkedSetOf<String>()
        for(i in 0 until history.length()) {
            val row=history.optJSONObject(i) ?: continue
            if(row.optString("source")==source.name) continue
            val keys=row.optJSONArray("concepts") ?: continue
            for(j in 0 until keys.length()) conceptLabels[keys.optString(j)]?.let { used.add(it) }
        }
        if(used.isEmpty()) return ""
        return "\nแนวคิดที่เคยใช้ในผลงานประเภทอื่น: "+used.joinToString(" / ")+
            "\nเลือกเหตุการณ์ เหตุผล และผลลัพธ์ใหม่โดยไม่ทิ้งหัวข้อของผู้ใช้"
    }
    private fun projection(row:JSONObject,source:SharedSocialContext.Source):JSONObject {
        val chunks=segments(row,source)
        return JSONObject().put("source",source.name).put("id",row.optString("id"))
            .put("segments",JSONArray(chunks)).put("concepts",JSONArray(
                // A familiar incidental motif is not proof of a duplicated multi-episode film.
                if(source==SharedSocialContext.Source.STORY && (row.optJSONArray("episodes")?.length() ?: 0)>1) emptyList<String>()
                else concepts(row.optString("title").take(160)+" "+chunks.joinToString(" ")).toList()))
    }

    fun snapshot(source:SharedSocialContext.Source,rows:List<JSONObject>,channel:String=SocialPostContract.brandCredit):JSONArray =
        JSONArray(rows.filter { SharedSocialContext.inScope(it,source,channel) }.map { projection(it,source) })

    private fun strings(row:JSONObject,key:String):List<String> {
        val list=row.getJSONArray(key)
        return (0 until list.length()).map { list.getString(it) }
    }
    private fun similar(a:String,b:String):Boolean {
        val x=compact(a); val y=compact(b)
        if(minOf(x.length,y.length)<18) return false
        if(x==y) return true
        if(minOf(x.length,y.length)<24) return false
        val p=x.windowed(3).toSet(); val q=y.windowed(3).toSet()
        return p.intersect(q).size.toDouble()/p.union(q).size>=0.72
    }
    /** Returns evidence code only; no user content or other-channel data is emitted. */
    fun conflict(candidate:JSONObject,source:SharedSocialContext.Source,history:JSONArray):String? {
        val current=projection(candidate,source)
        val chunks=strings(current,"segments")
        val keys=strings(current,"concepts").toSet()
        for(i in 0 until history.length()) {
            val old=history.getJSONObject(i)
            if(old.getString("source")==source.name) continue
            if(chunks.any { a->strings(old,"segments").any { b->similar(a,b) } }) return "TEXT_OVERLAP"
            val common=keys.intersect(strings(old,"concepts").toSet())
            if(common.isNotEmpty()) return "CONCEPT_"+common.sorted().first()
        }
        return null
    }
    fun requireNovel(candidate:JSONObject,source:SharedSocialContext.Source,history:JSONArray?) {
        if(history!=null) conflict(candidate,source,history)?.let { throw IllegalArgumentException("$FAILURE • $it") }
    }
}
