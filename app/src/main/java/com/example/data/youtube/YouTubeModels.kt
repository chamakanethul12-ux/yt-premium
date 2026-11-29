package com.example.data.youtube

import java.text.DecimalFormat
import kotlin.math.ln
import kotlin.math.pow

data class VideoItem(
    val id: String,
    val title: String,
    val channelTitle: String,
    val channelId: String,
    val description: String,
    val thumbnailUrl: String,
    val publishedAt: String,
    val durationFormatted: String,
    val viewCountFormatted: String,
    val likeCountFormatted: String,
    val isLive: Boolean,
    val definition: String,
    val tags: List<String> = emptyList()
)

data class YouTubeChannelSummary(
    val id: String,
    val title: String,
    val handle: String,
    val avatarUrl: String,
    val subscriberCountFormatted: String,
    val videoCountFormatted: String
)

data class YouTubePlaylistSummary(
    val id: String,
    val title: String,
    val itemCount: Int,
    val thumbnailUrl: String
)

data class YouTubeSubscriptionSummary(
    val channelId: String,
    val title: String,
    val thumbnailUrl: String
)

data class YouTubeAccountOverview(
    val channel: YouTubeChannelSummary?,
    val playlists: List<YouTubePlaylistSummary>,
    val likedVideos: List<VideoItem>,
    val subscriptions: List<YouTubeSubscriptionSummary>
)

sealed interface YouTubeAccountUiState {
    data object NotConnected : YouTubeAccountUiState
    data object Loading : YouTubeAccountUiState
    data class Connected(val overview: YouTubeAccountOverview) : YouTubeAccountUiState
    data class Error(val message: String) : YouTubeAccountUiState
}

enum class DiscoveryPreset(
    val label: String,
    val query: String?,
    val categoryId: String? = null,
    val eventType: String? = null,
    val videoDuration: String? = null
) {
    TRENDING(label = "Trending", query = null),
    MUSIC(label = "Music", query = "official music video", categoryId = "10"),
    TUTORIALS(label = "Tutorials", query = "developer tutorial deep dive", categoryId = "27"),
    HASHTAG_EVERYTHING(label = "#everything", query = "#everything"),
    BAND_EVERYTHING(label = "Everything Everything", query = "Everything Everything band"),
    LIVE_STREAMS(label = "Live", query = "live stream music radio news", eventType = "live"),
    SHORTS_CLIPS(label = "Quick Clips", query = "creative highlights", videoDuration = "short")
}

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Loading : SearchUiState
    data class YouTubeAuthRequired(val message: String) : SearchUiState
    data class Success(
        val videos: List<VideoItem>,
        val heading: String
    ) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

object YouTubeFormatters {

    private val videoUrlRegex = Regex(
        """(?:youtube\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})"""
    )
    private val bareIdRegex = Regex("""^[A-Za-z0-9_-]{11}$""")

    fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        if (bareIdRegex.matches(trimmed)) return trimmed
        return videoUrlRegex.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun formatIsoDuration(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        if (iso == "P0D") return "LIVE"
        val regex = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""")
        val match = regex.matchEntire(iso) ?: return ""
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val minutes = match.groupValues[2].toIntOrNull() ?: 0
        val seconds = match.groupValues[3].toIntOrNull() ?: 0
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    fun formatCompactNumber(rawCount: String?, suffix: String = ""): String {
        val count = rawCount?.toLongOrNull() ?: return ""
        if (count < 1000) return "$count$suffix"
        val exp = (ln(count.toDouble()) / ln(1000.0)).toInt().coerceAtMost(3)
        val units = arrayOf("", "K", "M", "B")
        val value = count / 1000.0.pow(exp.toDouble())
        val formatted = DecimalFormat("#.#").format(value)
        return "$formatted${units[exp]}$suffix"
    }

    fun formatRelativeDate(isoDate: String?): String {
        if (isoDate.isNullOrBlank()) return ""
        return isoDate.take(10)
    }
}
