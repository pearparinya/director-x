package com.pearparinya.automovie

/** One temporal contract for still images, video prompts and creative planning. */
internal object IntelligenceVisualContract {
    const val IMAGE = "FIRST FRAME PRIORITY: Depict only the specified start state before motion begins. The action and end state are continuity targets, not a completed event to render. Do not add people or props absent from the specified first frame."
    const val VIDEO = "FIRST FRAME PRIORITY: Preserve the reviewed attached image as the starting state; animate only the specified action towards its end state. Do not replay completed actions, add people, or replace identities or wardrobe."
    const val PLANNING = "Keep the first-frame image before the action; make the motion feasible within eight seconds."
    fun shortFlowDirection(): String =
        "Use the attached first frame as the starting point. One continuous ${UnifiedIntelligenceCore.FLOW_SECONDS}-second vertical ${UnifiedIntelligenceCore.FLOW_ASPECT} shot"
}
