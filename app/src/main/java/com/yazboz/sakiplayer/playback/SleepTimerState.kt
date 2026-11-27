package com.yazboz.sakiplayer.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Uyku zamanlayıcısının canlı durumu.
 *
 * Servis ile UI aynı süreçte çalıştığı için paylaşılan bir nesne yeterli;
 * SharedPreferences kullanılmaz çünkü zamanlayıcı servis ömrüne bağlıdır
 * (servis kapanınca sıfırlanması doğru davranıştır).
 */
object SleepTimerState {

    /** Bitiş zamanı: `SystemClock.elapsedRealtime()` temelli; 0 = kapalı. */
    private val _endAt = MutableStateFlow(0L)
    val endAt: StateFlow<Long> = _endAt

    /** "Şarkı bitince dur" seçili mi? */
    private val _atTrackEnd = MutableStateFlow(false)
    val atTrackEnd: StateFlow<Boolean> = _atTrackEnd

    fun setEndAt(elapsedRealtimeMs: Long) {
        _endAt.value = elapsedRealtimeMs
        _atTrackEnd.value = false
    }

    fun setAtTrackEnd() {
        _endAt.value = 0L
        _atTrackEnd.value = true
    }

    fun clear() {
        _endAt.value = 0L
        _atTrackEnd.value = false
    }
}
