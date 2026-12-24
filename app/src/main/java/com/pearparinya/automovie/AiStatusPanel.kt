package com.pearparinya.automovie

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import java.util.Locale

/** Displays measured activity, not predicted progress. No worker or request is launched here. */
internal class AiStatusPanel(context: Context, private val compact: Boolean = false,
                             private val summary: Boolean = false, private val modeLabel: String = "",
                             onOpen: (() -> Unit)? = null) : TextView(context) {
    private val refresh = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (isShown) render()
            postDelayed(this, 1000L)
        }
    }
    init {
        tag = if(summary) "director_home_ai_summary" else "director_ai_status"
        textSize = if (compact || summary) 13f else 14f
        if (summary && onOpen != null) {
            minimumHeight=(48 * resources.displayMetrics.density).toInt()
            isClickable=true; isFocusable=true
            setOnClickListener { onOpen() }
        }
        setTextColor(Color.rgb(207,231,243))
        val pad = (10 * resources.displayMetrics.density).toInt()
        setPadding(pad,pad,pad,pad)
        background = GradientDrawable().apply {
            setColor(Color.rgb(19,31,52))
            cornerRadius = pad.toFloat()
            setStroke(1,Color.rgb(55,97,125))
        }
        render()
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(refresh)
        refresh.run()
    }
    override fun onDetachedFromWindow() {
        removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }
    private fun seconds(ms: Long) = String.format(Locale.ROOT,"%.1f",ms/1000.0)
    private fun render() {
        val s = AiStatusMonitor.snapshot()
        if(summary) {
            val display=summaryText(s,modeLabel)
            if(text.toString()!=display) text=display
            return
        }
        val limit = if(compact) 2 else 4
        val display = buildString {
            append("MASTER AI DIRECTOR • สถานะจริง")
            if(s.active.isEmpty()) append("\nไม่มีการประมวลผล AI ที่ตรวจพบ")
            else {
                for(e in s.active.takeLast(limit)) append("\n${e.brain} • ${e.work.label} • ${e.stage.label} • ${seconds(e.elapsedMs)} วิ")
                if(s.active.size > limit) append("\nมีอีก ${s.active.size-limit} ขั้นตอน")
            }
            s.quality?.let { append("\nตรวจล่าสุด: ${it.brain} • ${it.outcome?.label} • ${seconds(it.elapsedMs)} วิ") }
            s.last?.let { append("\nงานล่าสุด: ${it.brain} • ${it.outcome?.label} • ${seconds(it.elapsedMs)} วิ") }
            s.switched?.let { append("\nสลับล่าสุด: ${it.from} → ${it.to}") }
            append("\nคำขอ API ที่ตรวจนับได้ในโปรเซสนี้: ${s.total}")
            if(s.attempts.isNotEmpty() && !compact) {
                for((api,count) in s.attempts) append("\n${api.provider} ${api.method.name}: $count")
            }
            if(!compact) append("\nนับการพยายามส่งจริง (รวม retry) ไม่ใช่เครดิต • ไม่รวมแอปภายนอก")
        }
        if(text.toString() != display) text = display
    }
    companion object {
        /** No readiness claim: only the ledger's observed activity is summarized here. */
        fun summaryText(s: AiStatusLedger.Snapshot, mode: String): String = buildString {
            append("MASTER AI DIRECTOR ›\n")
            val active=s.active.lastOrNull()
            if(active!=null) {
                append(active.brain).append(" • ").append(active.stage.label)
                if(s.active.size>1) append(" (+").append(s.active.size-1).append(")")
            } else {
                append("รอรับคำสั่ง")
                if(mode.isNotBlank()) append(" • ").append(mode)
            }
        }
    }
}
