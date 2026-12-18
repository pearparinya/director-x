package com.pearparinya.automovie

import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShortPublicMetadataTest {
    private fun fixture(block:(File,JSONObject)->Unit) {
        val root=Files.createTempDirectory("public-short").toFile()
        try {
            val id=UUID.randomUUID().toString()
            val folder=File(root,id).apply { mkdir() }
            val draft=JSONObject().put("id",id).put("jobId","same-job")
                .put("title","เปียกับไก่ชิงชาม").put("caption","คลิปเดิม #นายเปีย")
                .put("referenceSha256","master-digest")
                .put("scenes",JSONArray().put(JSONObject().put("action","chicken takes bowl")))
                .put("independentReview",JSONObject().put("reviewer","original"))
            File(folder,"draft.json").writeText(draft.toString())
            File(folder,"MASTER.png").writeBytes(byteArrayOf(1,2,3))
            block(folder,draft)
        } finally { root.deleteRecursively() }
    }
    @Test fun publicationEditReopensWithoutChangingDraftMasterOrHistory() = fixture { folder,draft ->
        val original=ShortPublicMetadata.read(folder,draft)
        assertFalse(original.edited)
        val history=HybridShortRecovery.historyKey(listOf(draft))
        val updated=ShortPublicMetadata.save(folder,draft,original,"ยังไม่ทันได้กินเลย","เรื่องชวนยิ้ม #ตลก",123L)
        val reopened=JSONObject(File(folder,"draft.json").readText())
        assertEquals(updated,ShortPublicMetadata.read(folder,reopened))
        assertTrue(updated.edited)
        assertEquals("ยังไม่ทันได้กินเลย",updated.title)
        assertEquals("เรื่องชวนยิ้ม #ตลก",updated.caption)
        assertEquals(draft.toString(),reopened.toString())
        assertEquals(history,HybridShortRecovery.historyKey(listOf(reopened)))
        assertArrayEquals(byteArrayOf(1,2,3),File(folder,"MASTER.png").readBytes())
        assertEquals("original",reopened.getJSONObject("independentReview").getString("reviewer"))
    }
    @Test fun rejectsOwnerNameAndStaleEditWithoutOverwritingValidSidecar() = fixture { folder,draft ->
        val original=ShortPublicMetadata.read(folder,draft)
        assertTrue(runCatching { ShortPublicMetadata.save(folder,draft,original,"เปียกับไก่ชิงชาม","คำบรรยาย",1L) }.isFailure)
        assertFalse(File(folder,"public-metadata-v1.json").exists())
        val current=ShortPublicMetadata.save(folder,draft,original,"มื้อเที่ยงอลเวง","มุกตลก",2L)
        assertTrue(runCatching { ShortPublicMetadata.save(folder,draft,original,"อีกเรื่อง","อีกข้อความ",3L) }.isFailure)
        assertEquals(current,ShortPublicMetadata.read(folder,draft))
    }
    @Test fun changedSourceOrBrokenSidecarIsNeverReportedAsValid() = fixture { folder,draft ->
        val initial=ShortPublicMetadata.read(folder,draft)
        ShortPublicMetadata.save(folder,draft,initial,"มื้อเที่ยงอลเวง","มุกตลก",2L)
        val mismatch=JSONObject(draft.toString()).put("referenceSha256","different")
        assertNotNull(ShortPublicMetadata.read(folder,mismatch).issue)
        assertFalse(ShortPublicMetadata.read(folder,mismatch).edited)
        val sidecar=File(folder,"public-metadata-v1.json")
        sidecar.writeText("{")
        val broken=ShortPublicMetadata.read(folder,draft)
        assertNotNull(broken.issue)
        assertTrue(runCatching { ShortPublicMetadata.save(folder,draft,broken,"คำใหม่","แคปชั่นใหม่",3L) }.isFailure)
        assertEquals("{",sidecar.readText())
    }
}
