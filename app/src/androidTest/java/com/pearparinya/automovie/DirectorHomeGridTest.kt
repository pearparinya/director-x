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
                assertEquals(2,grid.childCount)
                for(rowIndex in 0..1) {
                    val row=grid.getChildAt(rowIndex) as LinearLayout
                    assertEquals(3,row.childCount)
                    for(col in 0..2) {
                        val card=row.getChildAt(col) as LinearLayout
                        assertTrue(card.isClickable)
                        assertTrue(card.height>=48*density)
                        assertTrue(card.right<=row.width)
                        assertEquals(row.getChildAt(0).height,card.height)
                        assertTrue(kotlin.math.abs(card.width-row.getChildAt(0).width)<=1)
                        val label=card.getChildAt(2) as TextView
                        val layout=label.layout
                        assertEquals(label.text.length,layout.getLineEnd(layout.lineCount-1))
                        for(line in 0 until layout.lineCount) {
                            assertEquals(0,layout.getEllipsisCount(line))
                            assertTrue(layout.getLineMax(line)<=label.width+1f)
                        }
                        assertTrue(label.bottom<=card.height)
                        assertEquals(DirectorHomeGrid.tiles[rowIndex*3+col].label+" • "+DirectorHomeGrid.tiles[rowIndex*3+col].description,card.contentDescription)
                        assertTrue(card.performClick())
                    }
                }
                assertEquals((0..5).toList(),clicked)
            }
        }
    }
}
