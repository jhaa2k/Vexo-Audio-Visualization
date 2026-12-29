package com.vexo.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vexo.studio.data.ProjectRepository
import com.vexo.studio.engine.gl.TrackMetadataSnapshot
import com.vexo.studio.export.VexoVideoExporter
import com.vexo.studio.model.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Signed, separate test APK targeting the genuine public install. The seed
 * uses the installed 3.0.1 app's actual ProjectRepository and serialization,
 * not injected raw app data. Verify uses the updated signed app's own repository
 * and real MediaCodec/EGL MP4 exporter. Runs only when explicitly targeted.
 */
@RunWith(AndroidJUnit4::class)
class SignedUpgradeAcceptanceDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val name = "VexoUpgradeCheck"
    private val colors = intArrayOf(Color.rgb(232,30,30), Color.rgb(30,220,35),
        Color.rgb(28,50,236), Color.rgb(235,220,30))
    private val fixtureDir get() = File(ctx.filesDir, "vexo-upgrade-acceptance")

    private fun requireStage(stage: String, version: String, code: Int) {
        assertEquals(stage, InstrumentationRegistry.getArguments().getString("vexoSignedUpgradeStage"))
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        assertEquals("com.vexo.studio", ctx.packageName)
        assertEquals(version, p.versionName)
        assertEquals(code.toLong(), p.longVersionCode)
    }

    private fun digest(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    @Suppress("DEPRECATION")
    @Test fun seedOnPreviousRelease() {
        requireStage("seed", "3.0.1", 4)
        val repo = ProjectRepository(ctx)
        assertTrue("Disposable fresh emulator required", repo.listProjects().none { it.name == name })
        assertTrue(fixtureDir.mkdirs())
        val photo = File(fixtureDir, "VexoUpgradePhoto.jpg")
        val audio = File(fixtureDir, "VexoUpgradeTone.wav")
        val bitmap = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint()
            colors.forEachIndexed { i, color ->
                paint.color = color
                val x = (i % 2) * 300f
                val y = (i / 2) * 200f
                canvas.drawRect(x, y, x + 300f, y + 200f, paint)
            }
            photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it)) }
        } finally { bitmap.recycle() }
        // API30 platform writer is available on the old APK, independent of the bundled AndroidX decoder.
        ExifInterface(photo.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, "5")
            saveAttributes()
        }
        assertEquals(5, ExifInterface(photo.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        writeTone(audio)
        val project = VexoProject(name = name,
            audioUri = Uri.fromFile(audio).toString(),
            compositions = listOf(CompositionNode(index = 0, layers = listOf(
                LayerNode(LayerType.IMAGE, LayerCommon(name = "Imported Image"),
                    LayerConfig.Image(sourceType = ImageSourceType.IMPORTED,
                        customUri = Uri.fromFile(photo).toString(), keepAspectRatio = true))
            ))),
            exportSettings = ExportSettings(resolution = VideoResolution.HD_720, fps = 24,
                videoBitrateMbps = 4, audioBitrateKbps = 128, trimEndMs = 1000L,
                smoothEdges = false, offscreenSmoothEdges = false, highResolutionTextures = false))
        // This method dispatches to the installed public APK's real persistence implementation.
        repo.saveProject(project)
        val saved = checkNotNull(repo.loadProject(project.id))
        assertEquals(project.name, saved.name)
        assertEquals(project.compositions, saved.compositions)
        assertEquals(project.audioUri, saved.audioUri)
        assertEquals(project.exportSettings, saved.exportSettings)
        File(fixtureDir, "project-id.txt").writeText(project.id)
        File(fixtureDir, "source-photo.sha256").writeText(digest(photo))
        File(fixtureDir, "source-audio.sha256").writeText(digest(audio))
        println("VEXO_SIGNED_UPGRADE_SEED_PASS project=${project.id}")
    }

    @Test fun verifyOnUpdatedRelease(): Unit = runBlocking {
        requireStage("verify", "3.0.2", 5)
        val repo = ProjectRepository(ctx)
        val id = File(fixtureDir, "project-id.txt").readText()
        val summary = repo.listProjects().single { it.id == id }
        assertEquals(name, summary.name)
        assertEquals(1, summary.layerCount)
        val p = checkNotNull(repo.loadProject(id))
        assertEquals(id, repo.recoverAutosaveOrDefault().id)
        assertEquals(name, p.name)
        val layer = p.compositions.single().layers.single()
        assertEquals("Imported Image", layer.common.name)
        assertEquals(.5f, layer.common.posX, 0f)
        assertEquals(.5f, layer.common.posY, 0f)
        assertEquals(1f, layer.common.scaleX, 0f)
        assertEquals(1f, layer.common.scaleY, 0f)
        assertEquals(0f, layer.common.rotationDeg, 0f)
        val config = layer.config as LayerConfig.Image
        assertTrue(config.keepAspectRatio)
        assertFalse(config.flipU)
        assertFalse(config.flipV)
        assertEquals(ImageSourceType.IMPORTED, config.sourceType)
        val photo = File(fixtureDir, "VexoUpgradePhoto.jpg")
        val audio = File(fixtureDir, "VexoUpgradeTone.wav")
        assertEquals(Uri.fromFile(photo).toString(), config.customUri)
        assertEquals(Uri.fromFile(audio).toString(), p.audioUri)
        assertEquals(File(fixtureDir, "source-photo.sha256").readText(), digest(photo))
        assertEquals(File(fixtureDir, "source-audio.sha256").readText(), digest(audio))
        assertEquals(VideoResolution.HD_720, p.exportSettings.resolution)
        assertEquals(24, p.exportSettings.fps)
        assertEquals(1000L, p.exportSettings.trimEndMs)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "VexoSignedUpgradeAcceptance.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Vexo")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
        try {
            val export = p.copy(exportSettings = p.exportSettings.copy(customOutputUri = uri.toString()))
            val result = withTimeout(180_000L) {
                VexoVideoExporter(ctx).export(export, checkNotNull(p.audioUri),
                    TrackMetadataSnapshot(title = "Upgrade test", durationMs = 1000L)) {}
            }
            assertEquals(uri.toString(), result)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(ctx, uri)
                assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                val frame = checkNotNull(retriever.getFrameAtTime(350_000L, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    // EXIF 5 transposes the 600x400 source into a centered 400x600 photo.
                    // 16:9 result has black side pillars when aspect ratio is preserved.
                    val order = intArrayOf(0, 2, 1, 3)
                    order.forEachIndexed { i, v ->
                        val x = (frame.width * if (i % 2 == 0) .40625f else .59375f).toInt()
                        val y = (frame.height * if (i / 2 == 0) .25f else .75f).toInt()
                        val actual = frame.getPixel(x,y)
                        val expected = colors[v]
                        assertTrue("MP4 quadrant $i: ${Integer.toHexString(actual)}",
                            abs(Color.red(actual)-Color.red(expected))<70 &&
                                abs(Color.green(actual)-Color.green(expected))<70 &&
                                abs(Color.blue(actual)-Color.blue(expected))<70)
                    }
                    for (x in listOf((frame.width*.1f).toInt(), (frame.width*.9f).toInt())) {
                        val black = frame.getPixel(x, frame.height/2)
                        assertTrue("Aspect ratio side pillar must remain dark",
                            maxOf(Color.red(black),Color.green(black),Color.blue(black))<45)
                    }
                } finally { frame.recycle() }
            } finally { retriever.release() }
            assertEquals(File(fixtureDir, "source-photo.sha256").readText(), digest(photo))
            assertEquals(File(fixtureDir, "source-audio.sha256").readText(), digest(audio))
            println("VEXO_SIGNED_UPGRADE_VERIFY_PASS project=$id actualMp4=$uri")
        } catch (t: Throwable) {
            ctx.contentResolver.delete(uri,null,null)
            throw t
        }
        // Leave the verified synthetic export on the disposable emulator for evidence upload.
    }

    private fun writeTone(file: File) {
        val rate=44100
        val frames=rate
        val size=frames*2
        val wav=ByteBuffer.allocate(44+size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36+size)
        wav.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
        wav.putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate*2)
        wav.putShort(2.toShort()).putShort(16.toShort())
        wav.put("data".toByteArray(Charsets.US_ASCII)).putInt(size)
        repeat(frames) { i -> wav.putShort((sin(2.0*PI*440.0*i/rate)*7000).toInt().toShort()) }
        file.writeBytes(wav.array())
    }
}
