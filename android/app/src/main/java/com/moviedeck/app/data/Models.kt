package com.moviedeck.app.data

enum class MediaKind {
    LIVE, MOVIE, SERIES
}

data class XtreamCredentials(
    val username: String,
    val password: String
)

data class UserInfo(
    val username: String,
    val status: String,
    val expDate: String? = null,
    val activeCons: String = "0",
    val maxConnections: String = "1",
    val isTrial: Boolean = false
)

data class AuthSession(
    val credentials: XtreamCredentials,
    val userInfo: UserInfo
)

data class CategoryItem(
    val id: String,
    val name: String
)

data class LiveChannel(
    val streamId: Int,
    val num: Int,
    val name: String,
    val categoryId: String,
    val streamIcon: String = "",
    val epgChannelId: String = "",
    val hasArchive: Boolean = false,
    val archiveDurationDays: Int = 0
)

data class EpgProgram(
    val id: String,
    val channelId: Int,
    val title: String,
    val description: String = "",
    val startSec: Long,
    val endSec: Long,
    val hasArchive: Boolean = false
) {
    fun isLiveAt(nowSec: Long): Boolean = startSec <= nowSec && endSec > nowSec
    fun isUpcomingAt(nowSec: Long): Boolean = startSec > nowSec
    fun progressAt(nowSec: Long): Float {
        val total = (endSec - startSec).coerceAtLeast(1L)
        return ((nowSec - startSec).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }
}

data class VodMovie(
    val streamId: Int,
    val name: String,
    val categoryId: String,
    val posterUrl: String = "",
    val rating: String = "",
    val containerExtension: String = "mp4",
    val year: String = "",
    val plot: String = "",
    val genre: String = "",
    val duration: String = "",
    val durationSec: Long = 0L
)

data class VodDetail(
    val movie: VodMovie,
    val plot: String = movie.plot,
    val cast: String = "",
    val director: String = "",
    val genre: String = movie.genre,
    val releaseDate: String = movie.year,
    val duration: String = movie.duration,
    val durationSec: Long = movie.durationSec,
    val backdropUrl: String = movie.posterUrl
)

data class SeriesItem(
    val seriesId: Int,
    val name: String,
    val categoryId: String,
    val coverUrl: String = "",
    val backdropUrl: String = "",
    val rating: String = "",
    val plot: String = "",
    val genre: String = "",
    val releaseDate: String = ""
)

data class SeriesEpisode(
    val id: Int,
    val episodeNum: Int,
    val seasonNum: Int,
    val title: String,
    val containerExtension: String = "mp4",
    val plot: String = "",
    val duration: String = "",
    val durationSec: Long = 0L,
    val thumbnailUrl: String = ""
)

data class SeriesDetail(
    val series: SeriesItem,
    val seasons: Map<Int, List<SeriesEpisode>> = emptyMap(),
    val cast: String = "",
    val genre: String = series.genre,
    val plot: String = series.plot
)

data class FavouriteEntry(
    val id: String, // "live:123" | "movie:456" | "series:789"
    val kind: MediaKind,
    val itemId: Int,
    val name: String,
    val imageUrl: String = "",
    val extension: String = "mp4"
)

data class AppSettings(
    val streamFormat: String = "m3u8", // "m3u8" or "ts"
    val use24HourClock: Boolean = false,
    val themeId: String = "classic",
    val accentId: String = "pink",
    val lastTab: Int = -1,
    val disableSubtitlesByDefault: Boolean = false,
    val subtitleScale: Float = 1f
)

data class PlaybackMedia(
    val kind: MediaKind,
    val streamId: Int,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val streamUrl: String,
    val alternateLiveUrl: String? = null,
    val extension: String = "m3u8",
    val channel: LiveChannel? = null,
    val seriesItem: SeriesItem? = null,
    val nextEpisode: SeriesEpisode? = null
)

data class CatalogData(
    val liveCategories: List<CategoryItem> = emptyList(),
    val liveChannels: List<LiveChannel> = emptyList(),
    val vodCategories: List<CategoryItem> = emptyList(),
    val vodMovies: List<VodMovie> = emptyList(),
    val seriesCategories: List<CategoryItem> = emptyList(),
    val seriesItems: List<SeriesItem> = emptyList()
)
