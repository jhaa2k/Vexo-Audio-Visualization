package com.vexo.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
    var query by remember{mutableStateOf("")}
    val filtered=entries.filter{it.name.contains(query.trim(),ignoreCase=true)}
    var deleteTarget by remember{mutableStateOf<SavedPresetEntry?>(null)}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text("SAVED VIXO PRESETS · "+entries.size,style=MaterialTheme.typography.labelMedium,color=palette.accent)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            if(allowSave)TextButton(onClick=vm::savePresetToLibrary,modifier=Modifier.weight(1f)){Text("SAVE TO LIBRARY")}
            TextButton(onClick={picker.launch(arrayOf("*/*"))},modifier=Modifier.weight(1f)){Text("ADD PRESET FILE")}
        }
        if(entries.isEmpty())Text("No saved presets. Add an existing VEX, VIXO or supported VIZ file.",style=MaterialTheme.typography.bodySmall,color=palette.textSecondary)
        if(entries.isNotEmpty())CompactStudioSearch(query,{query=it.take(80)},"Search my presets",Modifier.fillMaxWidth())
        if(entries.isNotEmpty()&&filtered.isEmpty())Text("No matching presets",style=MaterialTheme.typography.bodySmall,color=palette.textSecondary)
        filtered.forEach{entry->
            key(entry.id){
                Row(Modifier.fillMaxWidth().background(palette.glassPanel,palette.shape).border(1.dp,palette.border,palette.shape).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(entry.name,style=MaterialTheme.typography.bodyMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text("VIXO · "+java.text.DecimalFormat("0.##").format(entry.bytes/1048576.0)+" MB",style=MaterialTheme.typography.labelSmall,color=palette.textSecondary)
                    }
                    TextButton(onClick={vm.applySavedPreset(entry.id)}){Text("APPLY")}
                    IconButton(onClick={deleteTarget=entry},modifier=Modifier.size(40.dp)){
                        Icon(Icons.Outlined.Delete,"Remove saved preset",tint=palette.danger,modifier=Modifier.size(18.dp))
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
