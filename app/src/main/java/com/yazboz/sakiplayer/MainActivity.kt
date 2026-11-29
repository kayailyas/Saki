package com.yazboz.sakiplayer

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yazboz.sakiplayer.data.SettingsPrefs
import com.yazboz.sakiplayer.data.Track
import com.yazboz.sakiplayer.ui.SakiViewModel
import com.yazboz.sakiplayer.ui.components.MiniPlayer
import com.yazboz.sakiplayer.ui.screens.AlbumDetailScreen
import com.yazboz.sakiplayer.ui.screens.ArtistDetailScreen
import com.yazboz.sakiplayer.ui.screens.DiscoverScreen
import com.yazboz.sakiplayer.ui.screens.NowPlayingScreen
import com.yazboz.sakiplayer.ui.screens.PlaylistsScreen
import com.yazboz.sakiplayer.ui.screens.SettingsScreen
import com.yazboz.sakiplayer.ui.screens.StatsScreen
import com.yazboz.sakiplayer.ui.screens.TracksScreen
import com.yazboz.sakiplayer.ui.theme.SakiTheme
import java.util.Locale

class MainActivity : ComponentActivity() {

    /**
     * Müzik izni (MediaStore taraması) + Android 13+ bildirim izni.
     * Bildirim izni verilmezse oynatma bildirimi (durum çubuğu + kilit ekranı
     * kontrolleri) API 33+ cihazlarda görünmez.
     */
    private val mediaPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    /**
     * Uygulama dili: varsayılan İngilizce, Ayarlar'dan Türkçe seçilebilir.
     * Seçim SharedPreferences'ta saklanır; aktivite (recreate) yeniden
     * başladığında buradaki sarmalama yeni dili uygular.
     */
    override fun attachBaseContext(newBase: Context) {
        val language = SettingsPrefs.getLanguage(newBase)
        val locale = Locale(language)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // İlk açılışta gerekli izinleri iste: Android 13+ üzerinde müzik iznine
        // ek olarak bildirim izni de gerekir (oynatma bildirimi için).
        val permissions = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        mediaPermissions.launch(permissions)

        setContent {
            SakiTheme {
                SakiApp()
            }
        }
    }
}

private enum class Tab { TRACKS, DISCOVER, PLAYLISTS }

@Composable
fun SakiApp(viewModel: SakiViewModel = viewModel(factory = SakiViewModel.factory)) {
    val navController = rememberNavController()
    val library by viewModel.library.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val favoriteIds by viewModel.favoriteIds.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val recentTrackIds by viewModel.recentTrackIds.collectAsState()
    val lyrics by viewModel.lyrics.collectAsState()
    val sleepTimerEndAt by viewModel.sleepTimerEndAt.collectAsState()
    val sleepTimerAtTrackEnd by viewModel.sleepTimerAtTrackEnd.collectAsState()
    // Aktif rota: Now Playing'de mini oynatıcıyı gizleriz (tam ekran oynatıcı zaten açık).
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route

    var tab by remember { mutableStateOf(Tab.TRACKS) }

    val onPlay: (List<Track>, Int) -> Unit = { tracks, index ->
        viewModel.playTracks(tracks, index)
    }

    // Sekme değişimi her zaman ana ekrana döner: detay/oynatma ekranlarında
    // alt gezinmeye basınca o ekran kapanır (mini oynatıcı çalmaya devam eder).
    val selectTab: (Tab) -> Unit = { target ->
        tab = target
        navController.popBackStack("library", inclusive = false)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                // Mini oynatıcı: alt gezinmenin hemen üstünde sabit şerit.
                // Now Playing açıkken gizli — tam ekran oynatıcı aynı bilgiyi gösterir.
                if (currentRoute != "nowplaying") {
                    MiniPlayer(
                        state = playerState,
                        onToggle = viewModel::togglePlayPause,
                        onOpenNowPlaying = { navController.navigate("nowplaying") },
                    )
                }
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = tab == Tab.TRACKS,
                        onClick = { selectTab(Tab.TRACKS) },
                        icon = {
                            Icon(
                                if (tab == Tab.TRACKS) Icons.Filled.MusicNote else Icons.Outlined.MusicNote,
                                contentDescription = stringResource(R.string.tab_tracks),
                            )
                        },
                        label = { Text(stringResource(R.string.tab_tracks)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                    NavigationBarItem(
                        selected = tab == Tab.DISCOVER,
                        onClick = { selectTab(Tab.DISCOVER) },
                        icon = {
                            Icon(
                                if (tab == Tab.DISCOVER) Icons.Filled.People else Icons.Outlined.People,
                                contentDescription = stringResource(R.string.tab_artists),
                            )
                        },
                        label = { Text(stringResource(R.string.tab_artists)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                    NavigationBarItem(
                        selected = tab == Tab.PLAYLISTS,
                        onClick = { selectTab(Tab.PLAYLISTS) },
                        icon = {
                            Icon(
                                if (tab == Tab.PLAYLISTS) Icons.Filled.QueueMusic else Icons.Outlined.QueueMusic,
                                contentDescription = stringResource(R.string.tab_playlists),
                            )
                        },
                        label = { Text(stringResource(R.string.tab_playlists)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "library",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            composable("library") {
                Column {
                    // Üst şerit: uygulama adı + ayarlar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { navController.navigate("stats") }) {
                            Icon(
                                imageVector = Icons.Filled.BarChart,
                                contentDescription = stringResource(R.string.stats_title),
                            )
                        }
                        IconButton(onClick = { navController.navigate("settings") }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.settings),
                            )
                        }
                    }
                    when (tab) {
                        Tab.TRACKS -> TracksScreen(
                            viewModel = viewModel,
                            tracks = library.tracks,
                            scanFolders = library.scanFolders,
                            currentTrackId = playerState.currentTrack?.id,
                            onPlay = onPlay,
                        )
                        Tab.DISCOVER -> DiscoverScreen(
                            tracks = library.tracks,
                            artists = library.artists,
                            albums = library.albums,
                            onOpenArtist = { navController.navigate("artist/$it") },
                            onOpenAlbum = { navController.navigate("album/$it") },
                        )
                        Tab.PLAYLISTS -> PlaylistsScreen(
                            viewModel = viewModel,
                            tracks = library.tracks,
                            playlists = playlists,
                            favoriteIds = favoriteIds,
                            recentTrackIds = recentTrackIds,
                            currentTrackId = playerState.currentTrack?.id,
                            onPlay = onPlay,
                        )
                    }
                }
            }
            composable("artist/{id}") { entry ->
                entry.arguments?.getString("id")?.toLongOrNull()?.let { artistId ->
                    ArtistDetailScreen(
                        artistId = artistId,
                        library = library,
                        currentTrackId = playerState.currentTrack?.id,
                        onPlay = onPlay,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable("album/{id}") { entry ->
                entry.arguments?.getString("id")?.toLongOrNull()?.let { albumId ->
                    AlbumDetailScreen(
                        albumId = albumId,
                        library = library,
                        currentTrackId = playerState.currentTrack?.id,
                        onPlay = onPlay,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable("nowplaying") {
                NowPlayingScreen(
                    state = playerState,
                    isFavorite = playerState.currentTrack?.let { it.id in favoriteIds } ?: false,
                    lyrics = lyrics,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onNext = viewModel::next,
                    onPrevious = viewModel::previous,
                    onSeek = viewModel::seekTo,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeat,
                    onPlayUpNext = viewModel::playAt,
                    onRemoveUpNext = viewModel::removeFromQueue,
                    onMoveUpNext = viewModel::moveQueueItem,
                    sleepTimerEndAt = sleepTimerEndAt,
                    sleepTimerAtTrackEnd = sleepTimerAtTrackEnd,
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onClose = { navController.popBackStack() },
                )
            }
            composable("stats") {
                StatsScreen(
                    viewModel = viewModel,
                    tracks = library.tracks,
                    artists = library.artists,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("settings") {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onFoldersChanged = { viewModel.refresh() },
                )
            }
        }
    }
}
