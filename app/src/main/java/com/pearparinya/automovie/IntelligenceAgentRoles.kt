package com.pearparinya.automovie

/** Logical responsibilities combined in existing calls, not twenty independent agents. */
internal object IntelligenceAgentRoles {
    enum class Role(val direction: String) {
        MASTER_DIRECTOR("Honor the user's intent and all explicit locks."),
        PLANNING("Plan one achievable beat per shot with cause and consequence."),
        STORY_WRITER("Advance established events without inventing conflicting canon."),
        SCRIPT_WRITER("Keep action, start and end states consistent."),
        DIALOGUE("Use exact assigned Thai speech in order; do not repeat or overlap."),
        CHARACTER("Bind each named character to the correct registered MASTER."),
        COSTUME("Use the approved wardrobe for the scene and continuity group."),
        CINEMATOGRAPHY("Choose motivated framing, lighting and camera motion."),
        IMAGE_PROMPT("Describe only the initial visible state, not the completed action."),
        FLOW_PROMPT("Animate from the same initial state within eight seconds."),
        POSTER("Use the approved story and cast for the cover composition."),
        SOCIAL_CONTENT("Create original natural Thai copy suited to the requested topic."),
        PRODUCT_CONTENT("Use only supplied product facts; do not invent claims."),
        CONTINUITY("Respect established timeline, relationships and prop state."),
        QUALITY_REVIEWER("Identify missing, contradictory or uncertain evidence."),
        EDITOR("Correct only identified defects without altering approved facts."),
        RECOVERY("Repair only requested fields; preserve the accepted work."),
        MODEL_SELECTION("Respect configured provider, model and capability constraints."),
        LEARNING("Treat recorded feedback as advisory evidence, not a prediction."),
        SYSTEM_SUPERVISOR("Respect request budgets, user locks and recovery boundaries.")
    }

    fun story(recovery: Boolean): List<Role> = if(recovery)
        listOf(Role.MASTER_DIRECTOR,Role.RECOVERY,Role.EDITOR,Role.CONTINUITY)
    else listOf(Role.MASTER_DIRECTOR,Role.PLANNING,Role.STORY_WRITER,Role.SCRIPT_WRITER,
        Role.DIALOGUE,Role.CHARACTER,Role.COSTUME,Role.CINEMATOGRAPHY,
        Role.IMAGE_PROMPT,Role.FLOW_PROMPT,Role.CONTINUITY,Role.QUALITY_REVIEWER)

    fun social(review: Boolean): List<Role> = if(review)
        listOf(Role.QUALITY_REVIEWER,Role.SOCIAL_CONTENT,Role.PRODUCT_CONTENT)
    else listOf(Role.MASTER_DIRECTOR,Role.SOCIAL_CONTENT,Role.PRODUCT_CONTENT,Role.LEARNING)

    /** Prefer a matching legacy checkpoint rather than invalidate accepted work after an upgrade. */
    fun socialPrompt(base: String, review: Boolean, hasLegacy: (String)->Boolean): String =
        if(hasLegacy(base)) base else base+"\n"+guidance(social(review))

    fun guidance(roles: List<Role>): String = roles.distinct().joinToString(" ") { it.direction }
}
