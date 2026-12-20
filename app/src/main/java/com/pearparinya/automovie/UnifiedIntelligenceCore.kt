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

    enum class CommandRoute { POST, SHORT, STORY, RESEARCH }

    data class Command(val topic: String, val route: CommandRoute?)

    // Explicit intent only. Ambiguous requests remain intact for the user's choice.
    // Routing is local; the existing production engines own generation and budgets.
    fun routeCommand(raw: String): Command {
        val input = raw.trim()
        val prefixes = listOf(
            CommandRoute.RESEARCH to listOf("ค้นหาข้อมูล", "ค้นคว้าข้อมูล", "ค้นหากระแสนิยม", "ช่วยค้นหา", "ค้นคว้า", "ค้นหา"),
            CommandRoute.POST to listOf("สร้างภาพโพสต์", "สร้างโปสเตอร์", "เขียนแคปชั่น", "คิดแคปชั่น", "สร้างแคปชั่น", "เขียนคำคม", "คิดคำคม", "สร้างคำคม"),
            CommandRoute.SHORT to listOf("สร้างคลิปสั้น", "คิดคลิปสั้น", "เขียนคลิปสั้น"),
            CommandRoute.STORY to listOf("สร้างเรื่องใหม่", "สร้างภาพยนตร์", "เขียนบทละคร", "สร้างละคร", "สร้างเรื่องเล่า", "เขียนเรื่อง", "สร้างเรื่อง")
        )
        val match = prefixes.firstNotNullOfOrNull { (route, labels) ->
            labels.firstOrNull { input.startsWith(it) }?.let { route to it }
        } ?: return Command(input, null)
        val rest = input.removePrefix(match.second).trim().trimStart(':', '：').trim()
        val topic = rest.removePrefix("เกี่ยวกับ").trim()
        // Mixed research/creative commands need an explicit choice; don't silently
        // discard a requested deliverable or manufacture facts.
        val mixed = prefixes.any { (route, labels) ->
            route != match.first && labels.any { topic.contains(it) }
        }
        return Command(topic.ifBlank { "" }, if(mixed) null else match.first)
    }

    fun imageDirection(): String = STILL_FRAME

    fun flowDirection(): String =
        "$FIRST_FRAME One continuous $FLOW_SECONDS-second vertical $FLOW_ASPECT shot."

    fun formatIssues(aspect: String, duration: Int): List<String> = buildList {
        if (aspect != FLOW_ASPECT) add("คำสั่งวิดีโอต้องเป็นแนวตั้ง 9:16")
        if (duration != FLOW_SECONDS) add("คำสั่งวิดีโอต้องมีความยาว 8 วินาที")
    }
}
