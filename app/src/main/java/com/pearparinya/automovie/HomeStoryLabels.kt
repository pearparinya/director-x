package com.pearparinya.automovie

internal object HomeStoryLabels {
    fun channel(value: String): String = "ชื่อช่อง : ${value.trim().ifBlank { "ยังไม่ระบุชื่อช่อง" }}"

    fun rows(context: android.content.Context, category: String, title: String): List<android.widget.TextView> {
        val dp = { n: Int -> (n * context.resources.displayMetrics.density + 0.5f).toInt() }
        return listOf(
            android.widget.TextView(context).apply {
                text = "หมวดหมู่ : ${DisplayText.category(category).ifBlank { "ยังไม่ระบุหมวดหมู่" }}"
                textSize = 14f
                setTextColor(android.graphics.Color.rgb(59,214,246))
                setSingleLine(false)
                setPadding(0,dp(4),0,0)
            },
            android.widget.TextView(context).apply {
                text = "ชื่อเรื่อง : $title"
                textSize = 20f
                setTextColor(android.graphics.Color.WHITE)
                setTypeface(null,android.graphics.Typeface.BOLD)
                setSingleLine(false)
                setPadding(0,dp(4),0,dp(2))
            }
        )
    }

    fun category(savedCategory: String, situation: String, rawTitle: String): String {
        val topic = situation.trim()
        val stored = rawTitle.trim()
        return if (topic.isNotEmpty() && stored.startsWith("${topic.take(60)} • ")) topic.take(60)
        else DisplayText.category(savedCategory)
    }

    fun title(category: String, rawTitle: String): String {
        val stored = rawTitle.trim()
        val prefix = category.trim()
        val marker = "$prefix • "
        return if (prefix.isNotEmpty() && stored.startsWith(marker)) {
            stored.removePrefix(marker).trim().ifBlank { stored }
        } else stored.ifBlank { "ยังไม่มีเรื่องที่เปิด" }
    }
}
