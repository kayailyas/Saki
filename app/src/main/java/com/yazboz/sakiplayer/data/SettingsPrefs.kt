package com.yazboz.sakiplayer.data

import android.content.Context

/**
 * Basit ayar deposu (dil + taranacak klasörler + karıştırma modu). Hafiflik
 * hedefi gereği DataStore yerine SharedPreferences kullanılır.
 */
object SettingsPrefs {
    const val PREFS_NAME = "saki_prefs"
    const val DEFAULT_LANGUAGE = "en"
    const val KEY_LANGUAGE = "app_language"
    private const val KEY_SCAN_FOLDERS = "scan_folders"
    private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLanguage(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE

    /** Boş küme = tüm cihaz taranır. Sondaki '/' normalize edilir. */
    fun getScanFolders(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SCAN_FOLDERS, emptySet())?.toSet()
            ?.mapNotNull { it.trimEnd('/').takeIf { path -> path.isNotBlank() } }
            ?.toSet() ?: emptySet()

    fun setScanFolders(context: Context, folders: Set<String>) {
        val cleaned = folders.mapNotNull { it.trimEnd('/').takeIf { path -> path.isNotBlank() } }.toSet()
        prefs(context).edit().putStringSet(KEY_SCAN_FOLDERS, cleaned).apply()
    }

    /**
     * Karıştırma modu kalıcıdır: uygulama kapanıp açılsa da son tercih korunur.
     * Yeni kurulan sıralar (ör. klasörde "Tümünü çal") bu bayrağa göre karıştırılır.
     */
    fun getShuffleEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHUFFLE_ENABLED, false)

    fun setShuffleEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHUFFLE_ENABLED, enabled).apply()
    }

    /** Şarkılar sekmesinin sıralama tercihi (bilinmeyen değer = başlık). */
    fun getTrackSort(context: Context): TrackSort {
        val raw = prefs(context).getString(KEY_TRACK_SORT, null)
        return TrackSort.entries.firstOrNull { it.name == raw } ?: TrackSort.TITLE
    }

    fun setTrackSort(context: Context, sort: TrackSort) {
        prefs(context).edit().putString(KEY_TRACK_SORT, sort.name).apply()
    }

    /** Ekolayzer varsayılan olarak kapalıdır. */
    fun isEqualizerEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EQUALIZER_ENABLED, false)

    fun setEqualizerEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EQUALIZER_ENABLED, enabled).apply()
    }

    /**
     * Bant kazançları (milibel) virgülle ayrılmış metin olarak saklanır.
     * Kayıt yoksa ya da bant sayısı uymuyorsa düz (0) değerler döner.
     */
    fun getEqualizerBands(context: Context): IntArray {
        val raw = prefs(context).getString(KEY_EQUALIZER_BANDS, null)
        val parsed = raw?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
        return if (parsed != null && parsed.size == EqualizerSettings.BAND_COUNT) {
            parsed.toIntArray()
        } else {
            EqualizerSettings.flat.copyOf()
        }
    }

    fun setEqualizerBands(context: Context, bands: IntArray) {
        prefs(context).edit().putString(KEY_EQUALIZER_BANDS, bands.joinToString(",")).apply()
    }

    private const val KEY_TRACK_SORT = "track_sort"
    private const val KEY_EQUALIZER_ENABLED = "equalizer_enabled"
    private const val KEY_EQUALIZER_BANDS = "equalizer_bands"
}
