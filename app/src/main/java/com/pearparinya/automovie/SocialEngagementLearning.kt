package com.pearparinya.automovie

import org.json.JSONObject
import java.util.Locale

/** Only user-recorded observations; no fabricated reach, revenue or platform predictions. */
internal object SocialEngagementLearning {
    fun extend(post:JSONObject,views:Long?,followers:Long?,revenueBaht:Double?,publishedAt:String?):JSONObject {
        require(views==null || views>=0)
        require(followers==null || followers>=0)
        require(revenueBaht==null || revenueBaht.isFinite() && revenueBaht>=0)
        val e=post.getJSONObject("engagement")
        listOf("views" to views,"followers" to followers,"revenueBaht" to revenueBaht,"publishedAt" to publishedAt?.trim()?.takeIf { it.isNotBlank() }).forEach { (k,v) ->
            if(v==null) e.remove(k) else e.put(k,v)
        }
        return post
    }
    data class Summary(val count:Int,val reach:Double,val shares:Double,val likes:Double,val views:Double?,val revenue:Double?) {
        val shareRate:Double? get()=if(reach>0) shares/reach else null
        val likeRate:Double? get()=if(reach>0) likes/reach else null
    }
    fun summary(posts:List<JSONObject>):Summary {
        val rows=IntelligenceAdaptiveLearning.latestPosts(posts).filter(IntelligenceAdaptiveLearning::validMeasurement).mapNotNull { it.optJSONObject("engagement") }
        fun optional(key:String):Double?=rows.map { it.optDouble(key,Double.NaN) }.filter { it.isFinite() && it>=0 }.takeIf { it.isNotEmpty() }?.sum()
        return Summary(rows.size,rows.sumOf { it.optLong("reach").toDouble() },rows.sumOf { it.optLong("shares").toDouble() },rows.sumOf { it.optLong("likes").toDouble() },optional("views"),optional("revenueBaht"))
    }
    fun guidance(posts:List<JSONObject>,topic:String):String {
        val measured=IntelligenceAdaptiveLearning.measuredPosts(posts,topic)
        if(measured.size<3) return IntelligenceAdaptiveLearning.insufficient()
        val themes=measured.groupBy { it.optString("creativeTheme") }.filterKeys { it.isNotBlank() }.mapValues { summary(it.value) }
            .filterValues { IntelligenceAdaptiveLearning.eligibleTheme(it.count,it.reach) }.entries.sortedWith(compareByDescending<Map.Entry<String,Summary>> { it.value.shareRate ?: 0.0 }.thenBy { it.key }).take(3)
        if(themes.isEmpty()) return IntelligenceAdaptiveLearning.insufficient()
        return "\nข้อมูลกรอกเองจากโพสต์จริง (ไม่ใช่เหตุและผล): "+themes.joinToString { (theme,s) -> theme.take(60)+" "+s.count+" โพสต์ อัตราแชร์ "+String.format(Locale.ROOT,"%.2f%%",(s.shareRate ?: 0.0)*100) }+" ใช้เป็นแรงบันดาลใจเท่านั้น ห้ามคัดลอกข้อความหรืออ้างผลลัพธ์ในอนาคต"
    }
    fun report(posts:List<JSONObject>):String {
        val s=summary(posts)
        fun rate(v:Double?)=v?.let { String.format(Locale.ROOT,"%.2f%%",it*100) } ?: "ไม่มีข้อมูล"
        return "ข้อมูลกรอกเอง "+s.count+" โพสต์\nอัตราแชร์ "+rate(s.shareRate)+" • อัตราไลก์ "+rate(s.likeRate)+"\nยอดวิว "+(s.views?.toLong()?.toString() ?: "ไม่มีข้อมูล")+"\nรายได้ที่บันทึก (บาท) "+(s.revenue?.toString() ?: "ไม่มีข้อมูล")+"\nแยกตามโมเดล (ไม่ใช่การทดสอบควบคุม)\n"+IntelligenceAdaptiveLearning.latestPosts(posts).filter { it.has("writerModel") && IntelligenceAdaptiveLearning.validMeasurement(it) }.groupBy { it.optString("writerProvider")+"/"+it.optString("writerModel") }.map { (model,rows) ->
            val m=summary(rows); model+" • "+m.count+" โพสต์ • แชร์ "+rate(m.shareRate)
        }.joinToString("\n")
    }
}
