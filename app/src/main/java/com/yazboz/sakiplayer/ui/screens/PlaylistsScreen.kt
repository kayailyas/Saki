package com.yazboz.sakiplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.data.db.PlaylistEntity
import com.yazboz.sakiplayer.ui.SakiViewModel
import com.yazboz.sakiplayer.ui.components.TrackMenuAction
import com.yazboz.sakiplayer.ui.components.TrackRow
import com.yazboz.sakiplayer.ui.components.trackCountLabel
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary

/**
 * Çalma listeleri sekmesi (saki.md §2A-3):
 * - Otomatik listeler: Favoriler ve Son Çalınanlar
 * - Kullanıcı listeleri: oluşturma, yeniden adlandırma, silme, içine girme
 * - Liste içinde: şarkı çıkarma ve yukarı/aşağı sıralama
 */
@Composable
fun PlaylistsScreen(
    viewModel: SakiViewModel,
    tracks: List<Track>,
    playlists: List<PlaylistEntity>,
    favoriteIds: Set<Long>,
    recentTrackIds: List<Long>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    // Yalnızca kimlik saklanır: liste yeniden adlandırılınca başlık da güncellenir.
    var openPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameTarget by remember { mutableStateOf<PlaylistEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistEntity?>(null) }

    val openPlaylist = openPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }

    when (val target = openPlaylist) {
        null -> PlaylistOverview(
            viewModel = viewModel,
            tracks = tracks,
            playlists = playlists,
            favoriteIds = favoriteIds,
            recentTrackIds = recentTrackIds,
            currentTrackId = currentTrackId,
            onPlay = onPlay,
            onOpen = { openPlaylistId = it.id },
            onRename = { renameTarget = it },
            onRequestDelete = { deleteTarget = it },
            onShowCreate = { showCreateDialog = true },
            modifier = modifier,
        )
        else -> PlaylistDetail(
            viewModel = viewModel,
            playlist = target,
            tracks = tracks,
            currentTrackId = currentTrackId,
            onPlay = onPlay,
            onRename = { renameTarget = target },
            onBack = { openPlaylistId = null },
            modifier = modifier,
        )
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.new_playlist),
            confirmLabel = stringResource(R.string.create),
            initialName = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
            },
        )
    }

    renameTarget?.let { target ->
        PlaylistNameDialog(
            title = stringResource(R.string.rename_playlist),
            confirmLabel = stringResource(R.string.save),
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                viewModel.renamePlaylist(target.id, name)
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { target ->
        DeletePlaylistDialog(
            playlist = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                viewModel.deletePlaylist(target.id)
                deleteTarget = null
            },
        )
    }
}

@Composable
private fun PlaylistOverview(
    viewModel: SakiViewModel,
    tracks: List<Track>,
    playlists: List<PlaylistEntity>,
    favoriteIds: Set<Long>,
    recentTrackIds: List<Long>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onOpen: (PlaylistEntity) -> Unit,
    onRename: (PlaylistEntity) -> Unit,
    onRequestDelete: (PlaylistEntity) -> Unit,
    onShowCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Kullanıcı listelerinde yalnızca track id'leri var; süreleri bu haritadan topluyoruz.
    val durationById = remember(tracks) { tracks.associate { it.id to it.durationMs } }
    LazyColumn(modifier = modifier.fillMaxSize()) {
        // --- Otomatik listeler ---
        item {
            SectionHeader(stringResource(R.string.favorites))
        }
        item {
            val favorites = tracks.filter { it.id in favoriteIds }
            AutoListRow(
                icon = { Icon(Icons.Filled.Favorite, null, tint = MaterialTheme.colorScheme.primary) },
                title = stringResource(R.string.favorites),
                subtitle = trackCountLabel(favorites.size, favorites),
                enabled = favorites.isNotEmpty(),
            ) { onPlay(favorites, 0) }
        }
        item {
            val recent = recentTrackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }
            AutoListRow(
                icon = { Icon(Icons.Filled.History, null, tint = SakiTextSecondary) },
                title = stringResource(R.string.recently_played),
                subtitle = trackCountLabel(recent.size, recent),
                enabled = recent.isNotEmpty(),
            ) { onPlay(recent, 0) }
        }

        // --- Kullanıcı listeleri ---
        item {
            SectionHeader(stringResource(R.string.tab_playlists))
        }
        items(playlists, key = { it.id }) { playlist ->
            val ids = remember(playlist.id) { viewModel.playlistTrackIds(playlist.id) }
            val trackIds by ids.collectAsState(initial = emptyList())
            UserPlaylistRow(
                playlist = playlist,
                trackCount = trackIds.size,
                totalMs = trackIds.sumOf { durationById[it] ?: 0L },
                onOpen = { onOpen(playlist) },
                onRename = { onRename(playlist) },
                onRequestDelete = { onRequestDelete(playlist) },
            )
        }
        item {
            FilledTonalButton(
                onClick = onShowCreate,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(stringResource(R.string.new_playlist), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun PlaylistDetail(
    viewModel: SakiViewModel,
    playlist: PlaylistEntity,
    tracks: List<Track>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onRename: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val idsFlow = remember(playlist.id) { viewModel.playlistTrackIds(playlist.id) }
    val trackIds by idsFlow.collectAsState(initial = emptyList())
    val playlistTracks = trackIds.mapNotNull { id -> tracks.firstOrNull { it.id == id } }

    // Sistem geri tuşu liste seçimine dönsün (aksi halde uygulamadan çıkıyordu).
    BackHandler(onBack = onBack)

    val removeLabel = stringResource(R.string.remove_from_playlist)
    val moveUpLabel = stringResource(R.string.move_up)
    val moveDownLabel = stringResource(R.string.move_down)

    Column(modifier = modifier.fillMaxSize()) {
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = trackCountLabel(playlistTracks.size, playlistTracks),
                    style = MaterialTheme.typography.bodySmall,
                    color = SakiTextSecondary,
                )
            }
            IconButton(onClick = onRename) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.edit_playlist),
                )
            }
            IconButton(
                onClick = { onPlay(playlistTracks, 0) },
                enabled = playlistTracks.isNotEmpty(),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.play_all),
                )
            }
        }
        if (playlistTracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.empty_playlist),
                    color = SakiTextSecondary,
                )
            }
        } else {
            LazyColumn {
                itemsIndexed(playlistTracks, key = { _, track -> track.id }) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        onClick = { onPlay(playlistTracks, index) },
                        isFavorite = track.isFavorite,
                        onMenuFavorite = { viewModel.toggleFavorite(track.id) },
                        menuActions = buildList {
                            add(
                                TrackMenuAction(removeLabel) {
                                    viewModel.removeFromPlaylist(playlist.id, track.id)
                                },
                            )
                            if (index > 0) {
                                add(
                                    TrackMenuAction(moveUpLabel) {
                                        viewModel.movePlaylistTrack(playlist.id, index, index - 1)
                                    },
                                )
                            }
                            if (index < playlistTracks.lastIndex) {
                                add(
                                    TrackMenuAction(moveDownLabel) {
                                        viewModel.movePlaylistTrack(playlist.id, index, index + 1)
                                    },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Liste adı diyaloğu; hem oluşturma hem yeniden adlandırma için kullanılır. */
@Composable
private fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text(stringResource(R.string.playlist_name_hint)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name) },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Silme onayı: yanlışlıkla dokunulan çöp kutusu artık listeyi anında silmiyor. */
@Composable
private fun DeletePlaylistDialog(
    playlist: PlaylistEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_playlist_confirm_title)) },
        text = { Text(stringResource(R.string.delete_playlist_confirm_message, playlist.name)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = SakiTextSecondary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun AutoListRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = SakiTextSecondary)
        }
    }
}

@Composable
private fun UserPlaylistRow(
    playlist: PlaylistEntity,
    trackCount: Int,
    totalMs: Long,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.QueueMusic,
            contentDescription = null,
            tint = SakiTextSecondary,
            modifier = Modifier.size(40.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                text = trackCountLabel(trackCount, totalMs),
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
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
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename)) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = {
                        menuOpen = false
                        onRequestDelete()
                    },
                )
            }
        }
    }
}
