package com.yazboz.sakiplayer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.MediaRepository
import com.yazboz.sakiplayer.data.PlaybackStateStore
import com.yazboz.sakiplayer.playback.PlaybackService
import java.util.concurrent.Executors

/** Widget'ta gösterilen anlık durum (servis yazar, widget okur). */
data class WidgetState(
    val title: String = "",
    val artist: String = "",
    /** MediaStore albüm kimliği; kapak için. -1 = bilinmiyor. */
    val albumId: Long = -1L,
    val isPlaying: Boolean = false,
)

/**
 * Ana ekran widget'ı (RemoteViews; ek kütüphane yok). Durumu [PlaybackService]
 * şarkı/oynatma değişince [publish] ile yazar; widget `saki_widget`
 * SharedPreferences'tan okur, böylece servis yokken de son şarkı görünür.
 *
 * Düğmeler bu sağlayıcıya yayın (broadcast) gönderir; komut kısa ömürlü bir
 * `MediaController` ile oturuma iletilir. Sıra boşsa (servis kapalıyken)
 * oynat düğmesi `PlaybackStateStore`'daki son sırayı kaldığı yerden başlatır.
 */
class SakiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in COMMANDS) return
        val pending = goAsync()
        val appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            val controller = try {
                future.get()
            } catch (_: Exception) {
                // Servise bağlanılamadı; düğme sessizce yok sayılır.
                pending.finish()
                return@addListener
            }
            try {
                runCommand(appContext, controller, action)
            } finally {
                // Komutlar bağlayıcı üzerinden iletilene dek bağlantıyı kısa süre tut.
                Handler(Looper.getMainLooper()).postDelayed({
                    controller.release()
                    pending.finish()
                }, RELEASE_DELAY_MS)
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    private fun runCommand(context: Context, controller: MediaController, action: String) {
        when (action) {
            ACTION_PLAY_PAUSE -> when {
                controller.mediaItemCount == 0 -> resumeLastQueue(context, controller)
                controller.isPlaying -> controller.pause()
                else -> {
                    if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                    controller.play()
                }
            }
            ACTION_NEXT -> if (controller.hasNextMediaItem()) controller.seekToNextMediaItem()
            ACTION_PREVIOUS -> if (controller.hasPreviousMediaItem()) controller.seekToPreviousMediaItem()
        }
    }

    /** Servis yeni başladıysa son kaydedilen sırayı kaldığı yerden çalar. */
    private fun resumeLastQueue(context: Context, controller: MediaController) {
        val saved = PlaybackStateStore.load(context) ?: return
        if (saved.trackIds.isEmpty()) return
        // Yalnızca mediaId; URI ve metadata'yı servis `onSetMediaItems`'te çözer.
        val items = saved.trackIds.map { MediaItem.Builder().setMediaId(it.toString()).build() }
        val index = saved.index.coerceIn(0, items.lastIndex)
        controller.setMediaItems(items, index, saved.positionMs.coerceAtLeast(0L))
        controller.prepare()
        controller.play()
    }

    companion object {
        private const val PREFS_NAME = "saki_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ALBUM_ID = "album_id"
        private const val KEY_PLAYING = "playing"

        private const val ACTION_PLAY_PAUSE = "com.yazboz.sakiplayer.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.yazboz.sakiplayer.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.yazboz.sakiplayer.widget.PREVIOUS"
        private val COMMANDS = setOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS)

        private const val RELEASE_DELAY_MS = 1_000L

        /** Kapak çözümü ana iş parçacığını tutmasın diye tek iş parçacıklı yürütücü. */
        private val executor = Executors.newSingleThreadExecutor()

        /** Son çözülen kapak: oynat/duraklat değişiminde yeniden okunmasın. */
        @Volatile private var cachedArt: Pair<Long, Bitmap?>? = null

        /** Servisten çağrılır: durumu kaydeder ve widget'ları yeniden çizer. */
        fun publish(context: Context, state: WidgetState) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val old = load(context)
            if (old == state) return
            prefs.edit()
                .putString(KEY_TITLE, state.title)
                .putString(KEY_ARTIST, state.artist)
                .putLong(KEY_ALBUM_ID, state.albumId)
                .putBoolean(KEY_PLAYING, state.isPlaying)
                .apply()
            refresh(context, state)
        }

        /** Oynatma durduğunda (servis kapanırken) yalnızca düğmeyi "oynat"a çevirir. */
        fun markStopped(context: Context) {
            publish(context, load(context).copy(isPlaying = false))
        }

        private fun load(context: Context): WidgetState {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return WidgetState(
                title = prefs.getString(KEY_TITLE, "").orEmpty(),
                artist = prefs.getString(KEY_ARTIST, "").orEmpty(),
                albumId = prefs.getLong(KEY_ALBUM_ID, -1L),
                isPlaying = prefs.getBoolean(KEY_PLAYING, false),
            )
        }

        private fun refresh(context: Context, state: WidgetState = load(context)) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, SakiWidgetProvider::class.java)
            if (manager.getAppWidgetIds(component).isEmpty()) return
            executor.execute {
                val art = albumArt(appContext, state.albumId)
                manager.updateAppWidget(component, buildViews(appContext, state, art))
            }
        }

        private fun buildViews(context: Context, state: WidgetState, art: Bitmap?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            val hasTrack = state.title.isNotEmpty()
            views.setTextViewText(
                R.id.widget_title,
                if (hasTrack) state.title else context.getString(R.string.widget_nothing_playing),
            )
            if (hasTrack) {
                views.setTextViewText(
                    R.id.widget_artist,
                    state.artist.ifEmpty { context.getString(R.string.unknown_artist) },
                )
                views.setViewVisibility(R.id.widget_artist, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_artist, View.GONE)
            }

            if (art != null) {
                views.setImageViewBitmap(R.id.widget_art, art)
                views.setViewVisibility(R.id.widget_art, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_art, View.GONE)
            }

            views.setImageViewResource(
                R.id.widget_play_pause,
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )
            views.setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (state.isPlaying) R.string.pause else R.string.play),
            )

            views.setOnClickPendingIntent(R.id.widget_play_pause, commandIntent(context, ACTION_PLAY_PAUSE, 1))
            views.setOnClickPendingIntent(R.id.widget_next, commandIntent(context, ACTION_NEXT, 2))
            views.setOnClickPendingIntent(R.id.widget_previous, commandIntent(context, ACTION_PREVIOUS, 3))
            // Kapak/başlık alanına dokununca uygulama açılır.
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context,
                        0,
                        launch,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
            return views
        }

        private fun commandIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, SakiWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        /**
         * Albüm kapağını küçültülmüş olarak okur (RemoteViews bitmap boyutu
         * sınırlıdır). Kapak yoksa null — nota ikonu görünür.
         */
        private fun albumArt(context: Context, albumId: Long): Bitmap? {
            if (albumId < 0) return null
            cachedArt?.let { (id, bitmap) -> if (id == albumId) return bitmap }
            val uri = Uri.parse(MediaRepository.albumArtUriFor(albumId))
            val bitmap = try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= ART_SIZE_PX &&
                    bounds.outHeight / (sample * 2) >= ART_SIZE_PX
                ) {
                    sample *= 2
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            } catch (_: Exception) {
                null
            }
            cachedArt = albumId to bitmap
            return bitmap
        }

        private const val ART_SIZE_PX = 160
    }
}
