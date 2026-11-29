package com.yazboz.sakiplayer.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.SettingsPrefs
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.data.TrackSort
import com.yazboz.sakiplayer.data.sortedFor
import com.yazboz.sakiplayer.data.topLevelChildDirs
import com.yazboz.sakiplayer.ui.SakiViewModel
import com.yazboz.sakiplayer.ui.components.AddToPlaylistDialog
import com.yazboz.sakiplayer.ui.components.TrackRow
import com.yazboz.sakiplayer.ui.components.trackCountLabel
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary

/** Bir klasördeki şarkıların gruplaması (yol = dosyanın üst dizini). */
private data class FolderGroup(
    val path: String,
    val name: String,
    val tracks: List<Track>,
)

/**
 * Seçilmiş klasörler varsa ana sayfa onları birebir listeler: her işaretli
 * klasör tek satır, içinde alt klasörler de dahil tüm şarkılar.
 */
private fun selectedFolderGroups(tracks: List<Track>, folders: Set<String>): List<FolderGroup> =
    folders.map { it.trimEnd('/') }
        .filter { it.isNotBlank() }
        .distinct()
        .map { path ->
            FolderGroup(
                path = path,
                name = path.substringAfterLast('/'),
                tracks = tracks.filter { it.path.startsWith("$path/") },
            )
        }.filter { it.tracks.isNotEmpty() }
        .sortedBy { it.name.lowercase() }

/**
 * Seçim yokken (tüm cihaz taranırken) depolama kökünün birinci seviyesindeki
 * klasörler listelenir: tüm şarkıların ortak atasının direkt çocukları.
 */
private fun topLevelFolderGroups(tracks: List<Track>): List<FolderGroup> {
    if (tracks.isEmpty()) return emptyList()
    val roots = topLevelChildDirs(tracks.map { it.path.substringBeforeLast('/') })
    return tracks.groupBy { track ->
        val parent = track.path.substringBeforeLast('/')
        roots.firstOrNull { parent == it || parent.startsWith("$it/") } ?: parent
    }.map { (path, list) ->
        FolderGroup(path, path.substringAfterLast('/').ifEmpty { "?" }, list)
    }.sortedBy { it.name.lowercase() }
}

/**
 * Şarkılar sekmesi: klasör listesi gösterir; klasöre dokununca içindeki
 * şarkılar açılır. Arama kutusuna yazınca tüm kütüphanede aranır.
 */
@Composable
fun TracksScreen(
    viewModel: SakiViewModel,
    tracks: List<Track>,
    scanFolders: Set<String>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    // Sıra işlemleri için kısa geri bildirim (menü kapanınca sonuç görünmüyordu).
    val context = LocalContext.current
    val queuedNextLabel = stringResource(R.string.queued_next)
    val queuedLabel = stringResource(R.string.queued)
    // Gezilen klasörlerin yığını: son eleman açık klasör. Alt klasöre dokununca
    // büyür, geri gidince küçülür; boşalınca ana klasör listesine dönülür.
    var folderStack by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var playlistDialogTrack by remember { mutableStateOf<Track?>(null) }
    val playlists by viewModel.playlists.collectAsState()

    // Sıralama tercihi kalıcıdır (saki_prefs → track_sort).
    var sort by remember { mutableStateOf(SettingsPrefs.getTrackSort(context)) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val folders = remember(tracks, scanFolders) {
        if (scanFolders.isNotEmpty()) selectedFolderGroups(tracks, scanFolders)
        else topLevelFolderGroups(tracks)
    }
    val searchResults = remember(tracks, query, sort) {
        tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        }.sortedFor(sort)
    }

    // Klasör gezinirken sistem geri tuşu bir üst klasöre döner.
    BackHandler(enabled = query.isBlank() && folderStack.isNotEmpty()) {
        folderStack = folderStack.dropLast(1)
    }

    playlistDialogTrack?.let { dialogTrack ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { playlistDialogTrack = null },
            onPick = { playlistId -> viewModel.addToPlaylist(playlistId, dialogTrack.id) },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = stringResource(R.string.sort),
                    )
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    TrackSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes())) },
                            trailingIcon = {
                                if (option == sort) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            onClick = {
                                sort = option
                                SettingsPrefs.setTrackSort(context, option)
                                sortMenuOpen = false
                            },
                        )
                    }
                }
            }
        }

        when {
            query.isNotBlank() -> TrackList(
                tracks = searchResults,
                currentTrackId = currentTrackId,
                onPlay = onPlay,
                viewModel = viewModel,
                onAddToPlaylist = { playlistDialogTrack = it },
            )
            folderStack.isNotEmpty() -> {
                val current = folderStack.last()
                // Bu klasörün altındaki her şey (alt klasörler dahil)...
                // Sıralama "Tümünü çal" sırasını da belirler.
                val allUnder = tracks.filter { it.path.startsWith("$current/") }.sortedFor(sort)
                // ...ve birinci seviye alt klasörler.
                val subFolders = allUnder.map { it.path.substringBeforeLast('/') }
                    .filter { it != current }
                    .map { "$current/${it.removePrefix("$current/").substringBefore('/')}" }
                    .distinct()
                    .sortedBy { it.substringAfterLast('/').lowercase() }
                // Yalnızca doğrudan bu klasörde duran şarkılar.
                val directTracks = allUnder.filter { it.path.substringBeforeLast('/') == current }

                Column(modifier = Modifier.fillMaxSize()) {
                    // Klasör başlığı: geri + klasör adı + toplam şarkı + tümünü çal
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { folderStack = folderStack.dropLast(1) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = current.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = trackCountLabel(allUnder.size, allUnder),
                                style = MaterialTheme.typography.bodySmall,
                                color = SakiTextSecondary,
                            )
                        }
                        IconButton(onClick = { onPlay(allUnder, 0) }) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.play_all),
                            )
                        }
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (subFolders.isEmpty() && directTracks.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillParentMaxWidth().padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.no_music),
                                        color = SakiTextSecondary,
                                    )
                                }
                            }
                        }
                        items(subFolders, key = { it }) { sub ->
                            FolderRow(
                                folder = FolderGroup(
                                    path = sub,
                                    name = sub.substringAfterLast('/'),
                                    tracks = allUnder.filter { it.path.startsWith("$sub/") },
                                ),
                                onClick = { folderStack = folderStack + sub },
                            )
                        }
                        items(directTracks, key = { it.id }) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                onClick = { onPlay(directTracks, directTracks.indexOf(track)) },
                                isFavorite = track.isFavorite,
                                onMenuFavorite = { viewModel.toggleFavorite(track.id) },
                                onMenuPlayNext = {
                                    viewModel.playNext(track)
                                    Toast.makeText(context, queuedNextLabel, Toast.LENGTH_SHORT).show()
                                },
                                onMenuAddToQueue = {
                                    viewModel.addToQueue(track)
                                    Toast.makeText(context, queuedLabel, Toast.LENGTH_SHORT).show()
                                },
                                onMenuAddToPlaylist = { playlistDialogTrack = track },
                            )
                        }
                    }
                }
            }
            else -> {
                if (folders.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.no_music),
                            color = SakiTextSecondary,
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(folders, key = { it.path }) { folder ->
                            FolderRow(
                                folder = folder,
                                onClick = { folderStack = listOf(folder.path) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Şarkı listesi: kapak + başlık + "süre · sanatçı" + üç nokta menüsü. */
@Composable
private fun TrackList(
    tracks: List<Track>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    viewModel: SakiViewModel,
    onAddToPlaylist: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val queuedNextLabel = stringResource(R.string.queued_next)
    val queuedLabel = stringResource(R.string.queued)
    LazyColumn(modifier = modifier.fillMaxSize()) {
        if (tracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillParentMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_music),
                        color = SakiTextSecondary,
                    )
                }
            }
        }
        items(tracks, key = { it.id }) { track ->
            TrackRow(
                track = track,
                isCurrent = track.id == currentTrackId,
                onClick = { onPlay(tracks, tracks.indexOf(track)) },
                isFavorite = track.isFavorite,
                onMenuFavorite = { viewModel.toggleFavorite(track.id) },
                onMenuPlayNext = {
                    viewModel.playNext(track)
                    Toast.makeText(context, queuedNextLabel, Toast.LENGTH_SHORT).show()
                },
                onMenuAddToQueue = {
                    viewModel.addToQueue(track)
                    Toast.makeText(context, queuedLabel, Toast.LENGTH_SHORT).show()
                },
                onMenuAddToPlaylist = { onAddToPlaylist(track) },
            )
        }
    }
}

private fun TrackSort.labelRes(): Int = when (this) {
    TrackSort.TITLE -> R.string.sort_title
    TrackSort.ARTIST -> R.string.sort_artist
    TrackSort.DATE_ADDED -> R.string.sort_date_added
    TrackSort.DURATION -> R.string.sort_duration
}

/** Klasör satırı: ikon + klasör adı + şarkı sayısı. */
@Composable
private fun FolderRow(
    folder: FolderGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = SakiTextSecondary,
        )
        Text(
            text = folder.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = trackCountLabel(folder.tracks.size, folder.tracks),
            style = MaterialTheme.typography.bodySmall,
            color = SakiTextSecondary,
        )
    }
}
