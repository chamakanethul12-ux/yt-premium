package com.example.data.youtube

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface YouTubeApiService {

    @GET("search")
    suspend fun searchVideos(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet",
        @Query("q") query: String,
        @Query("type") type: String = "video",
        @Query("maxResults") maxResults: Int = 20,
        @Query("order") order: String = "relevance",
        @Query("videoCategoryId") videoCategoryId: String? = null,
        @Query("eventType") eventType: String? = null,
        @Query("videoDuration") videoDuration: String? = null,
        @Query("safeSearch") safeSearch: String = "moderate"
    ): YouTubeSearchResponse

    @GET("videos")
    suspend fun getVideoDetails(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails,statistics",
        @Query("id") ids: String
    ): YouTubeVideosResponse

    @GET("videos")
    suspend fun getPopularVideos(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails,statistics",
        @Query("chart") chart: String = "mostPopular",
        @Query("regionCode") regionCode: String = "US",
        @Query("videoCategoryId") videoCategoryId: String? = null,
        @Query("maxResults") maxResults: Int = 20
    ): YouTubeVideosResponse

    @GET("videos")
    suspend fun getLikedVideos(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails,statistics",
        @Query("myRating") myRating: String = "like",
        @Query("maxResults") maxResults: Int = 20
    ): YouTubeVideosResponse

    @GET("channels")
    suspend fun getMyChannels(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,statistics",
        @Query("mine") mine: Boolean = true
    ): YouTubeChannelsResponse

    @GET("playlists")
    suspend fun getMyPlaylists(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails",
        @Query("mine") mine: Boolean = true,
        @Query("maxResults") maxResults: Int = 25
    ): YouTubePlaylistsResponse

    @GET("playlistItems")
    suspend fun getPlaylistItems(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails",
        @Query("playlistId") playlistId: String,
        @Query("maxResults") maxResults: Int = 25
    ): YouTubePlaylistItemsResponse

    @GET("subscriptions")
    suspend fun getMySubscriptions(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet",
        @Query("mine") mine: Boolean = true,
        @Query("maxResults") maxResults: Int = 25
    ): YouTubeSubscriptionsResponse

    companion object {
        private const val BASE_URL = "https://www.googleapis.com/youtube/v3/"

        val moshi: Moshi by lazy {
            Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
        }

        fun create(): YouTubeApiService {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .addInterceptor(logging)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(YouTubeApiService::class.java)
        }
    }
}
