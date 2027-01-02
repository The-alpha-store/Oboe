package com.example.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans local audio files stored on the device via MediaStore.
 * Caller must ensure READ_MEDIA_AUDIO (API 33+) or READ_EXTERNAL_STORAGE (API <=32) is granted.
 */
object MediaStoreScanner {
  suspend fun scanDeviceAudio(context: Context): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      val results = ArrayList<TrackEntity>()
      val collection =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
          MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

      val projection =
        buildList {
          add(MediaStore.Audio.Media._ID)
          add(MediaStore.Audio.Media.TITLE)
          add(MediaStore.Audio.Media.ARTIST)
          add(MediaStore.Audio.Media.ALBUM)
          add(MediaStore.Audio.Media.DURATION)
          add(MediaStore.Audio.Media.DATE_ADDED)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(MediaStore.Audio.Media.GENRE)
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Audio.Media.RELATIVE_PATH)
            add(MediaStore.Audio.Media.VOLUME_NAME)
          } else {
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
          }
        }.toTypedArray()

      // Exclude tiny notification/ringtone clips (< 3 seconds) while including all music/audio files.
      val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
      val selectionArgs = arrayOf("3000")
      val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

      context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)
        ?.use { cursor ->
          val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
          val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
          val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
          val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
          val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
          val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
          val genreCol =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else {
              -1
            }
          val bucketCol =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            } else {
              -1
            }
          val relPathCol =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
              -1
            }
          val volumeCol =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            } else {
              -1
            }
          @Suppress("DEPRECATION")
          val dataCol =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
              cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            } else {
              -1
            }

          while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val rowCollection =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volumeCol >= 0) {
                val vol = cursor.getString(volumeCol)?.trim()
                if (!vol.isNullOrEmpty()) {
                  MediaStore.Audio.Media.getContentUri(vol)
                } else {
                  MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                }
              } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
              }
            val contentUri = ContentUris.withAppendedId(rowCollection, id).toString()
            val rawTitle = cursor.getString(titleCol).orEmpty().trim()
            val title = if (rawTitle.isNotEmpty()) rawTitle else "Untitled Track"

            val rawArtist = cursor.getString(artistCol).orEmpty().trim()
            val artist =
              if (rawArtist.isEmpty() || rawArtist.equals("<unknown>", ignoreCase = true)) {
                "Unknown Artist"
              } else {
                rawArtist
              }

            val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
            val rawGenre = if (genreCol >= 0) cursor.getString(genreCol)?.trim() else null
            val genre =
              rawGenre?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
            val dateAddedSec = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol).coerceAtLeast(0L) else 0L

            val bucketName = if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty().trim() else ""
            val relPath =
              if (relPathCol >= 0) {
                cursor.getString(relPathCol).orEmpty().trim('/').substringAfterLast('/', "")
              } else {
                ""
              }
            val legacyFolder =
              if (dataCol >= 0) {
                cursor.getString(dataCol).orEmpty().substringBeforeLast('/', "").substringAfterLast('/', "")
              } else {
                ""
              }

            val folder =
              when {
                bucketName.isNotEmpty() -> bucketName
                relPath.isNotEmpty() -> relPath
                legacyFolder.isNotEmpty() -> legacyFolder
                rawAlbum.isNotEmpty() && !rawAlbum.equals("<unknown>", ignoreCase = true) -> rawAlbum
                else -> "Music"
              }

            val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)

            results.add(
              TrackEntity(
                uri = contentUri,
                title = title,
                artist = artist,
                folder = folder,
                durationMs = durationMs,
                genre = genre,
                dateAddedSec = dateAddedSec,
              )
            )
          }
        }

      results
    }
}
