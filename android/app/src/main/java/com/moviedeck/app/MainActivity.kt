package com.moviedeck.app

import android.content.res.Configuration
import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.moviedeck.app.data.FavouriteEntry
import com.moviedeck.app.data.LocalStore
import com.moviedeck.app.data.MediaKind
import com.moviedeck.app.ui.player.NativeVideoPlayerScreen
import com.moviedeck.app.ui.screens.MovieWebScreen
import com.moviedeck.app.ui.screens.LoginScreen
import com.moviedeck.app.ui.screens.LiveTvScreen
import com.moviedeck.app.ui.screens.SettingsScreen
import com.moviedeck.app.ui.screens.WebViewHolder
import com.moviedeck.app.ui.screens.ensureWebViewCreated
import com.moviedeck.app.ui.screens.WEB_ORIGIN
import com.moviedeck.app.ui.screens.WEB_TAB_PATHS
import com.moviedeck.app.ui.theme.LocalDeckPalette
import com.moviedeck.app.ui.theme.MovieDeckTheme
import com.moviedeck.app.ui.theme.tvFocused
import com.moviedeck.app.update.AppUpdater
import com.moviedeck.app.viewmodel.DeckViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    // Set from onCreate: true whenever a video (native or web player) is open.
    internal var videoPlayingRef: () -> Boolean = { false }
    internal var playbackWakeLock: android.os.PowerManager.WakeLock? = null
    internal var playbackSession: android.media.session.MediaSession? = null

    // Current playing title for the MediaSession metadata (Fire TV shows it
    // on the now-playing overlay / ambient card).
    internal var sessionTitleRef: () -> String = { "" }

    // Fire TV's Ambient screensaver starts on idle even mid-playback; the one
    // thing it always respects is an active MediaSession in PLAYING state
    // (same mechanism Netflix/YT use). We run a bare playing session while
    // any video is open so the panel stays on the stream.
    //
    // Verified on the Fire TV Cube (waketest harness, 2026-12-02): the panel
    // only stays out of Ambient when the session's playback state is kept
    // FRESH — a state set once with a frozen position is treated as stale by
    // Fire OS. So the state is re-published every 5s with an advancing
    // position, exactly like a real player.
    private val sessionTickHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var sessionTickPosition = 0L
    private val sessionTick = object : Runnable {
        override fun run() {
            val s = playbackSession ?: return
            sessionTickPosition += 5000
            runCatching {
                s.setPlaybackState(
                    android.media.session.PlaybackState.Builder()
                        .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE)
                        .setState(
                            android.media.session.PlaybackState.STATE_PLAYING,
                            sessionTickPosition,
                            1f,
                            System.currentTimeMillis()
                        )
                        .build()
                )
                val title = sessionTitleRef().ifBlank { "Live TV" }
                s.setMetadata(
                    android.media.MediaMetadata.Builder()
                        .putString(
                            android.media.MediaMetadata.METADATA_KEY_TITLE,
                            title
                        )
                        .putString(
                            android.media.MediaMetadata.METADATA_KEY_ARTIST,
                            "XKing TV NI Premium VOD"
                        )
                        .build()
                )
            }
            sessionTickHandler.postDelayed(this, 5000)
        }
    }

    internal fun setPlaybackSession(active: Boolean) {
        runCatching {
            if (!active) {
                sessionTickHandler.removeCallbacks(sessionTick)
                playbackSession?.release()
                playbackSession = null
                return
            }
            if (playbackSession != null) {
                // Session already up — just make sure the fresh-state tick runs.
                sessionTickHandler.removeCallbacks(sessionTick)
                sessionTickHandler.postDelayed(sessionTick, 5000)
                return
            }
            val session = android.media.session.MediaSession(this, "XKingTVNIPlayback")
            sessionTickPosition = 0L
            session.setPlaybackState(
                android.media.session.PlaybackState.Builder()
                    .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(
                        android.media.session.PlaybackState.STATE_PLAYING,
                        0,
                        1f,
                        System.currentTimeMillis()
                    )
                    .build()
            )
            session.isActive = true
            playbackSession = session
            sessionTickHandler.removeCallbacks(sessionTick)
            sessionTickHandler.postDelayed(sessionTick, 5000)
        }
    }
    internal var isTvUiRef: () -> Boolean = { false }

    // Phone PiP: leaving the app (Home, open another app) mid-video keeps
    // it playing in a floating window. TVs don't get PiP (not supported).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (isTvUiRef()) return
        if (!videoPlayingRef()) return
        try {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(16, 9))
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        if (!isInPip && isFinishing) {
            // User closed the PiP window — stop video so audio doesn't linger.
            onPipClosedRef()
        }
    }

    internal var onPipClosedRef: () -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val localStore = LocalStore(applicationContext)
        val viewModel = DeckViewModel(localStore)

        setContent {
            val themeState by viewModel.uiState.collectAsState()
            // XKing TV NI build: no trial — the app is fully unlocked.

            MovieDeckTheme(themeState.settings.themeId, themeState.settings.accentId) {
                val updater = remember { AppUpdater(applicationContext) }
                MovieDeckApp(viewModel, updater)
            }
        }
    }
}


private const val TAB_DISCOVER = 0
private const val TAB_LIVE_TV = 1
private const val TAB_GUIDE = 2
private const val TAB_MOVIES = 3
private const val TAB_SERIES = 4
private const val TAB_SETTINGS = 5

@Composable
fun MovieDeckApp(viewModel: DeckViewModel, updater: AppUpdater) {
    val state by viewModel.uiState.collectAsState()
    val palette = LocalDeckPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Toast / error messages
    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let { message ->
            scope.launch {
                snackbarHostState.showSnackbar(message)
                viewModel.consumeToast()
            }
        }
    }

    val signedIn = state.session != null

    // Silent GitHub update check once per session after sign-in
    LaunchedEffect(signedIn) {
        if (signedIn) {
            updater.checkSilently()
        }
    }

    // Announce a discovered update
    LaunchedEffect(updater.status) {
        val s = updater.status
        if (s is AppUpdater.Status.Available) {
            scope.launch {
                snackbarHostState.showSnackbar("XKing TV NI Premium VOD ${s.version} is available — see Settings → App Updates")
            }
        }
    }

    // Full-screen player overlay
    state.playback?.let { media ->
        // Phone BACK during playback: the root BackHandler below isn't composed
        // in this branch, so catch system BACK here and close the player
        // (the same thing the TV D-pad path already does via key events).
        BackHandler {
            android.util.Log.d("MovieDeckBack", "player BACK intercepted")
            viewModel.closePlayback()
        }
        val favEntry = remember(media.kind, media.streamId, state.favourites.size) {
            when (media.kind) {
                MediaKind.LIVE -> FavouriteEntry(
                    id = "live:${media.streamId}",
                    kind = MediaKind.LIVE,
                    itemId = media.streamId,
                    name = media.title,
                    imageUrl = media.imageUrl
                )
                MediaKind.MOVIE -> FavouriteEntry(
                    id = "movie:${media.streamId}",
                    kind = MediaKind.MOVIE,
                    itemId = media.streamId,
                    name = media.title,
                    imageUrl = media.imageUrl
                )
                else -> FavouriteEntry(
                    id = "series:${media.streamId}",
                    kind = MediaKind.SERIES,
                    itemId = media.streamId,
                    name = media.title,
                    imageUrl = media.imageUrl
                )
            }
        }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            NativeVideoPlayerScreen(
                media = media,
                liveChannels = state.catalog.liveChannels,
                epgByChannel = state.epgByChannel,
                use24HourClock = state.settings.use24HourClock,
                autoPlayNextEpisode = true,
                isFavourite = state.favourites.any { it.id == favEntry.id },
                hasPreviousChannel = viewModel.hasPreviousLiveChannel(),
                onToggleFavourite = { viewModel.toggleFavourite(favEntry) },
                onSwitchChannel = { viewModel.playLive(it) },
                onZapChannel = { direction ->
                    val channel = media.channel ?: return@NativeVideoPlayerScreen
                    val list = state.catalog.liveChannels
                    val index = list.indexOfFirst { it.streamId == channel.streamId }
                    if (index >= 0) {
                        val next = list[(index + direction + list.size) % list.size]
                        viewModel.playLive(next)
                    }
                },
                onTuneChannelNumber = { number ->
                    val target = state.catalog.liveChannels.firstOrNull { it.num == number }
                    if (target != null) {
                        viewModel.playLive(target)
                        true
                    } else false
                },
                onRecallPrevious = { viewModel.recallPreviousLive() },
                onPlayNextEpisode = { series, episode -> viewModel.playSeriesEpisode(series, episode) },
                onSwitchLiveFormat = { format ->
                    viewModel.updateSettings { it.copy(streamFormat = format) }
                    media.channel?.let { viewModel.playLive(it) }
                },
                onSetSubtitlesDefault = { disable ->
                    viewModel.updateSettings { it.copy(disableSubtitlesByDefault = disable) }
                },
                disableSubtitlesByDefault = state.settings.disableSubtitlesByDefault,
                subtitleScale = state.settings.subtitleScale,
                onSetSubtitleScale = { scale ->
                    viewModel.updateSettings { it.copy(subtitleScale = scale) }
                },
                onClose = { viewModel.closePlayback() }
            )
        }
        return
    }

    if (!signedIn) {
        var isSigningIn by remember { mutableStateOf(false) }
        var loginError by remember { mutableStateOf<String?>(null) }
        LoginScreen(
            isSigningIn = isSigningIn,
            errorMessage = loginError,
            initialUsername = viewModel.lastUsername(),
            onSignIn = { username, password ->
                isSigningIn = true
                loginError = null
                viewModel.signIn(username, password) { ok, error ->
                    isSigningIn = false
                    loginError = error
                }
            }
        )
        return
    }

    // On Android TV / Fire TV, open on Live TV (the Discover web view needs touch)
    val context = LocalContext.current
    val isTvDevice = remember {
        context.packageManager.hasSystemFeature("android.software.leanback") ||
            ((context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
                Configuration.UI_MODE_TYPE_TELEVISION)
    }
    val defaultTab = if (isTvDevice) TAB_LIVE_TV else TAB_DISCOVER
    var selectedTab by remember {
        val saved = state.settings.lastTab
        mutableIntStateOf(if (saved in 0..5) saved else defaultTab)
    }
    var navBarFocused by remember { mutableStateOf(false) }

    // Shared MovieDeck web view: swap landing pages when switching Discover/Movies/Series
    val webHolder = remember { WebViewHolder() }

    // Wire PiP gates for onUserLeaveHint (plain Activity callback, no recomposition)
    (context.findActivity() as? MainActivity)?.let { act ->
        act.videoPlayingRef = { viewModel.uiState.value.playback != null || webHolder.playerOpen }
        act.sessionTitleRef = { viewModel.uiState.value.playback?.title ?: "" }
        act.isTvUiRef = {
            (act.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager)
                ?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }
        act.onPipClosedRef = {
            viewModel.uiState.value.playback?.let { viewModel.closePlayback() }
            webHolder.view?.post {
                webHolder.view?.evaluateJavascript(
                    "try{window.__mdStop&&window.__mdStop()}catch(e){}", null
                )
            }
        }
    }

    // Immersive playback on phones: while any video (web player or native
    // player) is open, hide the status/navigation bars; restore afterwards.
    val immersive = webHolder.playerOpen || state.playback != null
    LaunchedEffect(immersive) {
        val act = context.findActivity() as? MainActivity ?: return@LaunchedEffect
        val win = act.window
        val pm = act.getSystemService(android.content.Context.POWER_SERVICE)
            as? android.os.PowerManager
        // Keep the screen awake while watching — without this the device
        // sleeps. On TV devices the window flag alone is NOT enough: Fire TV's
        // screensaver still blanks the panel after idle, so also hold a
        // screen wake lock for the duration of playback.
        if (immersive) {
            win.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act.setPlaybackSession(true)
            if (pm != null) {
                runCatching {
                    act.playbackWakeLock?.takeIf { it.isHeld }?.release()
                    act.playbackWakeLock = pm.newWakeLock(
                        android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            or android.os.PowerManager.ON_AFTER_RELEASE,
                        "XKingTVNI:playback"
                    ).apply { acquire(4 * 60 * 60 * 1000L) }
                }
            }
        } else {
            win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act.setPlaybackSession(false)
            runCatching {
                act.playbackWakeLock?.takeIf { it.isHeld }?.release()
                act.playbackWakeLock = null
            }
        }
        val decor = win.decorView
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val controller = decor.windowInsetsController ?: return@LaunchedEffect
            if (immersive) {
                controller.hide(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.navigationBars()
                )
                controller.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.navigationBars()
                )
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                decor.systemUiVisibility = if (immersive) {
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                } else {
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                }
            }
        }
    }
    val chipFocus = remember { FocusRequester() }

    // Preload the web app in the background right after sign-in so the
    // Movies/Series/Discover tabs are ready without a wait
    LaunchedEffect(signedIn) {
        if (signedIn && webHolder.view == null) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                val preloadTarget = if (isTvDevice) WEB_TAB_PATHS["movies"]!! else WEB_TAB_PATHS["discover"]!!
                ensureWebViewCreated(context, webHolder).post {
                    webHolder.view?.loadUrl(WEB_ORIGIN + preloadTarget)
                    webHolder.lastTarget = preloadTarget
                }
            }
        }
    }

    LaunchedEffect(selectedTab) {
        // Remember the tab for the next launch
        viewModel.updateSettings { it.copy(lastTab = selectedTab) }
        val key = when (selectedTab) {
            TAB_DISCOVER -> "discover"
            TAB_MOVIES -> "movies"
            TAB_SERIES -> "series"
            else -> null
        }
        val target = key?.let { WEB_TAB_PATHS[it] }
        if (target == null) {
            webHolder.view?.onPause()
        } else {
            webHolder.view?.onResume()
            if (webHolder.lastTarget != target) {
                webHolder.lastTarget = target
                webHolder.view?.post { webHolder.view?.loadUrl(WEB_ORIGIN + target) }
            }
            // Hand keyboard focus to the web content so the D-pad works immediately
            webHolder.view?.post { webHolder.view?.requestFocus() }
        }
        // Put the D-pad on the category chips when a web movie/series tab opens on TV
        webHolder.preferChips = isTvDevice &&
            (selectedTab == TAB_MOVIES || selectedTab == TAB_SERIES)
        if (webHolder.preferChips) {
            kotlinx.coroutines.delay(250)
            runCatching { chipFocus.requestFocus() }
        }
    }

    val navBarFocusRequester = remember { FocusRequester() }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            // While a web player overlay is open, the video owns the screen:
            // no bottom bar, no padding.
            val isWebTab = selectedTab == TAB_DISCOVER ||
                selectedTab == TAB_MOVIES ||
                selectedTab == TAB_SERIES
            if (!(isWebTab && webHolder.playerOpen)) {
            // On TV the touch-only Discover web view goes last; Live TV first.
            val tabOrder = if (isTvDevice) {
                listOf(
                    TAB_LIVE_TV to Pair("📺", "Live TV"),
                    TAB_GUIDE to Pair("🗓️", "Guide"),
                    TAB_MOVIES to Pair("🎬", "Movies"),
                    TAB_SERIES to Pair("🎞️", "Series"),
                    TAB_SETTINGS to Pair("⚙️", "Settings"),
                    TAB_DISCOVER to Pair("🔍", "Discover")
                )
            } else {
                listOf(
                    TAB_DISCOVER to Pair("🔍", "Discover"),
                    TAB_LIVE_TV to Pair("📺", "Live TV"),
                    TAB_GUIDE to Pair("🗓️", "Guide"),
                    TAB_MOVIES to Pair("🎬", "Movies"),
                    TAB_SERIES to Pair("🎞️", "Series"),
                    TAB_SETTINGS to Pair("⚙️", "Settings")
                )
            }
            val updateBadge = when (updater.status) {
                is com.moviedeck.app.update.AppUpdater.Status.Available,
                is com.moviedeck.app.update.AppUpdater.Status.Downloading,
                is com.moviedeck.app.update.AppUpdater.Status.ReadyToInstall -> setOf(TAB_SETTINGS)
                else -> emptySet()
            }
            CompactNavBar(
                tabs = tabOrder,
                selected = selectedTab,
                firstItemModifier = Modifier.focusRequester(navBarFocusRequester),
                isTv = isTvDevice,
                badgeTabs = updateBadge,
                onFocusInBar = { navBarFocused = it }
            ) { selectedTab = it }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .padding(bottom = padding.calculateBottomPadding())
                .onPreviewKeyEvent { keyEvent ->
                    // Android TV: BACK first goes back through web history (web
                    // tabs), then moves focus to the bottom navigation bar; once
                    // the bar is focused, BACK exits the app.
                    // While the native player is open, the player owns BACK
                    // (closes the player and returns to the channel list).
                    val native = keyEvent.nativeKeyEvent
                    if (isTvDevice &&
                        state.playback == null &&
                        native.action == KeyEvent.ACTION_DOWN &&
                        native.keyCode == KeyEvent.KEYCODE_BACK
                    ) {
                        when {
                            navBarFocused -> false
                            selectedTab == TAB_DISCOVER ||
                                selectedTab == TAB_MOVIES ||
                                selectedTab == TAB_SERIES -> {
                                    val web = webHolder.view
                                    if (webHolder.playerOpen) {
                                        // Player open: BACK closes the episode
                                        // sheet first, then the player itself
                                        web?.evaluateJavascript(
                                            "try{var s=document.getElementById('ep-sheet');" +
                                                "if(s&&s.classList.contains('is-open')){toggleEpisodeSheet(false);}" +
                                                "else if(typeof closeVideo==='function'){closeVideo();}}catch(e){}",
                                            null
                                        )
                                    } else if (web != null && web.canGoBack()) {
                                        web.goBack()
                                    } else {
                                        runCatching { navBarFocusRequester.requestFocus() }
                                    }
                                    true
                                }
                            else -> {
                                runCatching { navBarFocusRequester.requestFocus() }
                                true
                            }
                        }
                    } else {
                        false
                    }
                }
        ) {
            // App background: red/cyan wave artwork behind every native screen
            Image(
                painter = painterResource(R.drawable.app_bg_wave),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (selectedTab == TAB_DISCOVER || selectedTab == TAB_MOVIES || selectedTab == TAB_SERIES) {
                // Single composition branch so the shared WebView never detaches
                // when hopping between Discover / Movies / Series
                MovieWebScreen(
                    holder = webHolder,
                    genreMode = when (selectedTab) {
                        TAB_MOVIES -> "movies"
                        TAB_SERIES -> "series"
                        else -> null
                    },
                    chipFocus = chipFocus,
                    onPickGenre = { slug ->
                        webHolder.preferChips = false
                        val target = when (slug) {
                            "__continue__" -> "/" // SPA home renders the Continue Watching row
                            else -> "/genre/$slug/"
                        }
                        webHolder.view?.post { webHolder.view?.loadUrl("$WEB_ORIGIN$target") }
                    },
                    onSearch = { query ->
                        webHolder.preferChips = false
                        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                        webHolder.view?.post { webHolder.view?.loadUrl("$WEB_ORIGIN/?q=$encoded") }
                    }
                )
            } else when (selectedTab) {
                TAB_LIVE_TV -> LiveTvScreen(
                    state = state,
                    initialEpgMode = false,
                    onLoadEpgBatch = viewModel::loadEpgBatch,
                    onRefreshEpg = viewModel::refreshEpg,
                    onPlayLive = viewModel::playLive,
                    onPlayTimeshift = viewModel::playLiveProgram,
                    onToggleFavourite = viewModel::toggleFavourite,
                    onCategoryChanged = viewModel::setLiveCategory
                )
                TAB_GUIDE -> LiveTvScreen(
                    state = state,
                    initialEpgMode = true,
                    onLoadEpgBatch = viewModel::loadEpgBatch,
                    onRefreshEpg = viewModel::refreshEpg,
                    onPlayLive = viewModel::playLive,
                    onPlayTimeshift = viewModel::playLiveProgram,
                    onToggleFavourite = viewModel::toggleFavourite,
                    onCategoryChanged = viewModel::setLiveCategory
                )
                TAB_SETTINGS -> SettingsScreen(
                    state = state,
                    updateStatus = updater.status,
                    onUpdateSettings = viewModel::updateSettings,
                    onSyncCatalog = { viewModel.syncCatalog(silent = false) },
                    onSignOut = { viewModel.signOut() },
                    onCheckForUpdates = { updater.checkForUpdates() },
                    onDownloadUpdate = { updater.downloadUpdate() },
                    onInstallUpdate = { updater.installUpdate() }
                )
            }
        }
    }

    // Phone BACK: web history first, then back to Discover, then a guarded exit
    // so a single accidental press never kills the app.
    if (!isTvDevice) {
        var lastBackPress by remember { mutableLongStateOf(0L) }
        BackHandler {
            android.util.Log.d("MovieDeckBack", "phone BACK intercepted: tab=$selectedTab canGoBack=${webHolder.view?.canGoBack()}")
            val isWebTab = selectedTab == TAB_DISCOVER ||
                selectedTab == TAB_MOVIES ||
                selectedTab == TAB_SERIES
            when {
                isWebTab && webHolder.playerOpen ->
                    // BACK: episode sheet first, then the web player (the JS
                    // closeVideo also tears down playback and flips
                    // playerOpen back to false)
                    webHolder.view?.evaluateJavascript(
                        "try{var s=document.getElementById('ep-sheet');" +
                            "if(s&&s.classList.contains('is-open')){toggleEpisodeSheet(false);}" +
                            "else if(typeof closeVideo==='function'){closeVideo();}}catch(e){}",
                        null
                    )
                isWebTab && webHolder.view?.canGoBack() == true -> webHolder.view?.goBack()
                isWebTab && selectedTab != TAB_DISCOVER -> selectedTab = TAB_DISCOVER
                else -> {
                    val now = System.currentTimeMillis()
                    if (now - lastBackPress < 2000L) {
                        context.findActivity()?.finish()
                    } else {
                        lastBackPress = now
                        android.widget.Toast.makeText(
                            context,
                            "Press back again to exit",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }
}

/** Walk a Context chain up to its Activity (theme wrappers included). */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? {
    if (this is android.app.Activity) return this
    val wrapper = this as? android.content.ContextWrapper ?: return null
    val base = wrapper.baseContext ?: return null
    return base.findActivity()
}

/** Per-tab brand colors — the fun in the bottom bar. */
private val TAB_COLORS = mapOf(
    TAB_LIVE_TV to Color(0xFFFF4D6D),
    TAB_GUIDE to Color(0xFFB388FF),
    TAB_MOVIES to Color(0xFFFFB74D),
    TAB_SERIES to Color(0xFF4DD0E1),
    TAB_SETTINGS to Color(0xFF90A4AE),
    TAB_DISCOVER to Color(0xFFFF007F)
)

/** Compact custom bottom bar — half the height of Material's NavigationBar, TV-tuned focus. */
@Composable
private fun CompactNavBar(
    tabs: List<Pair<Int, Pair<String, String>>>,
    selected: Int,
    firstItemModifier: Modifier,
    isTv: Boolean,
    badgeTabs: Set<Int> = emptySet(),
    onFocusInBar: (Boolean) -> Unit,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .onFocusChanged { onFocusInBar(it.hasFocus) }
            .fillMaxWidth()
            .background(Color(0xFF0E0E15))
            .height(if (isTv) 44.dp else 52.dp)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, (tab, iconLabel) ->
            val (glyph, label) = iconLabel
            val isSelected = selected == tab
            val tabColor = TAB_COLORS[tab] ?: Color(0xFF8B8B98)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = (if (index == 0) firstItemModifier else Modifier)
                    .tvFocused(RoundedCornerShape(14.dp), scale = 1.06f)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = if (isTv) 10.dp else 8.dp, vertical = 2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(if (isTv) 30.dp else 34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (isSelected) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        listOf(tabColor.copy(alpha = 0.45f), tabColor.copy(alpha = 0.10f))
                                    )
                                )
                            } else {
                                Modifier.background(Color.Transparent)
                            }
                        )
                ) {
                    Text(
                        text = glyph,
                        fontSize = if (isTv) 14.sp else 16.sp,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    if (tab in badgeTabs) {
                        // Update-available dot on the tab badge
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399))
                        )
                    }
                }
                Text(
                    label,
                    color = if (isSelected) tabColor else Color(0xFF8B8B98),
                    fontSize = 9.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    lineHeight = 11.sp
                )
            }
        }
    }
}
