package com.yazboz.sakiplayer.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.PlaybackStateStore
import com.yazboz.sakiplayer.data.SettingsPrefs
import com.yazboz.sakiplayer.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Sıradaki şarkı + mutlak sıra indeksi (dokununca o şarkıya atlamak için). */
data class UpNextEntry(
    val track: Track,
    val queueIndex: Int,
)

/** Oynatma sırasının anlık görüntüsü (karıştırma sırasında yeniden dizmek için). */
data class QueueSnapshot(
    val tracks: List<Track>,
    val currentIndex: Int,
    val positionMs: Long,
    val playWhenReady: Boolean,
)

/** Oynatıcıdan UI'nin ihtiyaç duyduğu anlık durum. */
data class PlayerState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** Sıradaki en fazla 5 şarkı (Now Playing listesi için). */
    val upNext: List<UpNextEntry> = emptyList(),
    /** Sıradaki toplam şarkı sayısı (son satırda "aşağı taşı" gösterilsin mi?). */
    val queueSize: Int = 0,
)

/**
 * MediaController'ı bağlayıp PlayerState'e dönüştürür.
 * UI, ExoPlayer'a doğrudan dokunmaz; tüm komutlar MediaSession üzerinden geçer.
 */
class PlayerConnection(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(
        PlayerState(shuffleEnabled = SettingsPrefs.getShuffleEnabled(appContext)),
    )
    val state: StateFlow<PlayerState> = _state

    private var controller: MediaController? = null

    /** MediaController bağlandı mı? (Son durum geri yükleme bunu bekler.) */
    private val _controllerReady = MutableStateFlow(false)
    val controllerReady: StateFlow<Boolean> = _controllerReady

    /**
     * Karıştırma uygulama düzeyinde yürütülür: sıra ViewModel'de yeniden dizilir,
     * ExoPlayer'ın kendi shuffle'ı kullanılmaz. Nedeni: Player.getMediaItemAt /
     * getCurrentMediaItemIndex daima lineer playlist indeksi döner; ExoPlayer
     * shuffle'ı açıkken "Sıradaki" listesi gerçek çalma sırasını bilemez ve
     * satıra dokunmak yanlış şarkıya atlar.
     *
     * Tercih `saki_prefs`'te saklanır: uygulama kapanıp açıldığında da karıştırma
     * modu korunur (yeni kurulan sıralar karışık başlar).
     */
    private var appShuffleEnabled = SettingsPrefs.getShuffleEnabled(appContext)

    /** UI tarafından beslenen id -> Track haritası (metadata gösterimi için). */
    fun updateTracks(tracks: List<Track>) {
        trackMap.clear()
        tracks.forEach { trackMap[it.id] = it }
        refreshCurrentTrack()
    }

    private val trackMap = HashMap<Long, Track>()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            // Duraklatınca konum kesinleşir; uygulama kapansa bile buradan okunur.
            if (!isPlaying) savePlaybackState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            refreshCurrentTrack()
            savePlaybackState()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.value = _state.value.copy(repeatMode = repeatMode)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Sıraya ekleme/çıkarma "Sıradaki" listesine hemen yansısın.
            refreshUpNext()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // İleri/geri atlama ve otomatik geçişlerde konumu kaydet.
            savePlaybackState()
        }
    }

    private var positionJob: kotlinx.coroutines.Job? = null

    /** Son kayıttan bu yana geçen süre; çalarken 5 saniyede bir konum yazılır. */
    private var lastSavedAt = 0L

    private fun savePlaybackState() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        val index = c.currentMediaItemIndex.coerceIn(0, ids.lastIndex)
        PlaybackStateStore.save(appContext, ids, index, c.currentPosition)
        lastSavedAt = SystemClock.elapsedRealtime()
    }

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            try {
                val controller = future.get()
                this.controller = controller
                controller.addListener(listener)
                syncFromController()
                _controllerReady.value = true
                // İlerleme çubuğu için periyodik konum güncellemesi
                positionJob = scope.launch {
                    while (isActive) {
                        val c = controller
                        if (c != null && c.isPlaying) {
                            _state.value = _state.value.copy(
                                positionMs = c.currentPosition,
                                durationMs = c.duration,
                            )
                            // Süreç aniden öldürülse bile en fazla 5 sn'lik konum kaybı olsun.
                            if (SystemClock.elapsedRealtime() - lastSavedAt > 5_000L) {
                                savePlaybackState()
                            }
                        }
                        delay(250)
                    }
                }
            } catch (_: Exception) {
                // Servis bağlanamazsa UI boş PlayerState ile kalır.
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }

    private fun syncFromController() {
        val c = controller ?: return
        _state.value = _state.value.copy(
            isPlaying = c.isPlaying,
            shuffleEnabled = appShuffleEnabled,
            repeatMode = c.repeatMode,
        )
        refreshCurrentTrack()
    }

    private fun refreshCurrentTrack() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val track = item?.mediaId?.toLongOrNull()?.let { trackMap[it] }
        val fallbackTitle = item?.mediaMetadata?.title?.toString() ?: ""
        _state.value = _state.value.copy(
            currentTrack = track ?: fallbackTitle.takeIf { it.isNotEmpty() }?.let {
                trackMap.entries.firstOrNull { entry -> entry.value.title == it }?.value
            },
            // Hazırlık tamamlanmadan controller süresi 0 döner; MediaStore süresiyle doldur.
            durationMs = if (c.duration > 0) c.duration else (track?.durationMs ?: 0L),
        )
        refreshUpNext()
    }

    /** Sıradaki en fazla 5 şarkıyı state'e yazar (Now Playing listesi). */
    private fun refreshUpNext() {
        val c = controller ?: return
        val startIndex = c.currentMediaItemIndex + 1
        val count = minOf(5, c.mediaItemCount - startIndex)
        val entries = (0 until count).mapNotNull { offset ->
            val index = startIndex + offset
            val item = c.getMediaItemAt(index)
            item.mediaId?.toLongOrNull()?.let { id ->
                trackMap[id]?.let { track -> UpNextEntry(track, index) }
            }
        }
        _state.value = _state.value.copy(upNext = entries, queueSize = c.mediaItemCount)
    }

    // --- Komutlar ---

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        val controller = controller ?: return
        val items = tracks.map { it.toMediaItem(appContext.getString(R.string.unknown_artist)) }
        controller.setMediaItems(items, startIndex, 0)
        controller.prepare()
        controller.play()
    }

    /**
     * Uygulama yeniden açıldığında son sırayı ve konumu geri yükler.
     * Oynatma başlatılmaz: kaldığı yerde duraklamış halde bekler.
     * Sırada zaten bir şey varsa (servis hâlâ çalıyorsa) dokunulmaz.
     */
    fun restoreQueue(tracks: List<Track>, startIndex: Int, positionMs: Long) {
        val controller = controller ?: return
        if (controller.mediaItemCount > 0 || tracks.isEmpty()) return
        val items = tracks.map { it.toMediaItem(appContext.getString(R.string.unknown_artist)) }
        val index = startIndex.coerceIn(0, items.lastIndex)
        // Silinen/taşınan şarkılarda konum yeni şarkının süresini aşmasın.
        val maxPosition = (tracks[index].durationMs - 1_000L).coerceAtLeast(0L)
        val position = if (tracks[index].durationMs > 0L) {
            positionMs.coerceIn(0L, maxPosition)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        controller.setMediaItems(items, index, position)
        controller.prepare()
        controller.pause()
        _state.value = _state.value.copy(
            positionMs = position,
            isPlaying = false,
            durationMs = tracks[index].durationMs,
        )
        refreshCurrentTrack()
    }

    /** Şarkıyı çalan şarkının hemen ardına ekler. */
    fun playNext(track: Track) {
        val controller = controller ?: return
        if (controller.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        controller.addMediaItem(
            controller.currentMediaItemIndex + 1,
            track.toMediaItem(appContext.getString(R.string.unknown_artist)),
        )
    }

    /** Şarkıyı sıranın sonuna ekler. */
    fun addToQueue(track: Track) {
        val controller = controller ?: return
        if (controller.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        controller.addMediaItem(track.toMediaItem(appContext.getString(R.string.unknown_artist)))
    }

    /**
     * "Sıradaki" listesinden şarkı çıkarır (mutlak sıra indeksi). Çalan şarkı
     * çıkarılmaz; liste [onTimelineChanged] ile kendiliğinden tazelenir.
     * Çıkarılan şarkının kimliği döner (ViewModel orijinal sırayı eşitler).
     */
    fun removeQueueItem(queueIndex: Int): Long? {
        val controller = controller ?: return null
        if (queueIndex !in 0 until controller.mediaItemCount) return null
        if (queueIndex == controller.currentMediaItemIndex) return null
        val id = controller.getMediaItemAt(queueIndex).mediaId.toLongOrNull()
        controller.removeMediaItem(queueIndex)
        savePlaybackState()
        return id
    }

    /**
     * "Sıradaki" listesinde bir şarkıyı taşır. Hedef, çalan şarkının önüne
     * geçemez (yalnızca sonraki şarkılar arasında yer değiştirilir).
     */
    fun moveQueueItem(from: Int, to: Int): Boolean {
        val controller = controller ?: return false
        val count = controller.mediaItemCount
        val current = controller.currentMediaItemIndex
        if (from !in 0 until count || to !in 0 until count || from == to) return false
        if (from <= current || to <= current) return false
        controller.moveMediaItem(from, to)
        savePlaybackState()
        return true
    }

    /** Uygulama düzeyinde karıştırma bayrağı (ExoPlayer shuffle'ı kullanılmıyor). */
    fun setShuffleEnabled(enabled: Boolean) {
        // Tercih her durumda yazılır: uygulama yeniden açıldığında hatırlanır.
        SettingsPrefs.setShuffleEnabled(appContext, enabled)
        if (appShuffleEnabled == enabled) return
        appShuffleEnabled = enabled
        _state.value = _state.value.copy(shuffleEnabled = enabled)
    }

    /** Oynatma sırasını (playlist) Track listesine çevirir; eksik kayıt varsa null. */
    fun queueSnapshot(): QueueSnapshot? {
        val c = controller ?: return null
        if (c.mediaItemCount == 0) return null
        val tracks = ArrayList<Track>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) {
            val id = c.getMediaItemAt(i).mediaId.toLongOrNull() ?: return null
            tracks += trackMap[id] ?: return null
        }
        return QueueSnapshot(
            tracks = tracks,
            currentIndex = c.currentMediaItemIndex,
            positionMs = c.currentPosition,
            playWhenReady = c.playWhenReady,
        )
    }

    /**
     * Sırayı yeni bir düzenle kurar; çalan şarkı ve konum korunur
     * (karıştırma aç/kapama bu yolla yapılır).
     */
    fun setQueue(tracks: List<Track>, startIndex: Int, positionMs: Long, playWhenReady: Boolean) {
        val controller = controller ?: return
        if (tracks.isEmpty()) return
        val items = tracks.map { it.toMediaItem(appContext.getString(R.string.unknown_artist)) }
        controller.setMediaItems(items, startIndex, positionMs)
        controller.prepare()
        if (playWhenReady) controller.play() else controller.pause()
        // Aynı şarkı başka indekse taşındığında geçiş olayı gelmeyebilir;
        // "Sıradaki" listesini burada da tazele.
        refreshCurrentTrack()
    }

    fun togglePlayPause() {
        val controller = controller ?: return
        if (controller.isPlaying) controller.pause() else controller.play()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    fun next() {
        val controller = controller ?: return
        if (controller.hasNextMediaItem()) controller.seekToNextMediaItem()
    }

    /** Sıradaki listeden bir şarkıya atlama (mutlak sıra indeksi). */
    fun playAt(queueIndex: Int) {
        val controller = controller ?: return
        controller.seekToDefaultPosition(queueIndex)
        controller.play()
    }

    fun previous() {
        val controller = controller ?: return
        if (controller.hasPreviousMediaItem()) controller.seekToPreviousMediaItem()
    }

    fun cycleRepeat() {
        val controller = controller ?: return
        controller.repeatMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun release() {
        savePlaybackState()
        _controllerReady.value = false
        positionJob?.cancel()
        controller?.release()
        controller = null
    }
}

/** Track'i Media3 MediaItem'a çevirir; URI'yi servis MediaStore'dan çözer. */
fun Track.toMediaItem(unknownArtist: String): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifEmpty { unknownArtist })
            .setAlbumTitle(album)
            .build()
    )
    .build()
