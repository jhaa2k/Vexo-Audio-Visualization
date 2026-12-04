package com.vexo.studio.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vexo.studio.engine.scene.SurfaceProjectionMath
import com.vexo.studio.model.SurfacePoint
import com.vexo.studio.model.SurfaceProjection
import com.vexo.studio.ui.components.StudioSlider
import com.vexo.studio.ui.components.SurfaceCornerPadPolicy
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text

internal val WallPerspective = SurfaceProjection(
    SurfacePoint(.12f, .12f), SurfacePoint(.87f, .28f),
    SurfacePoint(.87f, .75f), SurfacePoint(.12f, .90f)
)
private val FloorPerspective = SurfaceProjection(
    SurfacePoint(.29f, .46f), SurfacePoint(.71f, .46f),
    SurfacePoint(.96f, .92f), SurfacePoint(.04f, .92f)
)
internal val SurfaceProjectionDraftSaver = listSaver<SurfaceProjection, Float>(
    save = { surface -> surface.corners().flatMap { listOf(it.x, it.y) } },
    restore = { values ->
        if (values.size != 8) null else SurfaceProjection(
            SurfacePoint(values[0], values[1]), SurfacePoint(values[2], values[3]),
            SurfacePoint(values[4], values[5]), SurfacePoint(values[6], values[7])
        ).takeIf(SurfaceProjectionMath::isValid)
    }
)
private val CornerLabels = listOf("Top left", "Top right", "Bottom right", "Bottom left")
private val CornerShortLabels = listOf("TL", "TR", "BR", "BL")

@Composable
internal fun SurfaceProjectionControls(
    surface: SurfaceProjection,
    onChange: (SurfaceProjection, Boolean) -> Unit,
    onCommit: () -> Unit = {}
) {
    val palette = LocalVexoPalette.current
    var corner by rememberSaveable { mutableIntStateOf(0) }
    Text(
        "Drag a corner to shape the projection, or enter its X and Y below.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextButton(onClick = { onChange(WallPerspective, true) }) { Text("Wall") }
        TextButton(onClick = { onChange(FloorPerspective, true) }) { Text("Floor") }
        TextButton(onClick = { onChange(SurfaceProjection(), true) }) { Text("Reset") }
    }
    SurfaceCornerPad(surface, corner, { corner = it }, { onChange(it, false) }, onCommit)
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(0, 1, 3, 2).forEach { index ->
            val active = index == corner
            Box(
                Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    .clip(palette.buttonShape)
                    .background(if (active) palette.accent.copy(alpha = .15f) else palette.panel)
                    .border(1.dp, if (active) palette.accent else palette.border, palette.buttonShape)
                    .selectable(active, role = Role.Tab) { corner = index }
                    .semantics { contentDescription = CornerLabels[index] },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    CornerShortLabels[index], style = MaterialTheme.typography.labelMedium,
                    color = if (active) palette.accent else palette.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Clip
                )
            }
        }
    }

    Text(
        CornerLabels[corner], style = MaterialTheme.typography.labelMedium,
        color = palette.textPrimary, modifier = Modifier.padding(top = 6.dp)
    )
    val point = surface.corners()[corner]
    val neutral = SurfaceProjection().corners()[corner]
    fun edit(next: SurfacePoint) {
        val candidate = surface.withCorner(corner, next)
        if (SurfaceProjectionMath.isValid(candidate)) onChange(candidate, false)
    }
    key(corner) {
        StudioSlider("Corner X", point.x, SurfaceCornerPadPolicy.min, SurfaceCornerPadPolicy.max, neutral.x, "", .005f,
            onValueChange = { edit(point.copy(x = it)) }, onCommit = onCommit)
        StudioSlider("Corner Y", point.y, SurfaceCornerPadPolicy.min, SurfaceCornerPadPolicy.max, neutral.y, "", .005f,
            onValueChange = { edit(point.copy(y = it)) }, onCommit = onCommit)
    }
}

@Composable
private fun SurfaceCornerPad(
    surface: SurfaceProjection,
    selectedCorner: Int,
    onSelect: (Int) -> Unit,
    onChange: (SurfaceProjection) -> Unit,
    onCommit: () -> Unit
) {
    val palette = LocalVexoPalette.current
    val latestSurface by rememberUpdatedState(surface)
    val latestSelected by rememberUpdatedState(selectedCorner)
    val select by rememberUpdatedState(onSelect)
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val shape = palette.buttonShape
    Canvas(
        Modifier.fillMaxWidth().height(108.dp).clip(shape).background(palette.panel)
            .border(1.dp, palette.border, shape).padding(10.dp)
            .semantics { contentDescription = "Projection corner pad. Select a corner below for precise controls." }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val initial = latestSurface.corners().map { padPoint(it, width, height) }
                    val index = initial.indices.sortedBy { it != latestSelected }.minByOrNull {
                        (initial[it] - down.position).getDistanceSquared()
                    } ?: return@awaitEachGesture
                    val touchRadius = 24.dp.toPx()
                    if ((initial[index] - down.position).getDistanceSquared() > touchRadius * touchRadius) {
                        return@awaitEachGesture
                    }

                    val grabOffset = initial[index] - down.position
                    var draft = latestSurface
                    var changed = false
                    down.consume()
                    select(index)
                    try {
                        drag(down.id) { movement ->
                            val cursor = movement.position + grabOffset
                            val newPoint = SurfacePoint(
                                SurfaceCornerPadPolicy.coordinate(cursor.x / width),
                                SurfaceCornerPadPolicy.coordinate(cursor.y / height)
                            )
                            val next = draft.withCorner(index, newPoint)
                            if (next != draft && SurfaceProjectionMath.isValid(next)) {
                                changed = true
                                draft = next
                                change(next)
                            }
                            movement.consume()
                        }
                    } finally {
                        if (changed) commit()
                    }
                }
            }
    ) {
        val corners = surface.corners().map { padPoint(it, size.width, size.height) }
        val topLeft = padPoint(SurfacePoint(0f, 0f), size.width, size.height)
        val bottomRight = padPoint(SurfacePoint(1f, 1f), size.width, size.height)
        drawRect(
            palette.textSecondary.copy(alpha = .45f), topLeft,
            Size(bottomRight.x - topLeft.x, bottomRight.y - topLeft.y),
            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        )
        val quad = Path().apply {
            moveTo(corners[0].x, corners[0].y)
            for (i in 1..3) lineTo(corners[i].x, corners[i].y)
            close()
        }
        drawPath(quad, palette.accent.copy(alpha = .16f))
        drawPath(quad, palette.accent, style = Stroke(1.5.dp.toPx()))
        corners.forEachIndexed { i, point ->
            drawCircle(palette.panel, 7.dp.toPx(), point)
            drawCircle(if (i == selectedCorner) palette.accent else palette.textPrimary, 5.dp.toPx(), point)
        }
    }
}

private fun padPoint(point: SurfacePoint, width: Float, height: Float) =
    Offset(SurfaceCornerPadPolicy.fraction(point.x) * width, SurfaceCornerPadPolicy.fraction(point.y) * height)
