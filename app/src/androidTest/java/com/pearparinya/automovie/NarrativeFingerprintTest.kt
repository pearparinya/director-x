package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NarrativeFingerprintTest {
    private fun story(title: String, vararg events: String): JSONObject {
        val scenes = JSONArray()
        events.forEach { scenes.put(JSONObject().put("end_state", it)) }
        return JSONObject().put("title", title).put("episodes",
            JSONArray().put(JSONObject().put("scenes", scenes)))
    }

    @Test fun renamedStoryStillMatches() {
        assertEquals(narrativeFingerprint(story("เรื่องแรก", "พบ หลักฐาน!", "เปิดประตู")),
            narrativeFingerprint(story("เรื่องใหม่", "พบหลักฐาน", "เปิดประตู")))
    }

    @Test fun changedEventsAndOrderDoNotMatch() {
        val original = narrativeFingerprint(story("เดิม", "พบหลักฐาน", "เปิดประตู"))
        assertNotEquals(original, narrativeFingerprint(story("เดิม", "พบหลักฐาน", "ช่วยคน")))
        assertNotEquals(original, narrativeFingerprint(story("เดิม", "เปิดประตู", "พบหลักฐาน")))
        assertTrue(narrativeFingerprint(story("ไม่ครบ", "พบหลักฐาน", "")).isEmpty())
    }

    @Test fun minorEditsMatchButDifferentEventsDoNot() {
        val a = narrativeFingerprint(story("เดิม", "นักรบตรวจสอบหลักฐานในหอจดหมายเหตุและพบร่องรอยสำคัญ", "เปิดประตู"))
        val b = narrativeFingerprint(story("ใหม่", "นักรบตรวจสอบหลักฐานในหอจดหมายเหตุและพบร่องรอยสำคัญอีก", "เปิดประตู"))
        assertTrue(similarNarrativeEvents(a, b))
        assertFalse(similarNarrativeEvents(a, narrativeFingerprint(story("ใหม่", "ช่วยเด็กออกจากอาคาร", "เปิดประตู"))))
        assertFalse(similarNarrativeEvents(a, a.reversed()))
        assertFalse(similarNarrativeEvents(emptyList(), emptyList()))
    }

    private fun outline(title: String, opening: String, ending: String): JSONObject =
        JSONObject().put("title", title).put("episodes", JSONArray().put(
            JSONObject().put("synopsis", "นักรบตรวจสอบหลักฐานในหอจดหมายเหตุ")
                .put("cover_incident", opening).put("ending", ending)))

    @Test fun outlineComparisonIgnoresTitleButRequiresPlotChange() {
        val original = outlineEventFingerprint(outline("เดิม", "พบหลักฐาน", "เปิดเผยความจริง"))
        assertTrue(similarNarrativeEvents(original,
            outlineEventFingerprint(outline("ชื่อใหม่", "พบ หลักฐาน!", "เปิดเผยความจริง"))))
        assertFalse(similarNarrativeEvents(original,
            outlineEventFingerprint(outline("ชื่อใหม่", "พบหลักฐาน", "ช่วยเด็กออกจากอาคาร"))))
        assertTrue(outlineEventFingerprint(outline("ไม่ครบ", "", "เปิดเผยความจริง")).isEmpty())
    }

    @Test fun historyLimitExcludesOtherChannelsAndCurrentProject() {
        val root = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "outline-history-" + java.util.UUID.randomUUID())
        try {
            val current = java.io.File(root, "current").apply { mkdirs() }
            fun save(dir: java.io.File, channel: String, opening: String) {
                dir.mkdirs()
                java.io.File(dir, "story.json").writeText(
                    outline("ชื่อ", opening, "เปิดเผยความจริง").put("channel", channel).toString())
            }
            save(current, "A", "เรื่องปัจจุบัน")
            val previous = java.io.File(root, "previous")
            save(previous, "A", "พบหลักฐาน")
            java.io.File(previous, "story.json").setLastModified(1000L)
            repeat(101) { save(java.io.File(root, "other-$it"), "B", "เรื่องช่องอื่น") }
            java.io.File(root, "broken").apply { mkdirs() }.resolve("story.json").writeText("invalid")
            assertEquals(listOf(outlineEventFingerprint(outline("ชื่อ", "พบหลักฐาน", "เปิดเผยความจริง"))),
                previousOutlineHistory(current, "A"))
            assertEquals(100, previousOutlineHistory(current, "B").size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun outlineRepairProtectsPendingAndAcceptedSceneCheckpoints() {
        val root = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "repair-guard-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            assertTrue(outlineRepairAllowed(root))
            val pending = root.resolve("outline.json.pending.json")
            pending.writeText("{}")
            assertTrue(outlineRepairAllowed(root))
            for (name in listOf("EP01_01.json.pending.json", "EP01_01.json", "outline.json")) {
                val checkpoint = root.resolve(name)
                checkpoint.writeText("original")
                assertFalse(outlineRepairAllowed(root))
                assertEquals("original", checkpoint.readText())
                assertTrue(checkpoint.delete())
            }
            assertTrue(outlineRepairAllowed(root))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun repairRetryBudgetSurvivesResume() {
        val root = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "repair-budget-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            assertEquals(1, reserveOutlineRepairAttempt(root))
            assertEquals(2, reserveOutlineRepairAttempt(java.io.File(root.absolutePath)))
            assertEquals(3, reserveOutlineRepairAttempt(java.io.File(root.absolutePath)))
            assertNull(reserveOutlineRepairAttempt(root))
            assertNull(reserveOutlineRepairAttempt(java.io.File(root.absolutePath)))
            assertEquals(3, JSONObject(root.resolve("outline-duplicate-retry.json").readText()).getInt("attempts"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun duplicateDecisionAndRetryBudgetRejectRepeatedProposals() {
        val root = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "repair-cycle-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            val original = outlineEventFingerprint(outline("เดิม", "พบหลักฐาน", "เปิดเผยความจริง"))
            val history = listOf(original)
            val duplicate = outlineEventFingerprint(outline("ชื่อใหม่", "พบหลักฐาน", "เปิดเผยความจริง"))
            val repaired = outlineEventFingerprint(outline("ชื่อใหม่", "ช่วยเด็ก", "ส่งเด็กกลับบ้าน"))
            assertTrue(repeatedOutline(duplicate, history))
            repeat(3) {
                assertTrue(outlineRepairAllowed(root))
                assertEquals(it + 1, reserveOutlineRepairAttempt(root))
                assertTrue(repeatedOutline(duplicate, history))
            }
            assertNull(reserveOutlineRepairAttempt(root))
            assertFalse(repeatedOutline(repaired, history))
            assertEquals(original, history.single())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun finalNarrativeHistoryFiltersBeforeLimit() {
        val root = java.io.File(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "final-history-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        try {
            val current = root.resolve("current").apply { mkdirs() }
            fun save(dir: java.io.File, channel: String, event: String) {
                dir.mkdirs()
                dir.resolve("story.json").writeText(story("ชื่อ", event).put("channel", channel).toString())
            }
            save(current, "A", "เรื่องปัจจุบัน")
            val previous = root.resolve("previous")
            save(previous, "A", "พบหลักฐาน")
            previous.resolve("story.json").setLastModified(1000L)
            repeat(101) { save(root.resolve("other-$it"), "B", "เรื่องช่องอื่น") }
            save(root.resolve("incomplete"), "A", "")
            assertEquals(listOf(narrativeFingerprint(story("ชื่อ", "พบหลักฐาน"))),
                previousNarrativeHistory(current, "A"))
            assertEquals(100, previousNarrativeHistory(current, "B").size)
        } finally {
            root.deleteRecursively()
        }
    }
}
