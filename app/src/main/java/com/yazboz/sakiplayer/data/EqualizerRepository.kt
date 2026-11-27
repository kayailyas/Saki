package com.yazboz.sakiplayer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Ekolayzer tercihlerini (açık/kapalı + bant kazançları) tutar.
 *
 * Tercih SharedPreferences'a yazılır; [settings] akışını hem Ayarlar ekranı
 * hem de `PlaybackService` dinler. Böylece uygulama kapalıyken yapılan
 * değişiklik bir sonraki çalmada, çalarken yapılan değişiklik ise anında
 * uygulanır.
 */
class EqualizerRepository(context: Context) {

    private val appContext = context.applicationContext

    private val _settings = MutableStateFlow(
        Settings(
            enabled = SettingsPrefs.isEqualizerEnabled(appContext),
            bands = SettingsPrefs.getEqualizerBands(appContext).toList(),
        ),
    )
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        SettingsPrefs.setEqualizerEnabled(appContext, enabled)
        _settings.update { it.copy(enabled = enabled) }
    }

    /** Tek bandın kazancını milibel cinsinden ayarlar. */
    fun setBand(index: Int, millibels: Int) {
        if (index !in 0 until EqualizerSettings.BAND_COUNT) return
        val clamped = millibels.coerceIn(
            EqualizerSettings.MIN_DB * 100,
            EqualizerSettings.MAX_DB * 100,
        )
        val bands = _settings.value.bands.toMutableList()
        bands[index] = clamped
        persist(bands)
    }

    /** Hazır ayarlardan birini uygular (değerler milibel). */
    fun applyPreset(preset: IntArray) {
        val bands = List(EqualizerSettings.BAND_COUNT) { index ->
            preset.getOrElse(index) { 0 }
                .coerceIn(EqualizerSettings.MIN_DB * 100, EqualizerSettings.MAX_DB * 100)
        }
        persist(bands.toMutableList())
    }

    private fun persist(bands: MutableList<Int>) {
        SettingsPrefs.setEqualizerBands(appContext, bands.toIntArray())
        _settings.update { it.copy(bands = bands) }
    }

    data class Settings(
        val enabled: Boolean,
        /** Band başına kazanç (milibel); uzunluk [EqualizerSettings.BAND_COUNT]. */
        val bands: List<Int>,
    )
}
