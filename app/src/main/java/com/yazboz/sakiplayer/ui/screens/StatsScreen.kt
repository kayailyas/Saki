package com.yazboz.sakiplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.Artist
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.data.db.PlayEventEntity
import com.yazboz.sakiplayer.data.db.TrackPlayCount
import com.yazboz.sakiplayer.ui.SakiViewModel
import com.yazboz.sakiplayer.ui.components.AlbumArt
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Takvim bazlı zaman penceresi: başlangıç anı + grafik kovaları
 * (hafta/ay = günlük, yıl = aylık kovalar).
 */
private data class StatsWindow(
    val startSec: Long,
    val buckets: List<Bucket>,
) {
    data class Bucket(val label: String, val startSec: Long, val endSec: Long)
}

private fun buildStatsWindow(period: Int): StatsWindow {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val startDate = when (period) {
        0 -> today.with(TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).firstDayOfWeek))
        1 -> today.withDayOfMonth(1)
        else -> today.withDayOfYear(1)
    }
    val buckets = when (period) {
        0, 1 -> {
            val dayCount = ChronoUnit.DAYS.between(startDate, today) + 1
            (0 until dayCount).map { day ->
                val date = startDate.plusDays(day.toLong())
                StatsWindow.Bucket(
                    label = date.dayOfMonth.toString(),
                    startSec = date.atStartOfDay(zone).toEpochSecond(),
                    endSec = date.plusDays(1).atStartOfDay(zone).toEpochSecond(),
                )
            }
        }
        else -> (0 until 12).map { month ->
            val firstDay = startDate.plusMonths(month.toLong()).withDayOfMonth(1)
            StatsWindow.Bucket(
                label = firstDay.month.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                startSec = firstDay.atStartOfDay(zone).toEpochSecond(),
                endSec = firstDay.plusMonths(1).atStartOfDay(zone).toEpochSecond(),
            )
        }
    }
    return StatsWindow(startDate.atStartOfDay(zone).toEpochSecond(), buckets)
}

/**
 * İstatistik sayfası: takvim bazlı hafta/ay/yıl penceresinde dinleme sayıları.
 * Şarkı modu: şarkı başına sayım + top 3 özeti. Sanatçı modu: sanatçı toplamı.
 * Pencerenin dağılımı üstte mini bar grafik olarak gösterilir (saki.md §2A).
 */
@Composable
fun StatsScreen(
    viewModel: SakiViewModel,
    tracks: List<Track>,
    artists: List<Artist>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var period by rememberSaveable { mutableStateOf(0) } // 0 = hafta, 1 = ay, 2 = yıl
    var mode by rememberSaveable { mutableStateOf(0) }   // 0 = şarkılar, 1 = sanatçılar
    val window = remember(period) { buildStatsWindow(period) }

    val counts by remember(period) { viewModel.trackPlayCounts(window.startSec) }
        .collectAsState(initial = emptyList())
    val total by remember(period) { viewModel.totalPlays(window.startSec) }
        .collectAsState(initial = 0)
    val events by remember(period) { viewModel.playEventsSince(window.startSec) }
        .collectAsState(initial = emptyList<PlayEventEntity>())

    val artistIdByTrack = remember(tracks) { tracks.associate { it.id to it.artistId } }
    val artistCounts = remember(counts, artistIdByTrack) {
        val totals = HashMap<Long, Int>()
        for (count in counts) {
            val artistId = artistIdByTrack[count.trackId] ?: continue
            totals[artistId] = (totals[artistId] ?: 0) + count.playCount
        }
        artists.mapNotNull { artist ->
            totals[artist.id]?.takeIf { it > 0 }?.let { artist to it }
        }.sortedByDescending { (_, playCount) -> playCount }
    }
    val bucketCounts = remember(window, events) {
        IntArray(window.buckets.size) { index ->
            val bucket = window.buckets[index]
            events.count { event ->
                event.playedAt >= bucket.startSec && event.playedAt < bucket.endSec
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Üst şerit: geri + başlık + toplam dinleme
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Text(
                text = stringResource(R.string.stats_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.stats_total, total),
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
                modifier = Modifier.padding(end = 12.dp),
            )
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            SegmentedButton(
                selected = period == 0,
                onClick = { period = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                label = { Text(stringResource(R.string.stats_week)) },
            )
            SegmentedButton(
                selected = period == 1,
                onClick = { period = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                label = { Text(stringResource(R.string.stats_month)) },
            )
            SegmentedButton(
                selected = period == 2,
                onClick = { period = 2 },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                label = { Text(stringResource(R.string.stats_year)) },
            )
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 0.dp),
        ) {
            SegmentedButton(
                selected = mode == 0,
                onClick = { mode = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                label = { Text(stringResource(R.string.stats_mode_tracks)) },
            )
            SegmentedButton(
                selected = mode == 1,
                onClick = { mode = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                label = { Text(stringResource(R.string.stats_mode_artists)) },
            )
        }

        val listIsEmpty = if (mode == 0) counts.isEmpty() else artistCounts.isEmpty()
        if (listIsEmpty) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.stats_empty),
                    color = SakiTextSecondary,
                )
            }
        } else {
            LazyColumn {
                item { StatsChart(window = window, bucketCounts = bucketCounts) }
                if (mode == 0) {
                    item {
                        TopSection(
                            tracks = tracks,
                            counts = counts,
                            onPlay = { viewModel.playTracks(listOf(it), 0) },
                        )
                    }
                    items(counts, key = { it.trackId }) { count ->
                        val track = tracks.firstOrNull { it.id == count.trackId }
                        if (track != null) {
                            StatRow(
                                track = track,
                                playCount = count.playCount,
                                onClick = { viewModel.playTracks(listOf(track), 0) },
                            )
                        }
                    }
                } else {
                    items(artistCounts, key = { (artist, _) -> artist.id }) { (artist, playCount) ->
                        val artistTracks = remember(artist.id, tracks) {
                            tracks.filter { it.artistId == artist.id }
                        }
                        ArtistStatRow(
                            artist = artist,
                            playCount = playCount,
                            onClick = { viewModel.playTracks(artistTracks, 0) },
                        )
                    }
                }
            }
        }
    }
}

/** Pencere içindeki dinleme dağılımı: günlük (hafta/ay) veya aylık (yıl) barlar. */
@Composable
private fun StatsChart(
    window: StatsWindow,
    bucketCounts: IntArray,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = stringResource(R.string.stats_chart),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        val maxCount = maxOf(1, bucketCounts.maxOrNull() ?: 0)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            window.buckets.forEachIndexed { index, bucket ->
                val count = bucketCounts.getOrElse(index) { 0 }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                if (count > 0) (4f + 70f * count / maxCount).dp else 2.dp,
                            )
                            .clip(
                                RoundedCornerShape(
                                    topStart = 2.dp, topEnd = 2.dp,
                                    bottomStart = 0.dp, bottomEnd = 0.dp,
                                ),
                            )
                            .background(
                                if (count > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    SakiTextSecondary.copy(alpha = 0.3f)
                                },
                            ),
                    )
                    // 30+ kovada etiket sığmaz; yalnızca hafta (7) ve yıl (12) göster.
                    if (window.buckets.size <= 12) {
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = SakiTextSecondary,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Listenin üstündeki "en çok dinlenen top 3" özeti. */
@Composable
private fun TopSection(
    tracks: List<Track>,
    counts: List<TrackPlayCount>,
    onPlay: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(bottom = 4.dp)) {
        Text(
            text = stringResource(R.string.stats_top),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            counts.take(3).forEachIndexed { index, count ->
                tracks.firstOrNull { it.id == count.trackId }?.let { track ->
                    TopCard(
                        rank = index + 1,
                        track = track,
                        playCount = count.playCount,
                        onClick = { onPlay(track) },
                        modifier = Modifier
                            .weight(1f)
                            .padding(4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopCard(
    rank: Int,
    track: Track,
    playCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AlbumArt(
            track = track,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 6,
        )
        Text(
            text = "#$rank",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = stringResource(R.string.stats_play_count, playCount),
            style = MaterialTheme.typography.labelMedium,
            color = SakiTextSecondary,
        )
    }
}

@Composable
private fun StatRow(
    track: Track,
    playCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AlbumArt(track = track, cornerRadius = 6)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist.ifEmpty { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.stats_play_count, playCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ArtistStatRow(
    artist: Artist,
    playCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = SakiTextSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = artist.name.ifEmpty { stringResource(R.string.unknown_artist) },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.stats_play_count, playCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
