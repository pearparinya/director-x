package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class ProductionPipelinePlannerTest {
    private val p = ProductionPipelinePlanner
    private fun episode(
        flow: Boolean = true,
        images: Set<Int> = setOf(1, 2),
        videos: Set<Int> = emptySet()
    ) = ProductionPipelinePlanner.Episode(1, listOf(1, 2), flow, images, videos)

    @Test fun invalidStoryCannotAdvance() {
        assertEquals(ProductionPipelinePlanner.Stage.STORY,
            p.next(false, listOf(episode())).stage)
    }

    @Test fun missingFlowTakesPriorityOverImages() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.FLOW, 1),
            p.next(true, listOf(episode(flow = false, images = emptySet()))))
    }

    @Test fun missingImageResumesAtFirstUnverifiedScene() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 1, 2),
            p.next(true, listOf(episode(images = setOf(1)))))
    }

    @Test fun imagesDoNotProveVideosExist() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.VIDEO, 1, 1),
            p.next(true, listOf(episode())))
    }

    @Test fun finalOutputRequiresSeparateVerification() {
        val all = listOf(episode(videos = setOf(1, 2)))
        assertEquals(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, p.next(true, all).stage)
        assertEquals(ProductionPipelinePlanner.Stage.DONE,
            p.next(true, all, finalOutputVerified = true).stage)
    }

    @Test fun invalidOrDuplicateSceneIdsBlockProduction() {
        val invalid = ProductionPipelinePlanner.Episode(1, listOf(1, 1), true, setOf(1))
        assertEquals(ProductionPipelinePlanner.Stage.STORY, p.next(true, listOf(invalid)).stage)
    }

    @Test fun resumedCursorDoesNotOverrideActualArtifacts() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 1, 1),
            p.next(true, listOf(episode(images = emptySet()))))
    }
    @Test fun missingVideoInSecondEpisodeResumesExactScene() {
        val first = episode(videos = setOf(1, 2))
        val second = ProductionPipelinePlanner.Episode(
            2, listOf(1, 2), true, setOf(1, 2), setOf(1)
        )
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.VIDEO, 2, 2),
            p.next(true, listOf(first, second)))
    }

    @Test fun finalOutputFlagCannotBypassMissingVideo() {
        assertEquals(ProductionPipelinePlanner.Stage.VIDEO,
            p.next(true, listOf(episode()), finalOutputVerified = true).stage)
    }

    @Test fun duplicateEpisodeIdsBlockProduction() {
        assertEquals(ProductionPipelinePlanner.Stage.STORY,
            p.next(true, listOf(episode(), episode())).stage)
    }

    @Test fun missingImageCannotBeBypassedByCompletedVideo() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 1, 2),
            p.next(true, listOf(episode(images = setOf(1), videos = setOf(1, 2)))))
    }

    @Test fun completeVideosWithoutFinalOutputNeverMarkDone() {
        val all = listOf(episode(videos = setOf(1, 2)))
        assertEquals(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, p.next(true, all).stage)
    }

    @Test fun emptyEpisodesCannotAdvance() {
        assertEquals(ProductionPipelinePlanner.Stage.STORY, p.next(true, emptyList()).stage)
    }

    @Test fun missingVideoAfterVerifiedFirstSceneResumesSecondScene() {
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.VIDEO, 1, 2),
            p.next(true, listOf(episode(videos = setOf(1)))))
    }

    @Test fun completedEpisodeDoesNotSkipIncompleteSecondEpisode() {
        val first = episode(videos = setOf(1, 2))
        val second = ProductionPipelinePlanner.Episode(2, listOf(1, 2), false, emptySet())
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.FLOW, 2),
            p.next(true, listOf(first, second), finalOutputVerified = true))
    }

    @Test fun invalidSceneNumberBlocksDoneEvenWithFinalOutputFlag() {
        val invalid = ProductionPipelinePlanner.Episode(1, listOf(0, 2), true, setOf(2), setOf(2))
        assertEquals(ProductionPipelinePlanner.Stage.STORY,
            p.next(true, listOf(invalid), finalOutputVerified = true).stage)
    }

    @Test fun firstMissingFinalOutputTargetsCorrectEpisode() {
        val first = ProductionPipelinePlanner.Episode(1, listOf(1), true, setOf(1), setOf(1), true)
        val second = ProductionPipelinePlanner.Episode(2, listOf(1), true, setOf(1), setOf(1), false)
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, 2),
            p.next(true, listOf(first, second)))
    }

    @Test fun allVerifiedEpisodeOutputsAllowDone() {
        val first = ProductionPipelinePlanner.Episode(1, listOf(1), true, setOf(1), setOf(1), true)
        val second = ProductionPipelinePlanner.Episode(2, listOf(1), true, setOf(1), setOf(1), true)
        assertEquals(ProductionPipelinePlanner.Stage.DONE, p.next(true, listOf(first, second)).stage)
    }

    @Test fun missingFirstEpisodeOutputDoesNotSkipToSecond() {
        val first = ProductionPipelinePlanner.Episode(1, listOf(1), true, setOf(1), setOf(1), false)
        val second = ProductionPipelinePlanner.Episode(2, listOf(1), true, setOf(1), setOf(1), true)
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, 1),
            p.next(true, listOf(first, second)))
    }

    @Test fun invalidLaterEpisodeBlocksEarlierMissingFlow() {
        val first = episode(flow = false)
        val later = ProductionPipelinePlanner.Episode(2, listOf(1, 1), true, setOf(1))
        assertEquals(ProductionPipelinePlanner.Stage.STORY, p.next(true, listOf(first, later)).stage)
    }

    @Test fun continuationReevaluatesEveryArtifactAfterFlowPreparation() {
        val pending = episode(flow = false, images = setOf(1))
        assertEquals(ProductionPipelinePlanner.Stage.FLOW, p.next(true, listOf(pending)).stage)
        val flowReady = pending.copy(flowVerified = true)
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 1, 2), p.next(true, listOf(flowReady)))
        val imagesReady = flowReady.copy(imageIdsVerified = setOf(1, 2))
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.VIDEO, 1, 1), p.next(true, listOf(imagesReady)))
        val videosReady = imagesReady.copy(videoIdsVerified = setOf(1, 2))
        assertEquals(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, p.next(true, listOf(videosReady)).stage)
        assertEquals(ProductionPipelinePlanner.Stage.DONE, p.next(true, listOf(videosReady.copy(finalOutputVerified = true))).stage)
    }

    @Test fun resumedHybridSelectsExactPendingSceneAcrossEpisodes() {
        val first = ProductionPipelinePlanner.Episode(1, listOf(1, 2), true, setOf(1, 2), setOf(1, 2), true)
        val second = ProductionPipelinePlanner.Episode(2, listOf(1, 2, 3), true, setOf(1, 3), setOf(1))
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 2, 2),
            p.next(true, listOf(first, second)))
        val imported = second.copy(imageIdsVerified = setOf(1, 2, 3))
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.VIDEO, 2, 2),
            p.next(true, listOf(first, imported)))
        val clips = imported.copy(videoIdsVerified = setOf(1, 2, 3))
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.FINAL_OUTPUT, 2),
            p.next(true, listOf(first, clips)))
        assertEquals(ProductionPipelinePlanner.Stage.DONE,
            p.next(true, listOf(first, clips.copy(finalOutputVerified = true))).stage)
        assertEquals(ProductionPipelinePlanner.Decision(ProductionPipelinePlanner.Stage.IMAGE, 2, 2),
            p.next(true, listOf(first, clips.copy(imageIdsVerified = setOf(1, 3), finalOutputVerified = true))))
    }

    @Test fun automaticAndManualCompletionShareOneContinuation() {
        val gate = ProductionContinuationGate()
        var opened = 0
        assertEquals(true, gate.runOnce { opened++ })
        assertEquals(false, gate.runOnce { opened++ })
        assertEquals(1, opened)
        assertEquals(true, ProductionContinuationGate().runOnce { opened++ })
        assertEquals(2, opened)
    }

    @Test fun simultaneousCompletionSignalsOpenExactlyOnce() {
        val gate = ProductionContinuationGate()
        val opened = java.util.concurrent.atomic.AtomicInteger()
        val ready = java.util.concurrent.CountDownLatch(2)
        val start = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val attempts = (1..2).map {
                pool.submit<Boolean> {
                    ready.countDown()
                    check(start.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    gate.runOnce { opened.incrementAndGet() }
                }
            }
            check(ready.await(5, java.util.concurrent.TimeUnit.SECONDS))
            start.countDown()
            assertEquals(1, attempts.count { it.get(5, java.util.concurrent.TimeUnit.SECONDS) })
            assertEquals(1, opened.get())
        } finally {
            start.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun apiBatchRejectsProjectSwitchAndReopenedStory() {
        val folder = java.io.File("project-a")
        val story = Any()
        val context = ProductionBatchContext(folder, story, "original")
        assertEquals(true, context.isCurrent(folder, story, "original", true))
        assertEquals(false, context.isCurrent(java.io.File("project-b"), story, "original", true))
        assertEquals(false, context.isCurrent(folder, Any(), "original", true))
        assertEquals(false, context.isCurrent(folder, story, "edited", true))
        assertEquals(false, context.isCurrent(folder, story, "original", false))
    }

    @Test fun hybridFlowRequiresExactVerifiedSceneSet() {
        assertEquals(true, p.hybridFlowVerified(listOf(1, 2), listOf(2 to true, 1 to true)))
        assertEquals(false, p.hybridFlowVerified(listOf(1, 2), listOf(1 to true, 3 to true)))
        assertEquals(false, p.hybridFlowVerified(listOf(1, 2), listOf(1 to true, 1 to true)))
        assertEquals(false, p.hybridFlowVerified(listOf(1, 2), listOf(1 to true, 2 to false)))
        assertEquals(false, p.hybridFlowVerified(listOf(1, 2), listOf(1 to true)))
        assertEquals(false, p.hybridFlowVerified(emptyList(), emptyList()))
    }

    @Test fun completeFlowRecoveryDoesNotEvenReadProviderConfiguration() {
        assertEquals(ProductionPipelinePlanner.FlowRecovery.REUSE,
            p.flowRecovery(3, 3, 0) { error("provider must not be queried") })
    }

    @Test fun incompleteFlowRecoveryRequiresProviderAndRejectsInvalidScenes() {
        assertEquals(ProductionPipelinePlanner.FlowRecovery.NEED_PROVIDER, p.flowRecovery(3, 3, 1) { false })
        assertEquals(ProductionPipelinePlanner.FlowRecovery.GENERATE, p.flowRecovery(3, 3, 1) { true })
        assertEquals(ProductionPipelinePlanner.FlowRecovery.INVALID, p.flowRecovery(3, 2, 1) { error("invalid") })
        assertEquals(ProductionPipelinePlanner.FlowRecovery.INVALID, p.flowRecovery(0, 0, 0) { error("empty") })
    }


    @Test fun homeFlowCountsCompleteHybridEpisodeWithoutKotlinExport() {
        val expected = listOf(1 to listOf(1, 2, 3, 4))
        val saved = (1..4).map { it to true }
        assertEquals(1, p.homeFlowReadyCount(expected) { _, ids -> p.hybridFlowVerified(ids, saved) })
        assertEquals(0, p.homeFlowReadyCount(expected) { _, ids -> p.hybridFlowVerified(ids, saved.dropLast(1)) })
        assertEquals(0, p.homeFlowReadyCount(expected) { _, ids -> p.hybridFlowVerified(ids, saved.map { it.first to (it.first != 4) }) })
    }

    @Test fun homeFlowRejectsInvalidEpisodeStructureEvenWithReadyFiles() {
        assertEquals(0, p.homeFlowReadyCount(listOf(1 to listOf(1), 1 to listOf(2))) { _, _ -> true })
        assertEquals(0, p.homeFlowReadyCount(listOf(0 to listOf(1), 2 to emptyList(), 3 to listOf(1, 1))) { _, _ -> true })
        assertEquals(1, p.homeFlowReadyCount(listOf(1 to listOf(1), 2 to listOf(1))) { ep, _ -> ep == 2 })
    }
}
