package com.pearparinya.automovie

import android.content.res.Configuration
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DirectorHomeGridTest {
    @Test fun sixDirectTilesFitAllSixteenWidthAndFontConfigurations() {
        val ins=InstrumentationRegistry.getInstrumentation()
        ins.runOnMainSync {
            for(width in listOf(320,360,393,411)) for(scale in listOf(1f,1.15f,1.3f,1.5f)) {
                val base=ins.targetContext
                val config=Configuration(base.resources.configuration).apply { fontScale=scale; screenWidthDp=width }
                val context=base.createConfigurationContext(config)
                val density=context.resources.displayMetrics.density
                val clicked=mutableListOf<Int>()
                val grid=DirectorHomeGrid.create(context,(0..5).map { index -> { clicked.add(index); Unit } })
                val available=((width-30)*density).toInt()
                grid.measure(View.MeasureSpec.makeMeasureSpec(available,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                grid.layout(0,0,grid.measuredWidth,grid.measuredHeight)
                val columns=if(width<=360 || scale>=1.3f) 2 else 3
                assertEquals(6/columns,grid.childCount)
                for(rowIndex in 0 until grid.childCount) {
                    val row=grid.getChildAt(rowIndex) as LinearLayout
                    assertEquals(columns,row.childCount)
                    for(col in 0 until columns) {
                        val card=row.getChildAt(col) as LinearLayout
                        assertTrue(card.isClickable)
                        assertTrue(card.height>=48*density)
                        assertTrue(card.right<=row.width)
                        assertEquals(row.getChildAt(0).height,card.height)
                        assertTrue(kotlin.math.abs(card.width-row.getChildAt(0).width)<=1)
                        val image=card.getChildAt(1) as android.widget.ImageView
                        assertTrue("Thumbnail must be larger than the previous 46dp",image.width>=60*density-1)
                        assertTrue(image.height>=64*density-1)
                        assertEquals(card.width-card.paddingLeft-card.paddingRight,image.width)
                        assertTrue(image.top>=card.getChildAt(0).bottom)
                        assertTrue(image.right<=card.width-card.paddingRight)
                        val label=card.getChildAt(2) as TextView
                        assertTrue(label.top>=image.bottom)
                        val layout=label.layout
                        assertEquals(label.text.length,layout.getLineEnd(layout.lineCount-1))
                        for(line in 0 until layout.lineCount) {
                            assertEquals(0,layout.getEllipsisCount(line))
                            assertTrue(layout.getLineMax(line)<=label.width+1f)
                        }
                        assertTrue(label.bottom<=card.height)
                        val tile=DirectorHomeGrid.tiles[rowIndex*columns+col]
                        assertEquals(tile.label+" • "+tile.description,card.contentDescription)
                        assertEquals("director_home_tile_"+(rowIndex*columns+col+1),card.tag)
                        assertTrue(card.performClick())
                    }
                }
                assertEquals((0..5).toList(),clicked)
            }
        }
    }
}
