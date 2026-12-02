package com.moviedeck.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviedeck.app.data.AppSettings
import com.moviedeck.app.data.AuthSession
import com.moviedeck.app.data.CatalogData
import com.moviedeck.app.data.EpgProgram
import com.moviedeck.app.data.FavouriteEntry
import com.moviedeck.app.data.InvalidCredentialsException
import com.moviedeck.app.data.LiveChannel
import com.moviedeck.app.data.LocalStore
import com.moviedeck.app.data.MediaKind
import com.moviedeck.app.data.PlaybackMedia
import com.moviedeck.app.data.SeriesDetail
import com.moviedeck.app.data.SeriesEpisode
import com.moviedeck.app.data.SeriesItem
import com.moviedeck.app.data.VodDetail
import com.moviedeck.app.data.VodMovie
import com.moviedeck.app.data.XtreamCredentials
import com.moviedeck.app.data.XtreamRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class DeckUiState(
    val session: AuthSession? = null,
    val catalog: CatalogData = CatalogData(),
    val isSyncingCatalog: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val favourites: List<FavouriteEntry> = emptyList(),
    val epgByChannel: Map<Int, List<EpgProgram>> = emptyMap(),
    val epgLoadingChannelIds: Set<Int> = emptySet(),
    val playback: PlaybackMedia? = null,
    val liveCategoryId: String = "ALL",
    val liveRecents: List<Int> = emptyList(),
    val toastMessage: String? = null
)

class DeckViewModel(private val localStore: LocalStore) : ViewModel() {

    private val repository = XtreamRepository()

    private val _uiState = MutableStateFlow(DeckUiState())
    val uiState: StateFlow<DeckUiState> = _uiState.asStateFlow()

    private var epgJobs = mutableMapOf<Int, Job>()
    private val epgSemaphore = Semaphore(6)

    /** Flips true when the remotely-verified unlock gets revoked. */
    private val _trialRevoked = MutableStateFlow(false)
    val trialRevokedFlow: StateFlow<Boolean> = _trialRevoked.asStateFlow()

    init {
        _uiState.update { it.copy(settings = localStore.loadSettings()) }
        // Startup revocation check: if this device unlocked with a code that is
        // no longer in the remote codes.txt list, lock it again.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (localStore.isTrialUnlocked()) {
                val used = localStore.unlockedCodeHash()
                if (used.isNotEmpty()) {
                    val list = com.moviedeck.app.data.TrialCodes.fetchRemoteHashes()
                    if (list != null) {
                        localStore.setCachedCodeHashes(list)
                        if (list.isNotEmpty() && used !in list) {
                            localStore.setTrialUnlocked(false)
                            localStore.setUnlockedCodeHash("")
                            _trialRevoked.value = true
                        }
                    }
                }
            }
        }
        val saved = localStore.loadCredentials()
        if (saved != null) {
            _uiState.update {
                it.copy(
                    session = AuthSession(saved, localStore.loadUserInfo(saved.username)),
                    favourites = localStore.loadFavourites(),
                    liveRecents = localStore.recentLiveIds()
                )
            }
            // Instant start: hydrate from the on-disk cache first, then
            // refresh silently from the portal in the background.
            viewModelScope.launch {
                val cached = withContext(Dispatchers.IO) { localStore.loadCatalog() }
                if (cached != null) _uiState.update { it.copy(catalog = cached) }
                syncCatalog(silent = true)
            }
        }
    }

    fun signIn(username: String, password: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                val session = repository.authenticate(username.trim(), password)
                localStore.saveCredentials(session.credentials)
                localStore.saveUserInfo(session.userInfo)
                _uiState.update {
                    it.copy(
                        session = session,
                        favourites = localStore.loadFavourites(),
                        epgByChannel = emptyMap(),
                        toastMessage = null
                    )
                }
                syncCatalog(silent = true)
                onResult(true, null)
            } catch (e: InvalidCredentialsException) {
                onResult(false, e.message)
            } catch (e: java.io.IOException) {
                onResult(false, e.message ?: "Couldn't reach the portal — check your connection.")
            } catch (e: Exception) {
                onResult(false, e.message ?: "Sign-in failed. Check your connection and try again.")
            }
        }
    }

    fun signOut() {
        localStore.saveCredentials(null)
        localStore.saveUserInfo(null)
        epgJobs.values.forEach { it.cancel() }
        epgJobs.clear()
        _uiState.value = DeckUiState(settings = _uiState.value.settings)
    }

    fun syncCatalog(silent: Boolean = false) {
        val creds = _uiState.value.session?.credentials ?: return
        if (_uiState.value.isSyncingCatalog) return
        _uiState.update { it.copy(isSyncingCatalog = true) }
        viewModelScope.launch {
            try {
                // Phase 1: Live TV first so TV devices are usable immediately.
                val liveCatalog = repository.fetchLiveCatalog(creds)
                _uiState.update { it.copy(catalog = liveCatalog) }
                kotlinx.coroutines.withContext(Dispatchers.IO) { localStore.saveCatalog(liveCatalog) }
                // Phase 2: VOD & series in the background.
                try {
                    val full = repository.fetchVodCatalog(creds, liveCatalog)
                    _uiState.update { it.copy(catalog = full, isSyncingCatalog = false) }
                    kotlinx.coroutines.withContext(Dispatchers.IO) { localStore.saveCatalog(full) }
                } catch (_: Exception) {
                    _uiState.update { it.copy(isSyncingCatalog = false) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSyncingCatalog = false,
                        toastMessage = if (silent) null else "Could not load catalog: ${e.message}"
                    )
                }
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_uiState.value.settings)
        localStore.saveSettings(next)
        _uiState.update { it.copy(settings = next) }
    }

    fun setLiveCategory(id: String) {
        if (_uiState.value.liveCategoryId != id) {
            _uiState.update { it.copy(liveCategoryId = id) }
        }
    }

    // Test-drive (trial) helpers for the Settings screen
    fun isTrialUnlocked(): Boolean = localStore.isTrialUnlocked()

    fun trialRemainingMs(): Long {
        val first = localStore.trialFirstLaunchAt()
        if (first <= 0L) return com.moviedeck.app.data.TRIAL_WINDOW_MS
        val elapsed = System.currentTimeMillis() - first
        return (com.moviedeck.app.data.TRIAL_WINDOW_MS - elapsed).coerceAtLeast(0L)
    }


    fun toggleFavourite(entry: FavouriteEntry) {
        val current = _uiState.value.favourites
        val next = if (current.any { it.id == entry.id }) {
            current.filterNot { it.id == entry.id }
        } else {
            current + entry
        }
        localStore.saveFavourites(next)
        _uiState.update { it.copy(favourites = next) }
    }

    fun isFavourite(kind: MediaKind, itemId: Int): Boolean =
        _uiState.value.favourites.any { it.id == "${kind.name.lowercase()}:$itemId" }

    // ---- EPG ----

    fun loadEpgBatch(channels: List<LiveChannel>) {
        val creds = _uiState.value.session?.credentials ?: return
        channels.forEach { channel ->
            if (epgJobs.containsKey(channel.streamId)) return@forEach
            val alreadyLoaded = _uiState.value.epgByChannel[channel.streamId]?.isNotEmpty() == true
            if (alreadyLoaded) return@forEach
            epgJobs[channel.streamId] = viewModelScope.launch {
                _uiState.update { it.copy(epgLoadingChannelIds = it.epgLoadingChannelIds + channel.streamId) }
                try {
                    epgSemaphore.withPermit {
                        val programs = repository.fetchChannelEpg(creds, channel)
                        if (programs.isNotEmpty()) {
                            _uiState.update { state ->
                                state.copy(epgByChannel = state.epgByChannel + (channel.streamId to programs))
                            }
                        }
                    }
                } catch (_: Exception) {
                    // EPG for a single channel is best-effort
                } finally {
                    _uiState.update { it.copy(epgLoadingChannelIds = it.epgLoadingChannelIds - channel.streamId) }
                    epgJobs.remove(channel.streamId)
                }
            }
        }
    }

    fun refreshEpg(channels: List<LiveChannel>) {
        val creds = _uiState.value.session?.credentials ?: return
        channels.forEach { channel ->
            epgJobs.remove(channel.streamId)?.cancel()
            viewModelScope.launch {
                _uiState.update { it.copy(epgLoadingChannelIds = it.epgLoadingChannelIds + channel.streamId) }
                try {
                    epgSemaphore.withPermit {
                        val programs = repository.fetchChannelEpg(creds, channel)
                        _uiState.update { state ->
                            state.copy(
                                epgByChannel = if (programs.isNotEmpty()) {
                                    state.epgByChannel + (channel.streamId to programs)
                                } else {
                                    state.epgByChannel - channel.streamId
                                }
                            )
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    _uiState.update { it.copy(epgLoadingChannelIds = it.epgLoadingChannelIds - channel.streamId) }
                }
            }
        }
    }

    // ---- Playback ----

    // Last-channel recall (classic CH RETURN swap)
    private var lastLiveChannel: LiveChannel? = null

    fun hasPreviousLiveChannel(): Boolean {
        val currentId = _uiState.value.playback?.streamId
        return lastLiveChannel != null && lastLiveChannel?.streamId != currentId
    }

    fun recallPreviousLive() {
        val previous = lastLiveChannel ?: return
        lastLiveChannel = null
        playLive(previous)
    }

    fun playLive(channel: LiveChannel) {
        val creds = _uiState.value.session?.credentials ?: return
        val currentChannel = _uiState.value.playback?.channel
        if (currentChannel != null && currentChannel.streamId != channel.streamId) {
            lastLiveChannel = currentChannel
        }
        // Remember for the 🕘 Recent row (most recent first)
        localStore.addRecentLive(channel.streamId)
        val recents = localStore.recentLiveIds()
        if (_uiState.value.liveRecents != recents) {
            _uiState.update { it.copy(liveRecents = recents) }
        }
        val format = _uiState.value.settings.streamFormat
        val primary = repository.buildLiveStreamUrl(creds, channel.streamId, format)
        val alternate = repository.buildLiveStreamUrl(creds, channel.streamId, if (format == "ts") "m3u8" else "ts")
        _uiState.update {
            it.copy(
                playback = PlaybackMedia(
                    kind = MediaKind.LIVE,
                    streamId = channel.streamId,
                    title = channel.name,
                    subtitle = it.epgByChannel[channel.streamId]?.firstOrNull { p -> p.isLiveAt(System.currentTimeMillis() / 1000L) }?.title.orEmpty(),
                    imageUrl = channel.streamIcon,
                    streamUrl = primary,
                    alternateLiveUrl = alternate,
                    extension = format,
                    channel = channel
                )
            )
        }
    }

    fun playLiveProgram(channel: LiveChannel, program: EpgProgram) {
        val creds = _uiState.value.session?.credentials ?: return
        val nowSec = System.currentTimeMillis() / 1000L
        if (program.isLiveAt(nowSec)) {
            playLive(channel)
        } else {
            val durationMins = ((program.endSec - program.startSec) / 60L).toInt().coerceIn(5, 1440)
            val url = repository.buildTimeshiftUrl(creds, channel.streamId, program.startSec, durationMins)
            _uiState.update {
                it.copy(
                    playback = PlaybackMedia(
                        kind = MediaKind.LIVE,
                        streamId = channel.streamId,
                        title = program.title,
                        subtitle = "${channel.name} · Catch Up",
                        imageUrl = channel.streamIcon,
                        streamUrl = url,
                        alternateLiveUrl = null,
                        extension = "ts",
                        channel = channel
                    )
                )
            }
        }
    }

    fun playSeriesEpisode(series: SeriesItem, episode: SeriesEpisode) {
        val creds = _uiState.value.session?.credentials ?: return
        val seasons = _seriesDetailCache[series.seriesId]?.seasons
        val nextEpisode = seasons?.values?.flatten()
            ?.firstOrNull { it.seasonNum == episode.seasonNum && it.episodeNum == episode.episodeNum + 1 }
            ?: seasons?.entries?.firstOrNull { it.key > episode.seasonNum }?.value?.firstOrNull()
        _uiState.update {
            it.copy(
                playback = PlaybackMedia(
                    kind = MediaKind.SERIES,
                    streamId = episode.id,
                    title = episode.title,
                    subtitle = "${series.name} · S${episode.seasonNum} E${episode.episodeNum}",
                    imageUrl = episode.thumbnailUrl.ifBlank { series.coverUrl },
                    streamUrl = repository.buildSeriesStreamUrl(creds, episode.id, episode.containerExtension),
                    extension = episode.containerExtension,
                    seriesItem = series,
                    nextEpisode = nextEpisode
                )
            )
        }
    }

    private val _seriesDetailCache = mutableMapOf<Int, SeriesDetail>()

    fun closePlayback() {
        _uiState.update { it.copy(playback = null) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
