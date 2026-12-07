package com.pearparinya.automovie

import org.json.JSONObject
import java.io.File
import java.util.UUID

internal object SocialPostContract {
    val categories = listOf("คำคมกวน ๆ","มุกตลกหักมุม","คำคมชีวิต","คำคมธรรมะ",
        "แคปชั่นประชดประชัน","แคปชั่นความรัก","ชีวิตและชุมชน","ให้กำลังใจ",
        "สาระและข้อคิด","เทศกาลและวันสำคัญ","กำหนดหัวข้อเอง","สุ่มหัวข้ออัตโนมัติ")
    val fields = listOf("title","quote","outfit","pose","location","camera","lighting","typography","caption","hashtags","facebook","tiktok","youtube","instagram")
    fun topic(index: Int, custom: String = "", randomIndex: Int = 0): String = when(index) {
        10 -> custom.trim().also { require(it.isNotEmpty()) }
        11 -> categories.take(10)[randomIndex]
        in 0..9 -> categories[index]
        else -> error("Invalid category")
    }
    fun dimensions(size: Int): String = when(size) {
        0 -> "4:5 • 1080 × 1350"
        1 -> "1:1 • 1080 × 1080"
        else -> error("Invalid size")
    }
    private fun normalized(value: String) = value.trim().replace(Regex("\\s+")," ").lowercase()
    fun validate(answer: JSONObject, previous: List<JSONObject>) {
        require(fields.all { answer.opt(it) is String && answer.optString(it).isNotBlank() }) { "API ส่งข้อมูลไม่ครบ" }
        require(previous.none { normalized(it.optString("quote")) == normalized(answer.optString("quote")) }) { "คำคมซ้ำ กรุณาสร้างใหม่" }
    }
    private val visualDirections = listOf(
        listOf("เสื้อเชิ้ตลินิน","เดินถือของอย่างเป็นธรรมชาติ","ตลาดชุมชน","ภาพครึ่งตัว","แสงเช้า","ข้อความในพื้นที่ว่าง"),
        listOf("เสื้อโปโล","นั่งพักมือบนตัก","ร้านกาแฟ","ภาพระดับสายตา","แสงหน้าต่าง","ตัวอักษรเรียบ"),
        listOf("ชุดลำลอง","กำลังทำกิจกรรม","พื้นที่ทำงาน","ภาพมุมกว้าง","แสงนุ่ม","ข้อความด้านล่าง"),
        listOf("เสื้อแจ็กเก็ต","ยืนสนทนาอย่างเป็นธรรมชาติ","ถนนชุมชน","ภาพสามส่วน","แสงเย็น","ข้อความด้านข้าง"),
        listOf("เสื้อยืดเรียบ","ถือสิ่งของที่สัมพันธ์กับเรื่อง","ครัวบ้าน","ภาพระยะกลาง","แสงธรรมชาติ","ข้อความบนพื้นที่โล่ง"),
        listOf("ชุดสุภาพ","สีหน้าสงบ มือผ่อนคลาย","ห้องสมุด","ภาพใกล้","แสงกระจาย","ตัวอักษรเรียบหรู")
    )
    fun creativeBrief(topic: String, size: Int, previous: List<JSONObject>): String {
        val direction=visualDirections[previous.size % visualDirections.size]
        val recent=previous.take(12).joinToString("\n") { post ->
            listOf("quote","outfit","pose","location","camera","lighting","typography").joinToString(" | ") { post.optString(it).take(180) }
        }
        return """
            เขียนโพสต์ภาษาไทยธรรมชาติสำหรับนายเปีย บ้านคลองขุด หมวด $topic ขนาด ${dimensions(size)}
            เริ่มจากแนวคิดเดียวที่คนไทยเข้าใจทันที แล้วคิดคำคมสั้น กระชับ มีความหมายหรือมุกหักมุมตรงหมวด ไม่แปลตรงตัว ไม่ใช้คำเปรียบเทียบไร้ความหมาย ไม่ใช้สำนวนประดิษฐ์ เช่น หัวเราะจนฟ้าเต็ม หรือ ชีวิตต้องมีมุขเป็นส่วนผสม
            ตรวจทานภาษาไทยและความสมเหตุสมผลก่อนตอบ คำคมไม่เกิน 120 ตัวอักษร แคปชั่น 1–2 ประโยค ไม่เกิน 320 ตัวอักษร ไม่ใส่แฮชแท็กใน caption ให้ใส่เฉพาะช่อง hashtags จำนวนไม่เกิน 5 รายการ รวม #นายเปียบ้านคลองขุด และสัมพันธ์กับเนื้อหา
            ออกแบบเสื้อผ้า ท่าทาง สีหน้า สถานที่ มุมกล้อง แสง และตัวอักษรให้สื่อคำคมเดียวกัน ท่าทางเป็นไปได้จริง ห้ามชี้ขมับหรือแตะหน้าผาก ให้สีหน้าตรงกับคำคม หากกล่าวว่าหัวเราะต้องเห็นการหัวเราะจริง ไม่วนสวนมะม่วง
            แนวทางหมุนเวียนจาก Kotlin: ${direction.joinToString(" / ")} เป็นแรงบันดาลใจเท่านั้น ปรับตามเนื้อหาได้ ไม่จำกัดความคิดสร้างสรรค์
            ห้ามเพิ่มโลโก้แพลตฟอร์ม ลายน้ำใช้ชื่อ นายเปีย บ้านคลองขุด เท่านั้น ไม่เปลี่ยนใบหน้า ไม่สร้างวิดีโอ
            หลีกเลี่ยงแนวคิดและองค์ประกอบล่าสุด:
            $recent
            ส่ง JSON ครบทุกช่อง: ${fields.joinToString()}
        """.trimIndent()
    }
    fun validateCreative(answer: JSONObject, previous: List<JSONObject>) {
        validate(answer,previous)
        val quote=answer.optString("quote").trim()
        require(quote.length in 5..120 && quote.any { it in '\u0E01'..'\u0E5B' }) { "คำคมต้องเป็นภาษาไทยสั้นกระชับ" }
        val visual=listOf("outfit","pose","location","camera","lighting","typography")
        require(previous.take(12).none { old -> visual.count { normalized(old.optString(it))==normalized(answer.optString(it)) } >= 4 }) { "องค์ประกอบภาพซ้ำ กรุณาสร้างใหม่" }
    }
    private val hashtagPattern=Regex("#[\\p{L}\\p{M}\\p{N}_]+")
    const val channelTag="#นายเปียบ้านคลองขุด"
    fun modeChoices(local:Boolean):List<String> = listOf(
        "Kotlin • Offline"+if(local) " ✅ กำลังใช้งาน" else "",
        "Hybrid • Kotlin + AI"+if(!local) " ✅ กำลังใช้งาน" else ""
    )
    fun engineLabel(post:JSONObject):String = when(post.optString("engine")) {
        "Kotlin" -> "สร้างด้วย Kotlin • Offline"
        "AI" -> "สร้างด้วย AI"
        "Hybrid" -> "สร้างด้วย Hybrid • Kotlin + AI"
        else -> "โหมดที่สร้าง: ไม่ทราบ (ประวัติเดิม)"
    }
    // Local planning and validation happen before and after the single creative call.
    fun generateHybrid(topic:String,size:Int,previous:List<JSONObject>,cancelled:()->Boolean,
                       generate:(String)->JSONObject):JSONObject {
        fun checkActive() { if(cancelled()) throw java.util.concurrent.CancellationException() }
        checkActive()
        require(topic.isNotBlank())
        dimensions(size)
        val seed=if(LocalSocialCaption.supports(topic)) {
            try { LocalSocialCaption.generate(topic,previous) } catch(e:IllegalStateException) { null }
        } else null
        val brief=creativeBrief(topic,size,previous)+
            "\nKotlin วางแผนก่อนเรียก AI: "+(seed?.let {
                "ตัวอย่างแนวคิดจากคลังภายใน (ห้ามคัดลอกข้อความ): "+
                listOf("quote","location","pose").joinToString(" | ") { key -> it.optString(key) }
            } ?: "สร้างแนวคิดใหม่ตามหัวข้อและประวัติ โดยไม่ใช้คำคมเดิม")+
            "\nตรวจความสัมพันธ์ของคำคม แคปชั่น สีหน้าและสถานที่ก่อนตอบ"
        checkActive()
        val answer=generate(brief)
        checkActive()
        finalizeCreative(answer,previous)
        val key:(String)->String = { value ->
            java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFC)
                .replace(Regex("[\\\\p{P}\\\\p{Z}\\\\s]+"),"").lowercase()
        }
        val quoteKey=key(answer.optString("quote"))
        require(quoteKey.isNotBlank() && previous.none { key(it.optString("quote"))==quoteKey }) { "คำคมซ้ำ กรุณาสร้างใหม่" }
        require(seed==null || key(seed.optString("quote"))!=quoteKey) { "AI คัดลอกคำคมต้นแบบ กรุณาสร้างใหม่" }
        checkActive()
        return answer.put("engine","Hybrid").put("creativeCalls",1).put("qualityValidated",true)
    }
    fun readyCaption(post: JSONObject): String {
        val raw=post.optString("caption")
        val body=hashtagPattern.replace(raw,"").trim().replace(Regex("[ \\t]+")," ")
        val content=post.optString("quote")+" "+body
        val suggested=listOf(
            "เงิน|รายจ่าย|เงินเดือน|ประหยัด|บัญชี" to "#การเงิน",
            "อาหาร|ข้าว|ขนม|กาแฟ|กิน" to "#เรื่องกิน",
            "งาน|ประชุม|สำนักงาน" to "#ชีวิตการทำงาน",
            "รัก|แฟน|คู่รัก" to "#ความรัก",
            "ชุมชน|เพื่อนบ้าน|ตลาด" to "#ชีวิตชุมชน",
            "สติ|เมตตา|ธรรมะ" to "#ข้อคิดธรรมะ",
            "พัก|เหนื่อย|กำลังใจ" to "#กำลังใจ",
            "โทรศัพท์|ออนไลน์|รหัสผ่าน" to "#สาระไอที"
        ).filter { Regex(it.first).containsMatchIn(content) }.map { it.second }
        val tags=(hashtagPattern.findAll(raw+" "+post.optString("hashtags")).map { it.value }.toList()+suggested)
            .filterNot { it.equals(channelTag,ignoreCase=true) }
            .distinctBy { java.text.Normalizer.normalize(it,java.text.Normalizer.Form.NFC).lowercase() }
            .take(4)+channelTag
        return listOf(body,tags.joinToString(" ")).filter { it.isNotBlank() }.joinToString("\n\n")
    }
    private val repeatedGesture=Regex("ชี้.{0,20}(ขมับ|ศีรษะ|หัว|หน้าผาก)|แตะ.{0,12}(ขมับ|หน้าผาก)|คิดมุ[กข]|คิดดวง")
    fun finalizeCreative(answer: JSONObject, previous: List<JSONObject>) {
        val direction=visualDirections[previous.size % visualDirections.size]
        if(repeatedGesture.containsMatchIn(answer.optString("pose"))) {
            answer.put("pose",direction[1]+" มืออยู่ห่างจากศีรษะ สีหน้าสอดคล้องกับข้อความบนภาพ")
        }
        val caption=readyCaption(answer)
        val body=hashtagPattern.replace(caption,"").trim()
        require(body.length in 5..320) { "แคปชั่นต้องกระชับ ไม่เกิน 320 ตัวอักษร" }
        answer.put("caption",body)
        answer.put("hashtags",hashtagPattern.findAll(caption).map { it.value }.joinToString(" ").ifBlank { "#นายเปียบ้านคลองขุด" })
        validateCreative(answer,previous)
    }
    fun save(directory: File, post: JSONObject) {
        validate(post,emptyList())
        dimensions(post.getInt("size"))
        require(post.getString("topic").isNotBlank())
        val id=UUID.fromString(post.getString("id")).toString()
        check(directory.isDirectory || directory.mkdirs())
        val target=File(directory,id+".json")
        val tmp=File(directory,id+".tmp")
        try { tmp.writeText(post.toString()); check(tmp.renameTo(target)) } finally { tmp.delete() }
    }
    fun read(directory: File): List<JSONObject> = directory.listFiles()?.filter { it.extension=="json" }
        ?.sortedByDescending { it.lastModified() }.orEmpty().mapNotNull {
            runCatching { JSONObject(it.readText()).also { post -> validate(post,emptyList()); dimensions(post.getInt("size")); UUID.fromString(post.getString("id")); require(post.getString("topic").isNotBlank()) } }.getOrNull()
        }
}
