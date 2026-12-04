package com.vexo.studio

import com.vexo.studio.model.AnchorMode
import com.vexo.studio.ui.components.CreativeInspectorLayoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class CreativeInspectorLayoutPolicyTest {
    @Test fun adaptsTileCountToPhonePaneAndFontScale() {
        assertEquals(1, CreativeInspectorLayoutPolicy.columns(210f, 1f))
        assertEquals(2, CreativeInspectorLayoutPolicy.columns(270f, 1f))
        assertEquals(3, CreativeInspectorLayoutPolicy.columns(420f, 1f))
        assertEquals(1, CreativeInspectorLayoutPolicy.columns(270f, 1.5f))
        assertEquals(1, CreativeInspectorLayoutPolicy.columns(Float.NaN, 1f))
    }

    @Test fun pixelNudgesStaySequentialAtCommonExportSizes() {
        for (size in listOf(648, 1080, 1920, 2160, 3840)) {
            val axis = CreativeInspectorLayoutPolicy.axis(size, AnchorMode.UNSET)
            var stored = axis.toStored(10)
            for (pixel in 11..20) {
                stored = axis.nudge(stored, 1)
                assertEquals(pixel, axis.display(stored))
            }
            for (pixel in 19 downTo 10) {
                stored = axis.nudge(stored, -1)
                assertEquals(pixel, axis.display(stored))
            }
        }
    }

    @Test fun displayAndExactInputRespectTheExistingAnchor() {
        val left = CreativeInspectorLayoutPolicy.axis(1920, AnchorMode.START)
        val right = CreativeInspectorLayoutPolicy.axis(1920, AnchorMode.END)
        assertEquals(0, left.display(.5f))
        assertEquals(1920, right.display(.5f))
        assertEquals(.5f, left.toStored(0), 0f)
        assertEquals(.5f, right.toStored(1920), 0f)
        assertEquals(-1f, left.nudge(-1f, -1), 0f)
        assertEquals(2f, right.nudge(2f, 1), 0f)
    }
}
