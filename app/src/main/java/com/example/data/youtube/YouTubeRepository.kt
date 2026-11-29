package com.example.data.youtube

import android.text.Html
import android.util.Log
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException

private const val TAG = "YouTubeRepository"

class YouTubeRepository(
    private val api: YouTubeApiService = YouTubeApiService.create()
) {

    suspend fun loadDiscovery(
        preset: DiscoveryPreset,
        accessToken: String?
    ): SearchUiState {
        if (accessToken.isNullOrBlank()) {
            return SearchUiState.YouTubeAuthRequired(
                "Connect your YouTube account to browse feeds, search metadata, and access your playlists."
            )
        }

        val bearer = "Bearer $accessToken"
        return try {
            val videos = if (preset.query == null) {
                val popular = api.getPopularVideos(
                    authHeader = bearer,
                    videoCategoryId = preset.categoryId?.takeIf { it.isNotBlank() }
                )
                popular.items.map { it.toVideoItem() }
            } else {
                searchAndEnrich(
                    authHeader = bearer,
                    query = preset.query,
                    categoryId = preset.categoryId,
                    eventType = preset.eventType,
                    videoDuration = preset.videoDuration
                )
            }
            SearchUiState.Success(
                videos = videos,
                heading = preset.label
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load discovery preset ${preset.label}", e)
            SearchUiState.Error(mapApiError(e))
        }
    }

    suspend fun search(
        query: String,
        accessToken: String?
    ): SearchUiState {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return loadDiscovery(DiscoveryPreset.TRENDING, accessToken)
        }

        val extractedId = YouTubeFormatters.extractVideoId(trimmed)
        if (accessToken.isNullOrBlank()) {
            return if (extractedId != null) {
                SearchUiState.Success(
                    videos = listOf(directPlayableItem(extractedId)),
                    heading = "Direct Video ID"
                )
            } else {
                SearchUiState.YouTubeAuthRequired(
                    "Connect your YouTube account to search videos, channels, and playlists."
                )
            }
        }

        val bearer = "Bearer $accessToken"
        return try {
            val videos = if (extractedId != null) {
                val response = api.getVideoDetails(authHeader = bearer, ids = extractedId)
                val items = response.items.map { it.toVideoItem() }
                items.ifEmpty { listOf(directPlayableItem(extractedId)) }
            } else {
                searchAndEnrich(authHeader = bearer, query = trimmed)
            }
            SearchUiState.Success(
                videos = videos,
                heading = if (extractedId != null) "Direct Video Lookup" else "Results for \"$trimmed\""
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Search failed for query=$trimmed", e)
            SearchUiState.Error(mapApiError(e))
        }
    }

    suspend fun loadAccountOverview(accessToken: String): Result<YouTubeAccountOverview> {
        val bearer = "Bearer $accessToken"
        return try {
            val channelsResp = api.getMyChannels(authHeader = bearer)
            val channel = channelsResp.items.firstOrNull()?.let { ch ->
                val avatar = ch.snippet?.thumbnails?.high?.url
                    ?: ch.snippet?.thumbnails?.medium?.url
                    ?: ch.snippet?.thumbnails?.defaultThumb?.url
                    ?: ""
                YouTubeChannelSummary(
                    id = ch.id,
                    title = decodeHtml(ch.snippet?.title.orEmpty().ifBlank { "My YouTube Channel" }),
                    handle = ch.snippet?.customUrl.orEmpty(),
                    avatarUrl = avatar,
                    subscriberCountFormatted = YouTubeFormatters.formatCompactNumber(
                        ch.statistics?.subscriberCount,
                        " subscribers"
                    ),
                    videoCountFormatted = YouTubeFormatters.formatCompactNumber(
                        ch.statistics?.videoCount,
                        " videos"
                    )
                )
            }

            val playlistsResp = api.getMyPlaylists(authHeader = bearer)
            val playlists = playlistsResp.items.map { pl ->
                val thumb = pl.snippet?.thumbnails?.high?.url
                    ?: pl.snippet?.thumbnails?.medium?.url
                    ?: pl.snippet?.thumbnails?.defaultThumb?.url
                    ?: ""
                YouTubePlaylistSummary(
                    id = pl.id,
                    title = decodeHtml(pl.snippet?.title.orEmpty().ifBlank { "Playlist" }),
                    itemCount = pl.contentDetails?.itemCount ?: 0,
                    thumbnailUrl = thumb
                )
            }

            val likedResp = api.getLikedVideos(authHeader = bearer)
            val likedVideos = likedResp.items.map { it.toVideoItem() }

            val subsResp = api.getMySubscriptions(authHeader = bearer)
            val subscriptions = subsResp.items.mapNotNull { sub ->
                val cid = sub.snippet?.resourceId?.channelId ?: return@mapNotNull null
                val thumb = sub.snippet.thumbnails?.high?.url
                    ?: sub.snippet.thumbnails?.medium?.url
                    ?: sub.snippet.thumbnails?.defaultThumb?.url
                    ?: ""
                YouTubeSubscriptionSummary(
                    channelId = cid,
                    title = decodeHtml(sub.snippet.title.orEmpty().ifBlank { "Channel" }),
                    thumbnailUrl = thumb
                )
            }

            Result.success(
                YouTubeAccountOverview(
                    channel = channel,
                    playlists = playlists,
                    likedVideos = likedVideos,
                    subscriptions = subscriptions
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load YouTube account overview", e)
            Result.failure(IllegalStateException(mapApiError(e), e))
        }
    }

    suspend fun loadPlaylistVideos(
        accessToken: String,
        playlistId: String,
        playlistTitle: String
    ): SearchUiState {
        val bearer = "Bearer $accessToken"
        return try {
            val itemsResp = api.getPlaylistItems(authHeader = bearer, playlistId = playlistId)
            val ids = itemsResp.items.mapNotNull { it.contentDetails?.videoId }.distinct()
            if (ids.isEmpty()) {
                return SearchUiState.Success(emptyList(), playlistTitle)
            }
            val details = api.getVideoDetails(authHeader = bearer, ids = ids.joinToString(","))
            val byId = details.items.associateBy { it.id }
            val ordered = ids.mapNotNull { byId[it]?.toVideoItem() }
            SearchUiState.Success(ordered, playlistTitle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load playlist $playlistId", e)
            SearchUiState.Error(mapApiError(e))
        }
    }

    suspend fun findFirstVideoForQuery(
        query: String,
        accessToken: String?
    ): VideoItem? {
        if (accessToken.isNullOrBlank()) return null
        return try {
            val results = searchAndEnrich(
                authHeader = "Bearer $accessToken",
                query = query,
                maxResults = 3
            )
            results.firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed quick search for '$query'", e)
            null
        }
    }

    private suspend fun searchAndEnrich(
        authHeader: String,
        query: String,
        categoryId: String? = null,
        eventType: String? = null,
        videoDuration: String? = null,
        maxResults: Int = 20
    ): List<VideoItem> {
        val searchResponse = api.searchVideos(
            authHeader = authHeader,
            query = query,
            maxResults = maxResults,
            videoCategoryId = categoryId,
            eventType = eventType,
            videoDuration = videoDuration
        )
        val ids = searchResponse.items.mapNotNull { it.id?.videoId }.distinct()
        if (ids.isEmpty()) return emptyList()

        val detailsResponse = api.getVideoDetails(
            authHeader = authHeader,
            ids = ids.joinToString(",")
        )
        val detailsById = detailsResponse.items.associateBy { it.id }

        return searchResponse.items.mapNotNull { searchItem ->
            val videoId = searchItem.id?.videoId ?: return@mapNotNull null
            val detailed = detailsById[videoId]
            detailed?.toVideoItem() ?: searchItem.toFallbackVideoItem(videoId)
        }
    }

    private fun YouTubeVideoResource.toVideoItem(): VideoItem {
        val thumb = snippet?.thumbnails?.maxres?.url
            ?: snippet?.thumbnails?.standard?.url
            ?: snippet?.thumbnails?.high?.url
            ?: snippet?.thumbnails?.medium?.url
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

        val isLive = snippet?.liveBroadcastContent == "live"
        return VideoItem(
            id = id,
            title = decodeHtml(snippet?.title.orEmpty().ifBlank { "Untitled Video" }),
            channelTitle = decodeHtml(snippet?.channelTitle.orEmpty().ifBlank { "YouTube Channel" }),
            channelId = snippet?.channelId.orEmpty(),
            description = snippet?.description.orEmpty(),
            thumbnailUrl = thumb,
            publishedAt = YouTubeFormatters.formatRelativeDate(snippet?.publishedAt),
            durationFormatted = if (isLive) "LIVE" else YouTubeFormatters.formatIsoDuration(contentDetails?.duration),
            viewCountFormatted = YouTubeFormatters.formatCompactNumber(statistics?.viewCount, " views"),
            likeCountFormatted = YouTubeFormatters.formatCompactNumber(statistics?.likeCount),
            isLive = isLive,
            definition = contentDetails?.definition?.uppercase().orEmpty(),
            tags = snippet?.tags.orEmpty()
        )
    }

    private fun YouTubeSearchItem.toFallbackVideoItem(videoId: String): VideoItem {
        val thumb = snippet?.thumbnails?.high?.url
            ?: snippet?.thumbnails?.medium?.url
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val isLive = snippet?.liveBroadcastContent == "live"
        return VideoItem(
            id = videoId,
            title = decodeHtml(snippet?.title.orEmpty().ifBlank { "Untitled Video" }),
            channelTitle = decodeHtml(snippet?.channelTitle.orEmpty().ifBlank { "YouTube Channel" }),
            channelId = snippet?.channelId.orEmpty(),
            description = snippet?.description.orEmpty(),
            thumbnailUrl = thumb,
            publishedAt = YouTubeFormatters.formatRelativeDate(snippet?.publishedAt),
            durationFormatted = if (isLive) "LIVE" else "",
            viewCountFormatted = "",
            likeCountFormatted = "",
            isLive = isLive,
            definition = "",
            tags = emptyList()
        )
    }

    private fun directPlayableItem(videoId: String): VideoItem = VideoItem(
        id = videoId,
        title = "YouTube Video ($videoId)",
        channelTitle = "Direct Embedded Playback",
        channelId = "",
        description = "Loaded directly via YouTube Video ID. Connect your YouTube account for full channel details, playlists, and search.",
        thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
        publishedAt = "",
        durationFormatted = "",
        viewCountFormatted = "",
        likeCountFormatted = "",
        isLive = false,
        definition = "HD",
        tags = emptyList()
    )

    private fun decodeHtml(input: String): String {
        return Html.fromHtml(input, Html.FROM_HTML_MODE_LEGACY).toString()
    }

    private fun mapApiError(e: Exception): String {
        return when (e) {
            is HttpException -> {
                val rawBody = e.response()?.errorBody()?.string()
                val apiMessage = runCatching {
                    rawBody?.let {
                        YouTubeApiService.moshi.adapter(YouTubeErrorEnvelope::class.java).fromJson(it)
                    }?.error?.message
                }.getOrNull()
                apiMessage?.let { decodeHtml(it) }
                    ?: "YouTube API request failed (HTTP ${e.code()})."
            }
            is IOException -> "Network error while contacting YouTube API. Check your internet connection."
            else -> e.localizedMessage ?: "Failed to load videos from YouTube API."
        }
    }
}
