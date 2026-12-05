package dev.aurora.player.ui.navigation

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.aurora.player.BuildConfig
import dev.aurora.player.ui.AuroraViewModel
import dev.aurora.player.ui.DiagnosticsScreen
import dev.aurora.player.ui.LifecycleDiagnosticsScreen
import dev.aurora.player.ui.NativeDecoderDiagnosticsScreen
import dev.aurora.player.ui.NativePlaybackTestScreen
import dev.aurora.player.ui.auroraSafeArea
import dev.aurora.player.ui.components.AuroraShellBottomBar
import dev.aurora.player.ui.components.AuroraSystemBanners
import dev.aurora.player.ui.screens.AboutAuroraScreen
import dev.aurora.player.ui.screens.AlbumDetailScreen
import dev.aurora.player.ui.screens.ArtistDetailScreen
import dev.aurora.player.ui.screens.AudioOutputScreen
import dev.aurora.player.ui.screens.AudioProfilesScreen
import dev.aurora.player.ui.screens.AudioSignalPathScreen
import dev.aurora.player.ui.screens.LibraryScreen
import dev.aurora.player.ui.screens.MusicFoldersScreen
import dev.aurora.player.ui.screens.NowPlayingScreen
import dev.aurora.player.ui.screens.OnboardingScreen
import dev.aurora.player.ui.screens.PlaylistsScreen
import dev.aurora.player.ui.screens.QueueScreen
import dev.aurora.player.ui.screens.SearchScreen
import dev.aurora.player.ui.screens.SettingsScreen
import dev.aurora.player.ui.screens.TrackInfoScreen
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraTheme

object AuroraRoutes {
    const val LIBRARY = "library"
    const val NOW_PLAYING = "nowPlaying"
    const val QUEUE = "queue"
    const val PLAYLISTS = "playlists"
    const val SETTINGS = "settings"
    const val MUSIC_FOLDERS = "musicFolders"
    const val PROFILES = "profiles"
    const val AUDIO_OUTPUT = "audioOutput"
    const val ABOUT = "about"
    const val SIGNAL_PATH = "signalPath"
    const val SEARCH = "search"
    const val ONBOARDING = "onboarding"
    const val ALBUM_DETAIL = "album/{albumTitle}"
    const val ARTIST_DETAIL = "artist/{artistName}"
    const val TRACK_INFO = "trackInfo/{trackId}"
    const val DIAGNOSTICS = "diagnostics"
    const val NATIVE_DECODER = "nativeDecoder"
    const val NATIVE_PLAYBACK_TEST = "nativePlaybackTest"
    const val LIFECYCLE_DIAGNOSTICS = "lifecycleDiagnostics"

    fun albumDetail(albumTitle: String): String = "album/${Uri.encode(albumTitle)}"
    fun artistDetail(artistName: String): String = "artist/${Uri.encode(artistName)}"
    fun trackInfo(trackId: Long): String = "trackInfo/$trackId"
}

@Composable
fun AuroraNavGraph(viewModel: AuroraViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val externalNavigation by viewModel.externalNavigation.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val folderMembers by viewModel.folderMembers.collectAsStateWithLifecycle()
    val folderNodes by viewModel.folderNodes.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route

    val openTab: (String) -> Unit = openTab@{ route ->
        if (currentRoute == route) return@openTab
        if (route == AuroraRoutes.LIBRARY) {
            navController.popBackStack(AuroraRoutes.LIBRARY, false)
        } else {
            navController.navigate(route) {
                popUpTo(AuroraRoutes.LIBRARY)
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(externalNavigation) {
        if (externalNavigation > 0) {
            navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
            viewModel.consumeExternalNavigation()
        }
    }

    LaunchedEffect(currentRoute) {
        currentRoute?.let { Log.d("AURORA_AUDIO", "Navigation destination=$it") }
    }

    AuroraTheme {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .auroraSafeArea(),
            color = AuroraColors.Background
        ) {
            Column(Modifier.fillMaxSize()) {
                AuroraSystemBanners(
                    state = state,
                    onOpenSignalPath = {
                        navController.navigate(AuroraRoutes.SIGNAL_PATH) { launchSingleTop = true }
                    }
                )
                NavHost(
                    navController = navController,
                    startDestination = AuroraRoutes.LIBRARY,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(AuroraRoutes.LIBRARY) {
                        LibraryScreen(
                            state = state,
                            onSearch = viewModel::search,
                            onPlay = { track ->
                                viewModel.play(track)
                                navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                            },
                            onToggle = viewModel::togglePlayPause,
                            onNext = viewModel::skipNext,
                            onAdd = viewModel::queueTracks,
                            onFavorite = viewModel::toggleFavorite,
                            openPath = { navController.navigate(AuroraRoutes.SIGNAL_PATH) { launchSingleTop = true } },
                            openTab = openTab,
                            openSettings = { navController.navigate(AuroraRoutes.SETTINGS) { launchSingleTop = true } },
                            folders = folders,
                            folderMembers = folderMembers,
                            folderNodes = folderNodes,
                            playlists = playlists,
                            onAddToPlaylist = viewModel::addPlaylistTracks,
                            onCreatePlaylist = viewModel::createPlaylist,
                            onRescan = viewModel::refreshLibrary,
                            onOpenTrackInfo = { track ->
                                navController.navigate(AuroraRoutes.trackInfo(track.mediaStoreId)) { launchSingleTop = true }
                            }
                        ) { list, index ->
                            viewModel.playPlaylist(list, index)
                            navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                        }
                    }

                    composable(AuroraRoutes.QUEUE) {
                        QueueScreen(
                            state = state,
                            onSelect = { index -> viewModel.playQueueEntry(index, state.playback.queueRevision) },
                            onToggle = viewModel::togglePlayPause,
                            openTab = openTab,
                            onNext = viewModel::skipNext,
                            onAdd = viewModel::queueTracks,
                            onRemove = viewModel::removeQueueEntry,
                            onMove = viewModel::moveQueueEntry,
                            onClear = viewModel::clearUpcoming,
                            onShuffle = viewModel::toggleShuffle,
                            onRepeat = viewModel::cycleRepeatMode
                        )
                    }

                    composable(AuroraRoutes.PLAYLISTS) {
                        PlaylistsScreen(state, viewModel, openTab)
                    }

                    composable(AuroraRoutes.SETTINGS) {
                        val context = LocalContext.current
                        SettingsScreen(
                            back = { navController.popBackStack() },
                            navigate = { navController.navigate(it) },
                            error = state.libraryError
                        ) { uri ->
                            viewModel.openAudio(context, uri)
                        }
                    }

                    composable(AuroraRoutes.MUSIC_FOLDERS) {
                        MusicFoldersScreen(viewModel) { navController.popBackStack() }
                    }

                    composable(AuroraRoutes.PROFILES) {
                        AudioProfilesScreen { navController.popBackStack() }
                    }

                    composable(AuroraRoutes.AUDIO_OUTPUT) {
                        AudioOutputScreen(state.path) { navController.popBackStack() }
                    }

                    composable(AuroraRoutes.ABOUT) {
                        AboutAuroraScreen { navController.popBackStack() }
                    }

                    composable(AuroraRoutes.SIGNAL_PATH) {
                        AudioSignalPathScreen(
                            path = state.path,
                            onOpenProfiles = { navController.navigate(AuroraRoutes.PROFILES) { launchSingleTop = true } },
                            onOpenOutput = { navController.navigate(AuroraRoutes.AUDIO_OUTPUT) { launchSingleTop = true } },
                            back = { navController.popBackStack() }
                        )
                    }

                    composable(AuroraRoutes.SEARCH) {
                        SearchScreen(
                            tracks = state.tracks,
                            query = state.query,
                            currentTrackId = state.playback.mediaStoreId,
                            isPlaying = state.playback.isPlaying,
                            onSearch = viewModel::search,
                            onPlayTrack = { track ->
                                viewModel.play(track)
                                navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                            },
                            onOpenTrackInfo = { track ->
                                navController.navigate(AuroraRoutes.trackInfo(track.mediaStoreId)) { launchSingleTop = true }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(AuroraRoutes.ONBOARDING) {
                        OnboardingScreen(
                            onRequestPermission = { viewModel.refreshLibrary(); openTab(AuroraRoutes.LIBRARY) },
                            onContinueToLibrary = { openTab(AuroraRoutes.LIBRARY) }
                        )
                    }

                    composable(
                        route = AuroraRoutes.ALBUM_DETAIL,
                        arguments = listOf(navArgument("albumTitle") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val albumTitle = Uri.decode(backStackEntry.arguments?.getString("albumTitle").orEmpty())
                        val albumTracks = state.tracks.filter { it.album.equals(albumTitle, ignoreCase = true) }
                        AlbumDetailScreen(
                            albumTitle = albumTitle,
                            tracks = albumTracks,
                            currentTrackId = state.playback.mediaStoreId,
                            isPlaying = state.playback.isPlaying,
                            onPlayAll = { list, index ->
                                viewModel.playPlaylist(list, index)
                                navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                            },
                            onOpenTrackInfo = { track ->
                                navController.navigate(AuroraRoutes.trackInfo(track.mediaStoreId)) { launchSingleTop = true }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = AuroraRoutes.ARTIST_DETAIL,
                        arguments = listOf(navArgument("artistName") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val artistName = Uri.decode(backStackEntry.arguments?.getString("artistName").orEmpty())
                        val artistTracks = state.tracks.filter { it.artist.equals(artistName, ignoreCase = true) }
                        ArtistDetailScreen(
                            artistName = artistName,
                            tracks = artistTracks,
                            currentTrackId = state.playback.mediaStoreId,
                            isPlaying = state.playback.isPlaying,
                            onPlayAll = { list, index ->
                                viewModel.playPlaylist(list, index)
                                navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                            },
                            onOpenAlbum = { album ->
                                navController.navigate(AuroraRoutes.albumDetail(album)) { launchSingleTop = true }
                            },
                            onOpenTrackInfo = { track ->
                                navController.navigate(AuroraRoutes.trackInfo(track.mediaStoreId)) { launchSingleTop = true }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = AuroraRoutes.TRACK_INFO,
                        arguments = listOf(navArgument("trackId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val trackId = backStackEntry.arguments?.getLong("trackId") ?: -1L
                        val track = state.tracks.firstOrNull { it.mediaStoreId == trackId }
                        TrackInfoScreen(
                            track = track,
                            path = state.path,
                            onPlay = {
                                viewModel.play(it)
                                navController.navigate(AuroraRoutes.NOW_PLAYING) { launchSingleTop = true }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(AuroraRoutes.NOW_PLAYING) {
                        Scaffold(
                            containerColor = AuroraColors.Background,
                            bottomBar = {
                                AuroraShellBottomBar(
                                    state = state,
                                    selectedTab = AuroraRoutes.NOW_PLAYING,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::skipNext,
                                    onSelectTab = openTab,
                                    showMiniPlayer = false
                                )
                            }
                        ) { padding ->
                            Box(
                                Modifier
                                    .padding(padding)
                                    .consumeWindowInsets(padding)
                            ) {
                                NowPlayingScreen(
                                    path = state.path,
                                    track = state.nowPlaying,
                                    positionMs = state.playback.positionMs,
                                    durationMs = state.playback.durationMs,
                                    isPlaying = state.playback.isPlaying,
                                    playbackError = state.playback.error,
                                    canPrevious = state.playback.canSkipPrevious,
                                    canNext = state.playback.canSkipNext,
                                    canShuffle = state.playback.canShuffle,
                                    canRepeat = state.playback.canRepeat,
                                    shuffleEnabled = state.playback.shuffleEnabled,
                                    repeatMode = state.playback.repeatMode,
                                    onSeek = viewModel::seekTo,
                                    onToggle = viewModel::togglePlayPause,
                                    previous = viewModel::skipPrevious,
                                    next = viewModel::skipNext,
                                    shuffle = viewModel::toggleShuffle,
                                    repeat = viewModel::cycleRepeatMode,
                                    onFavorite = viewModel::toggleFavorite,
                                    openQueue = { openTab(AuroraRoutes.QUEUE) },
                                    openPath = { navController.navigate(AuroraRoutes.SIGNAL_PATH) { launchSingleTop = true } },
                                    openDiagnostics = { navController.navigate(AuroraRoutes.LIFECYCLE_DIAGNOSTICS) { launchSingleTop = true } },
                                    back = { navController.popBackStack() }
                                )
                            }
                        }
                    }

                    if (BuildConfig.DEBUG) {
                        composable(AuroraRoutes.DIAGNOSTICS) {
                            DiagnosticsScreen(state, { navController.popBackStack() }, { navController.navigate(AuroraRoutes.NATIVE_DECODER) })
                        }
                        composable(AuroraRoutes.NATIVE_DECODER) {
                            NativeDecoderDiagnosticsScreen { navController.popBackStack() }
                        }
                        composable(AuroraRoutes.NATIVE_PLAYBACK_TEST) {
                            NativePlaybackTestScreen { navController.popBackStack() }
                        }
                    }

                    composable(AuroraRoutes.LIFECYCLE_DIAGNOSTICS) {
                        LifecycleDiagnosticsScreen(state) { navController.popBackStack() }
                    }
                }
            }
        }
    }
}
