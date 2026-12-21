package com.pearparinya.automovie

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Six direct production entry points. Native layouts retain font scaling and accessibility. */
internal object DirectorHomeGrid {
    data class Tile(val label:String,val description:String,val lines:String,val icon:Int,val top:Int,val bottom:Int,val edge:Int)
    val tiles=listOf(
        Tile("โปรเจกต์ของฉัน","เปิดเรื่อง • ทำงานต่อ","โปรเจกต์\nของฉัน",R.drawable.home_project,0xff114b95.toInt(),0xff071c42.toInt(),0xff40cfff.toInt()),
        Tile("คลัง MASTER","ตัวละคร • ชุด • อุปกรณ์","คลัง\nMASTER",R.drawable.home_master,0xff7535aa.toInt(),0xff251349.toInt(),0xffd29aff.toInt()),
        Tile("คำสั่งสร้างภาพ","คำสั่งภาพรายซีน","คำสั่ง\nสร้างภาพ",R.drawable.home_image,0xffa55c12.toInt(),0xff472008.toInt(),0xffffcc65.toInt()),
        Tile("คำสั่ง Flow","คำสั่งสร้างวิดีโอ","คำสั่ง\nFlow",R.drawable.home_flow,0xff743493.toInt(),0xff301445.toInt(),0xffec8af4.toInt()),
        Tile("นำเข้าไฟล์","บท • ภาพ • วิดีโอ","นำเข้า\nไฟล์",R.drawable.home_import,0xff096c94.toInt(),0xff08334e.toInt(),0xff64dfff.toInt()),
        Tile("สื่อพร้อมโพสต์","ภาพ • แคปชั่น • SEO","สื่อพร้อม\nโพสต์",R.drawable.home_social,0xff384ca5.toInt(),0xff151c50.toInt(),0xff9caaff.toInt())
    )
    fun create(context:Context,actions:List<()->Unit>):LinearLayout {
        require(actions.size==tiles.size)
        fun dp(n:Int)=(n*context.resources.displayMetrics.density+0.5f).toInt()
        fun surface(top:Int,bottom:Int,edge:Int,radius:Int)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(top,bottom)).apply {
            cornerRadius=dp(radius).toFloat(); setStroke(dp(1),edge)
        }
        return LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            tag="director_home_grid"
            val config=context.resources.configuration
            val columns=if(config.screenWidthDp<=360 || config.fontScale>=1.3f) 2 else 3
            tiles.chunked(columns).forEachIndexed { rowIndex,group ->
                val row=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; isBaselineAligned=false; tag="director_home_row_"+rowIndex }
                group.forEachIndexed { col,tile ->
                    val index=rowIndex*columns+col
                    val card=LinearLayout(context).apply {
                        orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER_HORIZONTAL
                        minimumHeight=dp(120); setPadding(dp(4),dp(5),dp(4),dp(8))
                        background=surface(tile.top,tile.bottom,tile.edge,15)
                        isClickable=true; isFocusable=true
                        tag="director_home_tile_"+(index+1)
                        contentDescription=tile.label+" • "+tile.description
                        setOnClickListener { actions[index]() }
                    }
                    card.addView(TextView(context).apply {
                        text="%02d".format(java.util.Locale.ROOT,index+1)
                        textSize=DirectorUiMetrics.STATUS; setTextColor(Color.WHITE); setTypeface(null,Typeface.BOLD)
                        gravity=Gravity.CENTER; setPadding(dp(5),dp(2),dp(5),dp(2))
                        background=surface(tile.top,tile.bottom,tile.edge,8)
                        importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },LinearLayout.LayoutParams(-2,-2).apply { gravity=Gravity.START })
                    card.addView(ImageView(context).apply {
                        setImageResource(tile.icon); scaleType=ImageView.ScaleType.CENTER_CROP
                        background=GradientDrawable().apply { cornerRadius=dp(8).toFloat(); setColor(Color.TRANSPARENT) }
                        clipToOutline=true
                        contentDescription=null; importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },LinearLayout.LayoutParams(-1,dp(64)).apply { topMargin=dp(3); bottomMargin=dp(4) })
                    card.addView(TextView(context).apply {
                        text=tile.lines; textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(Color.WHITE)
                        setTypeface(null,Typeface.BOLD); gravity=Gravity.CENTER
                        importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },LinearLayout.LayoutParams(-1,-2))
                    row.addView(card,LinearLayout.LayoutParams(0,-1,1f).apply {
                        if(col>0) marginStart=dp(4)
                    })
                }
                addView(row,LinearLayout.LayoutParams(-1,-2).apply { if(rowIndex>0) topMargin=dp(6) })
            }
        }
    }

    // Shared presentation for the real studio and library routes; no numbered decoration.
    fun menu(context:Context,actions:List<Pair<String,()->Unit>>,art:List<Int>):LinearLayout {
        val config=context.resources.configuration
        val columns=if(config.screenWidthDp<=320 || config.fontScale>=1.3f) 1 else 2
        return actionGrid(context,actions,art,columns,false)
    }

    /** Home has exactly two columns; cards grow vertically for larger fonts. */
    fun homeMenu(context:Context,actions:List<Pair<String,()->Unit>>,art:List<Int>):LinearLayout =
        actionGrid(context,actions,art,2,true)

    private fun actionGrid(context:Context,actions:List<Pair<String,()->Unit>>,art:List<Int>,
                           columns:Int,home:Boolean):LinearLayout {
        require(actions.size==art.size)
        fun dp(n:Int)=(n*context.resources.displayMetrics.density+0.5f).toInt()
        return LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            if(home) tag="director_home_actions"
            actions.indices.chunked(columns).forEach { group ->
                val row=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; isBaselineAligned=false }
                group.forEachIndexed { col,index ->
                    val (label,action)=actions[index]
                    val tile=tiles[art[index]]
                    val card=LinearLayout(context).apply {
                        orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER
                        minimumHeight=dp(if(home) 84 else 96); setPadding(dp(8),dp(6),dp(8),dp(8))
                        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(tile.top,tile.bottom)).apply {
                            cornerRadius=dp(14).toFloat()
                        }
                        isClickable=true; isFocusable=true; contentDescription=label
                        setOnClickListener { action() }
                    }
                    card.addView(ImageView(context).apply {
                        setImageResource(tile.icon); scaleType=ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },LinearLayout.LayoutParams(-1,dp(if(home) 44 else 52)))
                    card.addView(TextView(context).apply {
                        text=label; textSize=DirectorUiMetrics.DESCRIPTION; setTextColor(Color.WHITE)
                        gravity=Gravity.CENTER; setPadding(0,dp(6),0,0)
                        setTypeface(null,Typeface.BOLD)
                        importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },LinearLayout.LayoutParams(-1,-2))
                    row.addView(card,LinearLayout.LayoutParams(0,-1,1f).apply { if(col>0) marginStart=dp(8) })
                }
                addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
            }
        }
    }
}
