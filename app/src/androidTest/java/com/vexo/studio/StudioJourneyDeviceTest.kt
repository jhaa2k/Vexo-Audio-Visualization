package com.vexo.studio

import android.Manifest
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real Activity and application-scoped player, not mocked transport. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class StudioJourneyDeviceTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val app get()=inst.targetContext.applicationContext as VexoApplication

    private fun permission(){
        if(Build.VERSION.SDK_INT>=33)inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName,Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun await(message:String,timeout:Long=15000L,check:()->Boolean){
        val end=SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime()<end){
            if(check())return
            SystemClock.sleep(100L)
        }
        assertTrue(message,check())
    }

    private fun find(
        node: AccessibilityNodeInfo?,
        label: String,
        accept: (AccessibilityNodeInfo) -> Boolean = { it.isVisibleToUser }
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val matches = node.contentDescription?.toString().equals(label, true) ||
            node.text?.toString().equals(label, true)
        if (matches && accept(node)) return node
        for (index in 0 until node.childCount) find(node.getChild(index), label, accept)?.let { return it }
        return null
    }

    private fun visible(label: String) = find(inst.uiAutomation.rootInActiveWindow, label) != null

    private fun AccessibilityNodeInfo.canClick() = isVisibleToUser && isEnabled &&
        actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }

    private fun tabTarget(label: String) =
        find(inst.uiAutomation.rootInActiveWindow, label) { it.canClick() }

    private fun tapWithTouch(label: String) {
        var bounds: Rect? = null
        await("Missing visible touch target: $label", 5_000L) {
            val target = tabTarget(label) ?: return@await false
            val rect = Rect().also(target::getBoundsInScreen)
            if (rect.isEmpty) return@await false
            bounds = rect
            true
        }
        val rect = checkNotNull(bounds)
        val downTime = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action,
                rect.exactCenterX(), rect.exactCenterY(), 0
            )
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue("Could not deliver touch to $label", inst.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }

    private fun activateTabWithAccessibility(label: String) {
        // The labeled tab itself must expose click. An ancestor returning true doesn't
        // prove the tab works, and a changed virtual node must be reacquired.
        await("No accessible click action on $label", 5_000L) {
            tabTarget(label)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun tap(label: String) {
        await("Control not clickable: $label", 5_000L) {
            val root = inst.uiAutomation.rootInActiveWindow
            val direct = find(root, label) { it.canClick() }
            if (direct?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@await true
            var node = find(root, label)
            while (node != null) {
                val candidate = node
                if (candidate.canClick() && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return@await true
                node = candidate.parent
            }
            false
        }
    }

    private fun propertiesPaneVisible() = visible("Selected layer") || visible("Search properties")

    @Test fun realActivityNavigationAndFullscreenControls(){
        permission()
        ActivityScenario.launch(MainActivity::class.java).use{
            await("Studio Layers pane did not load", 30_000L) { visible("Timeline") && visible("Studio Layers") }
            tapWithTouch("Studio Properties")
            await("Touch did not open the Properties pane") { propertiesPaneVisible() && !visible("Timeline") }
            activateTabWithAccessibility("Studio Layers")
            await("Accessible Layers action did not open the Layers pane") { visible("Timeline") && !propertiesPaneVisible() }
            tap("Studio menu")
            tap("Settings")
            await("Creator profile missing"){visible("CREATOR PROFILE")}
            tap("Projects")
            await("Project navigation unavailable"){visible("Studio")}
            tap("Studio")
            await("Preview toolbar missing"){visible("Fullscreen")}
            tap("Fullscreen")
            await("Fullscreen controls missing"){visible("Exit fullscreen")&&visible("Rotate fullscreen manually")}
            tap("Exit fullscreen")
            await("Studio navigation did not return"){visible("Studio Layers")&&visible("Studio Properties")&&visible("Timeline")}
        }
    }

    @Test fun importedAudioPlaysProducesPcmSeeksAndPauses(){
        permission()
        val wav=File.createTempFile("playback-smoke-",".wav",inst.targetContext.cacheDir)
        writeTone(wav)
        try{
            ActivityScenario.launch(MainActivity::class.java).use{
                await("Studio did not load",30000L){visible("Studio Layers")}
                inst.runOnMainSync{
                    app.playbackController.clearQueue()
                    app.playbackController.importTracks(listOf(Uri.fromFile(wav)),playFirstImmediately=true)
                }
                await("Imported audio did not start",25000L){
                    app.playbackController.state.value.isPlaying&&app.pcmRingBuffer.totalWrittenFrames()>1024L
                }
                val before=app.pcmRingBuffer.currentGeneration()
                inst.runOnMainSync{app.playbackController.seekTo(3000L)}
                await("Seek did not update audio generation and position"){
                    app.pcmRingBuffer.currentGeneration()!=before&&app.playbackController.state.value.positionMs>=2800L
                }
                inst.runOnMainSync{
                    val p=app.playbackController.player
                    p.shuffleModeEnabled=true
                    p.repeatMode=Player.REPEAT_MODE_ONE
                    p.pause()
                }
                await("Transport state did not synchronize"){
                    val s=app.playbackController.state.value
                    !s.isPlaying&&s.shuffleEnabled&&s.repeatMode==com.vexo.studio.playback.RepeatModeState.ONE
                }
            }
        }finally{
            inst.runOnMainSync{
                val c=app.playbackController
                c.player.shuffleModeEnabled=false
                c.player.repeatMode=Player.REPEAT_MODE_OFF
                c.clearQueue()
            }
            wav.delete()
        }
    }
    private fun writeTone(file:File){
        val rate=44100;val frames=rate*12;val size=frames*2
        val wav=ByteBuffer.allocate(44+size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36+size)
        wav.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
        wav.putShort(1).putShort(1).putInt(rate).putInt(rate*2).putShort(2).putShort(16)
        wav.put("data".toByteArray(Charsets.US_ASCII)).putInt(size)
        repeat(frames){i->wav.putShort((sin(2.0*PI*440.0*i/rate)*12000).toInt().toShort())}
        file.writeBytes(wav.array())
    }
}
