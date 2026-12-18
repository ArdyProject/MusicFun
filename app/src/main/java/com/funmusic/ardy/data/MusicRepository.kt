package com.funmusic.ardy.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MusicRepository {
    private val maxCacheKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
        .toInt()
        .coerceIn(4 * 1024, 24 * 1024)

    private val artworkCache = object : LruCache<Long, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: Long, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    private val emptyArtworkIds = mutableSetOf<Long>()

    /**
     * Phase 1: Loads lightweight track metadata/text from MediaStore first
     * applying duration and file-size filters safely on Android 7..14 / MIUI.
     */
    suspend fun scanDeviceAudio(
        context: Context,
        filter: ScanFilterConfig
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<AudioTrack>()
        val minDurationMs = filter.minDurationSec.coerceAtLeast(0) * 1000L
        val minSizeBytes = (filter.minSizeKb.coerceAtLeast(0.0) * 1024.0).toLong()

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
            "${MediaStore.Audio.Media.DURATION} >= ? AND " +
            "${MediaStore.Audio.Media.SIZE} >= ?"
        val selectionArgs = arrayOf(minDurationMs.toString(), minSizeBytes.toString())
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1

                if (idCol < 0) return@use

                while (cursor.moveToNext()) {
                    try {
                        val id = cursor.getLong(idCol)
                        val title = if (titleCol >= 0) cursor.getString(titleCol).orEmpty().ifBlank { "Unknown Title" } else "Unknown Title"
                        val artist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty().ifBlank { "Unknown Artist" } else "Unknown Artist"
                        val album = if (albumCol >= 0) cursor.getString(albumCol).orEmpty().ifBlank { "Unknown Album" } else "Unknown Album"
                        val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                        val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                        val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else ""

                        val parentFile = if (filePath.isNotBlank()) File(filePath).parentFile else null
                        val folderPath = parentFile?.absolutePath
                            ?: relPath.trimEnd('/').ifBlank { "/Music" }
                        val folderName = parentFile?.name
                            ?: folderPath.substringAfterLast('/').ifBlank { "Music" }

                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val lrcPath = runCatching { LrcParser.findSiblingLrc(filePath) }.getOrNull()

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
                    } catch (_: Exception) {
                        // Skip malformed MediaStore row safely
                    }
                }
            }
        } catch (_: SecurityException) {
            // Permission revoked mid-scan
        } catch (_: Exception) {
            // Defensive guard for vendor MediaStore quirks
        }
        tracks
    }

    /**
     * Phase 2: Lazily decodes and downsamples embedded album artwork (max 256px)
     * into a bounded LruCache to prevent OutOfMemoryError on Redmi/MIUI devices.
     */
    suspend fun loadThumbnailLazy(context: Context, trackId: Long, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            artworkCache.get(trackId)?.let { return@withContext it }
            if (emptyArtworkIds.contains(trackId)) return@withContext null

            val retriever = MediaMetadataRetriever()
            val bmp = try {
                retriever.setDataSource(context, uri)
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty()) {
                    decodeSampledBitmap(embedded, 256, 256)
                } else null
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
            if (bmp != null) {
                artworkCache.put(trackId, bmp)
            } else {
                if (emptyArtworkIds.size > 500) emptyArtworkIds.clear()
                emptyArtworkIds.add(trackId)
            }
            bmp
        }

    private fun decodeSampledBitmap(bytes: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var inSampleSize = 1
        val (h, w) = boundsOpts.outHeight to boundsOpts.outWidth
        if (h > reqHeight || w > reqWidth) {
            val halfH = h / 2
            val halfW = w / 2
            while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }
}
