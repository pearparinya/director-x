package com.pearparinya.automovie

internal class StoryWorkflowState {
    enum class Step { STORY, CAST, CREATE }
    var submitting = false
        private set
    fun step(storyReady: Boolean, castReady: Boolean): Step =
        if (!storyReady) Step.STORY else if (!castReady) Step.CAST else Step.CREATE
    fun begin(storyReady: Boolean, castReady: Boolean, busy: Boolean): Boolean {
        if (busy || submitting || step(storyReady, castReady) != Step.CREATE) return false
        submitting = true
        return true
    }
    // Restored selections must be revalidated against the current story and MASTER library.
    fun canResume(storyReady: Boolean, castReady: Boolean, equipmentReady: Boolean, busy: Boolean): Boolean =
        !busy && !submitting && equipmentReady && step(storyReady, castReady) == Step.CREATE

    fun canSkipRestored(confirmed: Boolean, sameInputs: Boolean, actorsMatch: Boolean, rolesComplete: Boolean, equipmentReady: Boolean): Boolean =
        confirmed && sameInputs && actorsMatch && rolesComplete && equipmentReady && !submitting

    fun retry() { submitting = false }
}
