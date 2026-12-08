package com.pearparinya.automovie

import org.json.JSONObject

/** Evidence-based editorial advice only; never changes model weights or predicts engagement. */
internal object IntelligenceAdaptiveLearning {
    /** Prefer the most recently recorded feedback for each stable post identity.
     * An invalid latest revision is excluded, never replaced with stale metrics.
     */
    fun latestPosts(posts: List<JSONObject>): List<JSONObject> {
        val latest = linkedMapOf<String,JSONObject>()
        val legacy = mutableListOf<JSONObject>()
        for(post in posts) {
            val id=post.optString("id").trim()
            if(id.isBlank()) { legacy.add(post); continue }
            val previous=latest[id]
            val time=post.optJSONObject("engagement")?.optLong("recordedAt",0) ?: 0
            val priorTime=previous?.optJSONObject("engagement")?.optLong("recordedAt",0) ?: 0
            if(previous==null || time>priorTime) latest[id]=post
        }
        return latest.values.toList()+legacy
    }
    fun validMeasurement(post: JSONObject): Boolean {
        val e=post.optJSONObject("engagement") ?: return false
        val reach=e.optLong("reach",-1)
        val shares=e.optLong("shares",-1)
        val likes=e.optLong("likes",-1)
        return e.optString("source")=="manual" && reach>=0 && shares>=0 && likes>=0 &&
            (reach>0 || (shares==0L && likes==0L))
    }
    fun measuredPosts(posts: List<JSONObject>, topic: String): List<JSONObject> =
        latestPosts(posts).filter { it.optString("topic")==topic && validMeasurement(it) &&
            it.optJSONObject("engagement")!!.optLong("reach")>0 }
    fun eligibleTheme(count: Int, reach: Double): Boolean = count >= 2 && reach.isFinite() && reach >= 100
    fun insufficient(): String = "\nยังมีข้อมูลผลตอบรับจริงไม่พอ ห้ามสมมติยอดวิวหรือรายได้"
}
