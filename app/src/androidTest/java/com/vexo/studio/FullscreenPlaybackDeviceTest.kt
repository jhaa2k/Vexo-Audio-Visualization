package com.vexo.studio

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vexo.studio.model.AspectRatioPreset
import com.vexo.studio.ui.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalTestApi::class)
@UnstableApi
@RunWith(AndroidJUnit4::class)
class FullscreenPlaybackDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun playbackHidesOverlaysAndATapRestoresThemWithoutResizingPreview() {
        val inst = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 33) {
            inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val app = inst.targetContext.applicationContext as VexoApplication
        val wav = File.createTempFile("fullscreen-preview-", ".wav", inst.targetContext.cacheDir)
        writeTone(wav)
        val canvas = compose.onNodeWithTag("fullscreen_playback_canvas")
        val controls = compose.onNodeWithTag("fullscreen_playback_overlays")
        val props = compose.onNodeWithTag("fullscreen_playback_properties")
        fun command(label: String) = compose.onNode(hasContentDescription(label) and hasClickAction())
        fun shown(node: SemanticsNodeInteraction) = runCatching { node.assertIsDisplayed() }.isSuccess
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                compose.waitUntil(30_000) { shown(command("Fullscreen")) }
                activity.onActivity {
                    ViewModelProvider(it)[StudioViewModel::class.java].setAspectRatio(AspectRatioPreset.RATIO_16_9)
                    app.playbackController.clearQueue()
                    app.playbackController.importTracks(listOf(Uri.fromFile(wav)), playFirstImmediately = false)
                }
                compose.waitUntil(25_000) { app.playbackController.state.value.queue.isNotEmpty() }
                command("Fullscreen").performClick()
                compose.waitUntil(30_000) { shown(props) && shown(canvas) && shown(command("Play")) }
                val pausedBounds = canvas.fetchSemanticsNode().boundsInRoot
                assertTrue(pausedBounds.width > pausedBounds.height)
                command("Play").performClick()
                compose.waitUntil(12_000) { app.playbackController.state.value.isPlaying }
                compose.waitUntil(12_000) {
                    compose.onAllNodesWithTag("fullscreen_playback_overlays").fetchSemanticsNodes().isEmpty()
                }
                assertTrue(app.playbackController.state.value.isPlaying)
                controls.assertDoesNotExist()
                props.assertDoesNotExist()
                assertEquals(pausedBounds, canvas.fetchSemanticsNode().boundsInRoot)
                canvas.performTouchInput { click(Offset(center.x / 2f, center.y)) }
                compose.waitUntil(8_000) { shown(controls) && shown(props) }
                assertEquals(pausedBounds, canvas.fetchSemanticsNode().boundsInRoot)
                command("Pause").performClick()
                compose.waitUntil(8_000) { !app.playbackController.state.value.isPlaying }
                controls.assertIsDisplayed()
                props.assertIsDisplayed()
                command("Exit fullscreen").performClick()
                compose.waitUntil(12_000) { shown(command("Fullscreen")) }
                canvas.assertDoesNotExist()
            }
        } finally {
            inst.runOnMainSync {
                app.playbackController.player.repeatMode = Player.REPEAT_MODE_OFF
                app.playbackController.clearQueue()
            }
            wav.delete()
        }
    }

    private fun writeTone(file: File) {
        val rate = 44100
        val frames = rate * 25
        val bytes = frames * 2
        val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(bytes)
        repeat(frames) { i -> wav.putShort((sin(2.0 * PI * 220.0 * i / rate) * 5000).toInt().toShort()) }
        file.writeBytes(wav.array())
    }
}
