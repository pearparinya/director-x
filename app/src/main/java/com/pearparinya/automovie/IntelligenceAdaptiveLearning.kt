package com.pearparinya.automovie

import org.json.JSONObject

/** Evidence-based editorial advice only; never changes model weights or predicts engagement. */
internal object IntelligenceAdaptiveLearning {
    fun measuredPosts(posts: List<JSONObject>, topic: String): List<JSONObject> {
        val seen = mutableSetOf<String>()
        return posts.filter { post ->
            val e = post.optJSONObject("engagement")
            val id = post.optString("id")
            val reach = e?.optLong("reach",-1) ?: -1
            val shares = e?.optLong("shares",-1) ?: -1
            val likes = e?.optLong("likes",-1) ?: -1
            post.optString("topic") == topic && e?.optString("source") == "manual" &&
                reach > 0 && shares >= 0 && likes >= 0 &&
                (id.isBlank() || seen.add(id))
        }
    }
    fun eligibleTheme(count: Int, reach: Double): Boolean = count >= 2 && reach.isFinite() && reach >= 100
    fun insufficient(): String = "\nยังมีข้อมูลผลตอบรับจริงไม่พอ ห้ามสมมติยอดวิวหรือรายได้"
}
