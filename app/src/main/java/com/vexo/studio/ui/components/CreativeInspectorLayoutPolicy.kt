package com.vexo.studio.ui.components

import com.vexo.studio.model.AnchorMode
import kotlin.math.roundToInt

internal object CreativeInspectorLayoutPolicy {
    fun columns(widthDp: Float, fontScale: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 1
        val font = fontScale.takeIf { it.isFinite() }?.coerceIn(1f, 2f) ?: 1f
        val minTileWidth = 115f * font
        return ((widthDp + 6f) / (minTileWidth + 6f)).toInt().coerceIn(1, 3)
    }

    fun axis(size: Int, anchor: AnchorMode): PixelAxis {
        val offset = when (anchor) {
            AnchorMode.START -> -.5f
            AnchorMode.CENTER, AnchorMode.UNSET -> 0f
            AnchorMode.END -> .5f
        }
        return PixelAxis(size.coerceAtLeast(1), offset)
    }

    /** Anchor-aware view of base transform coordinates; editing never changes the anchor or schema. */
    class PixelAxis internal constructor(private val size: Int, private val anchorOffset: Float) {
        val min = ((-1f + anchorOffset) * size).roundToInt()
        val max = ((2f + anchorOffset) * size).roundToInt()

        fun display(stored: Float): Int =
            ((stored.takeIf { it.isFinite() }?.coerceIn(-1f, 2f) ?: .5f) + anchorOffset)
                .times(size).roundToInt()

        fun toStored(pixels: Int): Float =
            (pixels.coerceIn(min, max) / size.toFloat() - anchorOffset).coerceIn(-1f, 2f)

        fun nudge(stored: Float, direction: Int): Float {
            val current = stored.takeIf { it.isFinite() }?.coerceIn(-1f, 2f) ?: .5f
            return (current + direction.coerceIn(-1, 1) / size.toFloat()).coerceIn(-1f, 2f)
        }
    }
}
