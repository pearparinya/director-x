package com.pearparinya.automovie

internal object HomeStoryLabels {
    fun category(savedCategory: String, situation: String, rawTitle: String): String {
        val topic = situation.trim()
        val stored = rawTitle.trim()
        return if (topic.isNotEmpty() && stored.startsWith("${topic.take(60)} • ")) topic.take(60)
        else savedCategory.trim()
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
