package com.pearparinya.automovie

internal object DirectorUiMetrics {
    const val DISPLAY = 22f
    const val ICON = 28f
    const val CHEVRON = 32f
    const val SECTION = 20f
    const val PRIMARY = 18f
    const val MENU = 17f
    const val CARD_TITLE = 16f
    const val DESCRIPTION = 13f
    const val STATUS = 12f
    fun stackHomeCards(widthDp:Int,fontScale:Float):Boolean = widthDp < 393 || fontScale >= 1.15f
}
