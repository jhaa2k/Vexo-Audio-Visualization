package com.vexo.studio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.vexo.studio.ui.theme.LocalVexoPalette

@Composable
internal fun CompactStudioSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    min: Float = 0f,
    max: Float = 1f,
    step: Float = 0f,
    enabled: Boolean = true,
    defaultValue: Float? = null,
    onCommit: () -> Unit = {},
    onCancel: () -> Unit = onCommit
) {
    val palette = LocalVexoPalette.current
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val cancel by rememberUpdatedState(onCancel)
    val scale = palette.controlScale
    val safe = SliderValuePolicy.safe(value, min, max, defaultValue ?: min)
    val range = (max - min).coerceAtLeast(.0001f)
    val currentValue by rememberUpdatedState(safe)
    val fraction = ((safe - min) / range).coerceIn(0f, 1f)
    fun quantize(raw: Float) = SliderValuePolicy.quantize(raw, min, max, step, defaultValue ?: min)
    fun valueAt(x: Float, width: Float, inset: Float): Float {
        val pad = inset.coerceAtMost(width / 2f)
        val position = ((x - pad) / (width - 2f * pad).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return quantize(min + range * position)
    }

    Canvas(
        modifier.semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(safe, min..max)
            if (enabled) setProgress {
                change(quantize(it))
                commit()
                true
            }
        }.pointerInput(enabled, min, max, step, defaultValue, scale) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onDoubleTap = defaultValue?.let { reset -> { _: Offset -> change(reset); commit() } },
                onTap = { point ->
                    change(valueAt(point.x, size.width.toFloat(), (9f * scale).dp.toPx()))
                    commit()
                }
            )
        }.pointerInput(enabled, min, max, step, defaultValue, scale) {
            if (!enabled) return@pointerInput
            var dragStartValue = 0f
            var dragDistance = 0f
            detectHorizontalDragGestures(
                onDragStart = {
                    dragStartValue = currentValue
                    dragDistance = 0f
                },
                onDragEnd = { commit() },
                onDragCancel = { cancel() }
            ) { event, delta ->
                event.consume()
                val inset = (9f * scale).dp.toPx()
                if (step > 0f) {
                    dragDistance += delta
                    val trackWidth = (size.width - 2f * inset).coerceAtLeast(1f)
                    change(quantize(dragStartValue + range * dragDistance / trackWidth))
                } else {
                    change(valueAt(event.position.x, size.width.toFloat(), inset))
                }
            }
        }
    ) {
        val pad = (9f * scale).dp.toPx().coerceAtMost(size.width / 2f)
        val y = size.height / 2f
        val width = size.width - 2f * pad
        val x = pad + width * fraction
        val stroke = (2.5f * scale).dp.toPx()
        drawLine(palette.border, Offset(pad, y), Offset(pad + width, y), stroke, cap = StrokeCap.Round)
        val steps = ((max - min) / step)
        val divisions = if (steps in 2f..20f && steps % 1f < .001f) steps.toInt() else 20
        for (i in 0..divisions) {
            val tx = pad + width * i / divisions
            val major = i == divisions || i % 5 == 0
            val length = if (major) 4f else 2f
            drawLine(
                palette.textSecondary.copy(alpha = if (major) .55f else .32f),
                Offset(tx, y - ((3f + length) * scale).dp.toPx()),
                Offset(tx, y - (3f * scale).dp.toPx()),
                1.dp.toPx()
            )
        }
        defaultValue?.let {
            val dx = pad + width * ((it - min) / range).coerceIn(0f, 1f)
            drawLine(palette.accent.copy(alpha = .8f), Offset(dx, y - (9f * scale).dp.toPx()),
                Offset(dx, y - (3f * scale).dp.toPx()), 1.dp.toPx())
        }
        if (enabled) {
            drawLine(palette.accent, Offset(pad, y), Offset(x, y), stroke, cap = StrokeCap.Round)
            drawCircle(palette.accent.copy(alpha = .22f), (8f * scale).dp.toPx(), Offset(x, y))
            drawCircle(palette.accent, (6.5f * scale).dp.toPx(), Offset(x, y))
            drawCircle(palette.accentOn, (2f * scale).dp.toPx(), Offset(x, y))
        }
    }
}
