package com.vexo.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("PERSONAL LIBRARY", style = MaterialTheme.typography.labelMedium, color = palette.accent)
            Text("${filtered.size} / ${entries.size} presets", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (allowSave) TextButton(onClick = vm::savePresetToLibrary) { Text("SAVE PRESET") }
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("ADD PRESET FILE") }
        }
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxWidth().clip(palette.shape).background(palette.glassPanel)
                .border(1.dp, palette.border, palette.shape).padding(12.dp)) {
                Text("Create your collection", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                Text("Save the current design or add an existing VEX, VIXO or supported VIZ file.",
                    style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
            }
        } else {
            CompactStudioSearch(query, { query = it.take(80) }, "Search my presets", Modifier.fillMaxWidth().padding(vertical = 3.dp))
        }
        if (entries.isNotEmpty() && filtered.isEmpty()) Text("No matching presets",
            style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)

        // This panel shares the parent scroll with file and layer-library actions.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = LibraryWorkspaceGrid.savedPresetColumns(maxWidth.value)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.chunked(columns).forEach { entriesInRow ->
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
private fun SavedPresetCard(entry: SavedPresetEntry, modifier: Modifier, apply: () -> Unit, remove: () -> Unit) {
    val palette = LocalVexoPalette.current
    val size = remember(entry.bytes) { java.text.DecimalFormat("0.##").format(entry.bytes / 1048576.0) }
    Column(
        modifier.clip(palette.shape).background(palette.glassPanel)
            .border(1.dp, palette.border, palette.shape).padding(start = 8.dp, end = 4.dp, top = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(StudioIcons.Grid, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
        Text(entry.name, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(".VEX  ·  $size MB", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = apply, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text("APPLY", maxLines = 1)
            }
            IconButton(onClick = remove, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Delete, "Remove saved preset", tint = palette.danger, modifier = Modifier.size(18.dp))
            }
        }
    }
}
