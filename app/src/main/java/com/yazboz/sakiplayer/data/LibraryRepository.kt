package com.yazboz.sakiplayer.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.yazboz.sakiplayer.data.db.FavoriteEntity
import com.yazboz.sakiplayer.data.db.HistoryEntity
import com.yazboz.sakiplayer.data.db.PlayEventEntity
import com.yazboz.sakiplayer.data.db.PlaylistEntity
import com.yazboz.sakiplayer.data.db.SakiDatabase
import com.yazboz.sakiplayer.data.db.TrackPlayCount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * MediaStore'dan gelen dosyaları yerel veritabanındaki favoriler,
 * çalma listeleri ve dinleme geçmişiyle birleştirip tek merkezden
 * UI katmanına sunar (saki.md §4 — Repository Katmanı).
 */
class LibraryRepository(
    private val context: Context,
    private val db: SakiDatabase,
) {
    private val media = MediaRepository(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val scannedTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Son taramada kullanılan klasörler (UI'daki klasör gruplaması bunu izler). */
    private val scannedFolders = MutableStateFlow<Set<String>>(emptySet())

    private val _library = MutableStateFlow(LibraryData())
    val library: StateFlow<LibraryData> = _library

    val favoriteIds: Flow<Set<Long>> = db.favoriteDao().observeFavoriteIds().map { it.toSet() }
    val playlists: Flow<List<PlaylistEntity>> = db.playlistDao().observePlaylists()
    val recentTrackIds: Flow<List<Long>> = db.historyDao().observeRecentTrackIds()

    fun playlistTrackIds(playlistId: Long): Flow<List<Long>> =
        db.playlistTrackDao().observeTrackIds(playlistId)

    /** Dosya kopyalama sırasında çok sayıda olay gelir; sessizlikten sonra tek tarama. */
    private var mediaChangeJob: Job? = null

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            mediaChangeJob?.cancel()
            mediaChangeJob = scope.launch {
                delay(MEDIA_REFRESH_DEBOUNCE_MS)
                refresh()
            }
        }
    }

    init {
        // Telefona şarkı eklenince/silinince liste kendiliğinden tazelensin.
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaObserver,
        )
        // Favori kümesi değiştiğinde taranan şarkıları yeniden birleştir.
        scope.launch {
            favoriteIds.collect { ids ->
                publishLibrary(ids)
            }
        }
        scope.launch {
            scannedTracks.collect { publishLibrary(currentFavoriteIds()) }
        }
        scope.launch {
            scannedFolders.collect { publishLibrary(currentFavoriteIds()) }
        }
    }

    private suspend fun currentFavoriteIds(): Set<Long> =
        db.favoriteDao().observeFavoriteIds().map { it.toSet() }.first()

    private fun publishLibrary(favoriteIds: Set<Long>) {
        val tracks = scannedTracks.value.map { it.copy(isFavorite = it.id in favoriteIds) }
        val artists = tracks.groupBy { it.artistId to it.artist }.map { (key, list) ->
            Artist(
                id = key.first,
                name = key.second,
                albumCount = list.map { it.albumId }.distinct().size,
                trackCount = list.size,
            )
        }.sortedBy { it.name.lowercase() }
        val albums = tracks.groupBy { it.albumId }.map { (id, list) ->
            Album(
                id = id,
                name = list.first().album,
                artistName = list.first().artist,
                trackCount = list.size,
            )
        }.sortedBy { it.name.lowercase() }
        _library.value = LibraryData(tracks, artists, albums, scannedFolders.value)
    }

    suspend fun refresh() {
        val folders = SettingsPrefs.getScanFolders(context)
        scannedFolders.value = folders
        scannedTracks.value = media.scanTracks(folders)
    }

    suspend fun toggleFavorite(trackId: Long) {
        db.favoriteDao().toggle(trackId)
    }

    suspend fun createPlaylist(name: String): Long =
        db.playlistDao().create(PlaylistEntity(name = name.trim()))

    suspend fun deletePlaylist(playlistId: Long) =
        db.playlistDao().deleteWithTracks(PlaylistEntity(id = playlistId, name = ""))

    suspend fun renamePlaylist(playlistId: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) db.playlistDao().rename(playlistId, trimmed)
    }

    suspend fun addToPlaylist(playlistId: Long, trackId: Long) =
        db.playlistTrackDao().add(playlistId, trackId)

    suspend fun removeFromPlaylist(playlistId: Long, trackId: Long) =
        db.playlistTrackDao().remove(playlistId, trackId)

    /** Şarkıyı listede [from] konumundan [to] konumuna taşır (sınırlar dışındaysa yok sayılır). */
    suspend fun movePlaylistTrack(playlistId: Long, from: Int, to: Int) {
        val ids = db.playlistTrackDao().trackIds(playlistId).toMutableList()
        if (from !in ids.indices || to !in ids.indices || from == to) return
        ids.add(to, ids.removeAt(from))
        db.playlistTrackDao().reorder(playlistId, ids)
    }

    suspend fun recordPlayed(trackId: Long) {
        db.historyDao().upsert(HistoryEntity(trackId))
        // İstatistik için her dinleme ayrı olay olarak kaydedilir.
        db.playEventDao().insert(PlayEventEntity(trackId = trackId))
    }

    /** Verilen zaman diliminde (saniye) şarkı başına dinleme sayıları. */
    fun trackPlayCounts(sinceSec: Long): Flow<List<TrackPlayCount>> =
        db.playEventDao().observeTrackPlayCounts(sinceSec)

    /** Verilen zaman dilimindeki toplam dinleme sayısı. */
    fun totalPlays(sinceSec: Long): Flow<Int> = db.playEventDao().observeTotalPlays(sinceSec)

    /** Verilen zaman dilimindeki ham dinleme olayları (grafik kovalama için). */
    fun playEventsSince(sinceSec: Long): Flow<List<PlayEventEntity>> =
        db.playEventDao().observeEventsSince(sinceSec)

    /** Müzik içeren klasörler (Ayarlar'daki klasör seçimi için). */
    suspend fun audioFolders(): List<String> = media.audioFolders()

    private companion object {
        /** MediaStore olaylarını tek taramada toplamak için bekleme süresi. */
        const val MEDIA_REFRESH_DEBOUNCE_MS = 1_500L
    }
}
