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
            เริ่มจากแนวคิดเดียวที่คนไทยเข้าใจทันที แล้วคิดคำคมสั้น กระชับ มีความหมายหรือมุกหักมุมตรงหมวด ไม่แปลตรงตัว ไม่ใช้คำเปรียบเทียบไร้ความหมาย
            ตรวจทานภาษาไทยและความสมเหตุสมผลก่อนตอบ คำคมไม่เกิน 120 ตัวอักษร แคปชั่นขยายความอย่างเป็นธรรมชาติ แฮชแท็กตรงเรื่อง
            ออกแบบเสื้อผ้า ท่าทาง สีหน้า สถานที่ มุมกล้อง แสง และตัวอักษรให้สื่อคำคมเดียวกัน ท่าทางเป็นไปได้จริง ไม่ชี้ขมับหรือยิ้มกว้างทุกครั้ง ไม่วนสวนมะม่วง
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
