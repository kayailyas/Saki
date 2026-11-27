package com.yazboz.sakiplayer.data

import java.util.Locale

/**
 * Uygulama tanımlı 5 bantlı ekolayzer modeli.
 *
 * Cihazın kendi ekolayzeri farklı sayıda bant sunabildiği için (genelde 5,
 * bazen 10) bant merkezleri sabit tutulur; uygulama sırasında her cihaz bandı
 * en yakın merkez frekansa eşlenir. Kazançlar **milibel** cinsindendir
 * (100 mB = 1 dB) — Android `Equalizer` API'si bu birimi kullanır.
 */
object EqualizerSettings {
    const val BAND_COUNT = 5

    /** Bant merkez frekansları (mHz): 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz. */
    val bandCentersMilliHz = intArrayOf(60_000, 230_000, 910_000, 3_600_000, 14_000_000)

    /** Slider aralığı (dB). Uygulanırken cihazın gerçek aralığına kırpılır. */
    const val MIN_DB = -12
    const val MAX_DB = 12

    val flat = intArrayOf(0, 0, 0, 0, 0)
    val bass = intArrayOf(700, 400, 0, 0, -200)
    val vocal = intArrayOf(-200, 0, 400, 300, 0)
    val treble = intArrayOf(-200, -100, 0, 400, 600)

    /** "60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz". */
    fun bandLabel(index: Int): String {
        val milliHz = bandCentersMilliHz.getOrElse(index) { 0 }
        if (milliHz < 1_000_000) return "${milliHz / 1_000} Hz"
        val khz = milliHz / 1_000_000.0
        return if (khz == khz.toInt().toDouble()) {
            "${khz.toInt()} kHz"
        } else {
            String.format(Locale.US, "%.1f kHz", khz)
        }
    }
}
