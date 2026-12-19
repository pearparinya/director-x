package com.pearparinya.automovie

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class CreativeJobIndexTest {
    @Test fun independentJobsSurviveReopenAndRetainUnknownCounters() {
        val root=Files.createTempDirectory("creative-index").toFile()
        try {
            val first=CreativeJobIndex(root)
            first.record("short/topic/8/hash/","paused","job-a",4,true)
            first.record("post/topic/1/hash","ready","job-b",0,false)
            val restored=CreativeJobIndex(root).rows().associateBy { it.getString("identity") }
            assertEquals(2,restored.size)
            assertEquals("paused",restored.getValue("short/topic/8/hash/").getString("state"))
            assertEquals(4L,restored.getValue("short/topic/8/hash/").getLong("posts"))
            assertTrue(restored.getValue("short/topic/8/hash/").getBoolean("incomplete"))
            assertEquals("ready",restored.getValue("post/topic/1/hash").getString("state"))
            assertEquals(0L,restored.getValue("post/topic/1/hash").getLong("posts"))
            first.record("short/topic/8/hash/","running","job-new")
            val changed=CreativeJobIndex(root).rows().first { it.getString("identity").startsWith("short/") }
            assertFalse(changed.has("posts"))
            assertFalse(changed.has("incomplete"))
        } finally { root.deleteRecursively() }
    }

    @Test fun legacyStatusRetainedAndReplacedOnlyByMatchingIdentity() {
        val root=Files.createTempDirectory("creative-legacy").toFile()
        try {
            val old=java.io.File(root,"latest-status.json")
            old.writeText(JSONObject().put("identity","short/legacy").put("kind","short").put("state","running").toString())
            val index=CreativeJobIndex(root)
            assertEquals(1,index.rows().size)
            assertTrue(CreativeJobIndex.label(index.rows().single(),false).contains("หยุดก่อนเสร็จ"))
            assertFalse(index.rows().single().has("posts"))
            index.record("post/new","complete")
            assertEquals(2,index.rows().size)
            index.record("short/legacy","paused")
            assertEquals(2,index.rows().size)
            assertEquals("running",JSONObject(old.readText()).getString("state"))
            assertEquals("paused",index.rows().first { it.optString("identity")=="short/legacy" }.getString("state"))
        } finally { root.deleteRecursively() }
    }

    @Test fun unindexedOldShortJournalIsDiscoveredWithoutGuessingItsIdentityOrBudget() {
        val root=Files.createTempDirectory("creative-orphan").toFile()
        try {
            val original="short/หัวข้อเดิม/16/hash/"
            val parent=java.io.File(root,CreativeMode.digest(original)).apply { mkdirs() }
            val id=java.util.UUID.randomUUID().toString()
            val folder=java.io.File(parent,id).apply { mkdirs() }
            java.io.File(parent,"pending.json").writeText(JSONObject().put("id",id).toString())
            val journal=java.io.File(folder,"short-legacy.json")
            journal.writeText(JSONObject().put("failure2",JSONObject()).toString())
            val before=journal.readText()
            val index=CreativeJobIndex(root)
            val row=index.rows().single()
            assertEquals("legacy-short",row.getString("kind"))
            assertEquals("legacy",row.getString("state"))
            assertFalse(row.has("posts"))
            assertEquals(folder.canonicalFile,CreativeJobIndex.legacyFolder(root,row.getString("identity")))
            assertNull(CreativeJobIndex.legacyFolder(root,"legacy-short/../"+id))
            assertNull(CreativeJobIndex.legacyFolder(root,"legacy-short/"+parent.name+"/"+java.util.UUID.randomUUID()))
            index.record(original,"paused",id,3,false)
            assertEquals(original,index.rows().single().getString("identity"))
            assertEquals(before,journal.readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun processLockPreventsAnotherActivityStartingAndIgnoresWrongOwner() {
        val a="job-a-"+java.util.UUID.randomUUID()
        val b="job-b-"+java.util.UUID.randomUUID()
        assertTrue(CreativeExecution.start(a))
        try {
            assertTrue(CreativeExecution.running(a))
            assertFalse(CreativeExecution.start(b))
            CreativeExecution.finish(b)
            assertTrue(CreativeExecution.running(a))
        } finally { CreativeExecution.finish(a) }
        assertTrue(CreativeExecution.start(b))
        CreativeExecution.finish(b)
    }
}
