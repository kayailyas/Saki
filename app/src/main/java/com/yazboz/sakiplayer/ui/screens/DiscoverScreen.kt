package com.yazboz.sakiplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.Album
import com.yazboz.sakiplayer.data.Artist
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.ui.components.AlbumArt
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary

/**
 * Sanatçılar / Albümler sekmesi: ses dosyalarının metadata'ya göre
 * otomatik gruplandığı keşif alanı (saki.md §2A-2).
 */
@Composable
fun DiscoverScreen(
    tracks: List<Track>,
    artists: List<Artist>,
    albums: List<Album>,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by rememberSaveable { mutableStateOf(0) } // 0 = sanatçılar, 1 = albümler

    Column(modifier = modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            SegmentedButton(
                selected = mode == 0,
                onClick = { mode = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                label = { Text(stringResource(R.string.tab_artists)) },
            )
            SegmentedButton(
                selected = mode == 1,
                onClick = { mode = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                label = { Text(stringResource(R.string.tab_albums)) },
            )
        }

        if (mode == 0) {
            ArtistList(artists, onOpenArtist, Modifier.weight(1f))
        } else {
            AlbumList(albums, tracks, onOpenAlbum, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ArtistList(
    artists: List<Artist>,
    onOpenArtist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        items(artists, key = { it.id }) { artist ->
            GroupRow(
                leading = {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = SakiTextSecondary,
                        modifier = Modifier.size(48.dp),
                    )
                },
                title = artist.name.ifEmpty { stringResource(R.string.unknown_artist) },
                subtitle = stringResource(R.string.artist_meta, artist.trackCount, artist.albumCount),
            ) {
                onOpenArtist(artist.id)
            }
        }
    }
}

@Composable
private fun AlbumList(
    albums: List<Album>,
    tracks: List<Track>,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier) {
        items(albums, key = { it.id }) { album ->
            val albumTracks = remember(album, tracks) { tracks.filter { it.albumId == album.id } }
            GroupRow(
                leading = {
                    // Grubun ilk şarkısının kapağını albüm kapağı olarak kullan
                    albumTracks.firstOrNull()?.let { representative ->
                        AlbumArt(
                            track = representative,
                            modifier = Modifier.size(48.dp),
                            cornerRadius = 6,
                        )
                    }
                },
                title = album.name.ifEmpty { stringResource(R.string.unknown_album) },
                subtitle = stringResource(
                    R.string.album_meta,
                    album.artistName.ifEmpty { stringResource(R.string.unknown_artist) },
                    album.trackCount,
                ),
            ) {
                onOpenAlbum(album.id)
            }
        }
    }
}

@Composable
private fun GroupRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
                maxLines = 1,
            )
        }
    }
}
