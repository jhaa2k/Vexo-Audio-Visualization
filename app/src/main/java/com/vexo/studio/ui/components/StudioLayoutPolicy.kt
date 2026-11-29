package com.vexo.studio.ui.components

/** Use the actual preview pane width, not screen orientation, for controls. */
object StudioLayoutPolicy{
    fun compactToolbar(widthDp:Float):Boolean = !widthDp.isFinite() || widthDp<380f
    fun sliderTouchHeight(scale:Float):Float =
        (40f*(scale.takeIf{it.isFinite()}?:1f).coerceIn(.85f,1.25f)).coerceAtLeast(40f)
}
