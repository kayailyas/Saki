package com.yazboz.sakiplayer.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Kalp ikonuyla eklenen şarkılar (saki.md §2C — otomatik liste "Favoriler"). */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val trackId: Long,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Kullanıcının kendi oluşturduğu çalma listeleri. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Çalma listesi <-> şarkı eşlemesi. Şarkılar MediaStore'da yaşadığı için FK yok.
 * Sıra `position` ile tutulur; kullanıcı listedeki şarkıları yukarı/aşağı taşıyabilir.
 */
@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    indices = [Index("trackId")],
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackId: Long,
    val addedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
)

/** "Son Çalınanlar" — şarkı başına tek satır, son çalma zamanı güncellenir. */
@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val trackId: Long,
    val lastPlayedAt: Long = System.currentTimeMillis(),
)

/** İstatistik: her dinleme ayrı satır — haftalık/aylık/yıllık sayım için. */
@Entity(
    tableName = "play_events",
    indices = [Index("trackId"), Index("playedAt")],
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val playedAt: Long = System.currentTimeMillis(),
)

/** Bir zaman aralığındaki şarkı başına dinleme sayısı (DAO sorgu sonucu). */
data class TrackPlayCount(
    val trackId: Long,
    val playCount: Int,
)
