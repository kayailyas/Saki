package com.yazboz.sakiplayer.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.SakiApplication
import com.yazboz.sakiplayer.data.PlaybackStateStore
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.widget.SakiWidgetProvider
import com.yazboz.sakiplayer.widget.WidgetState
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Oynatma motorunu UI'dan bağımsız arka planda çalıştıran Foreground Service
 * (saki.md §4 — Servis Katmanı). Bildirim ve kilit ekranı kontrollerini
 * Media3/MediaSession sağlar; kulaklık çıkınca otomatik duraklatma
 * `handleAudioBecomingNoisy` ile açıktır.
 *
 * `MediaLibraryService` olarak Android Auto'ya da kütüphane sunar: telefon
 * arayüzü aynı `MediaController` ile bağlanmaya devam ederken araç tarayıcısı
 * [AutoLibrary] ağacını görüntüler.
 */
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null

    /** Android Auto/MediaBrowser için anlık kütüphane ağacı. */
    private val autoLibrary = AutoLibrary(this)

    /** Tarayıcı paketi -> son görüntülenen kapsayıcı (tek şarkı seçiminde sıra bağlamı). */
    private val browseContext = ConcurrentHashMap<String, String>()

    /** Açık çalma listelerinin track id akışları; liste silinince iptal edilir. */
    private val playlistJobs = HashMap<Long, Job>()

    /** İstatistik/geçmiş yazımı için; servis yok edilince iptal edilir. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Ana iş parçacığı işleri: uyku zamanlayıcısı ve ekolayzer. */
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Android `Equalizer` efektini oynatıcının ses oturumuna uygular. */
    private val equalizerController = EqualizerController()
    private var sleepTimerJob: Job? = null
    private var sleepAtTrackEnd = false

    override fun onCreate() {
        super.onCreate()

        // Bildirim sesi kapalı olmalı: setOnlyAlertOnce yalnızca güncellemeleri
        // susturur, ilk postta kanal sesi çalar. Kanal ayarları bir kez
        // oluşturulunca kilitlendiği için aynı ID ile silip yeniden oluşturmak
        // güvenilir değildir (sistem eski ayarları tutar); bu yüzden ses
        // değişikliklerinde kanal sürümü yükseltilir (v1: ses açık, v2: sessiz).
        val notificationManager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_playback),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        channel.setSound(null, null)
        notificationManager.createNotificationChannel(channel)
        // v1 kanalı artık kullanılmıyor; ayarlarda karışıklık olmasın diye temizle.
        notificationManager.deleteNotificationChannel(LEGACY_NOTIFICATION_CHANNEL_ID)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Her dinlemeyi burada kaydediyoruz: otomatik geçiş (AUTO) ve listeden atlama
        // (SEEK) yeni bir dinlemedir. İki durum atlanır:
        //  • PLAYLIST_CHANGED — sıra kurulumu; ilk şarkının kaydını
        //    `SakiViewModel.playTracks` yapar (burada yazılırsa çift sayım olur).
        //  • REPEAT — Repeat one ile aynı şarkının baştan çalınması yeni bir
        //    dinleme değildir; aksi halde istatistik şişer.
        // Servis katmanında olması sayesinde uygulama ekranı kapalıyken de
        // istatistik güncellenir.
        val repository = (application as SakiApplication).container.libraryRepository
        // Android Auto uygulamayı arka planda başlatabilir; kütüphane UI açılmadan
        // da hazır olsun diye taramayı servis tetikler.
        serviceScope.launch { repository.refresh() }
        serviceScope.launch {
            repository.library.collect { autoLibrary.updateTracks(it.tracks) }
        }
        serviceScope.launch {
            repository.favoriteIds.collect { autoLibrary.updateFavorites(it) }
        }
        serviceScope.launch {
            repository.recentTrackIds.collect { autoLibrary.updateRecent(it) }
        }
        serviceScope.launch {
            repository.playlists.collect { playlists ->
                autoLibrary.updatePlaylists(playlists)
                val alive = playlists.mapTo(HashSet()) { it.id }
                playlistJobs.keys.filter { it !in alive }.forEach {
                    playlistJobs.remove(it)?.cancel()
                }
                playlists.forEach { playlist ->
                    if (playlistJobs[playlist.id] == null) {
                        playlistJobs[playlist.id] = serviceScope.launch {
                            repository.playlistTrackIds(playlist.id).collect { trackIds ->
                                autoLibrary.updatePlaylistTracks(playlist.id, trackIds)
                            }
                        }
                    }
                }
            }
        }
        // Ekolayzer: ExoPlayer oturum kimliğini kurulumda üretir; tercih akışı
        // hem ilk değeri hem Ayarlar'daki canlı değişiklikleri getirir.
        equalizerController.setAudioSessionId(player.audioSessionId)
        mainScope.launch {
            (application as SakiApplication).container.equalizerRepository.settings
                .collect { equalizerController.update(it) }
        }
        // Kütüphane geç yüklenirse widget kapağı (albumId) sonradan tamamlansın.
        mainScope.launch { repository.library.collect { publishWidget(player) } }

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                equalizerController.setAudioSessionId(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                publishWidget(player)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                publishWidget(player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                publishWidget(player)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
                // "Şarkı bitince dur" seçiliyse yeni şarkı başlamadan duraklat.
                if (sleepAtTrackEnd) {
                    sleepAtTrackEnd = false
                    player.pause()
                    SleepTimerState.clear()
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
                val trackId = mediaItem?.mediaId?.toLongOrNull() ?: return
                serviceScope.launch { repository.recordPlayed(trackId) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Kuyruk sonuna gelindiğinde geçiş olayı gelmez; "şarkı bitince
                // dur" seçiliyse zamanlayıcı etiketi burada temizlenir.
                if (playbackState == Player.STATE_ENDED && sleepAtTrackEnd) {
                    sleepAtTrackEnd = false
                    SleepTimerState.clear()
                }
            }
        })

        val notificationProvider = OngoingMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .setChannelName(R.string.notification_channel_playback)
                .build(),
        )
        // Media3, bildirim kanalını servis üzerinden alır (MediaSession.Builder'da değil).
        setMediaNotificationProvider(notificationProvider)

        // Bildirim/medya kartına dokununca uygulamayı aç (MainActivity).
        // Media3 content intent olarak sessionActivity kullanır; set edilmezse
        // dokunma hiçbir şey yapmaz.
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val libraryCallback = object : MediaLibrarySession.Callback {

            /**
             * UI ve Android Auto yalnızca mediaId taşıyan MediaItem gönderir;
             * URI ve metadata burada MediaStore'dan çözülür. Klasör kimliği
             * gelirse alt şarkılarıyla genişletilir.
             */
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> =
                Futures.immediateFuture(resolveMediaItems(mediaItems))

            /**
             * Android Auto'da bir klasörün "çal" düğmesi tek bir düğüm kimliği
             * gönderir; burada tüm alt şarkılara açılır. Tek şarkı seçildiğinde
             * tarayıcının son görüntülediği listenin sırası korunur (albüm/çalma
             * listesi bağlamı).
             */
            @androidx.annotation.OptIn(UnstableApi::class)
            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
                startIndex: Int,
                startPositionMs: Long,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                if (mediaItems.size == 1) {
                    val item = mediaItems.first()
                    val expanded = autoLibrary.playableTracks(item.mediaId)
                    if (expanded.isNotEmpty()) {
                        return Futures.immediateFuture(
                            MediaSession.MediaItemsWithStartPosition(
                                expanded,
                                0,
                                C.TIME_UNSET,
                            ),
                        )
                    }
                    if (autoLibrary.isContainerId(item.mediaId)) {
                        return Futures.immediateFailedFuture(
                            UnsupportedOperationException(
                                "Container is not playable: ${item.mediaId}",
                            ),
                        )
                    }
                    val contextTracks = contextTracksFor(controller)
                    if (contextTracks.isNotEmpty()) {
                        val items = autoLibrary.playableItems(contextTracks)
                        val index = items.indexOfFirst { it.mediaId == item.mediaId }
                        if (index >= 0) {
                            return Futures.immediateFuture(
                                MediaSession.MediaItemsWithStartPosition(
                                    items,
                                    index,
                                    startPositionMs,
                                ),
                            )
                        }
                    }
                }
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(
                        resolveMediaItems(mediaItems),
                        startIndex,
                        startPositionMs,
                    ),
                )
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
                LibraryResult.ofItem(autoLibrary.rootItem(), params),
            )

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                // Tek şarkı seçiminde hangi listenin parçası olduğunu bilmek için.
                browseContext[browser.packageName] = parentId
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(
                        autoLibrary.children(parentId, page, pageSize),
                        params,
                    ),
                )
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String,
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val item = autoLibrary.item(mediaId)
                return Futures.immediateFuture(
                    if (item != null) {
                        LibraryResult.ofItem(item, null)
                    } else {
                        LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    },
                )
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<Void>> {
                session.notifySearchResultChanged(
                    browser,
                    query,
                    autoLibrary.searchCount(query),
                    params,
                )
                return Futures.immediateFuture(LibraryResult.ofVoid(params))
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: MediaLibraryService.LibraryParams?,
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                browseContext[browser.packageName] = SEARCH_CONTEXT_PREFIX + query
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(
                        autoLibrary.search(query, page, pageSize),
                        params,
                    ),
                )
            }

            /**
             * Araçtan "çal" denildiğinde son durumu (sıra + konum) geri yükler;
             * Android Auto uygulamayı kendisi başlatabildiği için gereklidir.
             */
            @androidx.annotation.OptIn(UnstableApi::class)
            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val saved = PlaybackStateStore.load(this@PlaybackService)
                    ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
                val items = autoLibrary.playableItemsByIds(saved.trackIds)
                if (items.isEmpty()) {
                    return Futures.immediateFailedFuture(UnsupportedOperationException())
                }
                val currentId = saved.trackIds.getOrNull(saved.index)?.toString()
                val index = items.indexOfFirst { it.mediaId == currentId }.takeIf { it >= 0 } ?: 0
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(
                        items,
                        index,
                        saved.positionMs,
                    ),
                )
            }
        }

        mediaSession = MediaLibrarySession.Builder(this, player, libraryCallback)
            .setSessionActivity(sessionActivity)
            .build()
    }

    /**
     * Ana ekran widget'ını günceller. Başlık/sanatçı/albüm kütüphaneden
     * (kapak için albumId gerekir), kütüphane henüz yoksa MediaItem
     * metadata'sından alınır.
     */
    private fun publishWidget(player: Player) {
        val item = player.currentMediaItem
        val trackId = item?.mediaId?.toLongOrNull()
        val track = trackId?.let { id ->
            (application as SakiApplication).container.libraryRepository.library.value
                .tracks.firstOrNull { it.id == id }
        }
        val metadata = player.mediaMetadata
        SakiWidgetProvider.publish(
            this,
            WidgetState(
                title = track?.title ?: metadata.title?.toString().orEmpty(),
                artist = track?.artist ?: metadata.artist?.toString().orEmpty(),
                albumId = track?.albumId ?: -1L,
                isPlaying = player.isPlaying,
            ),
        )
    }

    /** Tarayıcının son görüntülediği kapsayıcı/arama listesinin şarkıları. */
    private fun contextTracksFor(controller: MediaSession.ControllerInfo): List<Track> {
        val context = browseContext[controller.packageName] ?: return emptyList()
        return if (context.startsWith(SEARCH_CONTEXT_PREFIX)) {
            autoLibrary.searchTracks(context.removePrefix(SEARCH_CONTEXT_PREFIX))
        } else {
            autoLibrary.containerTracks(context)
        }
    }

    /**
     * mediaId -> oynatılabilir MediaItem. Klasör kimlikleri alt şarkılara
     * açılır; şarkı kimlikleri MediaStore URI'siyle çözülür.
     */
    private fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> =
        mediaItems.flatMap { requested ->
            val containerTracks = autoLibrary.containerTracks(requested.mediaId)
            if (containerTracks.isNotEmpty()) {
                autoLibrary.playableItems(containerTracks)
            } else {
                val trackId = requested.mediaId.toLongOrNull()
                if (trackId == null) {
                    emptyList()
                } else {
                    listOf(autoLibrary.playableTrack(trackId, requested.mediaMetadata))
                }
            }
        }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Uyku zamanlayıcısı UI'dan Intent ile gelir (bkz. companion.setSleepTimer).
        if (intent?.action == ACTION_SLEEP_TIMER) {
            setSleepTimer(intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0))
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Uyku zamanlayıcısı: [minutes] > 0 ise süre sonunda duraklatır,
     * [SLEEP_AT_TRACK_END] ise çalan şarkı bitince duraklatır, 0 kapatır.
     */
    private fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepAtTrackEnd = false
        when {
            minutes == SLEEP_AT_TRACK_END -> {
                sleepAtTrackEnd = true
                SleepTimerState.setAtTrackEnd()
            }
            minutes > 0 -> {
                SleepTimerState.setEndAt(SystemClock.elapsedRealtime() + minutes * 60_000L)
                sleepTimerJob = mainScope.launch {
                    delay(minutes * 60_000L)
                    mediaSession?.player?.pause()
                    SleepTimerState.clear()
                }
            }
            else -> SleepTimerState.clear()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Araç (Android Auto) bağlıyken telefon uygulaması son uygulamalardan
        // kapatılsa da çalma sürsün.
        val externalController = mediaSession?.connectedControllers
            ?.any { it.packageName != packageName } == true
        if (externalController) return
        // Uygulama son uygulamalar ekranından kapatılınca müzik de dursun
        // (Media3'ün varsayılanı "çalarken devam et"tir; burada ezilir).
        mediaSession?.player?.pause()
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mainScope.cancel()
        equalizerController.release()
        SleepTimerState.clear()
        // Servis kapanınca widget "duraklatıldı" görünsün (son şarkı kalır).
        SakiWidgetProvider.markStopped(this)
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "saki_playback_v2"
        private const val LEGACY_NOTIFICATION_CHANNEL_ID = "saki_playback"

        /** Uyku zamanlayıcısı komutu: UI, süreyi dakika olarak gönderir. */
        private const val ACTION_SLEEP_TIMER = "com.yazboz.sakiplayer.action.SLEEP_TIMER"
        private const val EXTRA_SLEEP_MINUTES = "sleep_minutes"

        /** "Şarkı bitince dur" seçeneği (dakika yerine). */
        const val SLEEP_AT_TRACK_END = -1

        /** Arama sonucundan çalınırken bağlamı ("search:<sorgu>") ayırt eder. */
        private const val SEARCH_CONTEXT_PREFIX = "search:"

        /** Uyku zamanlayıcısını kurar/kapatır (0 = kapat). */
        fun setSleepTimer(context: Context, minutes: Int) {
            context.startService(
                Intent(context, PlaybackService::class.java)
                    .setAction(ACTION_SLEEP_TIMER)
                    .putExtra(EXTRA_SLEEP_MINUTES, minutes),
            )
        }
    }
}

/**
 * Media3'ün varsayılan bildirimini saran ince katman.
 *
 * Media3 çalarken bile bildirimi "dismissable" (setOngoing(false)) kurar; One UI
 * ise üst bar çipini yalnızca **ongoing** medya bildirimine yansıtır (Spotify'ın
 * bildirimi ongoing'dur). Bu yüzden çalarken FLAG_ONGOING_EVENT ekleyip
 * duraklatınca bildirimden çekilabilir bırakıyoruz — birebir Spotify davranışı.
 */
private class OngoingMediaNotificationProvider(
    private val delegate: MediaNotification.Provider,
) : MediaNotification.Provider {

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val player = mediaSession.player
        val isPlaying = player.playWhenReady &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED

        // Kapak resmi asenkron yüklenince delegate, bildirimi callback üzerinden
        // yeniden post eder; bayrak o yolda da korunmalı.
        val callback = if (isPlaying) {
            object : MediaNotification.Provider.Callback {
                override fun onNotificationChanged(notification: MediaNotification) {
                    onNotificationChangedCallback.onNotificationChanged(applyOngoing(notification))
                }
            }
        } else {
            onNotificationChangedCallback
        }
        val mediaNotification = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            callback,
        )
        return if (isPlaying) applyOngoing(mediaNotification) else mediaNotification
    }

    private fun applyOngoing(mediaNotification: MediaNotification): MediaNotification {
        mediaNotification.notification.flags =
            mediaNotification.notification.flags or Notification.FLAG_ONGOING_EVENT
        return mediaNotification
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        delegate.handleCustomCommand(session, action, extras)
}
