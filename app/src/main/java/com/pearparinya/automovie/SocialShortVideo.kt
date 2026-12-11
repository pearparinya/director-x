package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Independent short-form social drafts; never modifies a drama project. */
internal object SocialShortVideo {
    val durations=listOf(8,16,32)
    data class Sketch(val title:String,val location:String,val outfit:String,val beats:List<String>,val caption:String)
    private val sketches=listOf(
        Sketch("หลบฝนผิดที่","a village shop with a leaking wooden awning during rain","light blue polo shirt, dark trousers",listOf("runs from the rain toward the shop entrance","stops under the awning and relaxes","notices a drip landing on his hair","looks up at the leak and smiles wryly"),"หลบฝนทั้งที ดันได้อาบน้ำฟรี"),
        Sketch("เก้าอี้เจ้าปัญหา","a wooden porch in a Thai village","plain gray T-shirt and dark shorts",listOf("walks toward a wooden chair","carefully dusts the seat","notices a cat occupying the chair","steps aside and lets the cat keep the seat"),"บ้านก็ของเรา แต่เก้าอี้เป็นของแมว"),
        Sketch("กาแฟผิดแก้ว","a small village coffee stall","cream shirt and dark trousers",listOf("approaches two cups on a counter","reaches for the nearest cup","takes a small sip and looks surprised","reads the cup label and laughs at his mistake"),"ตั้งใจจะกินกาแฟ ดันหยิบผิดแก้ว")
    )
    fun hybridSchema():JSONObject {
        val string=JSONObject().put("type","string")
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        val properties=JSONObject()
        fields.forEach { properties.put(it,string) }
        return JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(fields))
    }
    fun hybridPrompt(topic:String,seconds:Int,previous:List<String>):String =
        "Create an original safe Thai village short comedy starring นายเปีย บ้านคลองขุด. Topic: "+topic+
        ". Total "+seconds+" seconds, four concise chronological beats grouped into "+(seconds/8)+
        " shots of eight seconds. Return JSON only. Thai title and Thai caption with hashtags, English location, outfit, start1..4 (first-frame physical state before corresponding beat), beat1..4 (short physical action). Same wardrobe and location throughout, natural ambient sound, no speech. Each next start must match previous end. Avoid previous titles: "+previous.take(20).joinToString(" | ")
    fun fromHybrid(seconds:Int,topic:String,answer:JSONObject):JSONObject {
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        fields.forEach { require(answer.optString(it).isNotBlank() && answer.optString(it).length<=1500) { "ข้อมูล AI ไม่ครบ: "+it } }
        val sketch=Sketch(answer.getString("title"),answer.getString("location"),answer.getString("outfit"),(1..4).map { answer.getString("beat"+it) },answer.getString("caption"))
        return build(seconds,topic,sketch,(1..4).map { answer.getString("start"+it) },"Hybrid")
    }
    fun create(seconds:Int,topic:String,seed:Int):JSONObject {
        require(seconds in durations)
        val sketch=sketches[Math.floorMod(seed,sketches.size)]
        val starts=when(sketch.title) {
            "หลบฝนผิดที่" -> listOf("outside the shop in the rain, before running","at the shop entrance, before stopping","under the awning, before the first drip","hair just wet, before looking up")
            "เก้าอี้เจ้าปัญหา" -> listOf("beside the porch, before walking to the chair","beside the chair, before dusting it","beside the chair with a cat hidden on the seat, before noticing it","looking at the cat, before stepping aside")
            else -> listOf("at the coffee stall entrance, before approaching","beside the counter, before reaching","holding the cup, before sipping","holding the cup with a surprised expression, before reading its label")
        }
        return build(seconds,topic,sketch,starts,"Kotlin")
    }
    private fun build(seconds:Int,topic:String,sketch:Sketch,starts:List<String>,engine:String):JSONObject {
        require(seconds in durations)
        val groups=when(seconds) { 8 -> listOf(0..3); 16 -> listOf(0..1,2..3); else -> (0..3).map { it..it } }
        val scenes=JSONArray()
        groups.forEachIndexed { index, range ->
            val first=range.first
            val action=range.joinToString("; then ") { sketch.beats[it] }
            val context="นายเปีย บ้านคลองขุด, ${sketch.location}, ${sketch.outfit}"
            val image="Generate ONE photorealistic vertical 9:16 image, 1080 x 1920. START STATE only. FACE-ONLY MASTER: preserve the attached original face, hairstyle and natural skin tone. $context. ${starts[first]}. Consistent lighting, clothing and location. No text or watermark. Do not depict the completed action."
            val flow="Use the attached first frame. Vertical 9:16, exactly 8 seconds, one continuous shot. $context. Action: $action. Maintain identity, clothing, location and continuity. Natural ambient sound only, no dialogue, no lip-sync, no subtitles. End on the final described action."
            scenes.put(JSONObject().put("scene",index+1).put("duration_seconds",8).put("action",action).put("image_prompt",image).put("flow_prompt",flow))
        }
        return JSONObject().put("id",UUID.randomUUID().toString()).put("createdAt",System.currentTimeMillis()).put("topic",topic).put("title",sketch.title).put("seconds",seconds).put("engine",engine).put("aspect_ratio","9:16").put("caption",sketch.caption+"\n\n#เรื่องตลก #คลิปสั้น #ชีวิตชาวบ้าน #นายเปียบ้านคลองขุด").put("scenes",scenes)
    }
}
