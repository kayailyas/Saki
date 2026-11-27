package com.yazboz.sakiplayer.data

import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * MediaStore API üzerinden cihazdaki ses dosyalarını tarar.
 * Harici kütüphane kullanılmaz; MediaStore zaten en hafif yol (saki.md §5).
 *
 * Desteklenen formatlar bilinçli olarak kısıtlıdır: Android medya çerçevesinin
 * (ExoPlayer) sorun çıkarmadan çaldığı, DRM'siz standart müzik formatları.
 * DRM'li dosyalar (Spotify vb. cache) zaten MediaStore'a kayıtlı değildir.
 */
class MediaRepository(private val context: Context) {

    companion object {
        /** trackId -> MediaStore içerik URI'si (oynatma için). */
        fun contentUriFor(trackId: Long) =
            "${MediaStore.Audio.Media.EXTERNAL_CONTENT_URI}/$trackId"

        /** albüm kapağı URI'si (Coil ile yüklenir, kapak yoksa hata -> fallback). */
        fun albumArtUriFor(albumId: Long) =
            "content://media/external/audio/albumart/$albumId"

        /**
         * Desteklenen ses formatları (dosya uzantısı bazında):
         * MP3, AAC/M4A, FLAC, WAV, OGG (Vorbis), OPUS.
         */
        val SUPPORTED_EXTENSIONS = setOf("mp3", "aac", "m4a", "flac", "wav", "ogg", "opus")

        fun isSupported(path: String?): Boolean {
            val ext = path?.substringAfterLast('.', "")?.lowercase() ?: ""
            return ext in SUPPORTED_EXTENSIONS
        }

        /**
         * MediaStore "<unknown>" (UNKNOWN_STRING) yer tutucusunu ve boş değerleri
         * boş string'e çevirir; "Bilinmeyen Sanatçı" gibi metinler UI katmanında
         * yerelleştirilmiş kaynaklarla gösterilir.
         */
        private fun normalize(value: String?): String =
            value?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING } ?: ""
    }

    /**
     * MediaStore'dan ses dosyalarını tarar. `folders` boş değilse yalnızca
     * belirtilen klasörlerin altındaki dosyalar (DATA yolu üzerinden) dahil edilir;
     * boşsa tüm cihaz taranır.
     */
    suspend fun scanTracks(folders: Set<String> = emptySet()): List<Track> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA,
        )
        val baseSelection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        val selection: String
        val selectionArgs: Array<String>?
        if (folders.isEmpty()) {
            selection = baseSelection
            selectionArgs = null
        } else {
            val likes = folders.joinToString(" OR ") { "${MediaStore.Audio.Media.DATA} LIKE ?" }
            selection = "($baseSelection AND ($likes))"
            selectionArgs = folders.map { "$it/%" }.toTypedArray()
        }

        val tracks = mutableListOf<Track>()

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val artistIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST_ID)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val filePath = cursor.getString(dataCol)
                if (!isSupported(filePath)) continue
                tracks.add(
                    Track(
                        id = cursor.getLong(idCol),
                        title = cursor.getString(titleCol) ?: "",
                        // MediaStore bilinmeyen değerler için "<unknown>" yer tutucusu
                        // döndürür; UI'da yerelleştirilmiş metin göstermek için boşalt.
                        artist = normalize(cursor.getString(artistCol)),
                        album = normalize(cursor.getString(albumCol)),
                        artistId = cursor.getLong(artistIdCol),
                        albumId = cursor.getLong(albumIdCol),
                        durationMs = cursor.getLong(durationCol),
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        path = filePath ?: "",
                    )
                )
            }
        }
        tracks
    }

    /**
     * Cihazda (desteklenen formatta) müzik içeren klasörlerin listesi.
     * Ayarlardaki klasör seçimi SAF yerine bunun üzerinden yapılır:
     * Saki dosyalara doğrudan erişmediği için sistem izni gerekmez.
     */
    suspend fun audioFolders(): List<String> = withContext(Dispatchers.IO) {
        val paths = mutableSetOf<String>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media.DATA),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0",
            null,
            null,
        )?.use { cursor ->
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val path = cursor.getString(dataCol) ?: continue
                if (!isSupported(path)) continue
                paths.add(path.substringBeforeLast('/'))
            }
        }
        paths.filter { it.isNotBlank() }.sorted()
    }
}
