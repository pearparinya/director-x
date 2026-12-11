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
    private val extraSketches=listOf(
        Sketch("ร่มกลับด้าน","a village path during light rain","navy polo shirt and dark trousers",listOf("opens an umbrella","walks along the path","a gust turns the umbrella inside out","holds it upside down and smiles"),"ซื้อร่มกันฝน ได้กระบะรองน้ำแทน"),
        Sketch("รองเท้าคนละคู่","a wooden house entrance","white shirt and casual trousers",listOf("stands at the doorway","puts on sandals without looking","notices the mismatched colors","laughs and changes one sandal"),"รีบออกจากบ้านจนรองเท้ายังตกลงกันไม่ได้"),
        Sketch("ถุงกับข้าวลืมจ่าย","a small village grocery shop","blue checked shirt and trousers",listOf("picks up a bag of vegetables","walks toward the door","notices the money still in his hand","turns back to the counter with an embarrassed smile"),"ซื้อของเสร็จเกือบลืมขั้นตอนสำคัญ"),
        Sketch("โทรศัพท์อยู่ในมือ","a shaded wooden porch","gray polo shirt and shorts",listOf("holds his phone while checking his pockets","looks around the porch","notices the phone already in his hand","smiles and raises the phone"),"หาโทรศัพท์จนเหนื่อย ที่แท้อยู่ในมือ"),
        Sketch("พัดลมเป่าผิดทาง","a village living room","beige T-shirt and shorts",listOf("sits beside a fan","switches it on","notices the fan blowing toward the wall","turns it toward himself and smiles"),"เปิดพัดลมให้กำแพงเย็นก่อน"),
        Sketch("เก็บผ้าหนีฝน","a covered village laundry area","green polo shirt and trousers",listOf("notices clouds above the laundry","gathers the dry clothes","a single drop lands on his nose","steps under the roof and grins"),"เก็บผ้าทัน แต่ตัวเองเกือบไม่ทัน")
    )
    private val allSketches get()=sketches+extraSketches
    fun createFresh(seconds:Int,topic:String,seed:Int,previous:List<String>):JSONObject {
        val pool=allSketches.indices.filter { allSketches[it].title !in previous }
        val selected=if(pool.isNotEmpty()) pool[Math.floorMod(seed,pool.size)] else {
            val last=previous.firstOrNull()
            val available=allSketches.indices.filter { allSketches[it].title!=last }
            available[Math.floorMod(seed,available.size)]
        }
        return create(seconds,topic,selected)
    }
    fun fingerprint(post:JSONObject):String {
        val scenes=post.getJSONArray("scenes")
        return (0 until scenes.length()).joinToString(" ") { scenes.getJSONObject(it).optString("action") }
            .lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    }
    fun procedural(seconds:Int,topic:String,seed:Int,history:List<JSONObject>):JSONObject {
        val category=ShortStoryIdeas.resolve(topic,seed)
        val previous=history.mapNotNull { runCatching { fingerprint(it) }.getOrNull() }.toSet()
        var best:JSONObject?=null
        repeat(27) { offset ->
            val (sketch,starts)=ShortStoryIdeas.candidate(category,Math.floorMod(seed,81)+offset)
            val draft=build(seconds,category,sketch,starts,"Kotlin")
            if(best==null) best=draft
            if(fingerprint(draft) !in previous) return draft.put("originality","exact action fingerprint not found")
        }
        return requireNotNull(best).put("originality","catalogue exhausted; possible repeat")
    }
    fun validate(post:JSONObject):JSONObject {
        val scenes=post.getJSONArray("scenes")
        val seconds=post.getInt("seconds")
        require(seconds in durations && scenes.length()==seconds/8)
        require(post.optString("title").isNotBlank() && post.optString("caption").isNotBlank())
        for(i in 0 until scenes.length()) {
            val scene=scenes.getJSONObject(i)
            require(scene.getInt("scene")==i+1 && scene.getInt("duration_seconds")==8)
            require(scene.optString("action").isNotBlank() && scene.optString("start_state").isNotBlank() && scene.optString("end_state").isNotBlank())
            require(scene.getString("image_prompt").contains("FACE-ONLY MASTER") && scene.getString("flow_prompt").contains("exactly 8 seconds"))
            if(i>0) require(scenes.getJSONObject(i-1).getString("end_state")==scene.getString("start_state"))
        }
        return post.put("structuralValidation","PASS").put("storyFingerprint",fingerprint(post))
    }
    fun hybridSchema():JSONObject {
        val string=JSONObject().put("type","string")
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        val properties=JSONObject()
        fields.forEach { properties.put(it,string) }
        return JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(fields))
    }
    fun hybridPrompt(topic:String,seconds:Int,previous:List<String>):String =
        "Create an original safe Thai village short story suited to the selected genre starring นายเปีย บ้านคลองขุด. Topic: "+topic+
        ". Total "+seconds+" seconds, four concise chronological beats grouped into "+(seconds/8)+
        " shots of eight seconds. Hook within the first two seconds, clear payoff, no misleading claims, use observable events for knowledge and caution categories, avoid spoilers in caption. Return JSON only. Thai title and Thai caption with hashtags, English location, outfit, start1..4 (first-frame physical state before corresponding beat), beat1..4 (short physical action). Same wardrobe and location throughout, natural ambient sound, no speech. Each next start must match previous end. Avoid previous titles: "+previous.take(20).joinToString(" | ")
    fun fromHybrid(seconds:Int,topic:String,answer:JSONObject):JSONObject {
        val fields=listOf("title","location","outfit","caption","start1","start2","start3","start4","beat1","beat2","beat3","beat4")
        fields.forEach { require(answer.optString(it).isNotBlank() && answer.optString(it).length<=1500) { "ข้อมูล AI ไม่ครบ: "+it } }
        val sketch=Sketch(answer.getString("title"),answer.getString("location"),answer.getString("outfit"),(1..4).map { answer.getString("beat"+it) },answer.getString("caption"))
        return build(seconds,topic,sketch,(1..4).map { answer.getString("start"+it) },"Hybrid")
    }
    fun create(seconds:Int,topic:String,seed:Int):JSONObject {
        require(seconds in durations)
        val sketch=allSketches[Math.floorMod(seed,allSketches.size)]
        val starts=when(sketch.title) {
            "หลบฝนผิดที่" -> listOf("outside the shop in the rain, before running","at the shop entrance, before stopping","under the awning, before the first drip","hair just wet, before looking up")
            "เก้าอี้เจ้าปัญหา" -> listOf("beside the porch, before walking to the chair","beside the chair, before dusting it","beside the chair with a cat hidden on the seat, before noticing it","looking at the cat, before stepping aside")
            "กาแฟผิดแก้ว" -> listOf("at the coffee stall entrance, before approaching","beside the counter, before reaching","holding the cup, before sipping","holding the cup with a surprised expression, before reading its label")
            else -> listOf("at the location before the first action", "immediately after "+sketch.beats[0], "immediately after "+sketch.beats[1], "immediately after "+sketch.beats[2])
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
            val end=if(range.last<3) starts[range.last+1] else "immediately after "+sketch.beats.last()
            val context="นายเปีย บ้านคลองขุด, ${sketch.location}, ${sketch.outfit}"
            val image="Generate ONE photorealistic vertical 9:16 image, 1080 x 1920. START STATE only. FACE-ONLY MASTER: preserve the attached original face, hairstyle and natural skin tone. $context. ${starts[first]}. Eye-level cinematic framing, consistent natural lighting, clothing and location. No text or watermark. Do not depict the completed action."
            val flow="Use the attached first frame. Vertical 9:16, exactly 8 seconds, one continuous shot. $context. START STATE: ${starts[first]}. Action: $action. END STATE: $end. Maintain identity, clothing, location and continuity. Natural ambient sound only, no dialogue, no lip-sync, no subtitles. Keep the camera stable or use a gentle motivated movement. End on the specified state."
            scenes.put(JSONObject().put("scene",index+1).put("duration_seconds",8).put("action",action).put("start_state",starts[first]).put("end_state",end).put("image_prompt",image).put("flow_prompt",flow))
        }
        return JSONObject().put("id",UUID.randomUUID().toString()).put("createdAt",System.currentTimeMillis()).put("topic",topic).put("title",sketch.title).put("seconds",seconds).put("engine",engine).put("aspect_ratio","9:16").put("caption",sketch.caption+"\n\n#"+topic.replace(Regex("\\s+"),"")+" #คลิปสั้น #นายเปียบ้านคลองขุด").put("scenes",scenes)
    }
}
