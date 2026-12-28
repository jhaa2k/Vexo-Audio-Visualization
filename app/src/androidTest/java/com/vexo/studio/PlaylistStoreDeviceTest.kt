package com.vexo.studio

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vexo.studio.playback.PlaylistStore
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistStoreDeviceTest {
    @Test
    fun duplicatePlaylistNamePreservesOriginalTracks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferencesName = "playlists-test-${UUID.randomUUID()}"
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        }
        try {
            val store = PlaylistStore(isolated)
            val original = listOf("content://test/second", "content://test/first")

            assertTrue(store.save("Road trip", original))
            assertFalse(store.save(" Road trip ", listOf("content://test/replacement")))
            assertEquals(mapOf("Road trip" to original), PlaylistStore(isolated).read())
            assertTrue(store.save("Favorites", listOf("content://test/third", "content://test/third")))
            assertFalse(store.rename("Road trip", " Favorites "))
            assertEquals(original, store.read()["Road trip"])
            assertEquals(listOf("content://test/third"), store.read()["Favorites"])
            assertTrue(store.rename("Road trip", "New trip"))
            assertFalse(store.save(" ", original))
            store.delete("New trip")
            assertEquals(mapOf("Favorites" to listOf("content://test/third")), PlaylistStore(isolated).read())
        } finally {
            context.deleteSharedPreferences(preferencesName)
        }
    }
}
