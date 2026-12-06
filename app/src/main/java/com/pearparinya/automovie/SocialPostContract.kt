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
