package com.pearparinya.automovie

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MasterPreviewLabelTest {
    @Test fun labelsMeasureAndDrawAcross16Configurations() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for(width in listOf(240,320,480,720)) for(scale in listOf(0.85f,1f,1.3f,2f)) {
                val base=instrumentation.targetContext
                val config=android.content.res.Configuration(base.resources.configuration).apply { fontScale=scale }
                val context=base.createConfigurationContext(config)
                val label=MasterPreviewLabel(context,"01 • ส่งและเปิด ChatGPT",15f,Color.WHITE,true)
                label.minimumHeight=(48*context.resources.displayMetrics.density).toInt()
                label.setBackgroundColor(Color.rgb(5,59,112))
                var clicked=false
                label.setOnClickListener { clicked=true }
                label.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                assertEquals(width,label.measuredWidth)
                assertTrue(label.measuredHeight>=label.minimumHeight)
                label.layout(0,0,width,label.measuredHeight)
                val bitmap=Bitmap.createBitmap(width,label.measuredHeight,Bitmap.Config.ARGB_8888)
                label.draw(Canvas(bitmap))
                val pixels=IntArray(bitmap.width*bitmap.height)
                bitmap.getPixels(pixels,0,width,0,0,width,bitmap.height)
                assertTrue("Visible text at width=$width scale=$scale",pixels.any { Color.red(it)>200 && Color.green(it)>200 && Color.blue(it)>200 })
                assertEquals("01 • ส่งและเปิด ChatGPT",label.contentDescription)
                assertTrue(label.isEnabled)
                assertTrue(label.performClick())
                assertTrue(clicked)
                bitmap.recycle()
            }
        }
    }
}
