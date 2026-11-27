package com.yazboz.sakiplayer.data

/** Cihazdaki bir ses dosyasının temsili (MediaStore'dan gelir). */
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artistId: Long,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    /** Dosyanın tam yolu (klasör gruplaması için). */
    val path: String = "",
    val isFavorite: Boolean = false,
)

/** Metadata'ya göre gruplanmış sanatçı. */
data class Artist(
    val id: Long,
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
)

/** Metadata'ya göre gruplanmış albüm. */
data class Album(
    val id: Long,
    val name: String,
    val artistName: String,
    val trackCount: Int,
)

/** Track listesi + metadata ile oluşturulan gruplamalar. */
data class LibraryData(
    val tracks: List<Track> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    /** Son taramada kullanılan klasörler (Ayarlar seçimi; boş = tüm cihaz). */
    val scanFolders: Set<String> = emptySet(),
)
