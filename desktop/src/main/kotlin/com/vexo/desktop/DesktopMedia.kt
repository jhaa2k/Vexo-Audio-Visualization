package com.vexo.desktop

import com.vexo.studio.engine.audio.AudioProviderEngine
import com.vexo.studio.engine.audio.AudioProviderSnapshot
import com.vexo.studio.model.ChannelMode
import com.vexo.studio.model.VexoProject
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlin.math.roundToInt

private const val SAMPLE_RATE = 48_000
private const val FRAME_BYTES = 4
private const val WINDOW = 8192
private const val MAX_TRACK_SECONDS = 1200

internal class Track private constructor(val file: File, val pcm: ByteArray) : AutoCloseable {
    val frames = pcm.size / FRAME_BYTES
    val duration = frames * 1000L / SAMPLE_RATE
    private var clip: Clip? = null
    private var pausedPosition = 0L
    var position: Long
        get() = clip?.microsecondPosition?.div(1000) ?: pausedPosition
        set(value) {
            pausedPosition = value.coerceIn(0, duration)
            clip?.microsecondPosition = pausedPosition * 1000
        }
    val playing get() = clip?.isRunning == true

    fun toggle() {
        val output = clip ?: AudioSystem.getClip().also {
            try {
                it.open(AudioFormat(SAMPLE_RATE.toFloat(), 16, 2, true, false), pcm, 0, pcm.size)
                it.microsecondPosition = pausedPosition * 1000
                clip = it
            } catch (error: Exception) {
                it.close()
                throw error
            }
        }
        if (output.isRunning) output.stop() else {
            if (position >= duration) position = 0
            output.start()
        }
    }

    override fun close() {
        clip?.close()
        clip = null
    }

    companion object {
        fun load(file: File): Track {
            val process = ffmpeg(
                "-i", file.absolutePath, "-map", "0:a:0", "-vn", "-ac", "2",
                "-ar", SAMPLE_RATE.toString(), "-t", (MAX_TRACK_SECONDS + 1).toString(),
                "-f", "s16le", "-"
            ).redirectError(ProcessBuilder.Redirect.INHERIT).startFfmpeg()
            try {
                val maxBytes = MAX_TRACK_SECONDS * SAMPLE_RATE * FRAME_BYTES
                val bytes = process.inputStream.use { it.readNBytes(maxBytes + FRAME_BYTES) }
                require(bytes.size <= maxBytes) { "Audio tracks must be 20 minutes or shorter." }
                check(process.waitFor() == 0 && bytes.size >= FRAME_BYTES) { "Could not decode audio." }
                return Track(file, bytes)
            } finally {
                terminate(process)
            }
        }
    }
}

internal class Analysis(project: VexoProject) {
    private val providers = project.audioProviders.associateWith { AudioProviderEngine(it) }
    private val mixed = FloatArray(WINDOW)
    private val left = FloatArray(WINDOW)
    private val right = FloatArray(WINDOW)
    private var lastFrame = -1L
    private var generation = 0

    fun sample(track: Track?, ms: Long, delta: Float, playing: Boolean) {
        val end = (ms * SAMPLE_RATE / 1000).coerceIn(0, track?.frames?.toLong() ?: 0)
        if (end < lastFrame || end - lastFrame > SAMPLE_RATE / 4) generation++
        val refresh = playing || end != lastFrame
        lastFrame = end
        if (track != null && refresh) {
            var offset = ((end - WINDOW) * FRAME_BYTES).toInt()
            for (i in 0 until WINDOW) {
                val l = if (offset >= 0) readSample(track.pcm, offset) else 0f
                val r = if (offset >= 0) readSample(track.pcm, offset + 2) else 0f
                left[i] = l
                right[i] = r
                mixed[i] = (l + r) / 2
                offset += FRAME_BYTES
            }
        }
        snapshots = providers.entries.associate { (config, engine) ->
            val buffer = when (config.channelMode) {
                ChannelMode.LEFT -> left
                ChannelMode.RIGHT -> right
                else -> mixed
            }
            config.index to engine.process(if (track == null) null else buffer,
                SAMPLE_RATE, delta, generation, refresh, freezeOnPause = true, sampleEndFrame = end)
        }
    }

    var snapshots: Map<Int, AudioProviderSnapshot> = emptyMap()
        private set

    private fun readSample(bytes: ByteArray, offset: Int): Float =
        (((bytes[offset].toInt() and 255) or (bytes[offset + 1].toInt() shl 8)) / 32768f)
}

private fun ffmpeg(vararg args: String): ProcessBuilder {
    val bundled = File(System.getProperty("jpackage.app-path", ".")).absoluteFile.parentFile?.resolve("ffmpeg.exe")
    val command = System.getenv("VEXO_FFMPEG") ?: bundled?.takeIf(File::isFile)?.absolutePath ?: "ffmpeg"
    return ProcessBuilder(listOf(command, "-hide_banner", "-loglevel", "error", "-nostdin") + args)
}

private fun ProcessBuilder.startFfmpeg(): Process = try {
    start()
} catch (error: IOException) {
    throw IOException("Could not start FFmpeg. Install it and add it to PATH or set VEXO_FFMPEG.", error)
}

private fun terminate(process: Process) {
    if (process.isAlive) process.destroyForcibly()
}

internal fun exportVideo(project: VexoProject, track: Track, output: File, progress: (Int) -> Unit) {
    require(output.canonicalFile != track.file.canonicalFile) { "Choose a different file from the source audio." }
    val settings = project.exportSettings
    val ratio = settings.aspectRatio
    val unit = settings.resolution.shortSide.toDouble() / minOf(ratio.widthRatio, ratio.heightRatio)
    val width = (unit * ratio.widthRatio / 2).roundToInt() * 2
    val height = (unit * ratio.heightRatio / 2).roundToInt() * 2
    val fps = settings.fps.coerceIn(15, 60)
    val start = settings.trimStartMs.coerceIn(0, track.duration)
    val end = settings.trimEndMs.takeIf { it > 0 }?.coerceAtMost(track.duration) ?: track.duration
    require(end > start) { "Export trim is outside the audio track." }
    val frames = ((end - start) * fps + 999) / 1000
    val temporary = Files.createTempFile(output.absoluteFile.parentFile.toPath(), "vexo-", ".mp4")
    val errors = Files.createTempFile("vexo-ffmpeg-", ".log")
    try {
        val process = ffmpeg("-y", "-f", "rawvideo", "-pixel_format", "bgr24", "-video_size",
            "${width}x$height", "-framerate", fps.toString(), "-i", "pipe:0", "-ss", (start / 1000.0).toString(),
            "-i", track.file.absolutePath, "-map", "0:v:0", "-map", "1:a:0", "-t", ((end - start) / 1000.0).toString(),
            "-c:v", "libx264", "-preset", "fast", "-pix_fmt", "yuv420p",
            "-b:v", "${settings.videoBitrateMbps.coerceIn(1, 100)}M",
            "-c:a", "aac", "-b:a", "${settings.audioBitrateKbps.coerceIn(64, 320)}k",
            "-movflags", "+faststart", temporary.toString()
        ).redirectError(errors.toFile()).startFfmpeg()
        try {
            val analysis = Analysis(project)
            val scene = ScenePreview(project)
            val image = BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR)
            val pixels = (image.raster.dataBuffer as DataBufferByte).data
            var lastPercent = -1
            process.outputStream.use { stream ->
                for (frame in 0 until frames) {
                    val ms = start + frame * 1000 / fps
                    analysis.sample(track, ms, 1000f / fps, true)
                    scene.render(image, analysis.snapshots, ms, track.duration, track.file.nameWithoutExtension, true)
                    stream.write(pixels)
                    val percent = (frame * 100 / frames).toInt()
                    if (percent != lastPercent) progress(percent)
                    lastPercent = percent
                }
            }
            check(process.waitFor() == 0 && Files.size(temporary) > 0) { "FFmpeg did not produce a video." }
        } catch (error: Exception) {
            val detail = Files.readString(errors).trim().takeLast(1600)
            if (detail.isNotEmpty()) throw IllegalStateException(detail, error)
            throw error
        } finally {
            terminate(process)
        }
        Files.move(temporary, output.toPath(), StandardCopyOption.REPLACE_EXISTING)
        progress(100)
    } finally {
        Files.deleteIfExists(temporary)
        Files.deleteIfExists(errors)
    }
}
