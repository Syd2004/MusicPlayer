package com.veritas.musicplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.library.CoverCache
import kotlin.math.abs
import kotlin.math.absoluteValue

@Composable
fun SongCoverThumbnail(
    songId: Long?,
    path: String?,
    fallbackLabel: String,
    coverCache: CoverCache,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = songId, key2 = path) {
        value = if (songId != null && path != null) {
            coverCache.getSquareThumbnail(songId, path)
        } else {
            null
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier.clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            InitialPlaceholderTile(label = fallbackLabel, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun CollageCoverThumbnail(
    entityKey: String,
    sampleSongs: List<Pair<Long, String>>,
    fallbackLabel: String,
    coverCache: CoverCache,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = entityKey, key2 = sampleSongs) {
        value = if (sampleSongs.isNotEmpty()) {
            coverCache.getCollageThumbnail(entityKey, sampleSongs)
        } else {
            null
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier.clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            InitialPlaceholderTile(label = fallbackLabel, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * 16:9 detail header artwork (Visual Design Section 2.4).
 * Wide art fills the frame; square/portrait art sits centered over a blurred copy of itself.
 */
@Composable
fun DetailHeaderArt(
    path: String?,
    fallbackLabel: String,
    coverCache: CoverCache,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 16f / 9f,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = path) {
        value = if (path != null) coverCache.getFullCover(path) else null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            val bmpRatio = bmp.width.toFloat() / bmp.height
            // Cover already (nearly) matches the frame: fill it, cropping a sliver at most.
            val matchesFrame = abs(bmpRatio - aspectRatio) / aspectRatio < 0.12f
            if (matchesFrame) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Otherwise: blurred backdrop + the full cover letterboxed on top.
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(22.dp),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            InitialPlaceholderTile(label = fallbackLabel, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun InitialPlaceholderTile(
    label: String,
    modifier: Modifier = Modifier,
) {
    val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
    val palette = listOf(
        Color(0xFF6E3B42),
        Color(0xFF5D4652),
        Color(0xFF6B5344),
        Color(0xFF4C5563),
        Color(0xFF4F5D4E),
    )
    val bg = palette[(label.hashCode().absoluteValue) % palette.size]
    Box(
        modifier = modifier.background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFFFECEC),
        )
    }
}
