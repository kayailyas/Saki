package com.yazboz.sakiplayer.data

/**
 * Şarkılar sekmesindeki listelerin sıralama ölçütü. Tercih `saki_prefs`'te
 * (`track_sort`) saklanır; MediaStore taraması zaten başlığa göre sıralı geldiği
 * için varsayılan [TITLE]'dır.
 */
enum class TrackSort {
    TITLE,
    ARTIST,
    /** En yeni eklenen önce. */
    DATE_ADDED,
    /** En kısa önce. */
    DURATION;

    val comparator: Comparator<Track>
        get() = when (this) {
            TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            // Sanatçı boşsa ("Bilinmeyen") sona düşsün; aynı sanatçıda başlığa göre.
            ARTIST -> compareBy<Track> { it.artist.isEmpty() }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            DATE_ADDED -> compareByDescending<Track> { it.dateAddedSec }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            DURATION -> compareBy<Track> { it.durationMs }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        }
}

fun List<Track>.sortedFor(sort: TrackSort): List<Track> = sortedWith(sort.comparator)
