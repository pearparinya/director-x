package com.pearparinya.automovie

/**
 * Pure decision layer for production continuation. Artifact validation belongs to
 * callers; saved UI flags and resume cursors must never be treated as proof.
 */
internal object ProductionPipelinePlanner {
    enum class Stage { STORY, FLOW, IMAGE, VIDEO, FINAL_OUTPUT, DONE }
    data class Decision(val stage: Stage, val episode: Int = 0, val scene: Int = 0)

    data class Episode(
        val number: Int,
        val sceneIds: List<Int>,
        val flowVerified: Boolean,
        val imageIdsVerified: Set<Int>,
        val videoIdsVerified: Set<Int> = emptySet(),
        val finalOutputVerified: Boolean = false
    )

    fun hybridFlowVerified(expected: List<Int>, records: List<Pair<Int, Boolean>>): Boolean =
        expected.isNotEmpty() && expected.all { it > 0 } &&
            expected.distinct().size == expected.size &&
            records.size == expected.size &&
            records.map { it.first }.toSet() == expected.toSet() &&
            records.all { it.second }

    /** Count complete episodes from the declared story, never from discovered files. */
    fun homeFlowReadyCount(expected: List<Pair<Int, List<Int>>>, verified: (Int, List<Int>) -> Boolean): Int {
        val duplicateEpisodes = expected.groupingBy { it.first }.eachCount()
        return expected.count { (number, ids) ->
            number > 0 && duplicateEpisodes[number] == 1 &&
                ids.isNotEmpty() && ids.all { it > 0 } && ids.distinct().size == ids.size &&
                verified(number, ids)
        }
    }

    enum class FlowRecovery { INVALID, REUSE, GENERATE, NEED_PROVIDER }

    fun flowRecovery(total: Int, valid: Int, pending: Int, providerAvailable: () -> Boolean): FlowRecovery {
        if (total <= 0 || valid != total || pending !in 0..valid) return FlowRecovery.INVALID
        if (pending == 0) return FlowRecovery.REUSE
        return if (providerAvailable()) FlowRecovery.GENERATE else FlowRecovery.NEED_PROVIDER
    }

    fun next(
        storyValid: Boolean,
        episodes: List<Episode>,
        finalOutputVerified: Boolean = false
    ): Decision {
        if (!storyValid || episodes.isEmpty() || episodes.any {
                it.number <= 0 || it.sceneIds.isEmpty() ||
                    it.sceneIds.any { id -> id <= 0 } ||
                    it.sceneIds.distinct().size != it.sceneIds.size
            } || episodes.map { it.number }.distinct().size != episodes.size
        ) return Decision(Stage.STORY)
        episodes.firstOrNull { !it.flowVerified }?.let {
            return Decision(Stage.FLOW, it.number)
        }
        for (ep in episodes) {
            ep.sceneIds.firstOrNull { it !in ep.imageIdsVerified }?.let {
                return Decision(Stage.IMAGE, ep.number, it)
            }
        }
        for (ep in episodes) {
            ep.sceneIds.firstOrNull { it !in ep.videoIdsVerified }?.let {
                return Decision(Stage.VIDEO, ep.number, it)
            }
        }
        if (finalOutputVerified) return Decision(Stage.DONE)
        episodes.firstOrNull { !it.finalOutputVerified }?.let {
            return Decision(Stage.FINAL_OUTPUT, it.number)
        }
        return Decision(Stage.DONE)
    }
}

/** Shared by manual and automatic completion of a single production batch. */
internal class ProductionContinuationGate {
    private val consumed = java.util.concurrent.atomic.AtomicBoolean(false)
    fun runOnce(action: () -> Unit): Boolean {
        if (!consumed.compareAndSet(false, true)) return false
        action()
        return true
    }
}

/** An API batch is valid only for the original project, story instance and source snapshot. */
internal class ProductionBatchContext(
    private val folder: java.io.File,
    private val story: Any?,
    private val snapshot: String?
) {
    fun isCurrent(activeFolder: java.io.File, activeStory: Any?, activeSnapshot: String?, activityAlive: Boolean): Boolean =
        activityAlive && folder == activeFolder && story === activeStory && snapshot == activeSnapshot
}
