package com.yazboz.sakiplayer.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.MediaRepository
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.data.db.PlaylistEntity

/**
 * Android Auto / MediaBrowser için gözatılabilir kütüphane ağacı.
 *
 * Ağaç düğümleri sabit kimliklerle temsil edilir; şarkı düğümlerinin kimliği
 * doğrudan MediaStore track id'sidir (oynatma tarafı URI'yi buradan çözer).
 * Servis, repository akışlarını dinleyip [update] metotlarıyla anlık görüntüyü
 * tazeler; geri çağrılar bu nedenle disk/ağ beklemeden yanıt verir.
 */
internal class AutoLibrary(private val context: Context) {

    /** Repository akışlarından birleştirilen anlık kütüphane görüntüsü. */
    data class Snapshot(
        val tracks: List<Track> = emptyList(),
        val favoriteIds: Set<Long> = emptySet(),
        val playlists: List<PlaylistEntity> = emptyList(),
        val playlistTracks: Map<Long, List<Long>> = emptyMap(),
        val recentIds: List<Long> = emptyList(),
    ) {
        val byId: Map<Long, Track> by lazy { tracks.associateBy { it.id } }
    }

    private val lock = Any()

    @Volatile
    private var snapshot = Snapshot()

    fun updateTracks(tracks: List<Track>) = update { it.copy(tracks = tracks) }

    fun updateFavorites(ids: Set<Long>) = update { it.copy(favoriteIds = ids) }

    fun updateRecent(ids: List<Long>) = update { it.copy(recentIds = ids) }

    fun updatePlaylists(playlists: List<PlaylistEntity>) = update { current ->
        val alive = playlists.mapTo(HashSet()) { it.id }
        current.copy(
            playlists = playlists,
            playlistTracks = current.playlistTracks.filterKeys { it in alive },
        )
    }

    fun updatePlaylistTracks(playlistId: Long, trackIds: List<Long>) = update {
        it.copy(playlistTracks = it.playlistTracks + (playlistId to trackIds))
    }

    private inline fun update(block: (Snapshot) -> Snapshot) {
        synchronized(lock) { snapshot = block(snapshot) }
    }

    private fun current(): Snapshot = snapshot

    // --- Ağaç düğümleri ---

    fun rootItem(): MediaItem = folderItem(
        id = ROOT_ID,
        title = context.getString(R.string.app_name),
        subtitle = null,
        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        playable = false,
    )

    /** Verilen kimlik bir kütüphane düğümü (klasör/çalma listesi) mi? */
    fun isContainerId(mediaId: String): Boolean =
        mediaId == ROOT_ID ||
            mediaId == SONGS_ID ||
            mediaId == ARTISTS_ID ||
            mediaId == ALBUMS_ID ||
            mediaId == PLAYLISTS_ID ||
            mediaId == FAVORITES_ID ||
            mediaId == RECENT_ID ||
            mediaId.startsWith(ARTIST_PREFIX) ||
            mediaId.startsWith(ALBUM_PREFIX) ||
            mediaId.startsWith(PLAYLIST_PREFIX)

    fun item(mediaId: String): MediaItem? {
        if (isContainerId(mediaId)) return containerItem(mediaId)
        val trackId = mediaId.toLongOrNull() ?: return null
        return current().byId[trackId]?.let { trackItem(it) }
    }

    fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val all = when (parentId) {
            ROOT_ID -> topLevelItems()
            SONGS_ID -> containerTracks(SONGS_ID).map { trackItem(it) }
            FAVORITES_ID -> containerTracks(FAVORITES_ID).map { trackItem(it) }
            RECENT_ID -> containerTracks(RECENT_ID).map { trackItem(it) }
            ARTISTS_ID -> artistItems()
            ALBUMS_ID -> albumItems()
            PLAYLISTS_ID -> playlistItems()
            else -> containerTracks(parentId).map { trackItem(it) }
        }
        return pageSlice(all, page, pageSize)
    }

    /** Alt öğeleri şarkı olan bir düğümün şarkıları (play-all için). */
    fun containerTracks(containerId: String): List<Track> {
        val s = current()
        return when {
            containerId == SONGS_ID -> s.tracks
            containerId == FAVORITES_ID -> s.tracks.filter { it.id in s.favoriteIds }
            containerId == RECENT_ID -> tracksByIds(s.recentIds, s)
            containerId.startsWith(ARTIST_PREFIX) -> {
                val artistId = containerId.removePrefix(ARTIST_PREFIX).toLongOrNull()
                if (artistId == null) emptyList() else s.tracks.filter { it.artistId == artistId }
            }
            containerId.startsWith(ALBUM_PREFIX) -> {
                val albumId = containerId.removePrefix(ALBUM_PREFIX).toLongOrNull()
                if (albumId == null) emptyList() else s.tracks.filter { it.albumId == albumId }
            }
            containerId.startsWith(PLAYLIST_PREFIX) -> {
                val playlistId = containerId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                if (playlistId == null) emptyList() else {
                    tracksByIds(s.playlistTracks[playlistId].orEmpty(), s)
                }
            }
            else -> emptyList()
        }
    }

    fun playableTracks(containerId: String): List<MediaItem> =
        playableItems(containerTracks(containerId))

    fun playableItems(tracks: List<Track>): List<MediaItem> =
        tracks.map { trackItem(it, withUri = true) }

    fun playableItemsByIds(trackIds: List<Long>): List<MediaItem> {
        val s = current()
        return trackIds.mapNotNull { id -> s.byId[id]?.let { trackItem(it, withUri = true) } }
    }

    /** Çalma sırası için URI'si çözülmüş tek şarkı öğesi. */
    fun playableTrack(trackId: Long, fallbackMetadata: MediaMetadata? = null): MediaItem {
        val track = current().byId[trackId]
        val metadata = track?.let { metadataFor(it) } ?: fallbackMetadata ?: MediaMetadata.EMPTY
        return MediaItem.Builder()
            .setMediaId(trackId.toString())
            .setUri(MediaRepository.contentUriFor(trackId))
            .setMediaMetadata(metadata)
            .build()
    }

    // --- Arama ---

    fun searchCount(query: String): Int = searchTracks(query).size

    fun search(query: String, page: Int, pageSize: Int): List<MediaItem> =
        pageSlice(searchTracks(query).map { trackItem(it) }, page, pageSize)

    fun searchTracks(query: String): List<Track> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return current().tracks.filter { track ->
            track.title.contains(q, ignoreCase = true) ||
                track.artist.contains(q, ignoreCase = true) ||
                track.album.contains(q, ignoreCase = true)
        }
    }

    // --- Öğe üretimi ---

    private fun topLevelItems(): List<MediaItem> = listOfNotNull(
        containerItem(SONGS_ID),
        containerItem(ARTISTS_ID),
        containerItem(ALBUMS_ID),
        containerItem(PLAYLISTS_ID),
        containerItem(FAVORITES_ID),
        containerItem(RECENT_ID),
    )

    private fun containerItem(mediaId: String): MediaItem? {
        val s = current()
        return when {
            mediaId == ROOT_ID -> rootItem()
            mediaId == SONGS_ID -> folderItem(
                id = SONGS_ID,
                title = context.getString(R.string.stats_mode_tracks),
                subtitle = countLabel(s.tracks),
                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                playable = true,
            )
            mediaId == ARTISTS_ID -> folderItem(
                id = ARTISTS_ID,
                title = context.getString(R.string.tab_artists),
                subtitle = null,
                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
                playable = false,
                browsableChildrenStyle = CONTENT_STYLE_GRID,
            )
            mediaId == ALBUMS_ID -> folderItem(
                id = ALBUMS_ID,
                title = context.getString(R.string.tab_albums),
                subtitle = null,
                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
                playable = false,
                browsableChildrenStyle = CONTENT_STYLE_GRID,
            )
            mediaId == PLAYLISTS_ID -> folderItem(
                id = PLAYLISTS_ID,
                title = context.getString(R.string.tab_playlists),
                subtitle = null,
                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                playable = false,
                browsableChildrenStyle = CONTENT_STYLE_GRID,
            )
            mediaId == FAVORITES_ID -> {
                val tracks = containerTracks(FAVORITES_ID)
                folderItem(
                    id = FAVORITES_ID,
                    title = context.getString(R.string.favorites),
                    subtitle = countLabel(tracks),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                    playable = true,
                    artworkUri = tracks.firstOrNull()?.let { artworkUri(it) },
                )
            }
            mediaId == RECENT_ID -> {
                val tracks = containerTracks(RECENT_ID)
                folderItem(
                    id = RECENT_ID,
                    title = context.getString(R.string.recently_played),
                    subtitle = countLabel(tracks),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                    playable = true,
                    artworkUri = tracks.firstOrNull()?.let { artworkUri(it) },
                )
            }
            mediaId.startsWith(ARTIST_PREFIX) -> {
                val artistId = mediaId.removePrefix(ARTIST_PREFIX).toLongOrNull()
                val tracks = s.tracks.filter { it.artistId == artistId }
                if (tracks.isEmpty()) {
                    null
                } else {
                    val albumCount = tracks.map { it.albumId }.distinct().size
                    folderItem(
                        id = mediaId,
                        title = tracks.first().artist.ifEmpty {
                            context.getString(R.string.unknown_artist)
                        },
                        subtitle = context.getString(R.string.artist_meta, tracks.size, albumCount),
                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                        playable = true,
                        artworkUri = artworkUri(tracks.first()),
                    )
                }
            }
            mediaId.startsWith(ALBUM_PREFIX) -> {
                val albumId = mediaId.removePrefix(ALBUM_PREFIX).toLongOrNull()
                val tracks = s.tracks.filter { it.albumId == albumId }
                if (tracks.isEmpty()) {
                    null
                } else {
                    folderItem(
                        id = mediaId,
                        title = tracks.first().album.ifEmpty {
                            context.getString(R.string.unknown_album)
                        },
                        subtitle = context.getString(
                            R.string.album_meta,
                            tracks.first().artist.ifEmpty {
                                context.getString(R.string.unknown_artist)
                            },
                            tracks.size,
                        ),
                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                        playable = true,
                        artworkUri = artworkUri(tracks.first()),
                    )
                }
            }
            mediaId.startsWith(PLAYLIST_PREFIX) -> {
                val playlistId = mediaId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                val playlist = s.playlists.firstOrNull { it.id == playlistId }
                if (playlist == null) {
                    null
                } else {
                    val tracks = containerTracks(mediaId)
                    folderItem(
                        id = mediaId,
                        title = playlist.name,
                        subtitle = countLabel(tracks),
                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                        playable = true,
                        artworkUri = tracks.firstOrNull()?.let { artworkUri(it) },
                    )
                }
            }
            else -> null
        }
    }

    private fun artistItems(): List<MediaItem> {
        val s = current()
        return s.tracks.groupBy { it.artistId }.map { (artistId, tracks) ->
            val albumCount = tracks.map { it.albumId }.distinct().size
            folderItem(
                id = "$ARTIST_PREFIX$artistId",
                title = tracks.first().artist.ifEmpty {
                    context.getString(R.string.unknown_artist)
                },
                subtitle = context.getString(R.string.artist_meta, tracks.size, albumCount),
                mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                playable = true,
                artworkUri = artworkUri(tracks.first()),
            )
        }.sortedBy { it.displayTitle() }
    }

    private fun albumItems(): List<MediaItem> {
        val s = current()
        return s.tracks.groupBy { it.albumId }.map { (albumId, tracks) ->
            folderItem(
                id = "$ALBUM_PREFIX$albumId",
                title = tracks.first().album.ifEmpty {
                    context.getString(R.string.unknown_album)
                },
                subtitle = context.getString(
                    R.string.album_meta,
                    tracks.first().artist.ifEmpty {
                        context.getString(R.string.unknown_artist)
                    },
                    tracks.size,
                ),
                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                playable = true,
                artworkUri = artworkUri(tracks.first()),
            )
        }.sortedBy { it.displayTitle() }
    }

    private fun playlistItems(): List<MediaItem> = current().playlists.mapNotNull { playlist ->
        val tracks = containerTracks("$PLAYLIST_PREFIX${playlist.id}")
        folderItem(
            id = "$PLAYLIST_PREFIX${playlist.id}",
            title = playlist.name,
            subtitle = countLabel(tracks),
            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
            playable = true,
            artworkUri = tracks.firstOrNull()?.let { artworkUri(it) },
        )
    }

    private fun trackItem(track: Track, withUri: Boolean = false): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setMediaMetadata(metadataFor(track))
        if (withUri) builder.setUri(MediaRepository.contentUriFor(track.id))
        return builder.build()
    }

    private fun metadataFor(track: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setArtist(track.artist.ifEmpty { context.getString(R.string.unknown_artist) })
        .setAlbumTitle(track.album.ifEmpty { context.getString(R.string.unknown_album) })
        .setArtworkUri(artworkUri(track))
        .setDurationMs(track.durationMs)
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .build()

    private fun folderItem(
        id: String,
        title: String,
        subtitle: String?,
        mediaType: Int,
        playable: Boolean,
        artworkUri: Uri? = null,
        browsableChildrenStyle: Int? = null,
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(playable)
            .setMediaType(mediaType)
            .apply {
                if (subtitle != null) setSubtitle(subtitle)
                if (artworkUri != null) setArtworkUri(artworkUri)
                if (browsableChildrenStyle != null) {
                    // Android Auto bu ipucunu klasörün alt klasörlerine (sanatçı/albüm/liste) uygular.
                    setExtras(
                        Bundle().apply {
                            putInt(CONTENT_STYLE_BROWSABLE_HINT, browsableChildrenStyle)
                        },
                    )
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun artworkUri(track: Track): Uri =
        Uri.parse(MediaRepository.albumArtUriFor(track.albumId))

    private fun tracksByIds(ids: List<Long>, s: Snapshot): List<Track> =
        ids.mapNotNull { s.byId[it] }

    /** UI'daki `TrackCountLabel` ile aynı yuvarlama: en yakın dakika. */
    private fun countLabel(tracks: List<Track>): String {
        val totalMs = tracks.sumOf { it.durationMs }
        val minutes = if (totalMs <= 0L) 0 else ((totalMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        return context.getString(R.string.track_count_minutes, tracks.size, minutes)
    }

    private fun pageSlice(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (pageSize <= 0) return emptyList()
        val from = page.toLong() * pageSize
        if (from >= items.size) return emptyList()
        val start = from.toInt()
        return items.subList(start, minOf(start + pageSize, items.size))
    }

    private fun MediaItem.displayTitle(): String =
        mediaMetadata.title?.toString().orEmpty().lowercase()

    companion object {
        const val ROOT_ID = "root"
        const val SONGS_ID = "songs"
        const val ARTISTS_ID = "artists"
        const val ALBUMS_ID = "albums"
        const val PLAYLISTS_ID = "playlists"
        const val FAVORITES_ID = "favorites"
        const val RECENT_ID = "recent"

        const val ARTIST_PREFIX = "artist:"
        const val ALBUM_PREFIX = "album:"
        const val PLAYLIST_PREFIX = "playlist:"

        // Android Auto içerik stili ipucu (androidx.media.utils.MediaConstants ile aynı anahtar/değer).
        private const val CONTENT_STYLE_BROWSABLE_HINT =
            "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val CONTENT_STYLE_GRID = 2
    }
}
