package com.yazboz.sakiplayer.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yazboz.sakiplayer.SakiApplication
import com.yazboz.sakiplayer.data.EqualizerRepository
import com.yazboz.sakiplayer.data.LibraryData
import com.yazboz.sakiplayer.data.LibraryRepository
import com.yazboz.sakiplayer.data.LyricsRepository
import com.yazboz.sakiplayer.data.LyricsState
import com.yazboz.sakiplayer.data.PlaybackStateStore
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.data.db.PlaylistEntity
import com.yazboz.sakiplayer.playback.PlaybackService
import com.yazboz.sakiplayer.playback.PlayerConnection
import com.yazboz.sakiplayer.playback.PlayerState
import com.yazboz.sakiplayer.playback.SleepTimerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Ekran döndürme gibi durumlarda veriyi koruyan tek ViewModel
 * (saki.md §4 — ViewModel). UI katmanı yalnızca bu akışları okur.
 */
class SakiViewModel(
    private val repository: LibraryRepository,
    private val player: PlayerConnection,
    private val lyricsRepository: LyricsRepository,
    private val equalizerRepository: EqualizerRepository,
    private val appContext: Context,
) : ViewModel() {

    /** Ayarlar ekranındaki ekolayzer (açık/kapalı + bant kazançları). */
    val equalizer: StateFlow<EqualizerRepository.Settings> = equalizerRepository.settings

    fun setEqualizerEnabled(enabled: Boolean) = equalizerRepository.setEnabled(enabled)

    fun setEqualizerBand(index: Int, millibels: Int) = equalizerRepository.setBand(index, millibels)

    fun applyEqualizerPreset(preset: IntArray) = equalizerRepository.applyPreset(preset)

    val library: StateFlow<LibraryData> = repository.library

    val favoriteIds: StateFlow<Set<Long>> = repository.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val playlists: StateFlow<List<PlaylistEntity>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentTrackIds: StateFlow<List<Long>> = repository.recentTrackIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playerState: StateFlow<PlayerState> = player.state

    /** Now Playing'deki söz paneli: çalan şarkının `.lrc` içeriği. */
    val lyrics = MutableStateFlow<LyricsState>(LyricsState.None)

    /** Uyku zamanlayıcısı: bitiş zamanı (`elapsedRealtime`; 0 = kapalı). */
    val sleepTimerEndAt = SleepTimerState.endAt

    /** Uyku zamanlayıcısı: "şarkı bitince dur" seçili mi? */
    val sleepTimerAtTrackEnd = SleepTimerState.atTrackEnd

    /** Aktif oynatma sırası — tekrar çalma ve sıralı geçişler için temel. */
    private var activeQueue: List<Track> = emptyList()

    init {
        viewModelScope.launch { repository.refresh() }
        viewModelScope.launch {
            library.collect { player.updateTracks(it.tracks) }
        }
        // Kütüphane ve MediaController hazır olunca son durumu bir kez geri yükle.
        viewModelScope.launch {
            combine(player.controllerReady, library) { ready, data ->
                ready && data.tracks.isNotEmpty()
            }.first { it }
            restoreLastPlayback()
        }
        // Şarkı değişince sözleri diskten oku; konum güncellemeleri yeniden okumaz.
        viewModelScope.launch {
            playerState.map { it.currentTrack?.id }.distinctUntilChanged().collectLatest { id ->
                val track = playerState.value.currentTrack
                if (id == null || track == null) {
                    lyrics.value = LyricsState.None
                    return@collectLatest
                }
                lyrics.value = LyricsState.Loading
                val lines = lyricsRepository.load(track)
                lyrics.value = if (lines.isEmpty()) LyricsState.None else LyricsState.Loaded(lines)
            }
        }
    }

    /** Ayarlar değiştiğinde (ör. taranacak klasörler) kütüphaneyi yeniden tarar. */
    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    // --- Oynatma ---

    fun playTracks(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        activeQueue = tracks
        if (playerState.value.shuffleEnabled && tracks.size > 1) {
            // Karışık modda seçilen şarkı başta, kalanlar rastgele sırada.
            val order = listOf(tracks[startIndex]) +
                tracks.filterIndexed { i, _ -> i != startIndex }.shuffled()
            player.playTracks(order, 0)
        } else {
            player.playTracks(tracks, startIndex)
        }
        viewModelScope.launch { repository.recordPlayed(tracks[startIndex].id) }
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()

    /** Now Playing'deki sıradaki listeden bir şarkıya atlama. */
    fun playAt(queueIndex: Int) = player.playAt(queueIndex)
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    /**
     * Şarkıyı çalan şarkının hemen ardına ekler. Hiçbir şey çalmıyorsa
     * doğrudan o şarkıyla oynatmayı başlatır.
     */
    fun playNext(track: Track) {
        val startFresh = playerState.value.currentTrack == null
        player.playNext(track)
        if (startFresh) {
            activeQueue = listOf(track)
            viewModelScope.launch { repository.recordPlayed(track.id) }
            return
        }
        // Karıştırma kapalıyken "orijinal sıra" da eklenen şarkıyı içermeli.
        val currentId = playerState.value.currentTrack?.id
        val index = activeQueue.indexOfFirst { it.id == currentId }
        activeQueue = if (index >= 0) {
            activeQueue.toMutableList().apply { add(index + 1, track) }
        } else {
            activeQueue + track
        }
    }

    /** Şarkıyı sıranın sonuna ekler (hiçbir şey çalmıyorsa oynatmayı başlatır). */
    fun addToQueue(track: Track) {
        val startFresh = playerState.value.currentTrack == null
        player.addToQueue(track)
        activeQueue = if (startFresh || activeQueue.isEmpty()) listOf(track) else activeQueue + track
        if (startFresh) viewModelScope.launch { repository.recordPlayed(track.id) }
    }

    /**
     * "Sıradaki" listesinden şarkı çıkarır. Orijinal sıradan da bir kez
     * silinir; yoksa karıştırma kapatılınca çıkarılan şarkı geri gelirdi.
     */
    fun removeFromQueue(queueIndex: Int) {
        val id = player.removeQueueItem(queueIndex) ?: return
        val index = activeQueue.indexOfFirst { it.id == id }
        if (index >= 0) activeQueue = activeQueue.toMutableList().apply { removeAt(index) }
    }

    /**
     * "Sıradaki" listesinde şarkıyı taşır. Karıştırma kapalıyken oynatıcı
     * sırası orijinal sıranın kendisidir, o yüzden activeQueue ona eşitlenir;
     * açıkken orijinal sıraya dokunulmaz.
     */
    fun moveQueueItem(from: Int, to: Int) {
        if (!player.moveQueueItem(from, to)) return
        if (!playerState.value.shuffleEnabled) {
            player.queueSnapshot()?.let { activeQueue = it.tracks }
        }
    }

    /**
     * Karıştırmayı açar/kapatır. Sıra uygulama tarafında yeniden dizilir:
     * açarken çalan şarkı başa alınır, kalanlar rastgele; kapatırken
     * orijinal (seçildiği andaki) sıra geri yüklenir.
     */
    fun toggleShuffle() {
        val snap = player.queueSnapshot() ?: return
        val current = snap.tracks.getOrNull(snap.currentIndex) ?: return
        if (!playerState.value.shuffleEnabled) {
            val others = snap.tracks.filterIndexed { i, _ -> i != snap.currentIndex }.shuffled()
            player.setShuffleEnabled(true)
            player.setQueue(listOf(current) + others, 0, snap.positionMs, snap.playWhenReady)
        } else {
            player.setShuffleEnabled(false)
            val index = activeQueue.indexOfFirst { it.id == current.id }
            if (index >= 0) {
                player.setQueue(activeQueue, index, snap.positionMs, snap.playWhenReady)
            }
        }
    }

    fun cycleRepeat() = player.cycleRepeat()

    // --- Uyku zamanlayıcısı ---

    /** Uyku zamanlayıcısını kurar; 0 kapatır, -1 şarkı bitince duraklatır. */
    fun setSleepTimer(minutes: Int) =
        PlaybackService.setSleepTimer(appContext, minutes)

    // --- Favoriler ---

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch { repository.toggleFavorite(trackId) }
    }

    // --- Çalma listeleri ---

    fun createPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch { onCreated(repository.createPlaylist(name)) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { repository.deletePlaylist(playlistId) }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        viewModelScope.launch { repository.renamePlaylist(playlistId, name) }
    }

    fun addToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { repository.addToPlaylist(playlistId, trackId) }
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { repository.removeFromPlaylist(playlistId, trackId) }
    }

    /** Çalma listesindeki şarkıyı bir yukarı/aşağı taşır. */
    fun movePlaylistTrack(playlistId: Long, from: Int, to: Int) {
        viewModelScope.launch { repository.movePlaylistTrack(playlistId, from, to) }
    }

    fun playlistTrackIds(playlistId: Long) = repository.playlistTrackIds(playlistId)

    // --- İstatistikler ---

    fun trackPlayCounts(sinceSec: Long) = repository.trackPlayCounts(sinceSec)

    fun totalPlays(sinceSec: Long) = repository.totalPlays(sinceSec)

    fun playEventsSince(sinceSec: Long) = repository.playEventsSince(sinceSec)

    /** Ayarlar ekranı: müzik içeren klasörlerin listesi (klasör seçimi için). */
    suspend fun audioFolders() = repository.audioFolders()

    /** Açılışta son sırayı/konumu bir kez geri yükler; oynatmayı başlatmaz. */
    private var restoreDone = false

    private fun restoreLastPlayback() {
        if (restoreDone) return
        restoreDone = true
        // Servis hâlâ çalıyorsa canlı sıra vardır; ona dokunma.
        if (playerState.value.currentTrack != null) return
        val saved = PlaybackStateStore.load(appContext) ?: return
        val byId = library.value.tracks.associateBy { it.id }
        val tracks = saved.trackIds.mapNotNull { byId[it] }
        if (tracks.isEmpty()) return
        val currentId = saved.trackIds.getOrNull(saved.index)
        val index = tracks.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
        player.restoreQueue(tracks, index, saved.positionMs)
        activeQueue = tracks
    }

    override fun onCleared() {
        player.release()
        super.onCleared()
    }

    companion object {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val app = SakiApplication.instance
                return SakiViewModel(
                    app.container.libraryRepository,
                    PlayerConnection(app),
                    app.container.lyricsRepository,
                    app.container.equalizerRepository,
                    app,
                ) as T
            }
        }
    }
}
