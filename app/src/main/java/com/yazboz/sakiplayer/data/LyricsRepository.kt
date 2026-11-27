package com.yazboz.sakiplayer.data

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Now Playing söz panelinin durumu. */
sealed interface LyricsState {
    /** Okuma sürüyor; panel boş görünür (yanıp sönmeyi önler). */
    data object Loading : LyricsState

    /** Bu şarkı için söz dosyası yok. */
    data object None : LyricsState

    /** Okunan söz satırları (boş satır = paragraf aralığı). */
    data class Loaded(val lines: List<String>) : LyricsState
}

/**
 * Şarkı sözlerini cihazdaki `.lrc`/`.txt` yan dosyalarından okur.
 * Ağ yoktur, ek izin gerekmez; sözler tamamen yerel kalır.
 *
 * Aranan adlar (sırayla): ses dosyasının kendi adı, `Sanatçı - Başlık`,
 * `Başlık`. İlk bulunan dosya kazanır. Konumlar:
 *  1. Ses dosyasının yanı — sözlerin doğal yeri (PC'den senkronlanınca hazır).
 *  2. `Android/media/<paket>/lyrics/` — uygulamanın kendi medya klasörü.
 *  3. `Android/data/<paket>/files/lyrics/` — uygulama dış dosya alanı.
 *
 * Yan dosyaya erişim engellenirse (scoped storage kısıtı olan cihazlarda)
 * 2 ve 3 numaralı klasörler devreye girer.
 *
 * Zaman damgaları (`[mm:ss.xx]`) ve `[ar:...]` gibi LRC üst bilgileri gösterim
 * sırasında atılır: düz sözler de senkron sözler de aynı panelde okunur.
 */
class LyricsRepository(private val context: Context) {

    /** Sırasıyla denenen uzantılar (`lrc` öncelikli, düz metin de kabul). */
    private val extensions = listOf("lrc", "txt")

    /** Uygulama klasörleri yalnızca bir kez oluşturulur. */
    private var dirsPrepared = false

    suspend fun load(track: Track): List<String> = withContext(Dispatchers.IO) {
        if (!dirsPrepared) {
            runCatching { lyricsDirs().forEach { it.mkdirs() } }
            dirsPrepared = true
        }
        val file = candidates(track).firstOrNull { it.isFile } ?: return@withContext emptyList()
        runCatching { parse(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    /** Aday dosya yolları: önce ses dosyasının yanı, sonra uygulama klasörleri. */
    private fun candidates(track: Track): List<File> {
        val out = ArrayList<File>(12)
        val audioBase = track.path.substringAfterLast('/').substringBeforeLast('.')
        val title = sanitize(track.title)
        val artist = sanitize(track.artist)

        if (track.path.isNotEmpty()) {
            val audio = File(track.path)
            val dir = audio.parentFile
            if (dir != null) {
                for (ext in extensions) out += File(dir, "$audioBase.$ext")
                // Dosya adında YouTube kimliği gibi ekler olabilir; etiketten
                // türetilen adlarla da ara (ör. "Sanatçı - Başlık.lrc").
                if (title.isNotEmpty()) {
                    for (ext in extensions) {
                        if (artist.isNotEmpty()) out += File(dir, "$artist - $title.$ext")
                        out += File(dir, "$title.$ext")
                    }
                }
            }
        }

        if (audioBase.isNotEmpty()) {
            for (ext in extensions) {
                for (dir in lyricsDirs()) out += File(dir, "$audioBase.$ext")
            }
        }
        return out
    }

    private fun lyricsDirs(): List<File> {
        val dirs = ArrayList<File>(2)
        @Suppress("DEPRECATION")
        val storage = Environment.getExternalStorageDirectory()
        dirs += File(storage, "Android/media/${context.packageName}/lyrics")
        context.getExternalFilesDir("lyrics")?.let { dirs += it }
        return dirs
    }

    /** Dosya adında geçersiz karakterleri temizler. */
    private fun sanitize(name: String): String = name
        .replace(INVALID_CHARS, " ")
        .replace(WHITESPACE, " ")
        .trim()
        .trimEnd('.')

    /** `.lrc` içeriğini gösterilecek satırlara çevirir. */
    private fun parse(raw: String): List<String> {
        val out = ArrayList<String>()
        raw.removePrefix("\uFEFF").lineSequence().forEach { original ->
            var line = original.trim()
            if (line.isEmpty()) {
                // Ardışık boş satırları tek paragraf aralığına indir.
                if (out.isNotEmpty() && out.last().isNotEmpty()) out += ""
                return@forEach
            }
            if (META_TAG.matches(line)) return@forEach
            // Satır başındaki tüm zaman damgalarını at (çeviri satırlarında birden fazla olabilir).
            while (true) {
                val match = TIME_TAG.find(line) ?: break
                if (match.range.first != 0) break
                line = line.substring(match.range.last + 1).trimStart()
            }
            if (line.isNotEmpty()) out += line
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
        return out
    }

    private companion object {
        /** `[01:23]`, `[01:23.45]`, `[01:23:456]` gibi zaman damgaları. */
        val TIME_TAG = Regex("""^\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?]""")

        /** `[ar:...]`, `[ti:...]`, `[offset:...]` gibi LRC üst bilgileri. */
        val META_TAG = Regex(
            """^\[(ar|ti|al|au|by|offset|length|re|tool|ve):.*]$""",
            RegexOption.IGNORE_CASE,
        )

        /** Dosya adında kullanılamayan karakterler. */
        val INVALID_CHARS = Regex("""[\\/:*?"<>|]""")
        val WHITESPACE = Regex("""\s+""")
    }
}
