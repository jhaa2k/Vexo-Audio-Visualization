package com.vexo.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vexo.studio.engine.gl.ImportedImageDecoder
import com.vexo.studio.engine.gl.RenderSceneSnapshot
import com.vexo.studio.engine.gl.TrackMetadataSnapshot
import com.vexo.studio.engine.gl.VexoGlRenderer
import com.vexo.studio.model.*
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Asymmetric JPEGs make mirror, transpose and dimension errors visible in real pixels.
 * The expected quadrant orders are written independently of the production transform.
 */
internal object PhotoOrientationFixtures {
    const val WIDTH = 96
    const val HEIGHT = 64
    private val red = Color.rgb(230, 35, 35)
    private val green = Color.rgb(35, 205, 55)
    private val blue = Color.rgb(40, 60, 230)
    private val yellow = Color.rgb(235, 215, 35)
    private val expected = listOf(
        listOf(red, green, blue, yellow), // 1 normal
        listOf(green, red, yellow, blue), // 2 horizontal flip
        listOf(yellow, blue, green, red), // 3 180 degrees
        listOf(blue, yellow, red, green), // 4 vertical flip
        listOf(red, blue, green, yellow), // 5 transpose
        listOf(blue, red, yellow, green), // 6 clockwise 90
        listOf(yellow, green, blue, red), // 7 transverse
        listOf(green, yellow, red, blue)  // 8 clockwise 270
    )

    fun create(context: Context, orientation: Int?): File {
        val file = File.createTempFile("vexo_orientation_", ".jpg", context.cacheDir)
        try {
            val raw = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(raw)
                val paint = Paint()
                expected[0].forEachIndexed { i, color ->
                    paint.color = color
                    val x = (i % 2) * WIDTH / 2f
                    val y = (i / 2) * HEIGHT / 2f
                    canvas.drawRect(x, y, x + WIDTH / 2f, y + HEIGHT / 2f, paint)
                }
                file.outputStream().use { assertTrue(raw.compress(Bitmap.CompressFormat.JPEG, 100, it)) }
            } finally { raw.recycle() }
            if (orientation != null) {
                ExifInterface(file.absolutePath).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                    saveAttributes()
                }
                assertEquals(orientation, ExifInterface(file.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            }
            return file
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }

    fun project(files: List<File>): VexoProject {
        require(files.size == 8)
        val layers = files.mapIndexed { i, file ->
            LayerNode(LayerType.IMAGE,
                LayerCommon(name = "Orientation ${i + 1}", posX = (i % 4 + .5f) / 4f,
                    posY = (i / 4 + .5f) / 2f, scaleX = .24f, scaleY = .48f),
                LayerConfig.Image(sourceType = ImageSourceType.IMPORTED,
                    customUri = Uri.fromFile(file).toString(), keepAspectRatio = false))
        }
        return VexoProject(compositions = listOf(CompositionNode(index = 0, layers = layers)))
    }

    private fun assertColor(label: String, expected: Int, actual: Int, tolerance: Int) {
        assertTrue("$label expected #${Integer.toHexString(expected)} but got #${Integer.toHexString(actual)}",
            abs(Color.red(expected) - Color.red(actual)) <= tolerance &&
                abs(Color.green(expected) - Color.green(actual)) <= tolerance &&
                abs(Color.blue(expected) - Color.blue(actual)) <= tolerance)
    }

    fun assertBitmap(orientation: Int, bitmap: Bitmap, tolerance: Int = 35) {
        expected[orientation - 1].forEachIndexed { i, color ->
            val x = (bitmap.width * (if (i % 2 == 0) .25f else .75f)).toInt()
            val y = (bitmap.height * (if (i / 2 == 0) .25f else .75f)).toInt()
            assertColor("orientation $orientation quadrant $i", color, bitmap.getPixel(x, y), tolerance)
        }
    }

    fun assertTiles(label: String, width: Int, height: Int, tolerance: Int = 55, pixel: (Int, Int) -> Int) {
        expected.forEachIndexed { tile, quadrants ->
            quadrants.forEachIndexed { i, color ->
                val x = (width * (tile % 4 + (if (i % 2 == 0) .25f else .75f)) / 4f).toInt()
                val y = (height * (tile / 4 + (if (i / 2 == 0) .25f else .75f)) / 2f).toInt()
                assertColor("$label orientation ${tile + 1} quadrant $i", color, pixel(x, y), tolerance)
            }
        }
    }

    fun <T> withFiles(context: Context, block: (List<File>) -> T): T {
        val files = mutableListOf<File>()
        try {
            for (orientation in 1..8) files.add(create(context, orientation))
            return block(files)
        } finally { files.forEach { it.delete() } }
    }
}

@RunWith(AndroidJUnit4::class)
class PhotoOrientationDeviceTest {
    @Test fun boundedDecoderHonorsAllEightOrientationsAndDoesNotModifySource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        PhotoOrientationFixtures.withFiles(context) { files ->
            files.forEachIndexed { i, file ->
                val bytes = file.readBytes()
                val orientation = i + 1
                val uri = Uri.fromFile(file)
                val bitmap = checkNotNull(ImportedImageDecoder.decode(context.contentResolver, uri, 48))
                try {
                    assertEquals(if (orientation >= 5) 32 else 48, bitmap.width)
                    assertEquals(if (orientation >= 5) 48 else 32, bitmap.height)
                    PhotoOrientationFixtures.assertBitmap(orientation, bitmap)
                } finally { bitmap.recycle() }
                assertArrayEquals("Photo must remain byte-identical", bytes, file.readBytes())
            }
        }
    }

    @Test fun missingMetadataRemainsNormalAndInvalidImageFailsSafely() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = PhotoOrientationFixtures.create(context, null)
        val invalid = File.createTempFile("invalid_photo_", ".jpg", context.cacheDir)
        try {
            invalid.writeText("not an image")
            val picture = checkNotNull(ImportedImageDecoder.decode(context.contentResolver, Uri.fromFile(input), 128))
            try {
                assertEquals(PhotoOrientationFixtures.WIDTH, picture.width)
                assertEquals(PhotoOrientationFixtures.HEIGHT, picture.height)
                PhotoOrientationFixtures.assertBitmap(1, picture)
            } finally { picture.recycle() }
            assertNull(ImportedImageDecoder.decode(context.contentResolver, Uri.fromFile(invalid), 128))
        } finally { input.delete(); invalid.delete() }
    }

    @Test fun allEightImagesHaveCorrectPixelsInPreviewAndOfflineRenderer() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val width = 320
        val height = 180
        PhotoOrientationFixtures.withFiles(app) { files ->
            val project = PhotoOrientationFixtures.project(files)
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            assertTrue(EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0))
            var context = EGL14.EGL_NO_CONTEXT
            var surface = EGL14.EGL_NO_SURFACE
            try {
                val configs = arrayOfNulls<EGLConfig>(1)
                val count = IntArray(1)
                assertTrue(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE),
                    0, configs, 0, 1, count, 0))
                assertTrue(count[0] > 0)
                val config = checkNotNull(configs[0])
                context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
                surface = EGL14.eglCreatePbufferSurface(display, config,
                    intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0)
                assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
                for (isExport in listOf(false, true)) {
                    val renderer = VexoGlRenderer(app, isExportRenderer = isExport, highResolutionTextures = false)
                    renderer.initGlResources()
                    try {
                        renderer.renderScene(RenderSceneSnapshot(project, emptyMap(), TrackMetadataSnapshot(positionMs = 100L),
                            false, .1f, .1f), 1f / 30f, width, height)
                        val pixels = ByteBuffer.allocateDirect(width * height * 4)
                        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
                        assertEquals(GLES20.GL_NO_ERROR, GLES20.glGetError())
                        PhotoOrientationFixtures.assertTiles("GL export=$isExport", width, height) { x, y ->
                            val offset = ((height - 1 - y) * width + x) * 4
                            Color.rgb(pixels.get(offset).toInt() and 255,
                                pixels.get(offset + 1).toInt() and 255, pixels.get(offset + 2).toInt() and 255)
                        }
                    } finally { renderer.releaseGlResources() }
                }
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                EGL14.eglReleaseThread()
            }
        }
    }
}
