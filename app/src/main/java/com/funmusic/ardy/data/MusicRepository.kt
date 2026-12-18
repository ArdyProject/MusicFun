package com.funmusic.ardy.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object MusicRepository {
    private val artworkCache = ConcurrentHashMap<Long, Bitmap?>()

    /**
     * Phase 1: Loads lightweight track metadata/text from MediaStore first
     * applying duration and file-size filters for instant list rendering.
     */
    suspend fun scanDeviceAudio(
        context: Context,
        filter: ScanFilterConfig
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<AudioTrack>()
        val minDurationMs = filter.minDurationSec * 1000L
        val minSizeBytes = (filter.minSizeKb * 1024.0).toLong()

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
            "${MediaStore.Audio.Media.DURATION} >= ? AND " +
            "${MediaStore.Audio.Media.SIZE} >= ?"
        val selectionArgs = arrayOf(minDurationMs.toString(), minSizeBytes.toString())
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val title = cursor.getString(titleCol) ?: "Unknown Title"
                val artist = cursor.getString(artistCol) ?: "Unknown Artist"
                val album = cursor.getString(albumCol) ?: "Unknown Album"
                val durationMs = cursor.getLong(durCol)
                val sizeBytes = cursor.getLong(sizeCol)
                val filePath = cursor.getString(dataCol) ?: ""
                val parentFile = if (filePath.isNotBlank()) File(filePath).parentFile else null
                val folderPath = parentFile?.absolutePath ?: "/Music"
                val folderName = parentFile?.name ?: "Music"
                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id
                )
                val lrcPath = LrcParser.findSiblingLrc(filePath)

                tracks.add(
                    AudioTrack(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        folderName = folderName,
                        folderPath = folderPath,
                        filePath = filePath,
                        contentUri = contentUri,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        lrcPath = lrcPath
                    )
                )
            }
        }
        tracks
    }

    /**
     * Phase 2: Lazily decodes embedded album artwork on demand so scrolling stays fast.
     */
    suspend fun loadThumbnailLazy(context: Context, trackId: Long, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            if (artworkCache.containsKey(trackId)) {
                return@withContext artworkCache[trackId]
            }
            val retriever = MediaMetadataRetriever()
            val bmp = try {
                retriever.setDataSource(context, uri)
                val embedded = retriever.embeddedPicture
                if (embedded != null) {
                    BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
                } else null
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
            artworkCache[trackId] = bmp
            bmp
        }
}
