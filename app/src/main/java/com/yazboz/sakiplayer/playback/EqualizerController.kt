package com.yazboz.sakiplayer.playback

import android.media.audiofx.Equalizer
import android.util.Log
import com.yazboz.sakiplayer.data.EqualizerRepository
import com.yazboz.sakiplayer.data.EqualizerSettings
import kotlin.math.abs
import kotlin.math.ln

/**
 * Android `Equalizer` efektini ExoPlayer'ın ses oturumuna bağlar.
 *
 * Efekt yalnızca ekolayzer açıkken oluşturulur, kapatılınca serbest bırakılır
 * (kaynak tüketmesin). Cihaz bantları sabit 5 uygulama bandından en yakın
 * merkez frekanslıya (logaritmik uzaklık) eşlenir; kazanç cihazın gerçek
 * aralığına kırpılır. Bazı cihazlarda efekt oluşturulamayabilir — bu durumda
 * hata yutulur, oynatma etkilenmez.
 *
 * Ana iş parçacığında kullanılmalıdır.
 */
class EqualizerController {

    private var equalizer: Equalizer? = null
    private var audioSessionId: Int = 0
    private var settings: EqualizerRepository.Settings? = null

    fun setAudioSessionId(sessionId: Int) {
        if (sessionId == audioSessionId) return
        audioSessionId = sessionId
        // Oturum değişince eski efekt yeni oturuma taşınamaz; yeniden kurulur.
        releaseEffect()
        apply()
    }

    fun update(newSettings: EqualizerRepository.Settings) {
        settings = newSettings
        apply()
    }

    fun release() {
        releaseEffect()
        settings = null
    }

    private fun apply() {
        val current = settings ?: return
        if (!current.enabled || audioSessionId <= 0) {
            releaseEffect()
            return
        }
        try {
            val eq = equalizer ?: Equalizer(0, audioSessionId).also { equalizer = it }
            val range = eq.bandLevelRange // [min, max] milibel
            for (band in 0 until eq.numberOfBands) {
                val appBand = nearestAppBand(eq.getCenterFreq(band.toShort()))
                val level = current.bands.getOrElse(appBand) { 0 }
                    .coerceIn(range[0].toInt(), range[1].toInt())
                eq.setBandLevel(band.toShort(), level.toShort())
            }
            eq.enabled = true
        } catch (e: RuntimeException) {
            // UnsupportedOperationException / IllegalStateException / IllegalArgumentException
            Log.w(TAG, "Equalizer could not be applied", e)
            releaseEffect()
        }
    }

    private fun releaseEffect() {
        equalizer?.let {
            runCatching { it.enabled = false }
            it.release()
        }
        equalizer = null
    }

    private fun nearestAppBand(centerMilliHz: Int): Int {
        if (centerMilliHz <= 0) return 0
        val target = ln(centerMilliHz.toDouble())
        return EqualizerSettings.bandCentersMilliHz.indices.minBy { index ->
            abs(ln(EqualizerSettings.bandCentersMilliHz[index].toDouble()) - target)
        }
    }

    private companion object {
        const val TAG = "SakiEqualizer"
    }
}
