package com.vexo.desktop

import com.vexo.studio.engine.audio.AudioProviderSnapshot
import com.vexo.studio.engine.gl.SpectrumGeometry
import com.vexo.studio.engine.scene.*
import com.vexo.studio.model.*
import java.awt.*
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlin.math.*

internal class ScenePreview(private val project: VexoProject) {
    private val graph = SceneGraph.resolveOutput(project, 0)
    private val tracks = PreparedAnimationIndex.create(project.keyframes)
    private val particles = mutableMapOf<String, ParticleSimulator>()
    private val buffers = mutableMapOf<Int, BufferedImage>()
    private val images = mutableMapOf<String, BufferedImage?>()
    private var previousPosition = -1L

    fun render(
        target: BufferedImage, audio: Map<Int, AudioProviderSnapshot>,
        position: Long, duration: Long, title: String, playing: Boolean
    ) {
        val width = target.width
        val height = target.height
        val delta = if (previousPosition < 0) 0.0f else (position - previousPosition) / 1000f
        if (delta < 0f || delta > .25f) particles.clear()
        previousPosition = position
        val time = position / 1000f
        val progress = if (duration > 0) position.toFloat() / duration else 0f
        val defaultAudio = audio.values.firstOrNull()
        val canvas = project.canvas
        if (buffers.values.any { it.width != width || it.height != height }) buffers.clear()

        for (composition in graph.order) {
            val output = if (composition.index == 0) target else buffers.getOrPut(composition.index) {
                BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            }
            val graphics = output.createGraphics()
            try {
                graphics.composite = AlphaComposite.Src
                graphics.paint = when {
                    composition.index != 0 -> Color(0, true)
                    canvas.backgroundGradientEnabled -> {
                        val angle = Math.toRadians(canvas.backgroundAngleDeg.toDouble())
                        val x = (cos(angle) * width / 2).toFloat()
                        val y = (sin(angle) * height / 2).toFloat()
                        GradientPaint(width / 2f - x, height / 2f - y, Color(canvas.backgroundColorArgb, true),
                            width / 2f + x, height / 2f + y, Color(canvas.backgroundEndColorArgb, true))
                    }
                    else -> Color(canvas.backgroundColorArgb, true)
                }
                graphics.fillRect(0, 0, width, height)
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)

                for (layer in composition.layers) {
                    val layerTracks = tracks.forLayer(layer.common.id)
                    val common = TransformAnimation.evaluate(layer.common, layerTracks, position)
                    if (!common.visible) continue
                    fun measure(config: MeasureConfig) =
                        MeasureEvaluator.evaluatePair(config, defaultAudio, time, time, progress, playing)
                    val opacity = ((common.opacity + measure(common.measureOpacity).mean()) *
                        LayerTimingMath.opacity(common.timing, position, duration)).coerceIn(0f, 1f)
                    if (!(opacity > 0)) continue
                    val local = graphics.create() as Graphics2D
                    try {
                        local.composite = AlphaComposite.SrcOver.derive(opacity)
                        val offset = measure(common.measurePos)
                        val scale = measure(common.measureScale)
                        local.translate((common.posX + offset.x).toDouble() * width, (common.posY + offset.y).toDouble() * height)
                        local.rotate(Math.toRadians((common.rotationDeg + measure(common.measureRot).mean()).toDouble()))
                        local.scale((common.scaleX + scale.x).toDouble(), (common.scaleY + scale.y).toDouble())
                        local.translate(-width / 2.0, -height / 2.0)
                        when (val config = LayerPropertyAnimation.evaluate(layer, layerTracks, position)) {
                            is LayerConfig.Bars -> {
                                val snapshot = audio[config.audioProviderIndex]
                                val bars = snapshot?.bars ?: FloatArray(64)
                                triangles(local) { vertex ->
                                    val samples = SpectrumGeometry.resample(bars, config.barCount)
                                    SpectrumStudioMesh.emit(config, samples,
                                        snapshot?.peakBars?.let { SpectrumGeometry.resample(it, config.barCount) },
                                        width, height, vertex)
                                }
                            }
                            is LayerConfig.Shape -> triangles(local) { vertex ->
                                ShapeCreativeMesh.emit(config, width, height, position, vertex)
                            }
                            is LayerConfig.Text -> drawText(local, config, width, height, position, title)
                            is LayerConfig.Particles -> {
                                val engine = particles.getOrPut(common.id) { ParticleSimulator() }
                                engine.step(config, defaultAudio, delta.coerceIn(0f, .1f), time, time, playing,
                                    trackPositionNorm = progress)
                                for (i in 0 until engine.activeCount) {
                                    val color = MeasureEvaluator.blendArgb(config.colorFromArgb, config.colorToArgb, engine.outProgress[i])
                                    val alpha = ((color ushr 24) * engine.outAlpha[i]).toInt().coerceIn(0, 255)
                                    local.color = Color((color and 0xffffff) or (alpha shl 24), true)
                                    val size = engine.outSize[i] * min(width, height)
                                    val x = engine.outX[i] * width - size / 2
                                    val y = engine.outY[i] * height - size / 2
                                    local.fill(Ellipse2D.Float(x, y, size, size))
                                }
                            }
                            is LayerConfig.Image -> drawImage(local, config, width, height)
                            else -> Unit
                        }
                    } finally {
                        local.dispose()
                    }
                }
            } finally {
                graphics.dispose()
            }
        }
    }

    private fun drawText(g: Graphics2D, config: LayerConfig.Text, width: Int, height: Int, ms: Long, title: String) {
        val style = (if (config.bold) Font.BOLD else 0) or (if (config.italic) Font.ITALIC else 0)
        g.font = Font(config.fontFamily, style, (config.fontSize * min(width, height) / 720f).roundToInt().coerceIn(1, 1024))
        g.color = Color(config.colorArgb, true)
        val lines = config.text.replace("{Title}", title).replace("{Artist}", "")
            .replace("{Album}", "").replace("{Time}", formatTime(ms)).lines()
        val step = (g.fontMetrics.height * config.lineSpacing).roundToInt()
        var y = (height - lines.size * step) / 2 + g.fontMetrics.ascent
        for (line in lines) {
            val lineWidth = g.fontMetrics.stringWidth(line)
            val x = when (config.alignment) {
                -1 -> 0
                1 -> width - lineWidth
                else -> (width - lineWidth) / 2
            }
            g.drawString(line, x, y)
            y += step
        }
    }

    private fun drawImage(g: Graphics2D, config: LayerConfig.Image, width: Int, height: Int) {
        when (config.shape) {
            ImageShape.CIRCLE -> g.clip(Ellipse2D.Float(0f, 0f, width.toFloat(), height.toFloat()))
            else -> Unit
        }
        val image = when (config.sourceType) {
            ImageSourceType.SOLID_COLOR -> {
                g.color = Color(config.colorArgb, true)
                g.fillRect(0, 0, width, height)
                return
            }
            ImageSourceType.COMPOSITION -> buffers[config.sourceCompositionIndex]
            ImageSourceType.IMPORTED -> config.customUri?.let { path ->
                if (!images.containsKey(path)) images[path] = runCatching {
                    val uri = URI(path)
                    if (uri.scheme == "file") ImageIO.read(File(uri)) else null
                }.getOrNull()
                images[path]
            }
            else -> null
        } ?: return
        if (config.sourceType == ImageSourceType.COMPOSITION || !config.keepAspectRatio) {
            g.drawImage(image, 0, 0, width, height, null)
            return
        }
        val scaleX = width.toDouble() / image.width
        val scaleY = height.toDouble() / image.height
        val scale = if (config.keepAspectRatioAndCropToFit) max(scaleX, scaleY) else min(scaleX, scaleY)
        val drawWidth = (image.width * scale).roundToInt()
        val drawHeight = (image.height * scale).roundToInt()
        g.drawImage(image, (width - drawWidth) / 2, (height - drawHeight) / 2, drawWidth, drawHeight, null)
    }

    private fun triangles(g: Graphics2D, emit: ((Float, Float, Int) -> Unit) -> Unit) {
        val path = Path2D.Float()
        var count = 0
        var color = 0
        emit { x, y, argb ->
            when (count++) {
                0 -> {
                    path.reset()
                    path.moveTo(x, y)
                    color = argb
                }
                1 -> path.lineTo(x, y)
                else -> {
                    path.lineTo(x, y)
                    path.closePath()
                    g.color = Color(MeasureEvaluator.blendArgb(color, argb, .5f), true)
                    g.fill(path)
                    count = 0
                }
            }
        }
    }
}

internal fun formatTime(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
