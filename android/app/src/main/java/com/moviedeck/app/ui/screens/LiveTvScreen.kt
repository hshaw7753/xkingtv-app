package com.moviedeck.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ViewTimeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.moviedeck.app.data.EpgProgram
import com.moviedeck.app.data.FavouriteEntry
import com.moviedeck.app.data.LiveChannel
import com.moviedeck.app.data.MediaKind
import com.moviedeck.app.ui.player.formatClockSec
import com.moviedeck.app.ui.theme.LocalDeckPalette
import com.moviedeck.app.ui.theme.tvFocused
import com.moviedeck.app.viewmodel.DeckUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TIMELINE_HOURS = 12
private const val DP_PER_MINUTE = 4.2f

/**
 * Live TV + EPG. When `initialEpgMode` is true the tab opens on the EPG timeline,
 * otherwise it opens on the channel list.
 */
@Composable
fun LiveTvScreen(
    state: DeckUiState,
    initialEpgMode: Boolean,
    onLoadEpgBatch: (List<LiveChannel>) -> Unit,
    onRefreshEpg: (List<LiveChannel>) -> Unit,
    onPlayLive: (LiveChannel) -> Unit,
    onPlayTimeshift: (LiveChannel, EpgProgram) -> Unit,
    onToggleFavourite: (FavouriteEntry) -> Unit,
    onCategoryChanged: (String) -> Unit = {}
) {
    val palette = LocalDeckPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val catalog = state.catalog

    // Category survives playback: hoisted to the ViewModel so BACK from a
    // live channel returns to the category the user was browsing.
    var selectedCategoryId by remember { mutableStateOf(state.liveCategoryId) }
    var searchQuery by remember { mutableStateOf("") }
    var epgMode by remember { mutableStateOf(initialEpgMode) }
    var selectedProgramModal by remember { mutableStateOf<Pair<LiveChannel, EpgProgram>?>(null) }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }

    // Push category changes up so they persist across playback closes
    LaunchedEffect(selectedCategoryId) {
        if (selectedCategoryId != state.liveCategoryId) onCategoryChanged(selectedCategoryId)
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowSec = System.currentTimeMillis() / 1000L
        }
    }

    val favIds = remember(state.favourites) { state.favourites.map { it.id }.toSet() }

    val filteredChannels = remember(catalog.liveChannels, selectedCategoryId, searchQuery, state.favourites, state.liveRecents) {
        val q = searchQuery.trim().lowercase()
        val base: List<LiveChannel> = when (selectedCategoryId) {
            "RECENT" -> state.liveRecents.mapNotNull { id -> catalog.liveChannels.firstOrNull { it.streamId == id } }
            else -> catalog.liveChannels
        }
        base.filter { ch ->
            val catOk = when (selectedCategoryId) {
                "ALL" -> true
                "RECENT" -> true
                "FAV" -> "live:${ch.streamId}" in favIds
                else -> ch.categoryId == selectedCategoryId
            }
            val qOk = q.isEmpty() || ch.name.lowercase().contains(q) || ch.num.toString().contains(q)
            catOk && qOk
        }
    }

    LaunchedEffect(filteredChannels.take(24)) {
        onLoadEpgBatch(filteredChannels.take(24))
    }

    val timelineStartSec = remember(nowSec / 1800L) {
        ((nowSec / 1800L) * 1800L) - 1800L
    }
    val timelineEndSec = timelineStartSec + TIMELINE_HOURS * 3600L
    val totalTimelineDp = (TIMELINE_HOURS * 60 * DP_PER_MINUTE).dp
    val hScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Toolbar: mode switch + refresh + search
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModeButton(
                label = "📺 Channel List",
                icon = Icons.Rounded.GridView,
                selected = !epgMode,
                activeColor = Color(0xFFFF4D6D)
            ) { epgMode = false }

            ModeButton(
                label = "🗓️ EPG Timeline",
                icon = Icons.Rounded.ViewTimeline,
                selected = epgMode,
                activeColor = Color(0xFFB388FF)
            ) { epgMode = true }

            IconButton(
                onClick = {
                    onRefreshEpg(filteredChannels.take(24))
                    nowSec = System.currentTimeMillis() / 1000L
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Guide", tint = Color.White)
            }

            Spacer(Modifier.weight(1f))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter channels…", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.width(170.dp),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.border,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                )
            )
        }

        // ▶ Continue-watching banner: most recent live channel, shown while
        // nothing is playing so a tap/D-pad press jumps straight back in.
        if (state.playback == null) {
            val continueChannel = state.liveRecents.firstNotNullOfOrNull { id ->
                catalog.liveChannels.firstOrNull { it.streamId == id }
            }
            if (continueChannel != null) {
                val nowTitle = state.epgByChannel[continueChannel.streamId]
                    ?.firstOrNull { it.isLiveAt(System.currentTimeMillis() / 1000L) }?.title
                Button(
                    onClick = { onPlayLive(continueChannel) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceElevated,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .padding(top = 4.dp, bottom = 4.dp)
                        .tvFocused()
                ) {
                    Text(
                        "▶ Continue: ${continueChannel.name}" +
                            (nowTitle?.let { " · 📺 $it" } ?: ""),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Category strip
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CategoryTab(
                    label = "🌐 All (${catalog.liveChannels.size})",
                    selected = selectedCategoryId == "ALL",
                    onClick = { selectedCategoryId = "ALL" }
                )
            }
            item {
                CategoryTab(
                    label = "❤️ Favourites (${state.favourites.count { it.kind == MediaKind.LIVE }})",
                    selected = selectedCategoryId == "FAV",
                    onClick = { selectedCategoryId = "FAV" }
                )
            }
            item {
                CategoryTab(
                    label = "🕘 Recent",
                    selected = selectedCategoryId == "RECENT",
                    onClick = { selectedCategoryId = "RECENT" }
                )
            }
            items(catalog.liveCategories, key = { it.id }) { cat ->
                CategoryTab(
                    label = emojiForCategory(cat.name) + " " + cat.name,
                    selected = selectedCategoryId == cat.id,
                    onClick = { selectedCategoryId = cat.id }
                )
            }
        }

        if (epgMode) {
            // Quick time jumps
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallJumpButton("Now") {
                    val minsFromStart = ((nowSec - timelineStartSec) / 60f).coerceAtLeast(0f)
                    val px = with(density) { ((minsFromStart - 15f).coerceAtLeast(0f) * DP_PER_MINUTE).dp.roundToPx() }
                    scope.launch { hScrollState.animateScrollTo(px) }
                }
                SmallJumpButton("+2 Hours") {
                    val minsFromStart = ((nowSec + 7200L - timelineStartSec) / 60f).coerceAtLeast(0f)
                    val px = with(density) { (minsFromStart * DP_PER_MINUTE).dp.roundToPx() }
                    scope.launch { hScrollState.animateScrollTo(px) }
                }
                SmallJumpButton("+4 Hours") {
                    val minsFromStart = ((nowSec + 14400L - timelineStartSec) / 60f).coerceAtLeast(0f)
                    val px = with(density) { (minsFromStart * DP_PER_MINUTE).dp.roundToPx() }
                    scope.launch { hScrollState.animateScrollTo(px) }
                }
            }

            // Horizontal EPG timeline grid
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            ) {
                // Sticky time ruler header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .background(palette.surfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .width(154.dp)
                            .fillMaxHeight()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Channels",
                            color = palette.accent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(hScrollState)
                    ) {
                        Row(modifier = Modifier.width(totalTimelineDp).fillMaxHeight()) {
                            val slotCount = TIMELINE_HOURS * 2
                            val slotWidth = (30 * DP_PER_MINUTE).dp
                            for (i in 0 until slotCount) {
                                val slotSec = timelineStartSec + i * 1800L
                                Box(
                                    modifier = Modifier
                                        .width(slotWidth)
                                        .fillMaxHeight()
                                        .border(0.5.dp, Color.White.copy(alpha = 0.08f))
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = formatClockSec(slotSec, state.settings.use24HourClock),
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                // Channel rows
                if (catalog.liveChannels.isEmpty()) {
                    SyncingLibraryState(palette)
                } else if (filteredChannels.isEmpty()) {
                    EmptyCategoryState(palette)
                } else LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredChannels.take(120), key = { it.streamId }) { channel ->
                        val programs = state.epgByChannel[channel.streamId].orEmpty()
                        val isFav = "live:${channel.streamId}" in favIds
                        val isLoadingEpg = channel.streamId in state.epgLoadingChannelIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .border(0.5.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            // Sticky left channel cell
                            Row(
                                modifier = Modifier
                                    .width(154.dp)
                                    .fillMaxHeight()
                                    .tvFocused(RoundedCornerShape(0.dp))
                                    .background(palette.surface)
                                    .clickable { onPlayLive(channel) }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (channel.streamIcon.isNotBlank()) {
                                        AsyncImage(
                                            model = channel.streamIcon,
                                            contentDescription = channel.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().padding(3.dp)
                                        )
                                    } else {
                                        Text(
                                            text = channel.name.take(2).uppercase(),
                                            color = palette.accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.width(7.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Ch ${channel.num}",
                                        color = palette.textSecondary,
                                        fontSize = 10.5.sp
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onToggleFavourite(
                                            FavouriteEntry(
                                                id = "live:${channel.streamId}",
                                                kind = MediaKind.LIVE,
                                                itemId = channel.streamId,
                                                name = channel.name,
                                                imageUrl = channel.streamIcon
                                            )
                                        )
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Favourite",
                                        tint = if (isFav) palette.recordRose else Color.White.copy(alpha = 0.45f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            // Scrollable side-by-side EPG programs
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .horizontalScroll(hScrollState)
                            ) {
                                Box(modifier = Modifier.width(totalTimelineDp).fillMaxHeight()) {
                                    val visiblePrograms = programs.filter {
                                        it.endSec > timelineStartSec && it.startSec < timelineEndSec
                                    }
                                    if (visiblePrograms.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(4.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White.copy(alpha = 0.04f))
                                                .clickable { onPlayLive(channel) }
                                                .padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = if (isLoadingEpg) "Loading schedule…" else "Tap to watch ${channel.name} live",
                                                color = palette.textSecondary,
                                                fontSize = 12.5.sp
                                            )
                                        }
                                    } else {
                                        visiblePrograms.forEach { prog ->
                                            val clampedStart = prog.startSec.coerceAtLeast(timelineStartSec)
                                            val clampedEnd = prog.endSec.coerceAtMost(timelineEndSec)
                                            val leftDp = (((clampedStart - timelineStartSec) / 60f) * DP_PER_MINUTE).dp
                                            val widthDp = (((clampedEnd - clampedStart) / 60f) * DP_PER_MINUTE).coerceAtLeast(56f).dp
                                            val isLiveNow = prog.isLiveAt(nowSec)

                                            Box(
                                                modifier = Modifier
                                                    .offset(x = leftDp)
                                                    .width(widthDp)
                                                    .fillMaxHeight()
                                                    .padding(horizontal = 2.dp, vertical = 4.dp)
                                                    .tvFocused(RoundedCornerShape(10.dp))
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (isLiveNow) palette.accent.copy(alpha = 0.22f)
                                                        else Color.White.copy(alpha = 0.06f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (isLiveNow) palette.accent.copy(alpha = 0.65f)
                                                        else Color.White.copy(alpha = 0.1f),
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable { selectedProgramModal = channel to prog }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.fillMaxSize(),
                                                    verticalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = prog.title,
                                                        color = Color.White,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (isLiveNow) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${formatClockSec(prog.startSec, state.settings.use24HourClock)} – ${formatClockSec(prog.endSec, state.settings.use24HourClock)}",
                                                        color = palette.textSecondary,
                                                        fontSize = 11.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Vertical "Now" indicator line
                                    val nowLeftDp = (((nowSec - timelineStartSec) / 60f) * DP_PER_MINUTE).dp
                                    Box(
                                        modifier = Modifier
                                            .offset(x = nowLeftDp)
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(palette.accent)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Clean channel list mode
            if (catalog.liveChannels.isEmpty()) {
                SyncingLibraryState(palette)
            } else if (filteredChannels.isEmpty()) {
                EmptyCategoryState(palette)
            } else LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filteredChannels, key = { it.streamId }) { ch ->
                    val nowProg = state.epgByChannel[ch.streamId]?.firstOrNull { it.isLiveAt(nowSec) }
                    val isFav = "live:${ch.streamId}" in favIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocused(RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surface)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .clickable { onPlayLive(ch) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ch.num.toString(),
                            color = palette.accentSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(42.dp)
                        )
                        // Channel logo
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ch.streamIcon.isNotBlank()) {
                                AsyncImage(
                                    model = ch.streamIcon,
                                    contentDescription = ch.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(4.dp)
                                )
                            } else {
                                Text(
                                    text = ch.name.take(2).uppercase(),
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ch.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = nowProg?.title ?: "Live Broadcast",
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            onToggleFavourite(
                                FavouriteEntry(
                                    id = "live:${ch.streamId}",
                                    kind = MediaKind.LIVE,
                                    itemId = ch.streamId,
                                    name = ch.name,
                                    imageUrl = ch.streamIcon
                                )
                            )
                        }) {
                            Icon(
                                if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favourite",
                                tint = if (isFav) palette.recordRose else Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Program action dialog
    selectedProgramModal?.let { (channel, program) ->
        val isLiveNow = program.isLiveAt(nowSec)
        val isPast = program.endSec <= nowSec

        AlertDialog(
            onDismissRequest = { selectedProgramModal = null },
            containerColor = palette.surface,
            titleContentColor = Color.White,
            textContentColor = palette.textSecondary,
            title = {
                Column {
                    Text(channel.name, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(program.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = palette.accentSecondary, modifier = Modifier.size(15.dp))
                        Text(
                            text = "${formatClockSec(program.startSec, state.settings.use24HourClock)} – ${formatClockSec(program.endSec, state.settings.use24HourClock)}",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                    if (program.description.isNotBlank()) {
                        Text(program.description, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isLiveNow) {
                        Button(
                            onClick = {
                                selectedProgramModal = null
                                onPlayLive(channel)
                            },
                            modifier = Modifier.tvFocused(RoundedCornerShape(20.dp)),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Watch Live")
                        }
                    } else if (isPast && (program.hasArchive || channel.hasArchive)) {
                        Button(
                            onClick = {
                                selectedProgramModal = null
                                onPlayTimeshift(channel, program)
                            },
                            modifier = Modifier.tvFocused(RoundedCornerShape(20.dp)),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Catch Up")
                        }
                    } else {
                        TextButton(onClick = {
                            selectedProgramModal = null
                            onPlayLive(channel)
                        }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open Channel", color = Color.White)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedProgramModal = null }) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Close", color = Color.White.copy(alpha = 0.75f))
                }
            }
        )
    }
}

@Composable
private fun ModeButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalDeckPalette.current
    Row(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(11.dp))
            .background(if (selected) activeColor.copy(alpha = 0.22f) else palette.surface)
            .border(1.dp, if (selected) activeColor else palette.border, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) activeColor else Color.White, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            color = if (selected) activeColor else Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SmallJumpButton(label: String, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(9.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun CategoryTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.24f) else palette.surface)
            .border(
                1.dp,
                if (selected) palette.accent else palette.border,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** Fun pictogram for a live category, matched by keyword. */
private fun emojiForCategory(name: String): String {
    val n = name.lowercase()
    return when {
        "sport" in n || "football" in n || "soccer" in n || "sky sports" in n || "tnt sports" in n -> "⚽"
        "movie" in n || "cinema" in n || "film" in n -> "🎬"
        "news" in n -> "📰"
        "document" in n -> "🎓"
        "music" in n || "radio" in n -> "🎵"
        "kid" in n || "cartoon" in n || "child" in n -> "🧸"
        "series" in n || "show" in n || "drama" in n -> "🎞️"
        "entertain" in n -> "🎭"
        "regional" in n || "local" in n -> "📍"
        "religious" in n || "faith" in n || "islam" in n || "church" in n -> "🙏"
        "travel" in n || "nature" in n -> "🌍"
        "shopping" in n || "shop" in n -> "🛍️"
        "cooking" in n || "food" in n -> "🍳"
        else -> "📡"
    }
}

/** Shown while the library is syncing (or hydrating from cache) — never a blank list. */
@Composable
private fun SyncingLibraryState(palette: com.moviedeck.app.ui.theme.DeckPalette) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(14.dp))
        Text("Syncing your library…", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Channels, movies and series are loading from the portal.",
            color = palette.textSecondary,
            fontSize = 12.5.sp
        )
    }
}

/** Shown when the library loaded but the chosen category has no channels. */
@Composable
private fun EmptyCategoryState(palette: com.moviedeck.app.ui.theme.DeckPalette) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("🛰️", fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text("No channels here yet", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Try another category or check back after the next sync.",
            color = palette.textSecondary,
            fontSize = 12.5.sp
        )
    }
}
