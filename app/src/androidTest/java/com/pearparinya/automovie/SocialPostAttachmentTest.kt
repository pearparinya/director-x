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
