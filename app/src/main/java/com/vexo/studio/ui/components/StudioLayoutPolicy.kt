package com.vexo.studio.ui.components

/** Use the actual preview pane width, not screen orientation, for controls. */
object StudioLayoutPolicy{
    fun compactToolbar(widthDp:Float):Boolean = !widthDp.isFinite() || widthDp<380f
    fun overflowHistory(widthDp:Float):Boolean = !widthDp.isFinite() || widthDp<260f
    fun splitWorkspace(widthDp:Float,landscape:Boolean):Boolean =
        widthDp.isFinite() && widthDp>=560f && (landscape||widthDp>=720f)
    /** Respect the requested share when possible, while reserving room for both panes. */
    fun splitPreviewShare(widthDp:Float,requested:Float):Float{
        val share=requested.takeIf{it.isFinite()}?.coerceIn(.30f,.65f)?:.41f
        if(!widthDp.isFinite()||widthDp<560f)return share
        val usable=widthDp-1f
        return share.coerceIn(240f/usable,1f-280f/usable)
    }
    fun compactNavigation(widthDp:Float,fontScale:Float):Boolean =
        !widthDp.isFinite() || widthDp<360f || (fontScale.isFinite()&&fontScale>1.2f&&widthDp<440f)
    fun sliderTouchHeight(scale:Float):Float =
        (40f*(scale.takeIf{it.isFinite()}?:1f).coerceIn(.85f,1.25f)).coerceAtLeast(40f)
}
