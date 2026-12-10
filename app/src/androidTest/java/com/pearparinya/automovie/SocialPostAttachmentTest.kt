package com.pearparinya.automovie

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SocialPostAttachmentTest {
    @Test fun pinnedMasterSurvivesSelectionChangeAndRejectsCorruption() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val prefs=context.getSharedPreferences("studio",0)
        val key="pia_channel_master_lock_v1"
        val previous=prefs.getString(key,null)
        val history=File(context.filesDir,"social_posts")
        val id=java.util.UUID.randomUUID().toString()
        val file=File(history,"$id.json")
        val post=org.json.JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("id",id).put("topic","ข้อคิดชีวิต").put("size",0)
            put("quote","ตั้งใจทำวันนี้ให้ดีที่สุด").put("caption","เริ่มต้นใหม่ได้เสมอ").put("hashtags","#ข้อคิด")
        }
        var archive:File?=null
        var bytes:ByteArray?=null
        var existed=false
        val export=File(context.cacheDir,"scene_reference_exports/$id/MASTER.png")
        try {
            assertTrue(prefs.edit().putString(key,"original").commit())
            val stale=org.json.JSONObject(post.toString())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val method=StudioActivity::class.java.getDeclaredMethod("prepareSocialMaster",org.json.JSONObject::class.java).apply { isAccessible=true }
                    val choices=StudioActivity::class.java.getDeclaredMethod("piaMasterChoices",Boolean::class.javaPrimitiveType!!).apply { isAccessible=true }
                    @Suppress("UNCHECKED_CAST")
                    val original=(choices.invoke(activity,false) as List<Pair<String,File>>).first { it.first=="original" }.second
                    val originalBytes=original.readBytes()
                    val digest=MasterLibrary.digest(originalBytes)
                    val dir=File(context.filesDir,"social_reference_snapshots")
                    existed=dir.listFiles()?.any { it.name.startsWith("$digest.") }==true
                    val persist=StudioActivity::class.java.getDeclaredMethod("persistNewSocialPost",org.json.JSONObject::class.java).apply { isAccessible=true }
                    persist.invoke(activity,post)
                    assertEquals(digest,SocialPostContract.read(history).single { it.optString("id")==id }.getString("referenceSha256"))
                    assertTrue(prefs.edit().putString(key,"missing-test-selection").commit())
                    val first=method.invoke(activity,post) as Triple<*,*,*>
                    val stored=first.first as File
                    archive=stored
                    bytes=stored.readBytes()
                    assertArrayEquals(originalBytes,bytes)
                    assertEquals(digest,first.second)
                    assertTrue(prefs.edit().putString(key,"missing-test-selection").commit())
                    val reopened=SocialPostContract.read(history).single { it.optString("id")==id }
                    for(row in listOf(reopened,stale)) {
                        val again=method.invoke(activity,row) as Triple<*,*,*>
                        assertEquals(stored,again.first)
                        assertEquals(digest,again.second)
                        ReferenceSnapshot.copyVerified(again.first as File,export,digest)
                        val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",export)
                        assertArrayEquals(originalBytes,context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                        val intent=buildChatShareIntent("สร้างภาพเดิม",arrayListOf(uri))
                        assertEquals("สร้างภาพเดิม",intent.getStringExtra(Intent.EXTRA_TEXT))
                        assertEquals(digest,MasterLibrary.digest(export.readBytes()))
                    }
                    assertArrayEquals(originalBytes,original.readBytes())
                    stored.writeBytes(byteArrayOf(1,2,3))
                    try { assertTrue(runCatching { method.invoke(activity,reopened) }.isFailure) }
                    finally { stored.writeBytes(originalBytes) }
                }
            }
        } finally {
            val edit=prefs.edit()
            if(previous==null) edit.remove(key) else edit.putString(key,previous)
            edit.commit()
            if(existed) bytes?.let { archive?.writeBytes(it) } else archive?.delete()
            file.delete()
            export.parentFile?.deleteRecursively()
        }
    }

    @Test fun legacyPostWithoutMasterDoesNotSilentlyBindCurrentSelection() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val history=File(context.filesDir,"social_posts")
        val id=java.util.UUID.randomUUID().toString()
        val file=File(history,"$id.json")
        val post=org.json.JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("id",id).put("topic","ข้อคิดชีวิต").put("size",0)
            put("quote","ตั้งใจทำวันนี้ให้ดีที่สุด").put("caption","เริ่มต้นใหม่ได้เสมอ").put("hashtags","#ข้อคิด")
        }
        try {
            SocialPostContract.save(history,post)
            val original=file.readBytes()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val method=StudioActivity::class.java.getDeclaredMethod("chooseSocialImageApp",org.json.JSONObject::class.java,String::class.java).apply { isAccessible=true }
                    method.invoke(activity,post,"สร้างภาพเดิม")
                    assertArrayEquals(original,file.readBytes())
                    assertFalse(post.has("referenceSha256"))
                }
            }
        } finally { file.delete() }
    }

    @Test fun legacyPostDisablesImageActionButKeepsCaptionAvailable() {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val history=File(context.filesDir,"social_posts")
        val id=java.util.UUID.randomUUID().toString()
        val file=File(history,"$id.json")
        val post=org.json.JSONObject().apply {
            SocialPostContract.fields.forEach { put(it,"รายละเอียดฉาก") }
            put("id",id).put("topic","ข้อคิดชีวิต").put("size",0)
            put("quote","ตั้งใจทำวันนี้ให้ดีที่สุด").put("caption","เริ่มต้นใหม่ได้เสมอ").put("hashtags","#ข้อคิด")
        }
        try {
            SocialPostContract.save(history,post)
            val original=file.readBytes()
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    StudioActivity::class.java.getDeclaredMethod("showSocialPost",org.json.JSONObject::class.java).apply { isAccessible=true }.invoke(activity,post)
                }
                ins.waitForIdleSync()
                ins.runOnMainSync {
                    val buttons=mutableListOf<android.widget.Button>()
                    fun collect(view:android.view.View) {
                        if(view is android.widget.Button) buttons.add(view)
                        if(view is android.view.ViewGroup) for(i in 0 until view.childCount) collect(view.getChildAt(i))
                    }
                    android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it.isShown }.forEach { collect(it) }
                    assertFalse(buttons.single { it.text.toString()=="🖼️ ส่งสร้างภาพ" }.isEnabled)
                    assertTrue(buttons.single { it.text.toString()=="📋 คัดลอกแคปชั่นพร้อมแฮชแท็ก" }.isEnabled)
                    assertArrayEquals(original,file.readBytes())
                }
            }
        } finally { file.delete() }
    }

    @Test fun originalMasterBytesAndShareContracts() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val bytes=context.assets.open("pia_identity_431.png").use { it.readBytes() }
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        assertTrue(bounds.outWidth>0 && bounds.outHeight>0)
        val dir=File(context.cacheDir,"scene_reference_exports").apply { mkdirs() }
        val image=File.createTempFile("social-master-", ".png",dir)
        try {
            image.writeBytes(bytes)
            val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",image)
            assertArrayEquals(bytes,context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            val prompt="สร้างภาพ 4:5 นายเปีย บ้านคลองขุด"
            val intents=listOf(buildChatShareIntent(prompt,arrayListOf(uri)),buildGeminiImageShareIntent(prompt,arrayListOf(uri)))
            intents.forEach { intent ->
                assertEquals(Intent.ACTION_SEND,intent.action)
                assertEquals(prompt,intent.getStringExtra(Intent.EXTRA_TEXT))
                @Suppress("DEPRECATION")
                val attached=intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                assertEquals(uri,attached)
                assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                assertTrue((0 until intent.clipData!!.itemCount).any { intent.clipData!!.getItemAt(it).uri==uri })
            }
        } finally { image.delete() }
    }
}
