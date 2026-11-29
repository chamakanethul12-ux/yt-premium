package com.example.data.youtube

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class YouTubeSearchResponse(
    @Json(name = "items") val items: List<YouTubeSearchItem> = emptyList(),
    @Json(name = "nextPageToken") val nextPageToken: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeSearchItem(
    @Json(name = "id") val id: YouTubeResourceId? = null,
    @Json(name = "snippet") val snippet: YouTubeSnippet? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeResourceId(
    @Json(name = "kind") val kind: String? = null,
    @Json(name = "videoId") val videoId: String? = null,
    @Json(name = "channelId") val channelId: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeVideosResponse(
    @Json(name = "items") val items: List<YouTubeVideoResource> = emptyList(),
    @Json(name = "nextPageToken") val nextPageToken: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeVideoResource(
    @Json(name = "id") val id: String = "",
    @Json(name = "snippet") val snippet: YouTubeSnippet? = null,
    @Json(name = "contentDetails") val contentDetails: YouTubeContentDetails? = null,
    @Json(name = "statistics") val statistics: YouTubeStatistics? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelsResponse(
    @Json(name = "items") val items: List<YouTubeChannelResource> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelResource(
    @Json(name = "id") val id: String = "",
    @Json(name = "snippet") val snippet: YouTubeChannelSnippet? = null,
    @Json(name = "statistics") val statistics: YouTubeChannelStatistics? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelSnippet(
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "customUrl") val customUrl: String? = null,
    @Json(name = "thumbnails") val thumbnails: YouTubeThumbnails? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeChannelStatistics(
    @Json(name = "subscriberCount") val subscriberCount: String? = null,
    @Json(name = "videoCount") val videoCount: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistsResponse(
    @Json(name = "items") val items: List<YouTubePlaylistResource> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistResource(
    @Json(name = "id") val id: String = "",
    @Json(name = "snippet") val snippet: YouTubeSnippet? = null,
    @Json(name = "contentDetails") val contentDetails: YouTubePlaylistContentDetails? = null
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistContentDetails(
    @Json(name = "itemCount") val itemCount: Int? = null
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistItemsResponse(
    @Json(name = "items") val items: List<YouTubePlaylistItemResource> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistItemResource(
    @Json(name = "id") val id: String = "",
    @Json(name = "snippet") val snippet: YouTubeSnippet? = null,
    @Json(name = "contentDetails") val contentDetails: YouTubePlaylistItemContentDetails? = null
)

@JsonClass(generateAdapter = true)
data class YouTubePlaylistItemContentDetails(
    @Json(name = "videoId") val videoId: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeSubscriptionsResponse(
    @Json(name = "items") val items: List<YouTubeSubscriptionResource> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YouTubeSubscriptionResource(
    @Json(name = "id") val id: String = "",
    @Json(name = "snippet") val snippet: YouTubeSubscriptionSnippet? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeSubscriptionSnippet(
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "resourceId") val resourceId: YouTubeResourceId? = null,
    @Json(name = "thumbnails") val thumbnails: YouTubeThumbnails? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeSnippet(
    @Json(name = "publishedAt") val publishedAt: String? = null,
    @Json(name = "channelId") val channelId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "channelTitle") val channelTitle: String? = null,
    @Json(name = "liveBroadcastContent") val liveBroadcastContent: String? = null,
    @Json(name = "tags") val tags: List<String>? = null,
    @Json(name = "thumbnails") val thumbnails: YouTubeThumbnails? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeThumbnails(
    @Json(name = "default") val defaultThumb: YouTubeThumbnail? = null,
    @Json(name = "medium") val medium: YouTubeThumbnail? = null,
    @Json(name = "high") val high: YouTubeThumbnail? = null,
    @Json(name = "standard") val standard: YouTubeThumbnail? = null,
    @Json(name = "maxres") val maxres: YouTubeThumbnail? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeThumbnail(
    @Json(name = "url") val url: String? = null,
    @Json(name = "width") val width: Int? = null,
    @Json(name = "height") val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeContentDetails(
    @Json(name = "duration") val duration: String? = null,
    @Json(name = "definition") val definition: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeStatistics(
    @Json(name = "viewCount") val viewCount: String? = null,
    @Json(name = "likeCount") val likeCount: String? = null,
    @Json(name = "commentCount") val commentCount: String? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeErrorEnvelope(
    @Json(name = "error") val error: YouTubeErrorDetail? = null
)

@JsonClass(generateAdapter = true)
data class YouTubeErrorDetail(
    @Json(name = "code") val code: Int? = null,
    @Json(name = "message") val message: String? = null
)
