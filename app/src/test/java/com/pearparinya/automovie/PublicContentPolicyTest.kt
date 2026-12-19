package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PublicContentPolicyTest {
    @Test fun removingOwnerTagKeepsCleanSpacingAndParagraphs() {
        assertEquals("วันนี้ขอพัก #พักใจ",PublicContentPolicy.withoutOwnerTags("วันนี้ขอพัก #นายเปีย #พักใจ"))
        assertEquals("หนึ่ง\n\nสอง #อาหาร",PublicContentPolicy.withoutOwnerTags("หนึ่ง\n\nสอง #PIA #อาหาร"))
        assertEquals("ไม่แก้  ช่องว่างเดิม",PublicContentPolicy.withoutOwnerTags("ไม่แก้  ช่องว่างเดิม"))
    }
    @Test fun observedOwnerTitleFailsButNaturalThaiWordsRemain() {
        assertTrue(PublicContentPolicy.issue("title","เปียกับไก่ชิงชาม"))
        assertTrue(PublicContentPolicy.issue("title","นายเปีย บ้านคลองขุด"))
        assertFalse(PublicContentPolicy.issue("title","ยังไม่ทันได้กินเลย"))
        assertFalse(PublicContentPolicy.issue("title","ผมเปียกับสายฝน"))
        assertFalse(PublicContentPolicy.issue("title","ข้าวเปียกฝน"))
    }
    @Test fun onlyOwnerTagsAreRemovedAndMasterIsUnchanged() {
        val draft=JSONObject().put("title","มื้อเที่ยงอลเวง").put("caption","หิวแล้ว #เรื่องกิน #นายเปียบ้านคลองขุด")
            .put("cast","PIA: นายเปีย บ้านคลองขุด")
            .put("scenes",JSONArray().put(JSONObject().put("image_prompt","FACE-ONLY MASTER PIA").put("action","นายเปียถือชาม")))
        val old=JSONObject(draft.toString())
        PublicContentPolicy.normalize("short",draft)
        PublicContentPolicy.requireValid("short",draft)
        assertEquals("หิวแล้ว #เรื่องกิน",draft.getString("caption"))
        assertEquals(old.getString("cast"),draft.getString("cast"))
        assertEquals(old.getJSONArray("scenes").toString(),draft.getJSONArray("scenes").toString())
    }
    @Test fun onlyFlaggedMetadataMayBeRepaired() {
        val old=JSONObject().put("title","เปียกับไก่ชิงชาม").put("caption","มื้อเที่ยงอลเวง").put("cast","PIA")
            .put("scenes",JSONArray().put(JSONObject().put("action","holds bowl")))
        val wire=JSONObject(old.toString()).put("title","ยังไม่ทันได้กินเลย").put("caption","ไม่ควรเปลี่ยน").put("cast","OTHER")
            .put("scenes",JSONArray())
        val failure=runCatching { PublicContentPolicy.requireValid("short",old) }.exceptionOrNull() as PublicContentPolicy.MetadataFailure
        val repaired=PublicContentPolicy.repairShort(old,wire,failure.fields)
        PublicContentPolicy.requireValid("short",repaired)
        assertEquals("ยังไม่ทันได้กินเลย",repaired.getString("title"))
        assertEquals(old.getString("caption"),repaired.getString("caption"))
        assertEquals(old.getString("cast"),repaired.getString("cast"))
        assertEquals(old.getJSONArray("scenes").toString(),repaired.getJSONArray("scenes").toString())
        assertEquals("เปียกับไก่ชิงชาม",old.getString("title"))
    }
    @Test fun localPostRepairDoesNotDependOnUnrelatedInvalidField() {
        val post=JSONObject()
        CreativeSocial.postFields.forEach { post.put(it,"ข้อความภาษาไทย") }
        post.put("quote","เรื่องเล็กในชีวิต").put("image_prompt","ภาพ เรื่องเล็กในชีวิต")
        post.put("youtube","เรื่องเล็กในชีวิต #นายเปีย").put("caption","")
        PublicContentPolicy.repairPostLocally(post)
        assertEquals("เรื่องเล็กในชีวิต",post.getString("youtube"))
        assertEquals("",post.getString("caption"))
        assertTrue(runCatching { CreativeSocial.validatePost(post) }.isFailure)
    }
    @Test fun knownPublicNameInPostAndSeoIsRejected() {
        val post=JSONObject().put("caption","นายเปียชวนกินข้าว").put("hashtags","#นายเปีย #อาหาร")
        PublicContentPolicy.normalize("post",post)
        assertEquals("#อาหาร",post.getString("hashtags"))
        assertTrue(runCatching { PublicContentPolicy.requireValid("post",post) }.isFailure)
        assertTrue(runCatching { PublicContentPolicy.requireValid("seo",JSONObject().put("text","นายเปีย บ้านคลองขุด")) }.isFailure)
    }
}
