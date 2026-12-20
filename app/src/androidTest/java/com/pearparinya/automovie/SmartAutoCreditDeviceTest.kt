package com.pearparinya.automovie

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartAutoCreditDeviceTest {
    @Test fun renderedThaiCreditIsRecognizedOnActualPixels() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        SmartAutoCredit.Reader(context).use { reader ->
            for(channel in listOf(SocialPostContract.brandCredit,ChannelCatalog.channel)) {
                val bitmap=Bitmap.createBitmap(1080,1350,Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.BLACK)
                    assertEquals(CreditTextAudit.Status.NOT_FOUND,reader.audit(bitmap,channel))
                    SmartAutoCredit.draw(Canvas(bitmap),bitmap.width,bitmap.height,channel)
                    assertEquals(Color.BLACK,bitmap.getPixel(0,0))
                    assertEquals(CreditTextAudit.Status.PRESENT,reader.audit(bitmap,channel))
                    val other=if(channel==ChannelCatalog.channel) SocialPostContract.brandCredit else ChannelCatalog.channel
                    assertEquals(CreditTextAudit.Status.CONFLICT,reader.audit(bitmap,other))
                } finally { bitmap.recycle() }
            }
        }
    }
    @Test fun publishedImageKeepsOriginalPixelsAndReusesVerifiedDerivative() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for((height,channel) in listOf(1350 to SocialPostContract.brandCredit,1920 to ChannelCatalog.channel)) {
            val source=java.io.File.createTempFile("credit-fixture-",".png",context.cacheDir)
            val bitmap=Bitmap.createBitmap(1080,height,Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.rgb(5,9,15))
                source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                val original=EpisodeMedia.digest(source)
                val output=SmartAutoCredit.publishedImage(context,source,channel)
                assertNotEquals(source,output)
                assertEquals(original,EpisodeMedia.digest(source))
                assertEquals(output,SmartAutoCredit.publishedImage(context,source,channel))
                val decoded=android.graphics.BitmapFactory.decodeFile(output.path)
                try {
                    assertEquals(1080,decoded.width)
                    assertEquals(height,decoded.height)
                    assertEquals(Color.rgb(5,9,15),decoded.getPixel(0,0))
                    SmartAutoCredit.Reader(context).use { reader ->
                        assertEquals(CreditTextAudit.Status.PRESENT,reader.audit(decoded,channel))
                    }
                } finally { decoded.recycle() }
            } finally { bitmap.recycle(); source.delete() }
        }
    }
}
