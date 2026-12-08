package com.pearparinya.automovie

import org.json.JSONObject

/** Distinguishes structural validation, advisory observations and human approval. */
internal object IntelligenceQualityBrain {
    enum class Status { BLOCKED, NEEDS_REVIEW, STRUCTURE_VALID, HUMAN_APPROVED }
    data class Report(val status: Status, val blockers: List<String>, val warnings: List<String>)
    fun assess(blockers: List<String>, warnings: List<String>, approvalRequired: Boolean = false,
               currentHumanApproval: Boolean = false): Report {
        val errors = blockers.filter { it.isNotBlank() }.distinct()
        val notes = warnings.filter { it.isNotBlank() }.distinct()
        val status = when {
            errors.isNotEmpty() -> Status.BLOCKED
            approvalRequired && !currentHumanApproval -> Status.NEEDS_REVIEW
            notes.isNotEmpty() -> Status.NEEDS_REVIEW
            approvalRequired && currentHumanApproval -> Status.HUMAN_APPROVED
            else -> Status.STRUCTURE_VALID
        }
        return Report(status,errors,notes)
    }
    fun story(story: JSONObject, episodes: Int, scenes: Int): Report =
        assess(WholeStoryQualityGate.issues(story,episodes,scenes),WholeStoryQualityGate.warnings(story))
    fun currentApproval(expected: String, actual: String?): Boolean =
        actual != null && expected.isNotBlank() && expected == actual
    fun visionResult(imageUnchanged: Boolean, observation: () -> AccessoryVisionReview.Result): AccessoryVisionReview.Result =
        if (!imageUnchanged) AccessoryVisionReview.Result(AccessoryVisionReview.Decision.REVIEW,"Scene image changed during Vision review")
        else observation()
}
