package com.vexo.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vexo.studio.engine.scene.SurfaceProjectionMath
import com.vexo.studio.model.SurfacePoint
import com.vexo.studio.model.SurfaceProjection
import com.vexo.studio.ui.components.StudioSlider

internal val WallPerspective = SurfaceProjection(
    SurfacePoint(.12f, .12f), SurfacePoint(.87f, .28f),
    SurfacePoint(.87f, .75f), SurfacePoint(.12f, .90f)
)
private val FloorPerspective = SurfaceProjection(
    SurfacePoint(.29f, .46f), SurfacePoint(.71f, .46f),
    SurfacePoint(.96f, .92f), SurfacePoint(.04f, .92f)
)

@Composable
internal fun SurfaceProjectionControls(
    surface: SurfaceProjection,
    onChange: (SurfaceProjection, Boolean) -> Unit,
    onCommit: () -> Unit = {}
) {
    var corner by rememberSaveable { mutableIntStateOf(0) }
    val names = listOf("Top left", "Top right", "Bottom right", "Bottom left")
    Text("Match the corners to a flat face. X runs left to right; Y runs top to bottom.",
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = { onChange(WallPerspective, true) }) { Text("Wall") }
        TextButton(onClick = { onChange(FloorPerspective, true) }) { Text("Floor") }
        TextButton(onClick = { onChange(SurfaceProjection(), true) }) { Text("Reset") }
    }
    listOf(listOf(0, 1), listOf(3, 2)).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { index ->
                TextButton(onClick = { corner = index }, modifier = Modifier.weight(1f)) {
                    Text(names[index], color = if (corner == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    val point = surface.corners()[corner]
    fun edit(next: SurfacePoint) {
        val candidate = surface.withCorner(corner, next)
        if (SurfaceProjectionMath.isValid(candidate)) onChange(candidate, false)
    }
    val neutral = SurfaceProjection().corners()[corner]
    StudioSlider("Corner X", point.x, -.25f, 1.25f, neutral.x, "", .005f,
        onValueChange = { edit(point.copy(x = it)) }, onCommit = onCommit)
    StudioSlider("Corner Y", point.y, -.25f, 1.25f, neutral.y, "", .005f,
        onValueChange = { edit(point.copy(y = it)) }, onCommit = onCommit)
}
