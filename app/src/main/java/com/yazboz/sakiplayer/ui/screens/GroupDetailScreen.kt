package com.yazboz.sakiplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.LibraryData
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.ui.components.AlbumArt
import com.yazboz.sakiplayer.ui.components.TrackRow
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary

/**
 * Sanatçı detayı: keşif sekmesinde bir sanatçıya dokununca açılır.
 * Üstte sanatçı başlığı, altında sanatçının tüm şarkıları.
 */
@Composable
fun ArtistDetailScreen(
    artistId: Long,
    library: LibraryData,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artist = library.artists.firstOrNull { it.id == artistId }
    val tracks = remember(artistId, library.tracks) {
        library.tracks.filter { it.artistId == artistId }
    }

    GroupDetailScreen(
        title = artist?.name?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.unknown_artist),
        subtitle = stringResource(R.string.artist_meta, tracks.size, artist?.albumCount ?: 0),
        tracks = tracks,
        currentTrackId = currentTrackId,
        onPlay = onPlay,
        onBack = onBack,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
        }
    }
}

/**
 * Albüm detayı: keşif sekmesinde bir albüme dokununca açılır.
 * Üstte albüm kapağı, altında albümün şarkıları.
 */
@Composable
fun AlbumDetailScreen(
    albumId: Long,
    library: LibraryData,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val album = library.albums.firstOrNull { it.id == albumId }
    val tracks = remember(albumId, library.tracks) {
        library.tracks.filter { it.albumId == albumId }
    }

    val artistName = album?.artistName?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.unknown_artist)
    GroupDetailScreen(
        title = album?.name?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.unknown_album),
        subtitle = stringResource(R.string.album_meta, artistName, tracks.size),
        tracks = tracks,
        currentTrackId = currentTrackId,
        onPlay = onPlay,
        onBack = onBack,
        modifier = modifier,
    ) {
        tracks.firstOrNull()?.let { representative ->
            AlbumArt(track = representative, modifier = Modifier.size(112.dp), cornerRadius = 12)
        }
    }
}

/**
 * Sanatçı/albüm detaylarının ortak iskeleti: geri oku, büyük başlık bloğu,
 * "Tümünü çal" düğmesi ve şarkı listesi.
 */
@Composable
private fun GroupDetailScreen(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    currentTrackId: Long?,
    onPlay: (List<Track>, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
) {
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
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    leading()
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = SakiTextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    FilledTonalButton(
                        onClick = { onPlay(tracks, 0) },
                        enabled = tracks.isNotEmpty(),
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(
                            text = stringResource(R.string.play_all),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                TrackRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    onClick = { onPlay(tracks, index) },
                )
            }
        }
    }
}
