package com.yazboz.sakiplayer.data

/**
 * Klasör yolları üzerinde ortak gruplama yardımcıları.
 * Hem ana sayfanın (TracksScreen) hem Ayarlar'ın klasör listesi bunu kullanır;
 * ikisi aynı seviyeyi gösterir ki seçim mental modeli tutarlı olsun.
 */

/**
 * Verilen yolların bileşen bazında (dizin seviyesi) en derin ortak atası.
 * Örn. "/storage/emulated/0/Music" ve "/storage/emulated/0/Fcard" ->
 * "/storage/emulated/0". Ortak ata yoksa boş string döner.
 */
fun commonRootDir(paths: List<String>): String {
    if (paths.isEmpty()) return ""
    var parts = paths.first().split('/')
    for (path in paths.drop(1)) {
        val other = path.split('/')
        val n = minOf(parts.size, other.size)
        var i = 0
        while (i < n && parts[i] == other[i]) i++
        parts = parts.subList(0, i)
        if (parts.isEmpty()) return ""
    }
    return parts.joinToString("/")
}

/**
 * Yolun depolama kökü: "/storage/<birim>/<indeks>" kalıbı (birincil depolamada
 * "/storage/emulated/0", SD kartta "/storage/XXXX-XXXX"). Kalıba uymuyorsa null.
 */
private fun storageRootOf(path: String): String? {
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.size >= 3 && parts[0] == "storage") {
        return "/storage/${parts[1]}/${parts[2]}"
    }
    return null
}

/**
 * Her yolun, depolama köküne göre birinci seviye çocuk dizini.
 * Ortak-ata yaklaşımı yerine depolama kökü kullanılır: tüm müzik tek ağaçta
 * olsa bile ("Music" ve altında "m2") liste "Music"i tek satır gösterir;
 * alt klasörler kardeş gibi listelenmez.
 */
fun topLevelChildDirs(paths: List<String>): List<String> {
    val root = paths.firstNotNullOfOrNull { storageRootOf(it) } ?: commonRootDir(paths)
    if (root.isBlank()) return emptyList()
    val prefix = "$root/"
    return paths.mapNotNull { path ->
        val relative = path.removePrefix(prefix)
        when {
            // Tüm yollar aynıysa ortak ata yolun kendisi olur.
            relative.isEmpty() -> path
            // Yol doğrudan kökün çocuğu.
            !relative.contains('/') -> path
            // Alt dizinler: birinci bileşen kadar kırp.
            else -> "$root/${relative.substringBefore('/')}"
        }
    }.distinct()
}
