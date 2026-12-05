package com.pearparinya.automovie

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStoryLabelsTest {
    @Test fun productionLabelRowsWrapAtNormalAndCompactFontScales() {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for ((widthDp, scale) in listOf(411 to 1f, 320 to 1.3f)) {
                val base = instrumentation.targetContext
                val config = android.content.res.Configuration(base.resources.configuration)
                config.fontScale = scale
                val context = base.createConfigurationContext(config)
                val density = context.resources.displayMetrics.density
                val card = android.widget.LinearLayout(context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    val padding = (15 * density).toInt()
                    setPadding(padding,0,padding,0)
                }
                val category = "การค้นพบพลังครั้งแรก"
                val title = "ภาพสะท้อนที่มาช้าและความลับที่ยังไม่เปิดเผย ".repeat(8).trim()
                val rows = HomeStoryLabels.rows(context, category, title)
                rows.forEach { card.addView(it) }
                val width = (widthDp * density).toInt()
                card.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
                card.layout(0,0,width,card.measuredHeight)
                assertEquals("หมวดหมู่ : $category", rows[0].text.toString())
                assertEquals("ชื่อเรื่อง : $title", rows[1].text.toString())
                org.junit.Assert.assertTrue(rows[0].bottom <= rows[1].top)
                org.junit.Assert.assertTrue(rows[1].lineCount > 1)
                rows.forEach { row ->
                    org.junit.Assert.assertTrue(row.right <= width - card.paddingRight)
                    org.junit.Assert.assertTrue(row.bottom <= card.height)
                    val layout = row.layout
                    assertEquals(row.text.length, layout.getLineEnd(layout.lineCount - 1))
                    for (line in 0 until layout.lineCount) {
                        assertEquals(0, layout.getEllipsisCount(line))
                    }
                }
            }
        }
    }

    @Test fun generatedSituationMatchesLegacyTitleButUnrelatedSituationDoesNot() {
        val topic = "การค้นพบพลังครั้งแรก"
        val raw = "$topic • ภาพสะท้อนที่มาช้า"
        val category = HomeStoryLabels.category("สแตนด์", topic, raw)
        assertEquals(topic, category)
        assertEquals("ภาพสะท้อนที่มาช้า", HomeStoryLabels.title(category, raw))
        assertEquals("สแตนด์", HomeStoryLabels.category("สแตนด์", "เรื่องอื่น", raw))
        assertEquals("สแตนด์", HomeStoryLabels.category("สแตนด์", "", raw))
    }

    @Test fun duplicateCategoryAndChannelLabels() {
        val category = "ศึกสแตนด์เหนือโชคชะตา"
        assertEquals(category, HomeStoryLabels.category("$category ($category)", "", "ภารกิจช่วยชีวิตด้วยสแตนด์"))
        assertEquals("ชื่อช่อง : นายเปีย บ้านคลองขุด", HomeStoryLabels.channel("นายเปีย บ้านคลองขุด"))
        assertEquals("ชื่อช่อง : ร้อยฉาก", HomeStoryLabels.channel("ร้อยฉาก"))
    }

    @Test fun legacyCategoryPrefixIsRemovedOnlyWhenItMatches() {
        assertEquals("ภาพสะท้อนที่มาช้า", HomeStoryLabels.title("การค้นพบพลังครั้งแรก", "การค้นพบพลังครั้งแรก • ภาพสะท้อนที่มาช้า"))
        assertEquals("ชื่ออื่น • ตอนใหม่", HomeStoryLabels.title("หมวดหมู่", "ชื่ออื่น • ตอนใหม่"))
        assertEquals("ชื่อเรื่องยาวมาก".repeat(20), HomeStoryLabels.title("หมวดหมู่", "ชื่อเรื่องยาวมาก".repeat(20)))
        assertEquals("ยังไม่มีเรื่องที่เปิด", HomeStoryLabels.title("", ""))
    }
}
