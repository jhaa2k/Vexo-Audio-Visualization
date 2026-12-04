package com.vexo.studio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vexo.studio.export.ExportEncoderPolicy
import com.vexo.studio.model.LayerCommon
import com.vexo.studio.model.VexoProject
import com.vexo.studio.ui.components.CreativeInspectorLayoutPolicy
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text

internal class InspectorSection(
    val title: String,
    val expanded: Boolean,
    val onToggle: () -> Unit,
    val content: @Composable () -> Unit
)

@Composable
internal fun InspectorSectionGrid(sections: List<InspectorSection>, query: String) {
    val palette = LocalVexoPalette.current
    val visible = sections.filter { query.isBlank() || InspectorSearch.matches(it.title, query) }
    if (visible.isEmpty()) {
        Text("No matching sections", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        return
    }
    // A full-width drawer under its row gives each editor the entire pane,
    // while all other tools remain recognizable grid tiles.
    val opened = visible.firstOrNull { it.expanded }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = CreativeInspectorLayoutPolicy.columns(maxWidth.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            visible.chunked(columns).forEach { row ->
                key(row.first().title) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { item ->
                            key(item.title) {
                                InspectorTile(
                                    title = item.title,
                                    active = item === opened,
                                    onClick = item.onToggle,
                                    modifier = Modifier.weight(1f),
                                    disclosure = true
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    opened?.takeIf(row::contains)?.let { item ->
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
internal fun InspectorTile(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    disclosure: Boolean = false
) {
    val palette = LocalVexoPalette.current
    Row(
        modifier.heightIn(min = 56.dp).clip(palette.shape)
            .background(if (active) palette.accent.copy(alpha = .12f) else palette.glassPanel)
            .border(1.dp, if (active) palette.accent.copy(alpha = .7f) else palette.border, palette.shape)
            .then(if (disclosure) Modifier.semantics { stateDescription = if (active) "Expanded" else "Collapsed" } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) palette.accent else palette.textPrimary)
            if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
        if (disclosure) {
            Icon(if (active) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null,
                modifier = Modifier.size(17.dp), tint = palette.textSecondary)
        }
    }
}

@Composable
internal fun <T> InspectorTileGrid(
    entries: List<T>,
    content: @Composable (T, Modifier) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = CreativeInspectorLayoutPolicy.columns(maxWidth.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { entry -> content(entry, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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
        TextButton(
            enabled = pixels > axis.min,
            onClick = { onEdit { axis.nudge(it, -1) } },
            modifier = Modifier.semantics { contentDescription = "Move $label minus one pixel" }
        ) { Text("−1") }
        TextButton(onClick = { draft = pixels.toString(); dialog = true }) {
            Text("$pixels px", color = palette.accent, maxLines = 1)
        }
        TextButton(
            enabled = pixels < axis.max,
            onClick = { onEdit { axis.nudge(it, 1) } },
            modifier = Modifier.semantics { contentDescription = "Move $label plus one pixel" }
        ) { Text("+1") }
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
