package com.moviedeck.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moviedeck.app.BuildConfig
import com.moviedeck.app.data.TrialCodes
import com.moviedeck.app.ui.theme.ACCENTS
import com.moviedeck.app.ui.theme.APP_THEMES
import com.moviedeck.app.ui.theme.LocalDeckPalette
import com.moviedeck.app.ui.theme.tvFocused
import com.moviedeck.app.update.AppUpdater
import com.moviedeck.app.viewmodel.DeckUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    state: DeckUiState,
    updateStatus: AppUpdater.Status,
    trialUnlocked: Boolean,
    trialRemainingMs: Long,
    onUpdateSettings: ((com.moviedeck.app.data.AppSettings) -> com.moviedeck.app.data.AppSettings) -> Unit,
    onSyncCatalog: () -> Unit,
    onSignOut: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    val palette = LocalDeckPalette.current
    val session = state.session
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }

        // Appearance (themes & accent colours)
        item {
            SettingsCard(title = "Appearance") {
                Text("Theme", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    APP_THEMES.forEach { theme ->
                        ThemeTab(
                            label = "${theme.emoji} ${theme.label}",
                            selected = state.settings.themeId == theme.id,
                            onClick = { onUpdateSettings { it.copy(themeId = theme.id) } }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Accent", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ACCENTS.forEach { accent ->
                        AccentSwatch(
                            color = accent.color,
                            selected = state.settings.accentId == accent.id,
                            onClick = { onUpdateSettings { it.copy(accentId = accent.id) } }
                        )
                    }
                }
                Text(
                    "Changes apply instantly and are remembered between sessions.",
                    color = palette.textMuted,
                    fontSize = 11.5.sp
                )
            }
        }

        // Test drive (trial) status & unlock-code rotation
        item {
            SettingsCard(title = "🎟️ Test Drive") {
                val hours = (trialRemainingMs / 3_600_000L).toInt()
                val minutes = ((trialRemainingMs % 3_600_000L) / 60_000L).toInt()
                if (trialUnlocked) {
                    Text(
                        "🔓 Unlocked forever on this device.",
                        color = palette.successGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (trialRemainingMs > 0) {
                    Text(
                        "🍿 Test drive active — $hours h $minutes min remaining.",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        "⏳ Test drive expired — enter the unlock code to continue.",
                        color = palette.gold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    "Unlock codes are checked online, so replacing the code stops " +
                        "every copy of the old code from unlocking (already-unlocked " +
                        "devices are re-checked at each app start too).",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )

                // Owner tool: get the SHA-256 of a code for the codes.txt list
                var hashInput by remember { mutableStateOf("") }
                var hashOut by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(
                    value = hashInput,
                    onValueChange = { hashInput = it.uppercase(); hashOut = null },
                    label = { Text("Owner tool — code to hash") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().tvFocused(RoundedCornerShape(10.dp)),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = palette.accent,
                        focusedLabelColor = palette.accent,
                        unfocusedLabelColor = palette.textMuted
                    )
                )
                Button(
                    onClick = { hashOut = TrialCodes.sha256(hashInput) },
                    enabled = hashInput.trim().length >= 4,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.tvFocused(RoundedCornerShape(10.dp)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color.White
                    )
                ) {
                    Text("Show SHA-256", fontWeight = FontWeight.SemiBold)
                }
                hashOut?.let { h ->
                    Text(
                        "Put ONLY this line in the repo's codes.txt to make this the " +
                            "single working code (rotates the old one out):",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                    SelectionContainer {
                        Text(
                            h,
                            color = palette.gold,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        // Account
        item {
            SettingsCard(title = "Account") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session?.userInfo?.username ?: "Signed out",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val info = session?.userInfo
                        val expiry = info?.expDate?.toLongOrNull()?.let { secs ->
                            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(secs * 1000L))
                        }
                        Text(
                            text = buildString {
                                append("Status: ${info?.status ?: "-"}")
                                expiry?.let { append(" · Expires $it") }
                                append(" · Connections: ${info?.activeCons ?: "0"}/${info?.maxConnections ?: "1"}")
                            },
                            color = palette.textSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.tvFocused(RoundedCornerShape(10.dp))
                    ) {
                        Icon(Icons.Rounded.Logout, contentDescription = null, tint = palette.recordRose, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sign Out", color = palette.recordRose)
                    }
                }
            }
        }

        // Catalog
        item {
            SettingsCard(title = "Library") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${state.catalog.liveChannels.size} live channels · ${state.catalog.vodMovies.size} movies · ${state.catalog.seriesItems.size} series",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (state.isSyncingCatalog) "Refreshing catalog…" else "Reload the channel, movie and series libraries from the portal.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onSyncCatalog,
                        enabled = !state.isSyncingCatalog,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.tvFocused(RoundedCornerShape(10.dp))
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync", color = Color.White)
                    }
                }
            }
        }

        // Playback & display
        item {
            SettingsCard(title = "Playback & Display") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Live Stream Format", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                        Text("HLS (.m3u8) for adaptive streaming or MPEG-TS (.ts) for low latency", color = palette.textSecondary, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FormatTab("HLS (.m3u8)", state.settings.streamFormat == "m3u8") {
                            onUpdateSettings { it.copy(streamFormat = "m3u8") }
                        }
                        FormatTab("MPEG-TS (.ts)", state.settings.streamFormat == "ts") {
                            onUpdateSettings { it.copy(streamFormat = "ts") }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("24-Hour Clock", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                        Text("Applies to the EPG timeline and program times", color = palette.textSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = state.settings.use24HourClock,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(use24HourClock = checked) } },
                        modifier = Modifier.tvFocused(RoundedCornerShape(18.dp)),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = palette.accent,
                            uncheckedThumbColor = palette.textMuted,
                            uncheckedTrackColor = palette.surfaceElevated
                        )
                    )
                }
            }
        }

        // Remote updates via GitHub
        item {
            SettingsCard(title = "App Updates (GitHub)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Installed version: ${BuildConfig.VERSION_NAME}",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "The app checks GitHub Releases for a newer build and can download & install it for you.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                when (val s = updateStatus) {
                    is AppUpdater.Status.Idle -> {
                        Button(
                            onClick = onCheckForUpdates,
                            modifier = Modifier.tvFocused(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check for Updates", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    is AppUpdater.Status.Checking -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                            Text("Checking GitHub…", color = palette.textSecondary, fontSize = 12.5.sp)
                        }
                    }
                    is AppUpdater.Status.UpToDate -> {
                        Text("You are on the latest version.", color = palette.successGreen, fontSize = 13.sp)
                        TextButtonReset(onClick = onCheckForUpdates)
                    }
                    is AppUpdater.Status.Available -> {
                        Text(
                            text = "Update available: ${s.version} · ${formatSize(s.sizeBytes)}",
                            color = palette.gold,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (s.notes.isNotBlank()) {
                            Text(s.notes, color = palette.textSecondary, fontSize = 11.5.sp, lineHeight = 16.sp, maxLines = 4)
                        }
                        Button(
                            onClick = onDownloadUpdate,
                            modifier = Modifier.tvFocused(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.GetApp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download & Install", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    is AppUpdater.Status.Downloading -> {
                        Text("Downloading update… ${s.progress}%", color = Color.White, fontSize = 12.5.sp)
                        LinearProgressIndicator(
                            progress = { s.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = palette.accent,
                            trackColor = Color.White.copy(alpha = 0.15f)
                        )
                    }
                    is AppUpdater.Status.ReadyToInstall -> {
                        Text("Update ${s.version} downloaded.", color = palette.successGreen, fontSize = 13.sp)
                        Button(
                            onClick = onInstallUpdate,
                            modifier = Modifier.tvFocused(RoundedCornerShape(10.dp)),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.successGreen,
                                contentColor = Color(0xFF090911)
                            )
                        ) {
                            Text("Install Now", fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "If Android asks, allow \"Install unknown apps\" for XKing TV NI Premium VOD once.",
                            color = palette.textMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    is AppUpdater.Status.Error -> {
                        Text(s.message, color = palette.recordRose, fontSize = 12.5.sp)
                        TextButtonReset(onClick = onCheckForUpdates)
                    }
                }
            }
        }

        // About
        item {
            SettingsCard(title = "About") {
                Text(
                    text = "XKing TV NI Premium VOD ${BuildConfig.VERSION_NAME} — movies, series, live TV with full EPG guide and catch-up, powered by hardware-accelerated Media3 playback.",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                    Text(
                        "If a stream fails to start, check your subscription status or try the other stream format in Playback settings.",
                        color = palette.textMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TextButtonReset(onClick: () -> Unit) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = Modifier.tvFocused(RoundedCornerShape(10.dp))
    ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("Check again", color = Color.White)
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "unknown size"
    bytes >= 1024L * 1024L -> "${(bytes / (1024f * 1024f)).toInt()} MB"
    else -> "${(bytes / 1024f).toInt()} KB"
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalDeckPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun ThemeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.24f) else palette.surfaceElevated)
            .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AccentSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(16.dp))
            .size(30.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Color.White else palette.border,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

@Composable
private fun FormatTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDeckPalette.current
    Box(
        modifier = Modifier
            .tvFocused(RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.24f) else palette.surfaceElevated)
            .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
