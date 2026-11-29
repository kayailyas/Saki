package com.yazboz.sakiplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.SystemClock
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.LyricsState
import com.yazboz.sakiplayer.playback.PlaybackService
import com.yazboz.sakiplayer.playback.PlayerState
import com.yazboz.sakiplayer.playback.UpNextEntry
import com.yazboz.sakiplayer.ui.components.AlbumArt
import com.yazboz.sakiplayer.ui.components.formatDuration
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary
import kotlinx.coroutines.delay

/**
 * Tam ekran oynatıcı (saki.md §2B): büyük kapak, favori kalbi, seekbar,
 * karıştır/döngü/önceki-sonraki ve büyük oynat-duraklat butonu.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerState,
    isFavorite: Boolean,
    lyrics: LyricsState,
    onToggleFavorite: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPlayUpNext: (Int) -> Unit,
    onRemoveUpNext: (Int) -> Unit,
    onMoveUpNext: (from: Int, to: Int) -> Unit,
    sleepTimerEndAt: Long,
    sleepTimerAtTrackEnd: Boolean,
    onSetSleepTimer: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return

    var sliderDragging by remember { mutableStateOf(false) }
    var sliderPosition by remember { mutableFloatStateOf(0f) }
    // Sıradaki kartının açık/kapalı durumu; ekran dönünce de korunur.
    var upNextExpanded by rememberSaveable { mutableStateOf(true) }
    // Söz panelinin açık/kapalı durumu.
    var lyricsExpanded by rememberSaveable { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Üst bar: kapat + başlık
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.close),
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = stringResource(R.string.now_playing),
                style = MaterialTheme.typography.titleSmall,
                color = SakiTextSecondary,
                modifier = Modifier.align(Alignment.Center),
            )
            SleepTimerButton(
                endAt = sleepTimerEndAt,
                atTrackEnd = sleepTimerAtTrackEnd,
                onSetSleepTimer = onSetSleepTimer,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        // Büyük albüm kapağı (kapaksız dosyalarda nota ikonu fallback)
        AlbumArt(
            track = track,
            cornerRadius = 16,
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(0.85f)
                .aspectRatio(1f),
        )

        // Başlık + favori
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist.ifEmpty { stringResource(R.string.unknown_artist) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SakiTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { onToggleFavorite(track.id) }) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(R.string.add_favorite),
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else SakiTextSecondary,
                )
            }
        }

        // Seekbar + süre göstergeleri
        Column(modifier = Modifier.padding(top = 16.dp)) {
            val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
            Slider(
                value = if (sliderDragging) sliderPosition else progress,
                onValueChange = {
                    sliderDragging = true
                    sliderPosition = it
                },
                onValueChangeFinished = {
                    onSeek((sliderPosition * state.durationMs).toLong())
                    sliderDragging = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDuration(if (sliderDragging) (sliderPosition * state.durationMs).toLong() else state.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = SakiTextSecondary,
                )
                Text(
                    text = formatDuration(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = SakiTextSecondary,
                )
            }
        }

        // Kontroller
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary else SakiTextSecondary,
                )
            }
            IconButton(onClick = onPrevious) {
                Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous_track), modifier = Modifier.size(40.dp))
            }
            // Büyük oynat/duraklat butonu
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (state.isPlaying) stringResource(R.string.pause) else stringResource(R.string.play),
                    tint = MaterialTheme.colorScheme.background,
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.SkipNext, stringResource(R.string.next_track), modifier = Modifier.size(40.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    imageVector = if (state.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE)
                        Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = stringResource(R.string.repeat),
                    tint = if (state.repeatMode == androidx.media3.common.Player.REPEAT_MODE_OFF)
                        SakiTextSecondary else MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Alt kart: sıradaki en fazla 5 şarkı — dokununca o şarkıya atlar.
        if (state.upNext.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.up_next),
                        style = MaterialTheme.typography.labelSmall,
                        color = SakiTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    // Aç/kapa düğmesi: listeyi saklar, kart başlığı kalır.
                    IconButton(onClick = { upNextExpanded = !upNextExpanded }) {
                        Icon(
                            imageVector = if (upNextExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = stringResource(
                                if (upNextExpanded) R.string.up_next_hide else R.string.up_next_show
                            ),
                            tint = SakiTextSecondary,
                        )
                    }
                }
                if (upNextExpanded) {
                    state.upNext.forEachIndexed { position, entry ->
                        UpNextRow(
                            entry = entry,
                            // İlk satır çalan şarkının önüne geçemez; son şarkı aşağı inemez.
                            canMoveUp = position > 0,
                            canMoveDown = entry.queueIndex < state.queueSize - 1,
                            onPlay = { onPlayUpNext(entry.queueIndex) },
                            onRemove = { onRemoveUpNext(entry.queueIndex) },
                            onMove = { delta -> onMoveUpNext(entry.queueIndex, entry.queueIndex + delta) },
                        )
                    }
                }
        }
        }

        // Alt kart: şarkı sözleri — açılır/kapanır; ~12 satır görünür, kalanı kaydırılır.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Lyrics,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.lyrics),
                    style = MaterialTheme.typography.labelSmall,
                    color = SakiTextSecondary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { lyricsExpanded = !lyricsExpanded }) {
                    Icon(
                        imageVector = if (lyricsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(
                            if (lyricsExpanded) R.string.lyrics_hide else R.string.lyrics_show
                        ),
                        tint = SakiTextSecondary,
                    )
                }
            }
            if (lyricsExpanded) {
                when (lyrics) {
                    is LyricsState.Loaded -> LyricsBody(lyrics.lines)
                    LyricsState.None -> Text(
                        text = stringResource(R.string.lyrics_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SakiTextSecondary,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    )
                    LyricsState.Loading -> Unit
                }
            }
        }
    }
}

/**
 * "Sıradaki" kartındaki satır: dokununca o şarkıya atlar; üç nokta menüsünde
 * sıradan çıkar / yukarı taşı / aşağı taşı.
 */
@Composable
private fun UpNextRow(
    entry: UpNextEntry,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (delta: Int) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = entry.track.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.track.artist.ifEmpty { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                    tint = SakiTextSecondary,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove_from_queue)) },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    },
                )
                if (canMoveUp) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_up)) },
                        onClick = {
                            menuOpen = false
                            onMove(-1)
                        },
                    )
                }
                if (canMoveDown) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_down)) },
                        onClick = {
                            menuOpen = false
                            onMove(1)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Uyku zamanlayıcısı düğmesi: süre seçenekleri (15/30/45/60 dk, şarkı
 * bitince, kapalı). Aktifken kalan dakika üst barda görünür; süre bitince
 * [android.os.SystemClock.elapsedRealtime] ile karşılaştırma yapılır, sayaç
 * saniyede bir tazelenir.
 */
@Composable
private fun SleepTimerButton(
    endAt: Long,
    atTrackEnd: Boolean,
    onSetSleepTimer: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(endAt) {
        if (endAt <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = SystemClock.elapsedRealtime()
            if (nowMs >= endAt) break
            delay(1_000L)
        }
    }

    val remainingMinutes = if (endAt > 0L) {
        ((endAt - nowMs).coerceAtLeast(0L) + 59_999L) / 60_000L
    } else {
        0L
    }
    val label = when {
        atTrackEnd -> stringResource(R.string.sleep_timer_end_of_track)
        endAt > 0L -> stringResource(R.string.sleep_timer_minutes, remainingMinutes.toInt())
        else -> null
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.Bedtime,
                    contentDescription = label?.let {
                        stringResource(R.string.sleep_timer_active, it)
                    } ?: stringResource(R.string.sleep_timer),
                    tint = if (label != null) MaterialTheme.colorScheme.primary else SakiTextSecondary,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                listOf(15, 30, 45, 60).forEach { minutes ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sleep_timer_minutes, minutes)) },
                        onClick = {
                            menuOpen = false
                            onSetSleepTimer(minutes)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_timer_end_of_track)) },
                    onClick = {
                        menuOpen = false
                        onSetSleepTimer(PlaybackService.SLEEP_AT_TRACK_END)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_timer_off)) },
                    onClick = {
                        menuOpen = false
                        onSetSleepTimer(0)
                    },
                )
            }
        }
    }
}

/** Söz gövdesi: ~12 satır görünür, kalanı kartın içinde kaydırılır. */
@Composable
private fun LyricsBody(lines: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = LyricsVisibleHeight)
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
    ) {
        lines.forEach { line ->
            if (line.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
            } else {
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Söz panelinde bir seferde görünen yükseklik (~12 satır x 20sp). */
private val LyricsVisibleHeight = 240.dp
