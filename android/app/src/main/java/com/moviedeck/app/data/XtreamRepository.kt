package com.moviedeck.app.data

import android.util.Base64
import com.moviedeck.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class InvalidCredentialsException(message: String) : IOException(message)

/** Turns the portal's auth failure payload into a message the user can act on. */
private fun describeAuthFailure(userObj: org.json.JSONObject): String {
    val status = userObj.optString("status").trim()
    val msg = userObj.optString("msg").trim()
    val combined = "$status $msg"
    return when {
        status.equals("Expired", true) || combined.contains("expire", true) ->
            "Login expired — your subscription has run out. Ask your provider to renew it."
        status.equals("Banned", true) || combined.contains("banned", true) ->
            "This account has been banned by your provider."
        status.equals("Disabled", true) || combined.contains("disable", true) ->
            "This account has been disabled by your provider."
        combined.contains("wrong", true) || combined.contains("invalid", true) ||
            combined.contains("incorrect", true) || combined.contains("credential", true) ->
            "Wrong username or password. Check your details and try again."
        else -> "Wrong username or password — or the line has expired. Check your details with your provider."
    }
}

class XtreamRepository {

    private val baseUrl: String = BuildConfig.XTREAM_BASE_URL.trimEnd('/')

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun authenticate(username: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val url = buildApiUrl(username, password, null)
        val body = try {
            executeGet(url)
        } catch (e: IOException) {
            // Most portals reject bad logins with HTTP 403 before any JSON
            // comes back — translate it instead of showing the raw code.
            if (e.message?.contains("403") == true) {
                throw InvalidCredentialsException(
                    "Wrong username or password — or the line has expired. " +
                        "Check your details with your provider."
                )
            }
            throw e
        }
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw IOException("The portal did not respond correctly. Please try again.")
        }
        val userObj = json.optJSONObject("user_info")
            ?: throw IOException("Unable to verify credentials. Check username and password.")

        val authFlag = userObj.optInt("auth", 0)
        if (authFlag != 1) {
            throw InvalidCredentialsException(describeAuthFailure(userObj))
        }

        val info = UserInfo(
            username = userObj.optString("username", username),
            status = userObj.optString("status", "Active"),
            expDate = userObj.optString("exp_date").takeIf { it.isNotBlank() && it != "null" },
            activeCons = userObj.optString("active_cons", "0"),
            maxConnections = userObj.optString("max_connections", "1"),
            isTrial = userObj.optString("is_trial", "0") == "1"
        )

        // The portal can accept the credentials but have the line expired,
        // banned or disabled — surface that clearly instead of a vague error.
        val lineStatus = info.status.trim()
        if (lineStatus.equals("Expired", true)) {
            throw InvalidCredentialsException("Login expired — your subscription has run out. Ask your provider to renew it.")
        }
        if (lineStatus.equals("Banned", true)) {
            throw InvalidCredentialsException("This account has been banned by your provider.")
        }
        if (lineStatus.equals("Disabled", true)) {
            throw InvalidCredentialsException("This account has been disabled by your provider.")
        }

        AuthSession(
            credentials = XtreamCredentials(username, password),
            userInfo = info
        )
    }

    /** Fast path: live categories + channels only (loads Live TV quickly on low-power TV devices). */
    suspend fun fetchLiveCatalog(creds: XtreamCredentials): CatalogData = coroutineScope {
        val liveCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_live_categories") }
        val liveStreamsDeferred = async(Dispatchers.IO) { fetchLiveChannels(creds) }
        CatalogData(
            liveCategories = liveCatsDeferred.await(),
            liveChannels = liveStreamsDeferred.await()
        )
    }

    /** Slow path: VOD movies + series (fetched in the background after Live TV is usable). */
    suspend fun fetchVodCatalog(creds: XtreamCredentials, existing: CatalogData): CatalogData = coroutineScope {
        val vodCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_vod_categories") }
        val vodStreamsDeferred = async(Dispatchers.IO) { fetchVodMovies(creds) }
        val seriesCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_series_categories") }
        val seriesDeferred = async(Dispatchers.IO) { fetchSeries(creds) }
        existing.copy(
            vodCategories = vodCatsDeferred.await(),
            vodMovies = vodStreamsDeferred.await(),
            seriesCategories = seriesCatsDeferred.await(),
            seriesItems = seriesDeferred.await()
        )
    }

    suspend fun fetchFullCatalog(creds: XtreamCredentials): CatalogData = coroutineScope {
        val liveCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_live_categories") }
        val liveStreamsDeferred = async(Dispatchers.IO) { fetchLiveChannels(creds) }
        val vodCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_vod_categories") }
        val vodStreamsDeferred = async(Dispatchers.IO) { fetchVodMovies(creds) }
        val seriesCatsDeferred = async(Dispatchers.IO) { fetchCategories(creds, "get_series_categories") }
        val seriesDeferred = async(Dispatchers.IO) { fetchSeries(creds) }

        CatalogData(
            liveCategories = liveCatsDeferred.await(),
            liveChannels = liveStreamsDeferred.await(),
            vodCategories = vodCatsDeferred.await(),
            vodMovies = vodStreamsDeferred.await(),
            seriesCategories = seriesCatsDeferred.await(),
            seriesItems = seriesDeferred.await()
        )
    }

    private fun fetchCategories(creds: XtreamCredentials, action: String): List<CategoryItem> {
        val raw = runCatching { executeGet(buildApiUrl(creds.username, creds.password, action)) }
            .getOrDefault("[]")
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("category_id")
                val name = o.optString("category_name").trim()
                if (id.isNotBlank() && name.isNotBlank()) {
                    add(CategoryItem(id = id, name = name))
                }
            }
        }
    }

    private fun fetchLiveChannels(creds: XtreamCredentials): List<LiveChannel> {
        val raw = runCatching { executeGet(buildApiUrl(creds.username, creds.password, "get_live_streams")) }
            .getOrDefault("[]")
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val streamId = o.optInt("stream_id", 0)
                if (streamId <= 0) continue
                add(
                    LiveChannel(
                        streamId = streamId,
                        num = o.optInt("num", i + 1),
                        name = o.optString("name", "Channel $streamId").trim(),
                        categoryId = o.optString("category_id", ""),
                        streamIcon = o.optString("stream_icon", "").trim(),
                        epgChannelId = o.optString("epg_channel_id", "").trim(),
                        hasArchive = o.optInt("tv_archive", 0) == 1,
                        archiveDurationDays = o.optInt("tv_archive_duration", 0)
                    )
                )
            }
        }
    }

    private fun fetchVodMovies(creds: XtreamCredentials): List<VodMovie> {
        val raw = runCatching { executeGet(buildApiUrl(creds.username, creds.password, "get_vod_streams")) }
            .getOrDefault("[]")
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val streamId = o.optInt("stream_id", 0)
                if (streamId <= 0) continue
                add(
                    VodMovie(
                        streamId = streamId,
                        name = o.optString("name", "Movie $streamId").trim(),
                        categoryId = o.optString("category_id", ""),
                        posterUrl = o.optString("stream_icon", "").trim(),
                        rating = o.optString("rating", "").takeIf { it != "0" && it != "null" }.orEmpty(),
                        containerExtension = o.optString("container_extension", "mp4").ifBlank { "mp4" }
                    )
                )
            }
        }
    }

    private fun fetchSeries(creds: XtreamCredentials): List<SeriesItem> {
        val raw = runCatching { executeGet(buildApiUrl(creds.username, creds.password, "get_series")) }
            .getOrDefault("[]")
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val seriesId = o.optInt("series_id", 0)
                if (seriesId <= 0) continue
                val backdrop = o.optJSONArray("backdrop_path")?.optString(0).orEmpty()
                add(
                    SeriesItem(
                        seriesId = seriesId,
                        name = o.optString("name", "Series $seriesId").trim(),
                        categoryId = o.optString("category_id", ""),
                        coverUrl = o.optString("cover", "").trim(),
                        backdropUrl = backdrop.trim(),
                        rating = o.optString("rating", "").takeIf { it != "0" && it != "null" }.orEmpty(),
                        plot = o.optString("plot", "").trim(),
                        genre = o.optString("genre", "").trim(),
                        releaseDate = o.optString("releaseDate", "").trim()
                    )
                )
            }
        }
    }

    suspend fun fetchVodDetail(creds: XtreamCredentials, movie: VodMovie): VodDetail = withContext(Dispatchers.IO) {
        val raw = runCatching {
            executeGet(buildApiUrl(creds.username, creds.password, "get_vod_info", mapOf("vod_id" to movie.streamId.toString())))
        }.getOrNull() ?: return@withContext VodDetail(movie)

        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext VodDetail(movie)
        val info = json.optJSONObject("info") ?: return@withContext VodDetail(movie)
        val backdrop = info.optJSONArray("backdrop_path")?.optString(0).orEmpty()
            .ifBlank { info.optString("movie_image", "") }
            .ifBlank { movie.posterUrl }

        val durationStr = info.optString("duration", movie.duration).trim()
        val durationSec = parseDurationSeconds(info.opt("duration_secs"), durationStr)
        val resolvedExt = json.optJSONObject("movie_data")
            ?.optString("container_extension")
            ?.takeIf { it.isNotBlank() }
            ?: movie.containerExtension

        VodDetail(
            movie = movie.copy(
                containerExtension = resolvedExt,
                duration = durationStr,
                durationSec = durationSec
            ),
            plot = info.optString("plot", movie.plot).trim(),
            cast = info.optString("cast", "").trim(),
            director = info.optString("director", "").trim(),
            genre = info.optString("genre", movie.genre).trim(),
            releaseDate = info.optString("releasedate", movie.year).trim(),
            duration = durationStr,
            durationSec = durationSec,
            backdropUrl = backdrop.trim()
        )
    }

    suspend fun fetchSeriesDetail(creds: XtreamCredentials, series: SeriesItem): SeriesDetail = withContext(Dispatchers.IO) {
        val raw = runCatching {
            executeGet(buildApiUrl(creds.username, creds.password, "get_series_info", mapOf("series_id" to series.seriesId.toString())))
        }.getOrNull() ?: return@withContext SeriesDetail(series)

        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext SeriesDetail(series)
        val info = json.optJSONObject("info")
        val episodesObj = json.optJSONObject("episodes")

        val seasonsMap = linkedMapOf<Int, List<SeriesEpisode>>()
        if (episodesObj != null) {
            val keys = episodesObj.keys().asSequence().mapNotNull { it.toIntOrNull() }.sorted().toList()
            for (seasonNum in keys) {
                val epArr = episodesObj.optJSONArray(seasonNum.toString()) ?: continue
                val list = buildList {
                    for (i in 0 until epArr.length()) {
                        val eo = epArr.optJSONObject(i) ?: continue
                        val epId = eo.optString("id").toIntOrNull() ?: continue
                        val epInfo = eo.optJSONObject("info")
                        val epDurStr = epInfo?.optString("duration", "").orEmpty().trim()
                        val epDurSec = parseDurationSeconds(epInfo?.opt("duration_secs"), epDurStr)
                        add(
                            SeriesEpisode(
                                id = epId,
                                episodeNum = eo.optInt("episode_num", i + 1),
                                seasonNum = seasonNum,
                                title = eo.optString("title", "Episode ${i + 1}").trim(),
                                containerExtension = eo.optString("container_extension", "mp4").ifBlank { "mp4" },
                                plot = epInfo?.optString("plot", "").orEmpty().trim(),
                                duration = epDurStr,
                                durationSec = epDurSec,
                                thumbnailUrl = epInfo?.optString("movie_image", "").orEmpty().trim()
                                    .ifBlank { series.backdropUrl.ifBlank { series.coverUrl } }
                            )
                        )
                    }
                }
                if (list.isNotEmpty()) seasonsMap[seasonNum] = list
            }
        }

        SeriesDetail(
            series = series,
            seasons = seasonsMap,
            cast = info?.optString("cast", "").orEmpty().trim(),
            genre = info?.optString("genre", series.genre).orEmpty().trim(),
            plot = info?.optString("plot", series.plot).orEmpty().trim()
        )
    }

    suspend fun fetchChannelEpg(creds: XtreamCredentials, channel: LiveChannel): List<EpgProgram> =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                executeGet(
                    buildApiUrl(
                        creds.username,
                        creds.password,
                        "get_simple_data_table",
                        mapOf("stream_id" to channel.streamId.toString())
                    )
                )
            }.getOrNull() ?: return@withContext emptyList()

            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext emptyList()
            val arr = json.optJSONArray("epg_listings") ?: return@withContext emptyList()

            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val startSec = parseTimestampSec(o.optString("start_timestamp"), o.optString("start"))
                    val endSec = parseTimestampSec(o.optString("stop_timestamp"), o.optString("end"))
                    if (startSec <= 0L || endSec <= startSec) continue
                    val title = decodeEpgText(o.optString("title")).ifBlank { "Live Broadcast" }
                    val desc = decodeEpgText(o.optString("description"))
                    add(
                        EpgProgram(
                            id = "${channel.streamId}:$startSec",
                            channelId = channel.streamId,
                            title = title,
                            description = desc,
                            startSec = startSec,
                            endSec = endSec,
                            hasArchive = o.optInt("has_archive", if (channel.hasArchive) 1 else 0) == 1
                        )
                    )
                }
            }.sortedBy { it.startSec }
        }

    fun buildLiveStreamUrl(creds: XtreamCredentials, streamId: Int, format: String): String {
        val ext = if (format == "ts") "ts" else "m3u8"
        return "$baseUrl/live/${creds.username}/${creds.password}/$streamId.$ext"
    }

    fun buildVodStreamUrl(creds: XtreamCredentials, streamId: Int, extension: String): String {
        val ext = extension.lowercase(Locale.US).ifBlank { "mp4" }
        return "$baseUrl/movie/${creds.username}/${creds.password}/$streamId.$ext"
    }

    fun buildSeriesStreamUrl(creds: XtreamCredentials, episodeId: Int, extension: String): String {
        val ext = extension.lowercase(Locale.US).ifBlank { "mp4" }
        return "$baseUrl/series/${creds.username}/${creds.password}/$episodeId.$ext"
    }

    fun buildTimeshiftUrl(creds: XtreamCredentials, streamId: Int, startSec: Long, durationMins: Int): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startStr = sdf.format(Date(startSec * 1000L))
        return "$baseUrl/timeshift/${creds.username}/${creds.password}/${durationMins.coerceAtLeast(5)}/$startStr/$streamId.ts"
    }

    private fun buildApiUrl(
        username: String,
        password: String,
        action: String?,
        extra: Map<String, String> = emptyMap()
    ): String {
        val parsed = "$baseUrl/player_api.php".toHttpUrlOrNull()
            ?: throw IOException("Invalid portal configuration.")
        val builder = parsed.newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
        if (!action.isNullOrBlank()) {
            builder.addQueryParameter("action", action)
        }
        extra.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Server returned HTTP ${resp.code}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseTimestampSec(epochStr: String, isoStr: String): Long {
        epochStr.trim().toLongOrNull()?.let { value ->
            return if (value > 1_000_000_000_000L) value / 1000L else value
        }
        if (isoStr.isNotBlank()) {
            val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss")
            for (pattern in patterns) {
                runCatching {
                    val sdf = SimpleDateFormat(pattern, Locale.US)
                    sdf.parse(isoStr.trim())?.time?.div(1000L)
                }.getOrNull()?.let { return it }
            }
        }
        return 0L
    }

    companion object {
        const val USER_AGENT = "MovieDeckApp/1.0 (Android; Media3)"

        fun parseDurationSeconds(rawSecsObj: Any?, rawText: String?): Long {
            val directSecs = when (rawSecsObj) {
                is Number -> rawSecsObj.toLong()
                is String -> rawSecsObj.trim().toDoubleOrNull()?.toLong() ?: 0L
                else -> 0L
            }
            if (directSecs > 0L) return directSecs

            val s = rawText?.trim().orEmpty()
            if (s.isEmpty()) return 0L

            // HH:MM:SS or MM:SS
            val colonParts = s.split(":")
            if (colonParts.size == 3) {
                val h = colonParts[0].toLongOrNull()
                val m = colonParts[1].toLongOrNull()
                val sec = colonParts[2].substringBefore('.').toLongOrNull()
                if (h != null && m != null && sec != null) {
                    return (h * 3600L + m * 60L + sec).coerceAtLeast(0L)
                }
            } else if (colonParts.size == 2) {
                val m = colonParts[0].toLongOrNull()
                val sec = colonParts[1].substringBefore('.').toLongOrNull()
                if (m != null && sec != null) {
                    return (m * 60L + sec).coerceAtLeast(0L)
                }
            }

            // "2h 14m" / "95 min"
            val hMatch = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(s)
            val mMatch = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(s)
            if (hMatch != null || mMatch != null) {
                val hrs = hMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val mins = mMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                return (hrs * 3600L + mins * 60L).coerceAtLeast(0L)
            }
            val plainMins = s.toLongOrNull()
            return if (plainMins != null && plainMins in 1L..600L) plainMins * 60L else 0L
        }

        private val STRICT_BASE64_REGEX = Regex("^[A-Za-z0-9+/]+={0,2}$")
        private val PLAIN_WORD_REGEX = Regex("^[A-Za-z]+$")

        /**
         * Safely decodes Xtream Base64-encoded EPG titles & descriptions while NEVER
         * corrupting already-plain XMLTV text (such as "BBC News at One" or "EastEnders").
         */
        fun decodeEpgText(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val trimmed = raw.trim()
            if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\t')) {
                return trimmed
            }
            if (trimmed.length < 4 || trimmed.length % 4 != 0) return trimmed
            if (!STRICT_BASE64_REGEX.matches(trimmed)) return trimmed
            if (!trimmed.endsWith("=") && PLAIN_WORD_REGEX.matches(trimmed) && trimmed.length <= 16) {
                return trimmed
            }

            return try {
                val bytes = Base64.decode(trimmed, Base64.DEFAULT)
                val decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
                if (decoded.isBlank()) return trimmed
                val hasControl = decoded.any { ch ->
                    val code = ch.code
                    (code in 0..8) || (code in 11..12) || (code in 14..31) || code == 127
                }
                if (hasControl) return trimmed
                val readableCount = decoded.count { it.isLetterOrDigit() || it.isWhitespace() || it in ".,:;!?'-–—()&/\"+" }
                if (readableCount.toFloat() / decoded.length.toFloat() < 0.72f) return trimmed
                decoded.trim()
            } catch (_: IllegalArgumentException) {
                trimmed
            } catch (_: CharacterCodingException) {
                trimmed
            }
        }
    }
}
