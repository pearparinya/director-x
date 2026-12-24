package com.pearparinya.automovie

import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class HomeIconDistinctnessTest {
    @Test fun sixDistinctRenderedIconsAndUnchangedActions() {
        val ins=InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            val context=ins.targetContext
            val expected=listOf(R.drawable.home_project,R.drawable.home_master,R.drawable.home_image,
                R.drawable.home_flow,R.drawable.home_import,R.drawable.home_social)
            assertEquals(expected,DirectorHomeGrid.tiles.map { it.icon })
            assertEquals(6,expected.toSet().size)
            val pixels=expected.map { resource ->
                val bitmap=Bitmap.createBitmap(160,100,Bitmap.Config.ARGB_8888)
                val drawable=requireNotNull(context.getDrawable(resource))
                drawable.setBounds(0,0,160,100)
                drawable.draw(Canvas(bitmap))
                val data=IntArray(16000)
                bitmap.getPixels(data,0,160,0,0,160,100)
                bitmap.recycle()
                assertTrue(data.toSet().size>4)
                data.toList()
            }
            assertEquals(6,pixels.toSet().size)
            val clicked=mutableListOf<Int>()
            val actions=(0..5).map { index -> { clicked.add(index); Unit } }
            val grid=DirectorHomeGrid.create(context,actions)
            val config=context.resources.configuration
            val columns=if(config.screenWidthDp<=360 || config.fontScale>=1.3f) 2 else 3
            assertEquals(6/columns,grid.childCount)
            for(r in 0 until grid.childCount) {
                val row=grid.getChildAt(r) as LinearLayout
                assertEquals(columns,row.childCount)
                for(c in 0 until columns) {
                    val card=row.getChildAt(c) as LinearLayout
                    val icon=card.getChildAt(1) as ImageView
                    assertEquals(ImageView.ScaleType.CENTER_CROP,icon.scaleType)
                    assertEquals((64*context.resources.displayMetrics.density+0.5f).toInt(),icon.layoutParams.height)
                    assertNotNull(icon.drawable)
                    val index=r*columns+c
                    assertEquals("director_home_tile_"+(index+1),card.tag)
                    val tile=DirectorHomeGrid.tiles[index]
                    assertEquals(tile.label+" • "+tile.description,card.contentDescription)
                    assertTrue(card.performClick())
                }
            }
            assertEquals((0..5).toList(),clicked)
        }
    }
}
