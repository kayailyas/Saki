package com.yazboz.sakiplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.ui.theme.SakiTextSecondary

/**
 * [TrackRow] üç nokta menüsüne eklenen bağlama özel eylem. Etiket çağıran
 * tarafta `stringResource` ile çözülür; menüde yerleşik eylemlerden önce görünür.
 */
data class TrackMenuAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * Şarkı satırı: kapak + (başlık; altında "süre · sanatçı") + isteğe bağlı
 * üç nokta menüsü (sıradaki olarak çal / sıraya ekle / playliste ekle / favori).
 * Menü geri çağrıları verilmezse satır yalnızca oynatılabilir; diğer
 * listelerde de kullanılır.
 */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    onMenuFavorite: (() -> Unit)? = null,
    onMenuPlayNext: (() -> Unit)? = null,
    onMenuAddToQueue: (() -> Unit)? = null,
    onMenuAddToPlaylist: (() -> Unit)? = null,
    menuActions: List<TrackMenuAction> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = onMenuFavorite != null || onMenuPlayNext != null ||
        onMenuAddToQueue != null || onMenuAddToPlaylist != null ||
        menuActions.isNotEmpty()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(track = track, cornerRadius = 6)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 8.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Başlığın altında önce süre, sonra sanatçı.
            Text(
                text = formatDuration(track.durationMs) + " · " +
                    track.artist.ifEmpty { stringResource(R.string.unknown_artist) },
                style = MaterialTheme.typography.bodySmall,
                color = SakiTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
        if (hasMenu) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    menuActions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.label) },
                            onClick = {
                                menuOpen = false
                                action.onClick()
                            },
                        )
                    }
                    if (onMenuPlayNext != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.play_next)) },
                            onClick = {
                                menuOpen = false
                                onMenuPlayNext.invoke()
                            },
                        )
                    }
                    if (onMenuAddToQueue != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_to_queue)) },
                            onClick = {
                                menuOpen = false
                                onMenuAddToQueue.invoke()
                            },
                        )
                    }
                    if (onMenuAddToPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_to_playlist)) },
                            onClick = {
                                menuOpen = false
                                onMenuAddToPlaylist.invoke()
                            },
                        )
                    }
                    if (onMenuFavorite != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(
                                        if (isFavorite) R.string.remove_favorite else R.string.add_favorite,
                                    ),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onMenuFavorite.invoke()
                            },
                        )
                    }
                }
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
