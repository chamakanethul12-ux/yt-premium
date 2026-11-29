package com.example.data.account

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.youtube.VideoItem
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

enum class SavedVideoBucket {
    QUEUE,
    HISTORY,
    FAVORITE;

    companion object {
        fun fromRaw(raw: String?): SavedVideoBucket =
            entries.firstOrNull { it.name == raw } ?: QUEUE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "",
    val youtubeChannelTitle: String? = null,
    val youtubeConnected: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedVideo(
    val userId: String = "",
    val videoId: String = "",
    val title: String = "",
    val channelTitle: String = "",
    val thumbnailUrl: String = "",
    val durationFormatted: String = "",
    val bucket: String = SavedVideoBucket.QUEUE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toVideoItem(): VideoItem = VideoItem(
        id = videoId,
        title = title,
        channelTitle = channelTitle,
        channelId = "",
        description = "",
        thumbnailUrl = thumbnailUrl,
        publishedAt = "",
        durationFormatted = durationFormatted,
        viewCountFormatted = "",
        likeCountFormatted = "",
        isLive = false,
        definition = ""
    )

    fun bucketEnum(): SavedVideoBucket = SavedVideoBucket.fromRaw(bucket)
}

class AccountRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile write." }
            val safeName = displayName.trim().ifBlank { "StreamScope User" }.take(80)
            val docRef = db.collection("users").document(userId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to userId,
                    "displayName" to safeName,
                    "youtubeConnected" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateYouTubeConnection(
        userId: String,
        channelTitle: String?,
        connected: Boolean
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile update." }
            val docRef = db.collection("users").document(userId)
            val payload = mutableMapOf<String, Any>(
                "youtubeConnected" to connected,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            channelTitle?.trim()?.take(100)?.takeIf { it.isNotEmpty() }?.let {
                payload["youtubeChannelTitle"] = it
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeSavedVideos(userId: String): Flow<List<SavedVideo>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$userId/saved_videos"
        emitAll(
            db.collection("users").document(userId).collection("saved_videos")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedVideo::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveVideo(
        userId: String,
        video: VideoItem,
        bucket: SavedVideoBucket
    ): Result<Unit> {
        val safeVideoId = video.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(64)
        val path = "users/$userId/saved_videos/$safeVideoId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user write." }
            require(safeVideoId.isNotBlank()) { "Video ID cannot be blank." }
            val docRef = db.collection("users").document(userId)
                .collection("saved_videos").document(safeVideoId)
            val safeTitle = video.title.trim().ifBlank { "Untitled Video" }.take(200)
            val safeChannel = video.channelTitle.trim().ifBlank { "YouTube Channel" }.take(120)
            val safeThumb = video.thumbnailUrl.trim()
                .ifBlank { "https://i.ytimg.com/vi/$safeVideoId/hqdefault.jpg" }
                .take(500)
            val safeDuration = video.durationFormatted.trim().take(24)

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "channelTitle" to safeChannel,
                        "thumbnailUrl" to safeThumb,
                        "durationFormatted" to safeDuration,
                        "bucket" to bucket.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to userId,
                        "videoId" to safeVideoId,
                        "title" to safeTitle,
                        "channelTitle" to safeChannel,
                        "thumbnailUrl" to safeThumb,
                        "durationFormatted" to safeDuration,
                        "bucket" to bucket.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeSavedVideo(userId: String, videoId: String): Result<Unit> {
        val safeVideoId = videoId.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(64)
        val path = "users/$userId/saved_videos/$safeVideoId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user delete." }
            require(safeVideoId.isNotBlank()) { "Video ID cannot be blank." }
            db.collection("users").document(userId)
                .collection("saved_videos").document(safeVideoId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
