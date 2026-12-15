package com.veritas.musicplayer.ui.tags

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.veritas.musicplayer.tags.detectImageMime
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * SafeTagWriter only accepts JPEG or PNG covers of at most 20 MB. The system picker can return WebP,
 * HEIC and so on, so anything else (or anything large) is decoded and re-encoded as a JPEG.
 */
object CoverPreparer {
    const val MAX_INPUT_BYTES = 20 * 1024 * 1024
    private const val KEEP_AS_IS_BYTES = 4 * 1024 * 1024
    private const val MAX_SIDE = 2048

    /** Null if the bytes are too large or are not a decodable image. */
    fun prepare(input: ByteArray): ByteArray? {
        if (input.isEmpty() || input.size > MAX_INPUT_BYTES) return null
        if (input.size <= KEEP_AS_IS_BYTES && detectImageMime(input) != null) return input

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(input, 0, input.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(
            input, 0, input.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        return try {
            ByteArrayOutputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) return null
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
