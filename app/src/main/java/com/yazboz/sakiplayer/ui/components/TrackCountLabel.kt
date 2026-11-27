package com.yazboz.sakiplayer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.Track

/**
 * Toplam süreyi dakikaya yuvarlar (en yakın dakika; 1 saniyelik şarkı bile
 * "1 dk" görünür). Boş liste 0 döner.
 */
fun totalMinutes(ms: Long): Int =
    if (ms <= 0L) 0
    else ((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(1)

fun totalMinutes(tracks: List<Track>): Int =
    totalMinutes(tracks.sumOf { it.durationMs })

/** "12 tracks · 43 min" / "12 şarkı · 43 dk" etiketi. */
@Composable
fun trackCountLabel(count: Int, tracks: List<Track>): String =
    stringResource(R.string.track_count_minutes, count, totalMinutes(tracks))

/** Track listesi elde yokken (ör. yalnızca süreler biliniyorsa) aynı etiket. */
@Composable
fun trackCountLabel(count: Int, totalMs: Long): String =
    stringResource(R.string.track_count_minutes, count, totalMinutes(totalMs))
