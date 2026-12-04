package com.vexo.studio.ui.screens

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import android.util.LruCache
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.vexo.studio.engine.scene.CanvasBackground
import com.vexo.studio.engine.scene.*
import com.vexo.studio.engine.gl.*
import com.vexo.studio.model.*
import com.vexo.studio.ui.StudioViewModel
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

/** Inline static gallery; the focused preview is the only live renderer for these cards. */
@androidx.media3.common.util.UnstableApi
@Composable
internal fun CreativePresetBrowser(vm: StudioViewModel) {
    val palette = LocalVexoPalette.current
    val templates = remember { vm.availableTemplates() }
    var query by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf(PresetCategory.ALL.name) }
    val category = PresetCategory.entries.firstOrNull { it.name == categoryName } ?: PresetCategory.ALL
    val filtered = remember(templates, query, category) {
        templates.filter { PresetPreviewData.matches(it, query, category) }
    }
    val grid = rememberLazyGridState()
    LaunchedEffect(query, category) { if (filtered.isNotEmpty()) grid.scrollToItem(0) }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedName?.let { name -> templates.firstOrNull { it.name == name } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("VISUAL LIBRARY", style = MaterialTheme.typography.labelMedium, color = palette.accent)
            Text("${filtered.size} / ${templates.size} presets", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
        CompactStudioSearch(query, { query = it.take(80) }, "Search presets, shapes or effects", Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PresetCategory.entries.forEach { cat ->
                FilterChip(selected = category == cat, onClick = { categoryName = cat.name },
                    label = { Text(cat.name.lowercase().replaceFirstChar { it.uppercaseChar() }) })
            }
        }
        if (filtered.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text("No matching presets", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                Text("Try another category or search term.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                TextButton(onClick = { query = ""; categoryName = PresetCategory.ALL.name }) { Text("RESET FILTERS") }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(116.dp), state = grid,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(filtered, key = { it.id }) { project ->
                    Column(Modifier.fillMaxWidth().clip(palette.shape).background(palette.glassPanel)
                        .border(1.dp, palette.border, palette.shape)
                        .clickable(role = Role.Button, onClickLabel = "Preview preset") { selectedName = project.name }) {
                        ProjectPresetThumbnail(project, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(project.name, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                            Text("${project.compositions.sumOf { it.layers.size }} layers", style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    selected?.let { project ->
        var animated by remember(project.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { selectedName = null },
            title = { Text(project.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val previewModifier = Modifier.fillMaxWidth().heightIn(max = 168.dp)
                        .aspectRatio(16f / 9f).clip(palette.shape)
                    if (animated) key(project.id) { AnimatedPresetPreview(project, previewModifier) }
                    else ProjectPresetThumbnail(project, previewModifier)
                    TextButton(onClick = { animated = !animated }) { Text(if (animated) "STOP DEMO" else "ANIMATE DEMO") }
                    Text("Applying changes this design, not your music or canvas ratio.",
                        style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                }
            },
            confirmButton = { TextButton(onClick = { selectedName = null; vm.applyPreset(project) }) { Text("APPLY PRESET") } },
            dismissButton = { TextButton(onClick = { selectedName = null }) { Text("CANCEL") } }
        )
    }
}

@Composable
private fun AnimatedPresetPreview(project:VexoProject,modifier:Modifier){
    var time by remember(project.id){mutableStateOf(0f)}
    LaunchedEffect(project.id){while(true){delay(50);time+=.05f}}
    val snapshot=remember(project,time){
        RenderSceneSnapshot(project,project.audioProviders.associate{it.index to PresetPreviewData.sample(it,time)},TrackMetadataSnapshot(title="DEMO TRACK",artist="VEXO STUDIO",positionMs=(time*1000).toLong(),durationMs=3600000),true,time,time)
    }
    VexoPreviewSurface(project.canvas.aspectRatio,snapshot,{_,_,_->},modifier,targetFps=20,renderScale=.75f)
}

private val presetThumbnails = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
}

@Composable
private fun ProjectPresetThumbnail(project:VexoProject,modifier:Modifier){
    // This cache is used only for shipped, read-only templates. Names are unique
    // in the app catalog and stable when its projects are recreated on rotation.
    val thumbnailKey = project.name
    val bitmap by produceState<Bitmap?>(presetThumbnails.get(thumbnailKey), thumbnailKey) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                runCatching {
                    presetThumbnails.get(thumbnailKey) ?: renderThumbnail(project).also {
                        presetThumbnails.put(thumbnailKey, it)
                    }
                }.getOrNull()
            }
        }
    }
    val b=bitmap
    if(b!=null)Image(b.asImageBitmap(),contentDescription="Spectrum geometry preview for "+project.name,modifier=modifier,contentScale=ContentScale.Fit)
    else Box(modifier.background(Color(project.canvas.backgroundColorArgb)))
}

/** Software-rasterized real spectrum triangles with per-vertex color and layer transforms.
 * Lightweight thumbnail intentionally excludes blur, particles and external artwork.
 */
private fun renderThumbnail(project:VexoProject):Bitmap{
    val ratio = project.canvas.aspectRatio
    val largest = maxOf(ratio.widthRatio, ratio.heightRatio)
    val w = (256 * ratio.widthRatio / largest).coerceAtLeast(1)
    val h = (256 * ratio.heightRatio / largest).coerceAtLeast(1)
    val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas=android.graphics.Canvas(bmp)
    val background = project.canvas
    val start = CanvasBackground.withOpacity(background.backgroundColorArgb, background.backgroundOpacity)
    if (background.backgroundGradientEnabled) {
        val end = CanvasBackground.withOpacity(background.backgroundEndColorArgb, background.backgroundOpacity)
        val axis = CanvasBackground.axis(background.backgroundAngleDeg, w, h)
        val x = axis.dx * axis.halfLength
        val y = axis.dy * axis.halfLength
        val fill = Paint().apply {
            shader = android.graphics.LinearGradient(
                w * .5f - x, h * .5f - y, w * .5f + x, h * .5f + y,
                start, end, android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill)
    } else canvas.drawColor(start)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.WHITE}
    for(comp in SceneGraph.resolveOutput(project,0).order){
        for(layer in comp.layers){
            val cfg=layer.config as? LayerConfig.Bars?:continue
            if(!layer.common.visible)continue
            val common=layer.common
            val provider=project.audioProviders.firstOrNull{it.index==cfg.audioProviderIndex}?:continue
            val sample=PresetPreviewData.sample(provider,.12f)
            val coords=ArrayList<Float>();val colors=ArrayList<Int>()
            fun draw(b:LayerConfig.Bars){
                coords.clear();colors.clear()
                val evaluated=DynamicSpectrum.evaluate(b,sample,120L)
                val values=SpectrumCreativeControls.resample(evaluated,if(b.signedWaveform)sample.waveform else sample.bars)
                val peaks=if(!b.signedWaveform&&b.showPeaks)SpectrumCreativeControls.resampleSpectrum(sample.peakBars,values.size,b.spectrumSampling)else null
                SpectrumStudioMesh.emit(evaluated,values,peaks,w,h){x,y,col->
                    coords.add(x);coords.add(y)
                    colors.add((col and 0xFFFFFF) or (((col ushr 24)*common.opacity.coerceIn(0f,1f)).toInt() shl 24))
                }
                if(coords.isNotEmpty())canvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES,coords.size,coords.toFloatArray(),0,null,0,colors.toIntArray(),0,null,0,0,paint)
            }
            canvas.save()
            canvas.translate(common.posX*w,common.posY*h)
            canvas.rotate(common.rotationDeg)
            canvas.scale(common.scaleX,if(common.scaleIsUniform)common.scaleX else common.scaleY)
            canvas.translate(-common.alignmentX*w,-common.alignmentY*h)
            if(cfg.segment1!=BarsSegmentType.NONE)draw(cfg)
            if(cfg.segment2!=BarsSegmentType.NONE)draw(cfg.copy(segment1=cfg.segment2,segment2=BarsSegmentType.NONE,creativeStyle=cfg.secondaryCreativeStyle,barWidth=cfg.segment2Width,barHeightMultiplier=cfg.segment2HeightMultiplier,fixedHeight=cfg.segment2FixedHeight,mirror=cfg.segment2Mirror,alternatingDirection=cfg.segment2AlternatingDirection?:cfg.alternatingDirection,barWidthAffectedByShape=cfg.segment2WidthAffectedByShape,colorFromArgb=cfg.segment2ColorFrom,colorToArgb=cfg.segment2ColorTo,barStrokeWidth=cfg.segment2StrokeWidth,barStrokeColorArgb=cfg.segment2StrokeColorArgb,barFillOpacity=cfg.segment2FillOpacity))
            canvas.restore()
        }
    }
    return bmp
}
