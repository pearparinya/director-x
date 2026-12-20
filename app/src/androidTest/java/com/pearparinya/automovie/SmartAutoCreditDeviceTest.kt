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
}
