package com.example.data.ai

import com.example.data.youtube.VideoItem
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String
)

data class AiMusicTrack(
    val title: String,
    val artistOrChannel: String,
    val searchQuery: String,
    val reason: String
)

data class AiMusicPlaylist(
    val playlistTitle: String,
    val moodSummary: String,
    val tracks: List<AiMusicTrack>
)

class VideoAiRepository {

    private val qaModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text(
                    "You are StreamScope AI, a concise and knowledgeable video and music companion. " +
                        "Answer questions clearly using the active YouTube video's title, channel, " +
                        "description, and tags when provided. If the user asks about content not " +
                        "covered in the metadata, clearly note what is inferred vs verified."
                )
            }
        )
    }

    private val playlistSchema = Schema.obj(
        properties = mapOf(
            "playlistTitle" to Schema.string(description = "Catchy title for the generated playlist"),
            "moodSummary" to Schema.string(description = "1-2 sentence description of the vibe and selection"),
            "tracks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Track or video title"),
                        "artistOrChannel" to Schema.string(description = "Artist or YouTube creator name"),
                        "searchQuery" to Schema.string(description = "Exact YouTube search query to locate the official video"),
                        "reason" to Schema.string(description = "Brief reason this track fits the request")
                    )
                ),
                description = "5 to 6 curated music tracks or videos"
            )
        )
    )

    private val playlistModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = playlistSchema
            }
        )
    }

    fun streamVideoQa(
        activeVideo: VideoItem?,
        priorHistory: List<AiChatMessage>,
        userQuestion: String
    ): Flow<String> {
        val contextPrefix = if (activeVideo != null) {
            buildString {
                appendLine("Currently loaded YouTube video context:")
                appendLine("Title: ${activeVideo.title}")
                appendLine("Channel: ${activeVideo.channelTitle}")
                if (activeVideo.durationFormatted.isNotBlank()) {
                    appendLine("Duration: ${activeVideo.durationFormatted}")
                }
                if (activeVideo.viewCountFormatted.isNotBlank()) {
                    appendLine("Views: ${activeVideo.viewCountFormatted}")
                }
                if (activeVideo.tags.isNotEmpty()) {
                    appendLine("Tags: ${activeVideo.tags.take(10).joinToString(", ")}")
                }
                if (activeVideo.description.isNotBlank()) {
                    appendLine("Description excerpt: ${activeVideo.description.take(900)}")
                }
            }
        } else {
            "No video is currently playing. Answer general video discovery, music, or topic questions helpfully."
        }

        val chatHistory = mutableListOf<Content>(
            content("user") { text(contextPrefix) },
            content("model") { text("Understood. I have the current video context ready.") }
        )
        priorHistory.takeLast(8).forEach { message ->
            chatHistory += content(if (message.isUser) "user" else "model") {
                text(message.text)
            }
        }

        val chat = qaModel.startChat(history = chatHistory)
        return chat.sendMessageStream(userQuestion).mapNotNull { chunk -> chunk.text }
    }

    suspend fun generateMusicPlaylist(moodPrompt: String): AiMusicPlaylist {
        val response = withTimeout(60_000L) {
            playlistModel.generateContent(
                "Create a curated YouTube music & live performance playlist for this request: $moodPrompt. " +
                    "Provide 5 to 6 tracks with accurate search queries suitable for YouTube search."
            )
        }
        val rawJson = response.text ?: throw IllegalStateException("AI returned an empty playlist response.")
        val json = JSONObject(rawJson)
        val title = json.optString("playlistTitle", "Custom Mix")
        val summary = json.optString("moodSummary", "")
        val tracksArray = json.getJSONArray("tracks")
        val tracks = (0 until tracksArray.length()).map { idx ->
            val obj = tracksArray.getJSONObject(idx)
            AiMusicTrack(
                title = obj.getString("title"),
                artistOrChannel = obj.getString("artistOrChannel"),
                searchQuery = obj.getString("searchQuery"),
                reason = obj.getString("reason")
            )
        }
        return AiMusicPlaylist(
            playlistTitle = title,
            moodSummary = summary,
            tracks = tracks
        )
    }
}
