package com.yazboz.sakiplayer.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT trackId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE trackId = :trackId")
    suspend fun remove(trackId: Long)

    @Query("SELECT * FROM favorites WHERE trackId = :trackId")
    suspend fun get(trackId: Long): FavoriteEntity?

    @Transaction
    suspend fun toggle(trackId: Long) {
        if (get(trackId) != null) remove(trackId) else add(FavoriteEntity(trackId))
    }
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert
    suspend fun create(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String)

    @Delete
    suspend fun delete(playlist: PlaylistEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteTracksFor(playlistId: Long)

    @Transaction
    suspend fun deleteWithTracks(playlist: PlaylistEntity) {
        deleteTracksFor(playlist.id)
        delete(playlist)
    }
}

@Dao
interface PlaylistTrackDao {
    @Query(
        "SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId " +
            "ORDER BY position ASC, addedAt ASC",
    )
    fun observeTrackIds(playlistId: Long): Flow<List<Long>>

    /** Sıralama işlemleri için tek seferlik liste. */
    @Query(
        "SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId " +
            "ORDER BY position ASC, addedAt ASC",
    )
    suspend fun trackIds(playlistId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(link: PlaylistTrackEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: Long): Int

    /** Şarkıyı listenin sonuna ekler (zaten varsa dokunmaz). */
    @Transaction
    suspend fun add(playlistId: Long, trackId: Long) {
        insert(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = trackId,
                position = nextPosition(playlistId),
            ),
        )
    }

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updatePosition(playlistId: Long, trackId: Long, position: Int)

    /** Verilen sırayı 0..n-1 olarak yazar; tek işlemde tamamlanır. */
    @Transaction
    suspend fun reorder(playlistId: Long, orderedTrackIds: List<Long>) {
        orderedTrackIds.forEachIndexed { index, trackId ->
            updatePosition(playlistId, trackId, index)
        }
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun remove(playlistId: Long, trackId: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT trackId FROM history ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentTrackIds(limit: Int = 30): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity)
}

@Dao
interface PlayEventDao {
    @Insert
    suspend fun insert(event: PlayEventEntity)

    @Query(
        "SELECT trackId, COUNT(*) AS playCount FROM play_events " +
            "WHERE playedAt >= :sinceSec GROUP BY trackId ORDER BY playCount DESC, trackId",
    )
    fun observeTrackPlayCounts(sinceSec: Long): Flow<List<TrackPlayCount>>

    @Query("SELECT COUNT(*) FROM play_events WHERE playedAt >= :sinceSec")
    fun observeTotalPlays(sinceSec: Long): Flow<Int>

    @Query("SELECT * FROM play_events WHERE playedAt >= :sinceSec ORDER BY playedAt ASC")
    fun observeEventsSince(sinceSec: Long): Flow<List<PlayEventEntity>>
}
