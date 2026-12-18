package com.pearparinya.automovie

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CreativeRecoveryRouteTest {
    private fun story()=JSONObject().put(CreativeMode.KEY,CreativeMode.API)
        .put("title","เรื่องเดิม").put("channel","นายเปีย บ้านคลองขุด").put("category","ชีวิตและชุมชน")
        .put("episodes",JSONArray().put(JSONObject().put("id","ep-a").put("title","ตอนแรก"))
            .put(JSONObject().put("id","ep-b").put("title","ตอนสอง")))
    @Test fun seoResolvesExactEpisodeAndPlatformAndRejectsChangedInputs() {
        val story=story()
        val field=SocialPostText.Field.DESCRIPTION
        val key=CreativeRecoveryRoute.seoKey("/project/a",story,1,field)
        val identity=CreativeRecoveryRoute.seoIdentity(key,CreativeSocial.seoContext(story,1),"ข้อความเดิม")
        val target=CreativeRecoveryRoute.seo(identity,"/project/a",story) { "ข้อความเดิม" }!!
        assertEquals(1,target.index)
        assertEquals(field,target.field)
        assertEquals(key,target.key)
        assertNull(CreativeRecoveryRoute.seo(identity,"/project/b",story) { "ข้อความเดิม" })
        assertNull(CreativeRecoveryRoute.seo(identity,"/project/a",story) { "ข้อความใหม่" })
        val changed=JSONObject(story.toString()).put("title","เรื่องอื่น")
        assertNull(CreativeRecoveryRoute.seo(identity,"/project/a",changed) { "ข้อความเดิม" })
        val offline=JSONObject(story.toString()).put(CreativeMode.KEY,CreativeMode.HYBRID)
        assertNull(CreativeRecoveryRoute.seo(identity,"/project/a",offline) { "ข้อความเดิม" })
        assertNull(CreativeRecoveryRoute.seo("seo/broken","/project/a",story) { "" })
    }
    @Test fun castOriginRejectsChangedDraftAndMasterBytes() {
        val draft=JSONObject().put("channel","นายเปีย").put("category",1).put("topic","เรื่องเดิม")
            .put("format","long").put("seconds",300).put("facts","แนวคิดเดิม").toString()
        val a=JSONObject().put("id","a").put("sha256","hash-a")
        val b=JSONObject().put("id","b").put("sha256","hash-b")
        val catalog=JSONArray().put(a).put(b)
        val origin=CreativeRecoveryRoute.castOrigin(true,draft,catalog)
        assertEquals("แนวคิดเดิม",CreativeRecoveryRoute.castDraft(origin) { if(it) draft else null }!!.getString("facts"))
        assertNull(CreativeRecoveryRoute.castDraft(origin) { null })
        assertNull(CreativeRecoveryRoute.castDraft(origin) { JSONObject(draft).put("facts","แนวคิดใหม่").toString() })
        assertTrue(CreativeRecoveryRoute.sameCatalog(origin,JSONArray().put(b).put(a)))
        val changed=JSONArray().put(JSONObject(a.toString()).put("sha256","hash-new")).put(b)
        assertFalse(CreativeRecoveryRoute.sameCatalog(origin,changed))
    }
}
