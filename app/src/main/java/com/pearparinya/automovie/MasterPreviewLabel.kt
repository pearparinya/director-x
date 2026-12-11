package com.pearparinya.automovie

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo

/** A measured software-rendered label for devices that blank native dialog text. */
internal class MasterPreviewLabel(context:Context, private val value:String, sizeSp:Float, color:Int, bold:Boolean=false):View(context) {
    private val inset=(8*resources.displayMetrics.density).toInt()
    private val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color=color
        textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,sizeSp,resources.displayMetrics)
        typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    private var layout:StaticLayout?=null
    init {
        setLayerType(LAYER_TYPE_SOFTWARE,null)
        contentDescription=value
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val wanted=(paint.measureText(value.take(80))+2*inset).toInt().coerceAtLeast(suggestedMinimumWidth)
        val measured=resolveSize(wanted,widthMeasureSpec)
        layout=StaticLayout.Builder.obtain(value,0,value.length,paint,(measured-2*inset).coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build()
        setMeasuredDimension(measured,resolveSize(maxOf(suggestedMinimumHeight,(layout?.height ?: 0)+2*inset),heightMeasureSpec))
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val l=layout ?: return
        canvas.save()
        canvas.translate(inset.toFloat(),maxOf(inset,(height-l.height)/2).toFloat())
        l.draw(canvas)
        canvas.restore()
    }
    override fun onInitializeAccessibilityNodeInfo(info:AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className=if(isClickable) "android.widget.Button" else "android.widget.TextView"
        info.text=value
    }
}
