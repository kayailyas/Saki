package com.yazboz.sakiplayer.data

import android.content.Context

/** Diskte saklanan son oynatma durumu (kimlikler + konum). */
data class SavedPlaybackState(
    val trackIds: List<Long>,
    val index: Int,
    val positionMs: Long,
)

/**
 * Son çalan şarkıyı, sırayı ve konumu saklar; uygulama yeniden açıldığında
 * kaldığı yerden (duraklamış halde) devam etmek için kullanılır.
 *
 * Ayrı bir SharedPreferences dosyası kullanılır: ayarlardan (dil, shuffle,
 * klasörler) bağımsızdır ve büyük sıralarda `saki_prefs`'i şişirmez.
 */
object PlaybackStateStore {

    private const val PREFS_NAME = "saki_playback_state"
    private const val KEY_IDS = "queue_ids"
    private const val KEY_INDEX = "queue_index"
    private const val KEY_POSITION = "position_ms"
    private const val SEPARATOR = ","

    fun save(context: Context, trackIds: List<Long>, index: Int, positionMs: Long) {
        if (trackIds.isEmpty()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_IDS, trackIds.joinToString(SEPARATOR))
            .putInt(KEY_INDEX, index.coerceIn(0, trackIds.lastIndex))
            .putLong(KEY_POSITION, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun load(context: Context): SavedPlaybackState? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_IDS, null) ?: return null
        val ids = raw.split(SEPARATOR).mapNotNull { it.toLongOrNull() }
        if (ids.isEmpty()) return null
        return SavedPlaybackState(
            trackIds = ids,
            index = prefs.getInt(KEY_INDEX, 0).coerceIn(0, ids.lastIndex),
            positionMs = prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L),
        )
    }
}
