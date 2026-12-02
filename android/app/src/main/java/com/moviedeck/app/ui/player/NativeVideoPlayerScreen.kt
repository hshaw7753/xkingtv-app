package com.moviedeck.app.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.moviedeck.app.data.EpgProgram
import com.moviedeck.app.data.LiveChannel
import com.moviedeck.app.data.MediaKind
import com.moviedeck.app.data.PlaybackMedia
import com.moviedeck.app.data.SeriesEpisode
import com.moviedeck.app.data.SeriesItem
import com.moviedeck.app.data.XtreamRepository
import com.moviedeck.app.ui.theme.LocalDeckPalette
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class NativeTrackChoice(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val selected: Boolean
)

@OptIn(UnstableApi::class)
@Composable
fun NativeVideoPlayerScreen(
    media: PlaybackMedia,
    liveChannels: List<LiveChannel>,
    epgByChannel: Map<Int, List<EpgProgram>>,
    use24HourClock: Boolean,
    autoPlayNextEpisode: Boolean,
    isFavourite: Boolean,
    hasPreviousChannel: Boolean,
    onToggleFavourite: () -> Unit,
    onSwitchChannel: (LiveChannel) -> Unit,
    onZapChannel: (Int) -> Unit,
    onTuneChannelNumber: (Int) -> Boolean,
    onRecallPrevious: () -> Unit,
    onPlayNextEpisode: (SeriesItem, SeriesEpisode) -> Unit,
    onSwitchLiveFormat: (String) -> Unit,
    onSetSubtitlesDefault: (Boolean) -> Unit = {},
    disableSubtitlesByDefault: Boolean = false,
    subtitleScale: Float = 1f,
    onSetSubtitleScale: (Float) -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalDeckPalette.current
    val isLive = media.kind == MediaKind.LIVE
    val latestMedia by rememberUpdatedState(media)
    val latestOnSwitchLiveFormat by rememberUpdatedState(onSwitchLiveFormat)

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }

    // --- Sleep timer (session-local): cycles OFF / 30 / 60 / 90 minutes ---
    var sleepMinutes by remember { mutableStateOf<Int?>(null) }
    var sleepRemainingMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sleepMinutes, media.streamUrl) {
        if (sleepMinutes == null) {
            sleepRemainingMs = 0L
        } else {
            val total = sleepMinutes!! * 60_000L
            sleepRemainingMs = total
            val start = System.currentTimeMillis()
            while (sleepRemainingMs > 0) {
                kotlinx.coroutines.delay(1_000L)
                sleepRemainingMs = (total - (System.currentTimeMillis() - start))
                    .coerceAtLeast(0L)
            }
            onClose()
        }
    }
    var playerError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember(media.streamUrl) { mutableLongStateOf(0L) }
    var durationMs by remember(media.streamUrl) { mutableLongStateOf(0L) }
    var isScrubbing by remember(media.streamUrl) { mutableStateOf(false) }
    var scrubFraction by remember(media.streamUrl) { mutableFloatStateOf(0f) }
    var triedAlternateLiveFormat by remember(media.streamId) { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    var showControls by remember { mutableStateOf(!isLive) }
    var showNowNextBar by remember { mutableStateOf(isLive) }
    var showMiniGuide by remember { mutableStateOf(false) }
    var showTrackPanel by remember { mutableStateOf(false) }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    var osdTrigger by remember { mutableIntStateOf(0) }

    var keypadBuffer by remember { mutableStateOf("") }

    var upNextDismissed by remember(media.streamUrl) { mutableStateOf(false) }
    var upNextCountdown by remember(media.streamUrl) { mutableIntStateOf(10) }

    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    val exoPlayer = remember(context) {
        val okClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        val httpDataSourceFactory = OkHttpDataSource.Factory(okClient)
            .setUserAgent(XtreamRepository.USER_AGENT)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun loadMediaIntoPlayer() {
        playerError = null
        isBuffering = true
        val builder = MediaItem.Builder().setUri(media.streamUrl)
        if (media.extension.equals("m3u8", ignoreCase = true) ||
            media.streamUrl.contains(".m3u8", ignoreCase = true)
        ) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(media.streamUrl) {
        loadMediaIntoPlayer()
        if (media.kind == MediaKind.LIVE) {
            showNowNextBar = true
            showControls = false
            osdTrigger++
        } else {
            showControls = true
            showNowNextBar = false
        }
    }

    LaunchedEffect(keypadBuffer) {
        if (keypadBuffer.isNotEmpty()) {
            delay(1_500L)
            val targetNum = keypadBuffer.toIntOrNull()
            keypadBuffer = ""
            if (targetNum != null) {
                onTuneChannelNumber(targetNum)
            }
        }
    }

    LaunchedEffect(showNowNextBar, osdTrigger, media.streamId) {
        if (showNowNextBar && isLive && !showMiniGuide && !showTrackPanel) {
            delay(6_500L)
            showNowNextBar = false
        }
    }

    LaunchedEffect(showControls, isPlaying, showTrackPanel) {
        if (showControls && isPlaying && !showTrackPanel) {
            delay(5_000L)
            showControls = false
        }
    }

    val showUpNextBanner = autoPlayNextEpisode &&
        !upNextDismissed &&
        media.seriesItem != null &&
        media.nextEpisode != null &&
        durationMs > 60_000L &&
        (durationMs - positionMs) in 1L..25_000L

    LaunchedEffect(showUpNextBanner) {
        if (showUpNextBanner) {
            upNextCountdown = 10
            while (upNextCountdown > 0) {
                delay(1_000L)
                upNextCountdown--
            }
            val s = media.seriesItem
            val ep = media.nextEpisode
            if (s != null && ep != null && !upNextDismissed) {
                onPlayNextEpisode(s, ep)
            }
        }
    }

    LaunchedEffect(media.streamUrl) {
        while (true) {
            delay(1_000L)
            nowSec = System.currentTimeMillis() / 1000L
            if (!isScrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            val rawDur = exoPlayer.duration
            if (rawDur != C.TIME_UNSET && rawDur > 0L) {
                durationMs = rawDur
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                val m = latestMedia
                // Automatic one-shot HLS <-> MPEG-TS failover for Live TV
                if (m.kind == MediaKind.LIVE && !triedAlternateLiveFormat && !m.alternateLiveUrl.isNullOrBlank()) {
                    triedAlternateLiveFormat = true
                    val altFmt = if (m.extension.equals("ts", ignoreCase = true)) "m3u8" else "ts"
                    latestOnSwitchLiveFormat(altFmt)
                    return
                }
                isBuffering = false
                playerError = error.localizedMessage ?: "Stream playback error (${error.errorCodeName})"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val activeChannel = media.channel
    val channelEpg = if (activeChannel != null) epgByChannel[activeChannel.streamId].orEmpty() else emptyList()
    val nowProgram = channelEpg.firstOrNull { it.isLiveAt(nowSec) }
    val nextProgram = channelEpg.firstOrNull { it.isUpcomingAt(nowSec) }

    val audioChoices = remember(currentTracks) { extractTracks(currentTracks, C.TRACK_TYPE_AUDIO) }
    val subtitleChoices = remember(currentTracks) { extractTracks(currentTracks, C.TRACK_TYPE_TEXT) }

    // Apply the remembered "no subtitles by default" preference once tracks appear
    var subsTouched by remember(media.streamUrl) { mutableStateOf(false) }
    var subsDefaultApplied by remember(media.streamUrl) { mutableStateOf(false) }
    LaunchedEffect(currentTracks) {
        if (!subsTouched && !subsDefaultApplied && disableSubtitlesByDefault &&
            subtitleChoices.isNotEmpty()
        ) {
            subsDefaultApplied = true
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

    // Phone/gesture BACK: the system dispatcher (not key events) delivers it on
    // handsets, so mirror the D-pad BACK order: panels first, then close.
    BackHandler {
        when {
            showTrackPanel -> showTrackPanel = false
            showMiniGuide -> showMiniGuide = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val code = native.keyCode
                if (isLive && code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
                    val digit = (code - KeyEvent.KEYCODE_0).toString()
                    keypadBuffer = (keypadBuffer + digit).take(4)
                    return@onPreviewKeyEvent true
                }
                when (code) {
                    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> {
                        if (isLive && !showMiniGuide && !showTrackPanel) {
                            onZapChannel(-1); true
                        } else false
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (isLive && !showMiniGuide && !showTrackPanel) {
                            onZapChannel(1); true
                        } else false
                    }
                    KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_I -> {
                        if (isLive) {
                            showNowNextBar = !showNowNextBar
                            if (showNowNextBar) osdTrigger++
                            true
                        } else false
                    }
                    // Amazon Fire TV remote: menu button = Now & Next bar
                    KeyEvent.KEYCODE_MENU -> {
                        if (isLive) {
                            showNowNextBar = !showNowNextBar
                            if (showNowNextBar) osdTrigger++
                            true
                        } else {
                            showControls = !showControls
                            true
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showControls = true
                        true
                    }
                    // D-pad left/right seek for VOD, series and catch-up playback
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!isLive && !showTrackPanel && !showMiniGuide) {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            positionMs = target
                            showControls = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!isLive && !showTrackPanel && !showMiniGuide) {
                            val rawNext = exoPlayer.currentPosition + 10_000L
                            val target = if (durationMs > 0L) rawNext.coerceAtMost(durationMs) else rawNext
                            exoPlayer.seekTo(target)
                            positionMs = target
                            showControls = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        when {
                            showTrackPanel -> { showTrackPanel = false; true }
                            showMiniGuide -> { showMiniGuide = false; true }
                            else -> { onClose(); true }
                        }
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                when {
                    showTrackPanel -> showTrackPanel = false
                    showMiniGuide -> showMiniGuide = false
                    else -> {
                        showControls = !showControls
                        if (isLive && showControls) {
                            showNowNextBar = true
                            osdTrigger++
                        }
                    }
                }
            }
    ) {
        // Native Media3 hardware video surface
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    this.resizeMode = resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
                // Subtitle size (user preference, S/M/L/XL)
                runCatching {
                    view.subtitleView?.apply {
                        val base = androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION
                        setFractionalTextSize(base * subtitleScale)
                        setStyle(
                            androidx.media3.ui.CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                android.graphics.Color.argb(140, 0, 0, 0),
                                android.graphics.Color.TRANSPARENT,
                                androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                android.graphics.Color.BLACK,
                                null
                            )
                        )
                    }
                }
            }
        )

        // Numeric keypad channel entry OSD (Android TV remote)
        if (keypadBuffer.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 72.dp, end = 24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xE812121A))
                    .border(1.dp, palette.accent, RoundedCornerShape(14.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("TUNE CHANNEL", color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(keypadBuffer, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Buffering spinner
        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = palette.accent,
                strokeWidth = 3.dp
            )
        }

        // Stream error card
        if (playerError != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEE12121A))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(22.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Unable to play stream", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(playerError.orEmpty(), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerPillButton(label = "Retry") { loadMediaIntoPlayer() }
                        if (isLive) {
                            val altFmt = if (media.extension.equals("ts", ignoreCase = true)) "m3u8" else "ts"
                            val altLabel = if (altFmt == "ts") "Switch to MPEG-TS" else "Switch to HLS"
                            PlayerPillButton(label = altLabel) { onSwitchLiveFormat(altFmt) }
                        }
                        PlayerPillButton(label = "External Player") {
                            openExternalPlayer(context, media.streamUrl, media.title)
                        }
                        PlayerPillButton(label = "Close") { onClose() }
                    }
                }
            }
        }

        // Top HUD bar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xDF090911), Color.Transparent)))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text(
                            text = media.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = nowProgram?.title ?: media.subtitle
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isLive && activeChannel != null) {
                        if (hasPreviousChannel) {
                            IconButton(onClick = onRecallPrevious) {
                                Icon(Icons.Rounded.History, contentDescription = "Last Channel", tint = Color.White)
                            }
                        }
                        IconButton(onClick = { showMiniGuide = !showMiniGuide }) {
                            Icon(Icons.Rounded.List, contentDescription = "Mini-Guide", tint = Color.White)
                        }
                        IconButton(onClick = {
                            showNowNextBar = !showNowNextBar
                            if (showNowNextBar) osdTrigger++
                        }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Now & Next", tint = if (showNowNextBar) palette.accent else Color.White)
                        }
                    }
                    IconButton(onClick = { showTrackPanel = !showTrackPanel }) {
                        Icon(
                            if (subtitleChoices.any { it.selected }) Icons.Rounded.ClosedCaption else Icons.Rounded.Tune,
                            contentDescription = "Audio & Subtitles",
                            tint = if (showTrackPanel) palette.accent else Color.White
                        )
                    }
                    IconButton(onClick = { openExternalPlayer(context, media.streamUrl, media.title) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "External Player", tint = Color.White)
                    }
                    IconButton(onClick = onToggleFavourite) {
                        Icon(
                            if (isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favourite",
                            tint = if (isFavourite) palette.recordRose else Color.White
                        )
                    }
                    IconButton(onClick = {
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect Ratio", tint = Color.White)
                    }
                    IconButton(onClick = {
                        sleepMinutes = when (sleepMinutes) {
                            null -> 30
                            30 -> 60
                            60 -> 90
                            else -> null
                        }
                    }) {
                        Icon(
                            Icons.Rounded.Bedtime,
                            contentDescription = "Sleep timer",
                            tint = if (sleepMinutes != null) palette.accent else Color.White
                        )
                    }
                    if (sleepMinutes != null) {
                        Text(
                            text = "SLEEP ${'$'}{sleepRemainingMs / 60000L}m",
                            color = palette.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(onClick = {
                            val act = context as? Activity
                            if (act != null) {
                                runCatching {
                                    act.enterPictureInPictureMode(
                                        PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(16, 9))
                                            .build()
                                    )
                                }
                            }
                        }) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                        }
                    }
                }
            }
        }

        // Up Next episode countdown overlay (final 25s of series playback)
        AnimatedVisibility(
            visible = showUpNextBanner && !showTrackPanel,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 92.dp)
        ) {
            val nextEp = media.nextEpisode
            val series = media.seriesItem
            if (nextEp != null && series != null) {
                Column(
                    modifier = Modifier
                        .width(300.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xF012121A))
                        .border(1.dp, palette.accent, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "UP NEXT IN ${upNextCountdown}s",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "S${nextEp.seasonNum} E${nextEp.episodeNum} · ${nextEp.title}",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onPlayNextEpisode(series, nextEp) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Play Next", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable { upNextDismissed = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text("Cancel", color = Color.White, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        // VOD / Series bottom transport scrubber
        AnimatedVisibility(
            visible = showControls && !isLive && !showTrackPanel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6090911))))
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                val displayPosMs = if (isScrubbing && durationMs > 0L) {
                    (scrubFraction * durationMs).toLong()
                } else {
                    positionMs
                }
                if (durationMs > 0L) {
                    Slider(
                        value = if (isScrubbing) scrubFraction else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubFraction = frac.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            val target = (scrubFraction * durationMs).toLong().coerceIn(0L, durationMs)
                            positionMs = target
                            isScrubbing = false
                            exoPlayer.seekTo(target)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatDurationMs(displayPosMs), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)
                        if (remainingMs > 30_000L) {
                            val endsAtSec = nowSec + (remainingMs / 1000L)
                            Text(
                                text = "Ends at ${formatClockSec(endsAtSec, use24HourClock)}",
                                color = palette.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(formatDurationMs(durationMs), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                } else if (displayPosMs > 0L) {
                    Text(
                        text = formatDurationMs(displayPosMs),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        positionMs = target
                    }) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    IconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color(0xFF090911),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    IconButton(onClick = {
                        val rawNext = exoPlayer.currentPosition + 10_000L
                        val target = if (durationMs > 0L) rawNext.coerceAtMost(durationMs) else rawNext
                        exoPlayer.seekTo(target)
                        positionMs = target
                    }) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }

        // Broadcast-style bottom "Now & Next" bar for live channels
        AnimatedVisibility(
            visible = isLive && showNowNextBar && !showMiniGuide && !showTrackPanel,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            NowAndNextBroadcastBar(
                channel = activeChannel,
                fallbackTitle = media.title,
                nowProgram = nowProgram,
                nextProgram = nextProgram,
                nowSec = nowSec,
                use24HourClock = use24HourClock,
                onZapUp = { onZapChannel(-1) },
                onZapDown = { onZapChannel(1) },
                onOpenMiniGuide = { showMiniGuide = true },
                onDismiss = { showNowNextBar = false }
            )
        }

        // Audio / subtitle / speed track picker drawer
        AnimatedVisibility(
            visible = showTrackPanel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(320.dp)
                    .background(Color(0xF512121A))
                    .border(1.dp, Color.White.copy(alpha = 0.14f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Audio, Subtitles & Speed", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { showTrackPanel = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (isLive) {
                        item {
                            Text("LIVE STREAM PROTOCOL", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("m3u8" to "HLS (.m3u8)", "ts" to "MPEG-TS (.ts)").forEach { (fmt, label) ->
                                    val active = media.extension.equals(fmt, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (active) Color.White else Color.White.copy(alpha = 0.08f))
                                            .clickable {
                                                if (!active) {
                                                    showTrackPanel = false
                                                    onSwitchLiveFormat(fmt)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(label, color = if (active) Color(0xFF090911) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    if (!isLive) {
                        item {
                            Text("PLAYBACK SPEED", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                    val active = playbackSpeed == speed
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (active) Color.White else Color.White.copy(alpha = 0.08f))
                                            .clickable {
                                                playbackSpeed = speed
                                                exoPlayer.playbackParameters = PlaybackParameters(speed)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("${speed}x", color = if (active) Color(0xFF090911) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("AUDIO TRACKS (${audioChoices.size})", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (audioChoices.isEmpty()) {
                        item { Text("Default stream audio", color = Color.White.copy(alpha = 0.6f), fontSize = 12.5.sp) }
                    } else {
                        items(audioChoices) { choice ->
                            TrackRowItem(label = choice.label, selected = choice.selected) {
                                val group = currentTracks.groups.getOrNull(choice.groupIndex)?.mediaTrackGroup ?: return@TrackRowItem
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group, choice.trackIndex))
                                    .build()
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("SUBTITLE SIZE", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("S" to 0.8f, "M" to 1f, "L" to 1.4f, "XL" to 1.9f).forEach { (label, scale) ->
                                val selected = kotlin.math.abs(subtitleScale - scale) < 0.01f
                                Button(
                                    onClick = { onSetSubtitleScale(scale) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) palette.accent else palette.surfaceElevated,
                                        contentColor = if (selected) Color.White else Color.White.copy(alpha = 0.75f)
                                    )
                                ) {
                                    Text(label, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("SUBTITLES / CLOSED CAPTIONS", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    item {
                        TrackRowItem(
                            label = "Subtitles Off",
                            selected = subtitleChoices.none { it.selected }
                        ) {
                            subsTouched = true
                            onSetSubtitlesDefault(true)
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        }
                    }
                    items(subtitleChoices) { choice ->
                        TrackRowItem(label = choice.label, selected = choice.selected) {
                            subsTouched = true
                            onSetSubtitlesDefault(false)
                            val group = currentTracks.groups.getOrNull(choice.groupIndex)?.mediaTrackGroup ?: return@TrackRowItem
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(group, choice.trackIndex))
                                .build()
                        }
                    }
                }
            }
        }

        // Slide-over live mini-guide channel zapper drawer
        AnimatedVisibility(
            visible = showMiniGuide && isLive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(310.dp)
                    .background(Color(0xF212121A))
                    .border(1.dp, Color.White.copy(alpha = 0.14f))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Mini-Guide", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { showMiniGuide = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Guide", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(liveChannels, key = { it.streamId }) { ch ->
                        val isCurrent = ch.streamId == media.streamId
                        val prog = epgByChannel[ch.streamId]?.firstOrNull { it.isLiveAt(nowSec) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) palette.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                                .border(
                                    1.dp,
                                    if (isCurrent) palette.accent else Color.White.copy(alpha = 0.08f),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onSwitchChannel(ch)
                                    showMiniGuide = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ch.num.toString(),
                                color = palette.accentSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(36.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ch.name,
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (prog != null) {
                                    Text(
                                        text = prog.title,
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRowItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (selected) palette.accent else Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun extractTracks(tracks: Tracks, type: Int): List<NativeTrackChoice> {
    val out = mutableListOf<NativeTrackChoice>()
    tracks.groups.forEachIndexed { gIdx, group ->
        if (group.type != type) return@forEachIndexed
        for (tIdx in 0 until group.length) {
            val fmt = group.getTrackFormat(tIdx)
            val lang = fmt.language?.uppercase(Locale.US).orEmpty()
            val label = fmt.label?.takeIf { it.isNotBlank() }
                ?: if (lang.isNotBlank()) "$lang · Track ${out.size + 1}" else "Track ${out.size + 1}"
            out.add(
                NativeTrackChoice(
                    label = label,
                    groupIndex = gIdx,
                    trackIndex = tIdx,
                    selected = group.isTrackSelected(tIdx)
                )
            )
        }
    }
    return out
}

private fun openExternalPlayer(context: android.content.Context, streamUrl: String, title: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(streamUrl), "video/*")
        putExtra("title", title)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Play with External Player"))
    }
}

@Composable
private fun NowAndNextBroadcastBar(
    channel: LiveChannel?,
    fallbackTitle: String,
    nowProgram: EpgProgram?,
    nextProgram: EpgProgram?,
    nowSec: Long,
    use24HourClock: Boolean,
    onZapUp: () -> Unit,
    onZapDown: () -> Unit,
    onOpenMiniGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalDeckPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xEB12121A))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (!channel?.streamIcon.isNullOrBlank()) {
                    AsyncImage(
                        model = channel?.streamIcon,
                        contentDescription = channel?.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(4.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(palette.liveRed))
                        Text(
                            text = if (channel != null) "CH ${channel.num} · ${channel.name}" else fallbackTitle,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(formatClockSec(nowSec, use24HourClock), color = palette.textSecondary, fontSize = 11.5.sp)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onZapUp, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous Channel", tint = Color.White)
                }
                IconButton(onClick = onZapDown, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next Channel", tint = Color.White)
                }
                IconButton(onClick = onOpenMiniGuide, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.List, contentDescription = "Mini-Guide", tint = Color.White)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ON NOW", color = palette.accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    if (nowProgram != null) {
                        Text(
                            text = "${formatClockSec(nowProgram.startSec, use24HourClock)} – ${formatClockSec(nowProgram.endSec, use24HourClock)}",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp
                        )
                    }
                }
                Text(
                    text = nowProgram?.title ?: "Live Broadcast",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (nowProgram != null) {
                    LinearProgressIndicator(
                        progress = { nowProgram.progressAt(nowSec) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = palette.accent,
                        trackColor = Color.White.copy(alpha = 0.16f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("UP NEXT", color = Color.White.copy(alpha = 0.68f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    if (nextProgram != null) {
                        Text(formatClockSec(nextProgram.startSec, use24HourClock), color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                    }
                }
                Text(
                    text = nextProgram?.title ?: "Schedule information unavailable",
                    color = if (nextProgram != null) Color.White else Color.White.copy(alpha = 0.5f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerPillButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = Color(0xFF090911), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun formatClockSec(epochSec: Long, use24Hour: Boolean): String {
    val pattern = if (use24Hour) "HH:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochSec * 1000L))
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
