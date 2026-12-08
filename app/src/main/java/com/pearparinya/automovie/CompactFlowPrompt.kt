package com.pearparinya.automovie

/** Human-readable Flow prompts based only on the validated scene, not a Flow API schema. */
internal object CompactFlowPrompt {
    private fun line(v: String): String = v.trim().takeUnless { it.isBlank() || it.equals("none",true) || it=="ไม่มี" || it=="ไม่มีเสียงบรรยาย" }.orEmpty()
    fun build(s: FlowSceneSpec, camera: String, silent: Boolean): String {
        require(FlowScenePrompt.issues(s).isEmpty()) { "กรุณาตรวจแก้ข้อมูลซีนก่อนคัดลอก" }
        val action=s.action.trim().ifBlank { "The scene remains still." }
        val dialogue=ThaiSpeechPacing.format(line(s.dialogue))
        val narration=ThaiSpeechPacing.format(line(s.narration))
        val offscreen=s.offscreen.any { UnifiedIntelligenceCore.characterKey(it)==UnifiedIntelligenceCore.characterKey(s.speaker) }
        val voices=when {
            silent -> "No speech, narration, music or sound effects. Keep visible mouths closed."
            s.turns.isNotEmpty() -> s.turns.mapIndexed { index, turn ->
                val text = ThaiSpeechPacing.format(line(turn.text))
                val absent = s.offscreen.any { UnifiedIntelligenceCore.characterKey(it) == UnifiedIntelligenceCore.characterKey(turn.speaker) }
                val direction = if (absent) "Off-screen character ${turn.speaker} speaks; all visible mouths remain closed."
                    else "Only ${turn.speaker} speaks; other visible characters remain silent."
                "Turn ${index+1}: $direction Exact Thai dialogue: \"$text\""
            }.joinToString("\n") + "\nSpeak each turn exactly once in order; no overlap or extra voices."
            narration.isNotEmpty() -> "Visible characters remain silent with mouths closed. An adult male narrator speaks off-screen in Thai: \"$narration\""
            dialogue.isNotEmpty() && offscreen -> "Visible characters remain silent with mouths closed. Off-screen character ${s.speaker} speaks in Thai: \"$dialogue\""
            dialogue.isNotEmpty() -> "Only ${s.speaker} speaks in Thai with natural lip movement: \"$dialogue\" Other visible characters remain silent."
            else -> "Visible characters remain silent with mouths closed. No speech or narration."
        }
        return listOf(
            UnifiedIntelligenceCore.flowDirection(),
            action,
            "Preserve the people, faces, hair, body proportions, positions, clothes, shoes, props and location from the first frame. Keep objects and hands in contact naturally.",
            ScenePropContinuity.video,
            IntelligenceVisualContract.VIDEO,
            CinematicScenePreflight.promptDirection(s.cinematicProps),
            if(s.storyTime!=SceneMoment.unknown) "Story time: "+s.storyTime+". Preserve first-frame lighting." else "",
            ReadingPropPolicy.forScene(s.action,s.startState,s.endState),
            "Camera: ${camera.trim()}",
            voices,
            if (!silent && (dialogue.isNotEmpty() || narration.isNotEmpty() || s.turns.isNotEmpty())) ThaiSpeechPacing.direction else "",
            "No subtitles or on-screen text."
        ).filter { it.isNotBlank() }.joinToString("\n\n")
    }
    fun voiceText(s: FlowSceneSpec): String {
        val dialogue=ThaiSpeechPacing.format(line(s.dialogue)); val narration=ThaiSpeechPacing.format(line(s.narration))
        if(s.turns.isNotEmpty()) return s.turns.joinToString("\n") { "${it.speaker}: ${ThaiSpeechPacing.format(line(it.text))}" }
        return when {
            dialogue.isNotEmpty() -> "${s.speaker}: $dialogue"
            narration.isNotEmpty() -> "ผู้บรรยาย: $narration"
            else -> "ซีนนี้ไม่มีบทพูดหรือคำบรรยายที่ระบุ"
        }
    }
}
