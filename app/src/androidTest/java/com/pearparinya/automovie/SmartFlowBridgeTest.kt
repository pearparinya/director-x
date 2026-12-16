package com.pearparinya.automovie

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SmartFlowBridgeTest {
    @Test fun scenePayloadRetainsExactPromptAndOriginalImageBytes() {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val folder=File(activity.cacheDir,"flow-test-"+java.util.UUID.randomUUID()).apply { mkdirs() }
                val preparedFiles=mutableListOf<File>()
                try {
                    val bridge=SmartFlowBridge(activity)
                    for(i in 1..2) {
                        val frame=File(folder,"SC0$i.img")
                        val bitmap=Bitmap.createBitmap(9,16,Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(if(i==1) android.graphics.Color.RED else android.graphics.Color.BLUE)
                        frame.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                        bitmap.recycle()
                        val prompt="SC0$i • exactly 8 seconds • ภาษาไทย\n9:16"
                        val prepared=bridge.prepare(frame,"SC0$i",prompt)
                        preparedFiles.add(prepared.frame)
                        val intent=bridge.shareIntent(prepared)
                        val uri=intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
                        assertEquals(Intent.ACTION_SEND,intent.action)
                        assertEquals("image/png",intent.type)
                        assertEquals("content",uri.scheme)
                        assertEquals(activity.packageName+".fileprovider",uri.authority)
                        assertEquals(prompt,intent.getStringExtra(Intent.EXTRA_TEXT))
                        assertEquals(prompt,intent.clipData!!.getItemAt(0).text.toString())
                        assertEquals(uri,intent.clipData!!.getItemAt(0).uri)
                        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                        assertEquals(0,intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        assertArrayEquals(frame.readBytes(),activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                    }
                    assertNotEquals(preparedFiles[0],preparedFiles[1])
                    assertFalse(preparedFiles[0].readBytes().contentEquals(preparedFiles[1].readBytes()))
                    assertTrue(runCatching { bridge.prepare(File(folder,"missing.img"),"SC03","prompt") }.isFailure)
                    assertTrue(runCatching { bridge.prepare(preparedFiles[0],"SC01"," ") }.isFailure)
                    assertTrue(runCatching { bridge.prepare(File(folder,"bad.img").apply { writeText("not image") },"SC03","prompt") }.isFailure)
                } finally {
                    preparedFiles.forEach { it.delete() }
                    folder.deleteRecursively()
                }
            }
        }
    }
    @Test fun flowTargetAndPackageVisibilityAreRestricted() {
        ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val bridge=SmartFlowBridge(activity)
                assertEquals("com.google.android.apps.labs.whisk",SmartFlowBridge.FLOW_PACKAGE)
                assertEquals("https://flow.google/",SmartFlowBridge.FLOW_URL)
                bridge.launchIntent()?.let { assertEquals(SmartFlowBridge.FLOW_PACKAGE,it.component?.packageName ?: it.`package`) }
                val info=activity.packageManager.resolveContentProvider(activity.packageName+".fileprovider",0)!!
                assertFalse(info.exported)
                assertTrue(info.grantUriPermissions)
            }
        }
    }
}
