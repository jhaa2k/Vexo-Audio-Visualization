package com.vexo.studio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScatterPlot
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vexo.studio.export.ExportEncoderPolicy
import com.vexo.studio.model.LayerCommon
import com.vexo.studio.model.VexoProject
import com.vexo.studio.ui.components.CreativeInspectorLayoutPolicy
import com.vexo.studio.ui.components.NumericStepButton
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text

internal class InspectorSection(
    val title: String,
    val expanded: Boolean,
    val onToggle: () -> Unit,
    val content: @Composable () -> Unit
)

private fun isFeaturedSection(title: String): Boolean =
    title.equals("General & Transform", ignoreCase = true) || title.equals("General & Spectrum", ignoreCase = true)

private data class TileStyle(val icon: ImageVector, val light: Long, val dark: Long)

private val structureTile = TileStyle(Icons.Default.Layers, 0xFF345D8A, 0xFF9CC9FF)
private val motionTile = TileStyle(Icons.Default.Animation, 0xFF6B4399, 0xFFCAB0FF)
private val appearanceTile = TileStyle(Icons.Default.Palette, 0xFF985632, 0xFFFFBB97)
private val audioTile = TileStyle(Icons.Default.GraphicEq, 0xFF3B6A31, 0xFFB1E299)
private val toolTile = TileStyle(Icons.Default.Tune, 0xFF246C68, 0xFF8CDCDA)

private fun tileStyle(title: String): TileStyle {
    val name = title.lowercase()
    fun has(vararg words: String) = words.any { it in name }
    return when {
        has("import") -> toolTile.copy(icon = Icons.Default.FileUpload)
        has("linked files") -> structureTile.copy(icon = Icons.Default.Collections)
        has("texture", "vignette", "radial glow", "pure white", "solid black") -> appearanceTile.copy(icon = Icons.Default.Texture)
        has("projection", "perspective") -> motionTile.copy(icon = Icons.Default.ViewInAr)
        has("transform", "geometry", "shape") -> structureTile.copy(icon = Icons.Default.CropFree)
        has("font", "typography") -> structureTile.copy(icon = Icons.Default.TextFields)
        has("timing") -> motionTile.copy(icon = Icons.Default.Timer)
        has("keyframe", "motion", "animation") -> motionTile
        has("emission", "emitter", "particle") -> motionTile.copy(icon = Icons.Default.ScatterPlot)
        has("gradients") -> appearanceTile.copy(icon = Icons.Default.Gradient)
        has("color", "tint", "fill", "stroke") -> appearanceTile
        has("mask", "filtering") -> toolTile.copy(icon = Icons.Default.FilterAlt)
        has("blur") -> motionTile.copy(icon = Icons.Default.BlurOn)
        has("mirror", "channel offsets", "distortion") -> motionTile.copy(icon = Icons.Default.InvertColors)
        has("spectrum", "audio") -> audioTile
        has("wave") -> audioTile.copy(icon = Icons.Default.ShowChart)
        has("envelope", "peak") -> audioTile.copy(icon = Icons.Default.AutoGraph)
        has("source & fitting", "image") -> structureTile.copy(icon = Icons.Default.Image)
        has("creative", "procedural", "feathered") -> motionTile.copy(icon = Icons.Default.AutoAwesome)
        has("source", "secondary", "primary") -> structureTile
        else -> toolTile
    }
}

@Composable
internal fun InspectorSectionGrid(sections: List<InspectorSection>, query: String) {
    val palette = LocalVexoPalette.current
    val candidates = sections.filter { query.isBlank() || InspectorSearch.matches(it.title, query) }
    if (candidates.isEmpty()) {
        Text("No matching sections", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        return
    }
    // Lead with the primary edit surface. Other tools retain their existing order.
    val (featured, compact) = candidates.partition { isFeaturedSection(it.title) }
    val opened = candidates.firstOrNull { it.expanded }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = inspectorColumns(maxWidth.value)
        val rows = CreativeInspectorLayoutPolicy.rows(featured + compact, columns) { isFeaturedSection(it.title) }
        val openedRow = rows.indexOfFirst { row -> row.any { it === opened } }
        // While the primary tool is open, leave a row of tool shortcuts above
        // its controls. A long transform drawer must not hide the grid at first launch.
        val detailsRow = if (openedRow == 0 && featured.isNotEmpty() && rows.size > 1) 1 else openedRow
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEachIndexed { index, row ->
                key(row.first().title) {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { item ->
                            key(item.title) {
                                InspectorTile(
                                    title = item.title,
                                    active = item === opened,
                                    onClick = item.onToggle,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    subtitle = when {
                                        item.title.equals("General & Transform", ignoreCase = true) -> "Position, scale, rotation & blend"
                                        item.title.equals("General & Spectrum", ignoreCase = true) -> "Sampling, FFT & smoothing"
                                        else -> null
                                    },
                                    disclosure = true,
                                    featured = row.size == 1
                                )
                            }
                        }
                    }
                    opened?.takeIf { index == detailsRow }?.let { item ->
                        key(item.title, "details") {
                            Column(
                                Modifier.fillMaxWidth().clip(palette.shape)
                                    .background(palette.panel)
                                    .border(1.dp, palette.accent.copy(alpha = .35f), palette.shape)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) { item.content() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun inspectorColumns(widthDp: Float): Int = CreativeInspectorLayoutPolicy.columns(
    widthDp, LocalDensity.current.fontScale * (MaterialTheme.typography.labelMedium.fontSize.value / 11f)
)

@Composable
internal fun InspectorTile(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    disclosure: Boolean = false,
    featured: Boolean = false
) {
    val palette = LocalVexoPalette.current
    val style = tileStyle(title)
    val tint = Color(if (palette.panel.luminance() > .45f) style.light else style.dark)
    val card = modifier.heightIn(min = if (featured) 64.dp else 74.dp)
        .clip(palette.shape)
        .background(if (active || featured) palette.glassElevated else palette.glassPanel)
        .background(tint.copy(alpha = if (active) .12f else if (featured) .055f else 0f))
        .border(1.dp, if (active) tint.copy(alpha = .75f) else palette.border, palette.shape)
        .semantics {
            if (disclosure) stateDescription = if (active) "Expanded" else "Collapsed"
            else if (active) selected = true
        }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 8.dp)
    if (featured) {
        Row(card, horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            InspectorGlyph(style.icon, tint, featured = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                InspectorTileText(title, subtitle, tint = if (active) tint else null, featured = true)
            }
            InspectorStateIcon(active, disclosure, tint)
        }
    } else {
        Column(card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorGlyph(style.icon, tint, featured = false)
                InspectorStateIcon(active, disclosure, tint)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                InspectorTileText(title, subtitle, tint = if (active) tint else null, featured = false)
            }
        }
    }
}

@Composable
private fun InspectorGlyph(icon: ImageVector, tint: Color, featured: Boolean) {
    Box(
        Modifier.size(if (featured) 35.dp else 28.dp)
            .clip(LocalVexoPalette.current.buttonShape)
            .background(tint.copy(alpha = .15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, modifier = Modifier.size(if (featured) 21.dp else 16.dp), tint = tint)
    }
}

@Composable
private fun InspectorTileText(title: String, subtitle: String?, tint: Color?, featured: Boolean) {
    val palette = LocalVexoPalette.current
    Text(
        title, maxLines = 3, overflow = TextOverflow.Ellipsis,
        style = if (featured) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
        color = tint ?: palette.textPrimary
    )
    subtitle?.let {
        Text(
            it, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall, color = palette.textSecondary
        )
    }
}

@Composable
private fun InspectorStateIcon(active: Boolean, disclosure: Boolean, tint: Color) {
    val icon = when {
        disclosure && active -> Icons.Default.ExpandLess
        disclosure -> Icons.Default.ExpandMore
        active -> Icons.Default.CheckCircle
        else -> return
    }
    Icon(
        icon, null, modifier = Modifier.size(16.dp),
        tint = if (active) tint else LocalVexoPalette.current.textSecondary
    )
}

@Composable
internal fun <T> InspectorTileGrid(
    entries: List<T>,
    featured: (T) -> Boolean = { false },
    content: @Composable (T, Modifier) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = inspectorColumns(maxWidth.value)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CreativeInspectorLayoutPolicy.rows(entries, columns, featured).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { entry -> content(entry, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
internal fun PreciseLayerPlacement(common: LayerCommon, project: VexoProject, onEdit: (((Float) -> Float)?, ((Float) -> Float)?) -> Unit) {
    val palette = LocalVexoPalette.current
    val ratio = project.exportSettings.aspectRatio
    val (width, height) = ExportEncoderPolicy.dimensions(ratio.widthRatio, ratio.heightRatio, project.exportSettings.resolution.shortSide)
    Column(
        Modifier.fillMaxWidth().clip(palette.shape).background(palette.panelElevated)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text("PRECISION PLACEMENT", color = palette.accent, style = MaterialTheme.typography.labelMedium)
        Text("Base pivot in pixels · $width × $height export canvas", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        val x = CreativeInspectorLayoutPolicy.axis(width, common.anchorX)
        val y = CreativeInspectorLayoutPolicy.axis(height, common.anchorY)
        key(common.id, "X", width, common.anchorX) {
            PlacementAxis("X", x, common.posX) { onEdit(it, null) }
        }
        key(common.id, "Y", height, common.anchorY) {
            PlacementAxis("Y", y, common.posY) { onEdit(null, it) }
        }
        Text(
            "Audio and keyframes can move the pivot from this base position.",
            style = MaterialTheme.typography.labelSmall, color = palette.textSecondary
        )
    }
}

@Composable
private fun PlacementAxis(label: String, axis: CreativeInspectorLayoutPolicy.PixelAxis, stored: Float, onEdit: ((Float) -> Float) -> Unit) {
    val palette = LocalVexoPalette.current
    var dialog by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val pixels = axis.display(stored)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        NumericStepButton(false, "Move $label minus one pixel", pixels > axis.min) {
            onEdit { axis.nudge(it, -1) }
        }
        TextButton(onClick = { draft = pixels.toString(); dialog = true }) {
            Text("$pixels px", color = palette.accent, maxLines = 1)
        }
        NumericStepButton(true, "Move $label plus one pixel", pixels < axis.max) {
            onEdit { axis.nudge(it, 1) }
        }
    }
    if (dialog) {
        val parsed = draft.trim().toIntOrNull()?.takeIf { it in axis.min..axis.max }
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("POSITION $label") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(12) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Pixels") },
                    supportingText = { Text("${axis.min} to ${axis.max} px") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = draft.isNotBlank() && parsed == null,
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(enabled = parsed != null, onClick = {
                    parsed?.let { pixels -> onEdit { axis.toStored(pixels) } }
                    dialog = false
                }) { Text("APPLY") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("CANCEL") } }
        )
    }
}
