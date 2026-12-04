package com.vexo.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.saveable.rememberSaveable
import com.vexo.studio.ui.components.StudioIcons
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.vexo.studio.data.SavedPresetEntry
import com.vexo.studio.ui.StudioViewModel
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text

@androidx.media3.common.util.UnstableApi
@Composable
internal fun SavedPresetLibraryPanel(vm:StudioViewModel,allowSave:Boolean=true){
    val palette=LocalVexoPalette.current
    val entries by vm.savedPresets.collectAsState()
    val context=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){
            val name=runCatching{DocumentFile.fromSingleUri(context,uri)?.name}.getOrNull()?:"Imported preset"
            vm.addPresetFileToLibrary(uri,name)
        }
    }
    var query by rememberSaveable{mutableStateOf("")}
    val filtered=entries.filter{it.name.contains(query.trim(),ignoreCase=true)}
    var deleteTarget by remember{mutableStateOf<SavedPresetEntry?>(null)}
    val recent = if (query.isBlank()) filtered.firstOrNull() else null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(palette.shape)
                .background(Brush.horizontalGradient(listOf(palette.accent.copy(alpha = .12f), palette.panelElevated)))
                .border(1.dp, palette.border, palette.shape).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PresetLibraryIcon(StudioIcons.Folder)
                Column(Modifier.weight(1f)) {
                    Text("MY PRESETS", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                    Text(if (entries.isEmpty()) "Save a design to reuse it later." else "${entries.size} saved designs",
                        style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = allowSave && LibraryWorkspaceGrid.savedPresetColumns(
                    maxWidth.value / LocalDensity.current.fontScale.coerceAtLeast(1f)
                ) > 1
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PresetLibraryAction("SAVE PRESET", StudioIcons.Save, Modifier.weight(1f), vm::savePresetToLibrary)
                        PresetLibraryAction("ADD FILE", StudioIcons.Import, Modifier.weight(1f)) { picker.launch(arrayOf("*/*")) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (allowSave) PresetLibraryAction("SAVE PRESET", StudioIcons.Save, Modifier.fillMaxWidth(), vm::savePresetToLibrary)
                        PresetLibraryAction("ADD FILE", StudioIcons.Import, Modifier.fillMaxWidth()) { picker.launch(arrayOf("*/*")) }
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            Text("Add an existing VEX, VIXO or supported VIZ file to start your collection.",
                modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary)
        } else {
            CompactStudioSearch(query, { query = it.take(80) }, "Search my presets", Modifier.fillMaxWidth())
        }
        if (entries.isNotEmpty() && filtered.isEmpty()) Text("No matching presets",
            style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)

        // One prominent recent card, then compact cards that reflow with the pane.
        recent?.let { entry ->
            SavedPresetCard(entry, Modifier.fillMaxWidth(), { vm.applySavedPreset(entry.id) },
                { deleteTarget = entry }, featured = true)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = LibraryWorkspaceGrid.savedPresetColumns(
                maxWidth.value / LocalDensity.current.fontScale.coerceAtLeast(1f)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (recent == null) filtered else filtered.drop(1)).chunked(columns).forEach { entriesInRow ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entriesInRow.forEach { entry ->
                            key(entry.id) {
                                SavedPresetCard(entry, Modifier.weight(1f), { vm.applySavedPreset(entry.id) }, { deleteTarget = entry })
                            }
                        }
                        repeat(columns - entriesInRow.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    deleteTarget?.let{entry->
        AlertDialog(onDismissRequest={deleteTarget=null},title={Text("REMOVE SAVED PRESET?")},
            text={Text("Remove "+entry.name+" from the app library? Exported files and saved projects remain unchanged.")},
            confirmButton={TextButton(onClick={vm.deleteSavedPreset(entry.id);deleteTarget=null}){Text("REMOVE",color=palette.danger)}},
            dismissButton={TextButton(onClick={deleteTarget=null}){Text("CANCEL")}})
    }
}


@Composable
private fun PresetLibraryIcon(icon: ImageVector) {
    val palette = LocalVexoPalette.current
    Box(Modifier.size(32.dp).clip(palette.buttonShape).background(palette.accent.copy(alpha = .15f)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun PresetLibraryAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalVexoPalette.current
    OutlinedButton(onClick = onClick, modifier = modifier, shape = palette.buttonShape,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SavedPresetCard(
    entry: SavedPresetEntry,
    modifier: Modifier,
    apply: () -> Unit,
    remove: () -> Unit,
    featured: Boolean = false
) {
    val palette = LocalVexoPalette.current
    val size = remember(entry.bytes) {
        if (entry.bytes < 1048576L) "${(entry.bytes / 1024L).coerceAtLeast(1)} KB"
        else "${java.text.DecimalFormat("0.##").format(entry.bytes / 1048576.0)} MB"
    }
    Column(
        modifier.clip(palette.shape).background(if (featured) palette.panelElevated else palette.glassPanel)
            .border(1.dp, if (featured) palette.accent.copy(alpha = .4f) else palette.border, palette.shape)
            .padding(start = 9.dp, end = 5.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            PresetLibraryIcon(StudioIcons.Grid)
            if (featured) Text("MOST RECENT", style = MaterialTheme.typography.labelSmall, color = palette.accent)
        }
        Text(entry.name, style = if (featured) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
            color = palette.textPrimary, maxLines = 2, minLines = if (featured) 1 else 2, overflow = TextOverflow.Ellipsis)
        Text(size, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = apply, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp)) {
                Icon(StudioIcons.Play, null, tint = palette.accent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text("APPLY", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            IconButton(onClick = remove, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Delete, "Remove ${entry.name}", tint = palette.danger, modifier = Modifier.size(18.dp))
            }
        }
    }
}
