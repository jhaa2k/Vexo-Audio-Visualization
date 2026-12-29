package com.vexo.studio.engine.gl

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

/** One bounded static-image loader for both the interactive and offline-export renderers.
 * Normalize camera orientation on the decoded pixels, not the user's file or layer geometry.
 * Missing or unreadable metadata is treated as a normal, unrotated image.
 */
internal object ImportedImageDecoder {
    fun decode(resolver: ContentResolver, uri: Uri, maxDimension: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = TextureDecodePolicy.sampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null

        try {
            // AndroidX defines rotationDegrees relative to an initial horizontal reflection.
            // This handles all eight EXIF values, including the four mirror/transpose cases.
            val orientation = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).let { it.isFlipped to it.rotationDegrees }
                }
            }.getOrNull() ?: (false to 0)
            val (flipped, degrees) = orientation
            if (!flipped && degrees == 0) return raw

            val matrix = Matrix().apply {
                if (flipped) postScale(-1f, 1f)
                if (degrees != 0) postRotate(degrees.toFloat())
            }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it !== raw) raw.recycle()
            }
        } catch (failure: Throwable) {
            // A failed transform must not leak the sampled bitmap or upload the wrong orientation.
            raw.recycle()
            throw failure
        }
    }.getOrNull()
}
