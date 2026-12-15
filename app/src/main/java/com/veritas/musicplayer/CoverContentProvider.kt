package com.veritas.musicplayer

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException

/**
 * Serves square center-cropped album art files from [CoverCache] to Media3 notifications
 * via content:// URIs, avoiding Binder TransactionTooLargeException on large queues.
 */
class CoverContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = context?.applicationContext as? MusicPlayerApplication
            ?: throw FileNotFoundException("Application not available")
        val songId = uri.lastPathSegment?.toLongOrNull()
            ?: throw FileNotFoundException("Invalid cover URI: $uri")

        val file = runBlocking {
            val song = app.container.database.songDao().getById(songId) ?: return@runBlocking null
            app.container.coverCache.getSquareThumbnailFile(songId, song.path, sizePx = 512)
        } ?: throw FileNotFoundException("No cover art for song $songId")

        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
