package com.moviedeck.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Test-drive window: the app runs fully for 6 hours from first launch. */
const val TRIAL_WINDOW_MS: Long = 6L * 60L * 60L * 1000L

class LocalStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("moviedeck_native_v1", Context.MODE_PRIVATE)

    fun loadCredentials(): XtreamCredentials? {
        val user = prefs.getString(KEY_USER, null)?.trim().orEmpty()
        val pass = prefs.getString(KEY_PASS, null).orEmpty()
        return if (user.isNotEmpty() && pass.isNotEmpty()) XtreamCredentials(user, pass) else null
    }

    fun saveCredentials(creds: XtreamCredentials?) {
        prefs.edit().apply {
            if (creds == null) {
                remove(KEY_USER)
                remove(KEY_PASS)
                remove(KEY_USER_INFO)
            } else {
                putString(KEY_USER, creds.username)
                putString(KEY_PASS, creds.password)
            }
        }.apply()
    }

    fun loadUserInfo(fallbackUsername: String): UserInfo {
        val raw = prefs.getString(KEY_USER_INFO, null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching {
                val o = JSONObject(raw)
                UserInfo(
                    username = o.optString("username", fallbackUsername).ifBlank { fallbackUsername },
                    status = o.optString("status", "Active"),
                    expDate = o.optString("expDate").takeIf { it.isNotBlank() && it != "null" },
                    activeCons = o.optString("activeCons", "0"),
                    maxConnections = o.optString("maxConnections", "1"),
                    isTrial = o.optBoolean("isTrial", false)
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return UserInfo(username = fallbackUsername, status = "Active")
    }

    fun saveUserInfo(info: UserInfo?) {
        prefs.edit().apply {
            if (info == null) {
                remove(KEY_USER_INFO)
            } else {
                val obj = JSONObject().apply {
                    put("username", info.username)
                    put("status", info.status)
                    put("expDate", info.expDate ?: "")
                    put("activeCons", info.activeCons)
                    put("maxConnections", info.maxConnections)
                    put("isTrial", info.isTrial)
                }
                putString(KEY_USER_INFO, obj.toString())
            }
        }.apply()
    }

    fun loadSettings(): AppSettings {
        val format = prefs.getString(KEY_STREAM_FORMAT, "m3u8") ?: "m3u8"
        val use24h = prefs.getBoolean(KEY_USE_24H, false)
        return AppSettings(
            streamFormat = if (format == "ts") "ts" else "m3u8",
            use24HourClock = use24h,
            themeId = prefs.getString(KEY_THEME, "classic") ?: "classic",
            accentId = prefs.getString(KEY_ACCENT, "red") ?: "red",
            lastTab = prefs.getInt(KEY_LAST_TAB, -1),
            disableSubtitlesByDefault = prefs.getBoolean(KEY_DISABLE_SUBS, false),
            subtitleScale = prefs.getFloat(KEY_SUBS_SCALE, 1f)
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_STREAM_FORMAT, settings.streamFormat)
            .putBoolean(KEY_USE_24H, settings.use24HourClock)
            .putString(KEY_THEME, settings.themeId)
            .putString(KEY_ACCENT, settings.accentId)
            .putInt(KEY_LAST_TAB, settings.lastTab)
            .putBoolean(KEY_DISABLE_SUBS, settings.disableSubtitlesByDefault)
            .putFloat(KEY_SUBS_SCALE, settings.subtitleScale)
            .apply()
    }

    // --- Recently-watched live channels --------------------------------------

    fun addRecentLive(streamId: Int) {
        val arr = runCatching { org.json.JSONArray(prefs.getString(KEY_LIVE_RECENTS, "[]")) }
            .getOrDefault(org.json.JSONArray())
        val next = org.json.JSONArray()
        next.put(streamId)
        for (i in 0 until arr.length()) {
            if (arr.optInt(i) != streamId) next.put(arr.optInt(i))
        }
        val trimmed = org.json.JSONArray()
        for (i in 0 until minOf(next.length(), 12)) trimmed.put(next.optInt(i))
        prefs.edit().putString(KEY_LIVE_RECENTS, trimmed.toString()).apply()
    }

    fun recentLiveIds(): List<Int> = runCatching {
        val arr = org.json.JSONArray(prefs.getString(KEY_LIVE_RECENTS, "[]"))
        (0 until arr.length()).mapNotNull { i ->
            val v = arr.optInt(i, -1); if (v >= 0) v else null
        }
    }.getOrDefault(emptyList())

    // --- Test-drive (trial) window ------------------------------------------

    // --- Catalog cache: instant start, background refresh -------------------

    private fun catalogFile() = java.io.File(context.filesDir, "catalog_cache.json")

    fun saveCatalog(c: com.moviedeck.app.data.CatalogData) {
        runCatching {
            val root = org.json.JSONObject()
            fun cats(list: List<com.moviedeck.app.data.CategoryItem>) =
                org.json.JSONArray().apply {
                    list.forEach { put(org.json.JSONObject().put("id", it.id).put("name", it.name)) }
                }
            root.put("liveCats", cats(c.liveCategories))
            root.put("vodCats", cats(c.vodCategories))
            root.put("seriesCats", cats(c.seriesCategories))
            root.put("live", org.json.JSONArray().apply {
                c.liveChannels.forEach {
                    put(
                        org.json.JSONObject()
                            .put("sid", it.streamId)
                            .put("num", it.num)
                            .put("name", it.name)
                            .put("cat", it.categoryId)
                            .put("icon", it.streamIcon)
                            .put("epg", it.epgChannelId)
                            .put("arch", it.hasArchive)
                            .put("archDays", it.archiveDurationDays)
                    )
                }
            })
            root.put("vod", org.json.JSONArray().apply {
                c.vodMovies.forEach {
                    put(
                        org.json.JSONObject()
                            .put("sid", it.streamId)
                            .put("name", it.name)
                            .put("cat", it.categoryId)
                            .put("poster", it.posterUrl)
                            .put("rating", it.rating)
                            .put("ext", it.containerExtension)
                            .put("year", it.year)
                            .put("plot", it.plot)
                            .put("genre", it.genre)
                            .put("dur", it.duration)
                            .put("durSec", it.durationSec)
                    )
                }
            })
            root.put("series", org.json.JSONArray().apply {
                c.seriesItems.forEach {
                    put(
                        org.json.JSONObject()
                            .put("sid", it.seriesId)
                            .put("name", it.name)
                            .put("cat", it.categoryId)
                            .put("cover", it.coverUrl)
                            .put("back", it.backdropUrl)
                            .put("rating", it.rating)
                            .put("plot", it.plot)
                            .put("genre", it.genre)
                            .put("rel", it.releaseDate)
                    )
                }
            })
            catalogFile().writeText(root.toString())
        }
    }

    fun loadCatalog(): com.moviedeck.app.data.CatalogData? = runCatching {
        val f = catalogFile()
        if (!f.exists()) return null
        val root = org.json.JSONObject(f.readText())
        fun cats(key: String): List<com.moviedeck.app.data.CategoryItem> {
            val arr = root.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).map {
                val o = arr.optJSONObject(it)!!
                com.moviedeck.app.data.CategoryItem(o.optString("id"), o.optString("name"))
            }
        }
        fun objs(key: String): List<org.json.JSONObject> {
            val arr = root.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }
        com.moviedeck.app.data.CatalogData(
            liveCategories = cats("liveCats"),
            vodCategories = cats("vodCats"),
            seriesCategories = cats("seriesCats"),
            liveChannels = objs("live").map {
                com.moviedeck.app.data.LiveChannel(
                    streamId = it.optInt("sid"),
                    num = it.optInt("num"),
                    name = it.optString("name"),
                    categoryId = it.optString("cat"),
                    streamIcon = it.optString("icon"),
                    epgChannelId = it.optString("epg"),
                    hasArchive = it.optBoolean("arch"),
                    archiveDurationDays = it.optInt("archDays")
                )
            },
            vodMovies = objs("vod").map {
                com.moviedeck.app.data.VodMovie(
                    streamId = it.optInt("sid"),
                    name = it.optString("name"),
                    categoryId = it.optString("cat"),
                    posterUrl = it.optString("poster"),
                    rating = it.optString("rating"),
                    containerExtension = it.optString("ext", "mp4"),
                    year = it.optString("year"),
                    plot = it.optString("plot"),
                    genre = it.optString("genre"),
                    duration = it.optString("dur"),
                    durationSec = it.optLong("durSec")
                )
            },
            seriesItems = objs("series").map {
                com.moviedeck.app.data.SeriesItem(
                    seriesId = it.optInt("sid"),
                    name = it.optString("name"),
                    categoryId = it.optString("cat"),
                    coverUrl = it.optString("cover"),
                    backdropUrl = it.optString("back"),
                    rating = it.optString("rating"),
                    plot = it.optString("plot"),
                    genre = it.optString("genre"),
                    releaseDate = it.optString("rel")
                )
            }
        )
    }.getOrNull()?.takeIf { it.liveChannels.isNotEmpty() }

    fun isTrialUnlocked(): Boolean = prefs.getBoolean(KEY_TRIAL_UNLOCKED, false)

    fun setTrialUnlocked(unlocked: Boolean) {
        prefs.edit().putBoolean(KEY_TRIAL_UNLOCKED, unlocked).apply()
    }

    /** Hash of the code this device unlocked with (for remote revocation). */
    fun unlockedCodeHash(): String = prefs.getString(KEY_UNLOCKED_HASH, null).orEmpty()

    fun setUnlockedCodeHash(hash: String) {
        prefs.edit().putString(KEY_UNLOCKED_HASH, hash).apply()
    }

    fun cachedCodeHashes(): List<String> =
        (prefs.getString(KEY_CODE_HASHES, "") ?: "")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }

    fun setCachedCodeHashes(hashes: List<String>) {
        prefs.edit().putString(KEY_CODE_HASHES, hashes.joinToString("\n")).apply()
    }

    /** True once the 6-hour test-drive window (starting at first app launch)
     *  has elapsed. Also stamps the first launch time if not yet recorded. */
    fun isTrialExpired(): Boolean {
        // XKing TV NI Premium VOD build: no trial window, always unlocked.
        return false
    }

    fun isTrialExpiredLegacy(): Boolean {
        val now = System.currentTimeMillis()
        var first = prefs.getLong(KEY_FIRST_LAUNCH, -1L)
        if (first == -1L) {
            first = now
            prefs.edit().putLong(KEY_FIRST_LAUNCH, first).apply()
        }
        return now - first >= TRIAL_WINDOW_MS
    }

    fun trialFirstLaunchAt(): Long = prefs.getLong(KEY_FIRST_LAUNCH, -1L)



    fun loadFavourites(): List<FavouriteEntry> {
        val raw = prefs.getString(KEY_FAVOURITES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val kind = runCatching { MediaKind.valueOf(o.optString("kind", "LIVE")) }
                        .getOrDefault(MediaKind.LIVE)
                    add(
                        FavouriteEntry(
                            id = o.optString("id"),
                            kind = kind,
                            itemId = o.optInt("itemId"),
                            name = o.optString("name"),
                            imageUrl = o.optString("imageUrl"),
                            extension = o.optString("extension", "mp4")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveFavourites(items: List<FavouriteEntry>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("kind", item.kind.name)
                    put("itemId", item.itemId)
                    put("name", item.name)
                    put("imageUrl", item.imageUrl)
                    put("extension", item.extension)
                }
            )
        }
        prefs.edit().putString(KEY_FAVOURITES, arr.toString()).apply()
    }

    companion object {
        private const val KEY_USER = "xtream_user"
        private const val KEY_PASS = "xtream_pass"
        private const val KEY_USER_INFO = "xtream_user_info_json"
        private const val KEY_STREAM_FORMAT = "stream_format"
        private const val KEY_USE_24H = "use_24h_clock"
        private const val KEY_THEME = "app_theme"
        private const val KEY_ACCENT = "app_accent"
        private const val KEY_LAST_TAB = "last_tab"
        private const val KEY_DISABLE_SUBS = "disable_subtitles"
        private const val KEY_SUBS_SCALE = "subtitle_scale"
        private const val KEY_LIVE_RECENTS = "live_recents"
        private const val KEY_FAVOURITES = "favourites_json"
        private const val KEY_FIRST_LAUNCH = "first_launch_at"
        private const val KEY_TRIAL_UNLOCKED = "trial_unlocked"
        private const val KEY_UNLOCKED_HASH = "unlocked_code_hash"
        private const val KEY_CODE_HASHES = "cached_code_hashes"
    }
}
