package com.pearparinya.automovie

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import org.json.JSONObject
import kotlin.math.roundToInt

/** Small rainbow segmented bar. Filled segments reflect saved, validated checkpoints only. */
internal class RainbowStoryProgress(context: Context) : View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val palette=intArrayOf(
        Color.rgb(255,194,76), Color.rgb(173,90,231), Color.rgb(60,147,255), Color.rgb(39,206,233)
    )
    var percent: Int=0
        private set
    var waiting: Boolean=false
        private set
    private var stateColor:Int?=null
    fun show(value: Int, isWaiting: Boolean, color:Int?=null) {
        percent=value.coerceIn(0,100)
        waiting=isWaiting
        stateColor=color
        contentDescription="ความคืบหน้า $percent%"
        invalidate()
    }
    override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (12*resources.displayMetrics.density).roundToInt())
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val segments=20
        val gap=3f*resources.displayMetrics.density
        val segmentWidth=(measuredWidth-(segments-1)*gap)/segments
        if(segmentWidth<=0f) return
        val filled=(percent*segments)/100
        val radius=2.5f*resources.displayMetrics.density
        for(i in 0 until segments) {
            val x=i*(segmentWidth+gap)
            rect.set(x,1f,x+segmentWidth,height-1f)
            paint.color=if(i<filled && stateColor!=null) stateColor!! else if(i<filled) {
                val position=i.toFloat()/(segments-1)*(palette.size-1)
                val from=position.toInt().coerceAtMost(palette.size-1)
                val to=(from+1).coerceAtMost(palette.size-1)
                val fraction=position-from
                val a=palette[from]; val b=palette[to]
                Color.rgb(
                    (Color.red(a)+(Color.red(b)-Color.red(a))*fraction).roundToInt(),
                    (Color.green(a)+(Color.green(b)-Color.green(a))*fraction).roundToInt(),
                    (Color.blue(a)+(Color.blue(b)-Color.blue(a))*fraction).roundToInt()
                )
            } else if(waiting && filled<segments && i==filled+(android.os.SystemClock.elapsedRealtime()/180L % (segments-filled)).toInt()) stateColor ?: Color.rgb(255,196,58)
            else Color.rgb(38,41,52)
            canvas.drawRoundRect(rect,radius,radius,paint)
        }
        if(waiting && filled<segments && isShown) postInvalidateDelayed(180L)
    }
}

/** UI labels are derived from the active job, never from a hard-coded AI provider. */
internal object MiniStoryProgress {
    fun provider(status: JSONObject?): String {
        val raw=status?.optString("provider").orEmpty()
        val label=when(raw.lowercase()) {
            "" -> "AI"
            "cerebras" -> "API อัตโนมัติ"
            "kotlin" -> "งานเดิม (ไม่ใช้ API)"
            else -> raw.replaceFirstChar { it.uppercaseChar() }
        }
        return if(raw.equals("kotlin",true)) label else if(status?.optBoolean("hybrid")==true) "HYBRID • $label" else label
    }
    fun stage(status: JSONObject?,alive: Boolean): String = when {
        status==null -> "พร้อมเขียนบท"
        status.optString("state")=="complete" -> "เขียนบทสำเร็จ"
        status.optString("state")=="failed" -> "เกิดข้อผิดพลาด"
        status.optString("state")=="paused" -> "หยุดชั่วคราว"
        status.optString("state")=="awaiting_outline" -> "รอเขียนบทต่อ"
        !alive -> "รอทำงานต่อ"
        status.optString("phase") in setOf("waiting","retry_wait") -> "กำลังรอ AI"
        status.optString("phase")=="requesting" -> "กำลังรอคำตอบ AI"
        status.optString("phase")=="saved" -> "บันทึกบทแล้ว"
        else -> "กำลังเขียนบท"
    }
    fun requests(status: JSONObject?): String {
        fun count(key: String) = if(status?.has(key)==true) status.optLong(key).toString() else "—"
        return "API ${count("logical_requests")} • HTTP POST ${count("http_post_attempts")}"
    }
    fun waiting(status: JSONObject?): Boolean =
        status?.optString("state") == "running" && status.optString("phase") in setOf("waiting","retry_wait")
    fun percent(status: JSONObject?): Int=status?.optInt("percent")?.coerceIn(0,100) ?: 0
    fun preciseElapsed(status: JSONObject?): String {
        if(status==null || !status.has("elapsed_ms") || status.isNull("elapsed_ms")) return "ไม่มีข้อมูลเวลา"
        val ms=status.optLong("elapsed_ms",-1)
        if(ms<0) return "ไม่มีข้อมูลเวลา"
        return StoryStatusText.duration(ms)+"."+ (ms%1000).toString().padStart(3,'0')
    }
    fun elapsed(status: JSONObject?): String=StoryStatusText.duration((status?.optLong("elapsed_ms") ?: 0L).coerceAtLeast(0L))
}
