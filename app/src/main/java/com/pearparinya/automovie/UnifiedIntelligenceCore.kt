package com.pearparinya.automovie

/** Shared deterministic foundation for visual intelligence. No network, storage or new AI calls. */
internal object UnifiedIntelligenceCore {
    const val FLOW_ASPECT = "9:16"
    const val FLOW_SECONDS = 8
    const val FIRST_FRAME = "Use the attached image as the first frame."
    const val STILL_FRAME = "Freeze one meaningful expressive instant, not a sequence or collage."

    fun characterKey(name: String): String = StoryIdentity.keyFor(name.trim()) ?: name.trim()

    fun retrieveContext(project: String, query: String, entries: List<IntelligenceMemory.Entry>, limit: Int = 6, maxChars: Int = 4000) =
        IntelligenceMemory.retrieve(project, query, entries, limit, maxChars)

    fun imageDirection(): String = STILL_FRAME

    fun flowDirection(): String =
        "$FIRST_FRAME One continuous $FLOW_SECONDS-second vertical $FLOW_ASPECT shot."

    fun formatIssues(aspect: String, duration: Int): List<String> = buildList {
        if (aspect != FLOW_ASPECT) add("คำสั่งวิดีโอต้องเป็นแนวตั้ง 9:16")
        if (duration != FLOW_SECONDS) add("คำสั่งวิดีโอต้องมีความยาว 8 วินาที")
    }
}
