package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.account.AccountRepository
import com.example.data.account.SavedVideo
import com.example.data.account.SavedVideoBucket
import com.example.data.account.UserProfile
import com.example.data.ai.AiChatMessage
import com.example.data.ai.AiMusicPlaylist
import com.example.data.ai.VideoAiRepository
import com.example.data.youtube.DiscoveryPreset
import com.example.data.youtube.SearchUiState
import com.example.data.youtube.VideoItem
import com.example.data.youtube.YouTubeAccountUiState
import com.example.data.youtube.YouTubePlaylistSummary
import com.example.data.youtube.YouTubeRepository
import com.example.ui.player.YouTubePlayerCallbacks
import com.example.ui.player.YouTubePlayerController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.UUID

private const val TAG = "StreamScopeViewModel"

enum class AppDestination {
    DISCOVER,
    QUEUE,
    ASK_AI,
    ACCOUNT
}

data class PlayerUiState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val playbackRate: Float = 1.0f,
    val captionsEnabled: Boolean = false,
    val isExpanded: Boolean = true,
    val playerErrorMessage: String? = null
)

data class QaUiState(
    val messages: List<AiChatMessage> = emptyList(),
    val streamingText: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

sealed interface AskMusicUiState {
    data object Idle : AskMusicUiState
    data object Loading : AskMusicUiState
    data class Success(val playlist: AiMusicPlaylist, val isQueueing: Boolean = false) : AskMusicUiState
    data class Error(val message: String) : AskMusicUiState
}

class StreamScopeViewModel(
    private val accountRepository: AccountRepository,
    private val currentUserId: String,
    private val displayName: String,
    private val youtubeRepository: YouTubeRepository = YouTubeRepository(),
    private val aiRepository: VideoAiRepository = VideoAiRepository()
) : ViewModel() {

    val playerController = YouTubePlayerController()

    private val _selectedDestination = MutableStateFlow(AppDestination.DISCOVER)
    val selectedDestination: StateFlow<AppDestination> = _selectedDestination.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedPreset = MutableStateFlow<DiscoveryPreset?>(DiscoveryPreset.TRENDING)
    val selectedPreset: StateFlow<DiscoveryPreset?> = _selectedPreset.asStateFlow()

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _youtubeAccessToken = MutableStateFlow<String?>(null)

    private val _youtubeAccountState = MutableStateFlow<YouTubeAccountUiState>(YouTubeAccountUiState.NotConnected)
    val youtubeAccountState: StateFlow<YouTubeAccountUiState> = _youtubeAccountState.asStateFlow()

    private val _activeVideo = MutableStateFlow<VideoItem?>(null)
    val activeVideo: StateFlow<VideoItem?> = _activeVideo.asStateFlow()

    private val _upNextQueue = MutableStateFlow<List<VideoItem>>(emptyList())
    val upNextQueue: StateFlow<List<VideoItem>> = _upNextQueue.asStateFlow()

    private val _playerState = MutableStateFlow(PlayerUiState())
    val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

    private val _sleepTimerRemainingSec = MutableStateFlow<Int?>(null)
    val sleepTimerRemainingSec: StateFlow<Int?> = _sleepTimerRemainingSec.asStateFlow()

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    private val _qaState = MutableStateFlow(QaUiState())
    val qaState: StateFlow<QaUiState> = _qaState.asStateFlow()

    private val _askMusicState = MutableStateFlow<AskMusicUiState>(AskMusicUiState.Idle)
    val askMusicState: StateFlow<AskMusicUiState> = _askMusicState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val userProfile: StateFlow<UserProfile?> = accountRepository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    val savedVideos: StateFlow<List<SavedVideo>> = accountRepository.observeSavedVideos(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing saved videos", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private var sleepTimerJob: Job? = null
    private var searchJob: Job? = null
    private var hasHydratedQueue = false

    val playerCallbacks = object : YouTubePlayerCallbacks {
        override fun onReady() {
            _playerState.update { it.copy(isReady = true, playerErrorMessage = null) }
        }

        override fun onStateChanged(stateCode: Int) {
            when (stateCode) {
                0 -> {
                    _playerState.update { it.copy(isPlaying = false, isBuffering = false) }
                    playNextInQueue()
                }
                1 -> _playerState.update {
                    it.copy(isPlaying = true, isBuffering = false, playerErrorMessage = null)
                }
                2 -> _playerState.update { it.copy(isPlaying = false, isBuffering = false) }
                3 -> _playerState.update { it.copy(isBuffering = true) }
            }
        }

        override fun onProgress(currentSec: Double, durationSec: Double) {
            _playerState.update {
                it.copy(
                    currentTimeSec = currentSec,
                    durationSec = if (durationSec > 0) durationSec else it.durationSec
                )
            }
        }

        override fun onPlaybackRateChanged(rate: Float) {
            _playerState.update { it.copy(playbackRate = rate) }
        }

        override fun onError(errorCode: Int) {
            val message = when (errorCode) {
                2 -> "Invalid video parameter."
                5 -> "HTML5 player error in embedded view."
                100 -> "Video not found or marked private."
                101, 150 -> "The video owner disabled embedded playback for this video."
                else -> "YouTube embedded player error (code $errorCode)."
            }
            _playerState.update { it.copy(isPlaying = false, isBuffering = false, playerErrorMessage = message) }
        }
    }

    init {
        viewModelScope.launch {
            accountRepository.ensureUserProfile(currentUserId, displayName)
        }
        viewModelScope.launch {
            savedVideos.collect { list ->
                if (!hasHydratedQueue && list.isNotEmpty()) {
                    hasHydratedQueue = true
                    val queued = list.filter { it.bucketEnum() == SavedVideoBucket.QUEUE }
                        .map { it.toVideoItem() }
                    if (queued.isNotEmpty() && _upNextQueue.value.isEmpty()) {
                        _upNextQueue.value = queued
                    }
                }
            }
        }
        loadPreset(DiscoveryPreset.TRENDING)
    }

    fun onYouTubeTokenAcquired(token: String) {
        _youtubeAccessToken.value = token
        refreshYouTubeAccount()
        val currentQuery = _searchQuery.value.trim()
        if (currentQuery.isNotBlank()) {
            submitSearch(currentQuery)
        } else {
            loadPreset(_selectedPreset.value ?: DiscoveryPreset.TRENDING)
        }
    }

    fun onYouTubeAuthorizationError(message: String) {
        _youtubeAccountState.value = YouTubeAccountUiState.Error(message)
        _statusMessage.value = message
    }

    fun refreshYouTubeAccount() {
        val token = _youtubeAccessToken.value
        if (token.isNullOrBlank()) {
            _youtubeAccountState.value = YouTubeAccountUiState.NotConnected
            return
        }
        viewModelScope.launch {
            _youtubeAccountState.value = YouTubeAccountUiState.Loading
            val result = youtubeRepository.loadAccountOverview(token)
            result.onSuccess { overview ->
                _youtubeAccountState.value = YouTubeAccountUiState.Connected(overview)
                accountRepository.updateYouTubeConnection(
                    userId = currentUserId,
                    channelTitle = overview.channel?.title,
                    connected = true
                )
            }.onFailure { err ->
                _youtubeAccountState.value = YouTubeAccountUiState.Error(
                    err.localizedMessage ?: "Failed to load YouTube account."
                )
            }
        }
    }

    fun openYouTubePlaylist(playlist: YouTubePlaylistSummary) {
        val token = _youtubeAccessToken.value ?: return
        _selectedDestination.value = AppDestination.DISCOVER
        _selectedPreset.value = null
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = SearchUiState.Loading
            _searchState.value = youtubeRepository.loadPlaylistVideos(
                accessToken = token,
                playlistId = playlist.id,
                playlistTitle = playlist.title
            )
        }
    }

    fun selectDestination(destination: AppDestination) {
        _selectedDestination.value = destination
        if (_activeVideo.value != null && _playerState.value.isExpanded) {
            _playerState.update { it.copy(isExpanded = false) }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun submitSearch(overrideQuery: String? = null) {
        val queryToRun = (overrideQuery ?: _searchQuery.value).trim()
        if (overrideQuery != null) {
            _searchQuery.value = queryToRun
        }
        if (queryToRun.isBlank()) {
            loadPreset(DiscoveryPreset.TRENDING)
            return
        }
        _selectedPreset.value = null
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = SearchUiState.Loading
            _searchState.value = youtubeRepository.search(queryToRun, _youtubeAccessToken.value)
        }
    }

    fun clearSearch() {
        _searchQuery.value = ""
        loadPreset(DiscoveryPreset.TRENDING)
    }

    fun loadPreset(preset: DiscoveryPreset) {
        _selectedPreset.value = preset
        _searchQuery.value = ""
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = SearchUiState.Loading
            _searchState.value = youtubeRepository.loadDiscovery(preset, _youtubeAccessToken.value)
        }
    }

    fun playVideo(video: VideoItem, expandPlayer: Boolean = true) {
        val previousId = _activeVideo.value?.id
        _activeVideo.value = video
        _playerState.update {
            it.copy(
                isExpanded = expandPlayer,
                currentTimeSec = 0.0,
                durationSec = 0.0,
                playerErrorMessage = null
            )
        }
        if (previousId != video.id) {
            _qaState.value = QaUiState()
        }
        playerController.loadVideo(video.id)
        viewModelScope.launch {
            accountRepository.saveVideo(currentUserId, video, SavedVideoBucket.HISTORY)
        }
    }

    fun closePlayer() {
        playerController.pause()
        _activeVideo.value = null
        _playerState.value = PlayerUiState()
    }

    fun toggleExpandedPlayer(expanded: Boolean) {
        _playerState.update { it.copy(isExpanded = expanded) }
    }

    fun togglePlayPause() {
        if (_playerState.value.isPlaying) {
            playerController.pause()
        } else {
            playerController.play()
        }
    }

    fun seekBy(deltaSeconds: Double) = playerController.seekBy(deltaSeconds)

    fun seekTo(seconds: Double) = playerController.seekTo(seconds)

    fun setPlaybackRate(rate: Float) {
        playerController.setPlaybackRate(rate)
        _playerState.update { it.copy(playbackRate = rate) }
    }

    fun toggleCaptions() {
        val next = !_playerState.value.captionsEnabled
        playerController.setCaptions(next)
        _playerState.update { it.copy(captionsEnabled = next) }
    }

    fun addToQueue(video: VideoItem) {
        if (_activeVideo.value == null) {
            playVideo(video, expandPlayer = false)
            _statusMessage.value = "Playing \"${video.title}\""
            return
        }
        if (_activeVideo.value?.id == video.id || _upNextQueue.value.any { it.id == video.id }) {
            _statusMessage.value = "Already in Up Next queue"
            return
        }
        _upNextQueue.update { it + video }
        _statusMessage.value = "Added to Up Next"
        viewModelScope.launch {
            accountRepository.saveVideo(currentUserId, video, SavedVideoBucket.QUEUE)
        }
    }

    fun removeFromQueue(videoId: String) {
        _upNextQueue.update { list -> list.filterNot { it.id == videoId } }
        viewModelScope.launch {
            accountRepository.removeSavedVideo(currentUserId, videoId)
        }
    }

    fun clearQueue() {
        val ids = _upNextQueue.value.map { it.id }
        _upNextQueue.value = emptyList()
        viewModelScope.launch {
            ids.forEach { id -> accountRepository.removeSavedVideo(currentUserId, id) }
        }
    }

    fun playNextInQueue() {
        val currentQueue = _upNextQueue.value
        if (currentQueue.isEmpty()) return
        val next = currentQueue.first()
        _upNextQueue.value = currentQueue.drop(1)
        playVideo(next, expandPlayer = _playerState.value.isExpanded)
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _sleepTimerRemainingSec.value = null
            return
        }
        _sleepTimerRemainingSec.value = minutes * 60
        _statusMessage.value = "Sleep timer set for $minutes min"
        sleepTimerJob = viewModelScope.launch {
            while ((_sleepTimerRemainingSec.value ?: 0) > 0) {
                delay(1_000L)
                val next = (_sleepTimerRemainingSec.value ?: 0) - 1
                _sleepTimerRemainingSec.value = next
                if (next <= 0) {
                    playerController.pause()
                    _sleepTimerRemainingSec.value = null
                    _statusMessage.value = "Sleep timer finished — playback paused"
                    break
                }
            }
        }
    }

    fun updatePipMode(inPip: Boolean) {
        _isInPipMode.value = inPip
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun sendQaPrompt(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank() || _qaState.value.isLoading) return

        val priorHistory = _qaState.value.messages
        val userMsg = AiChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed
        )
        _qaState.update {
            it.copy(
                messages = it.messages + userMsg,
                streamingText = "",
                isLoading = true,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                withTimeout(60_000L) {
                    aiRepository.streamVideoQa(
                        activeVideo = _activeVideo.value,
                        priorHistory = priorHistory,
                        userQuestion = trimmed
                    ).collect { chunk ->
                        accumulated.append(chunk)
                        _qaState.update { it.copy(streamingText = accumulated.toString()) }
                    }
                }
                val finalText = accumulated.toString().trim()
                if (finalText.isNotEmpty()) {
                    val assistantMsg = AiChatMessage(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = finalText
                    )
                    _qaState.update {
                        it.copy(
                            messages = it.messages + assistantMsg,
                            streamingText = "",
                            isLoading = false
                        )
                    }
                } else {
                    _qaState.update {
                        it.copy(
                            isLoading = false,
                            streamingText = "",
                            errorMessage = "Gemini returned an empty response."
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Video Q&A timed out", e)
                _qaState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        errorMessage = "Video Q&A timed out after 60 seconds. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video Q&A failed", e)
                _qaState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Failed to get AI response."
                    )
                }
            }
        }
    }

    fun generateAskMusicPlaylist(moodPrompt: String) {
        val trimmed = moodPrompt.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _askMusicState.value = AskMusicUiState.Loading
            try {
                val playlist = aiRepository.generateMusicPlaylist(trimmed)
                _askMusicState.value = AskMusicUiState.Success(playlist)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Ask Music timed out", e)
                _askMusicState.value = AskMusicUiState.Error("Playlist generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask Music failed", e)
                _askMusicState.value = AskMusicUiState.Error(
                    e.localizedMessage ?: "Failed to generate music playlist."
                )
            }
        }
    }

    fun playOrQueuePlaylistFromYouTube(playlist: AiMusicPlaylist) {
        val token = _youtubeAccessToken.value
        if (token.isNullOrBlank()) {
            _statusMessage.value = "Connect your YouTube account in Discover or Account to queue tracks."
            return
        }
        viewModelScope.launch {
            _askMusicState.value = AskMusicUiState.Success(playlist, isQueueing = true)
            val resolvedVideos = mutableListOf<VideoItem>()
            for (track in playlist.tracks) {
                val found = youtubeRepository.findFirstVideoForQuery(track.searchQuery, token)
                if (found != null) {
                    resolvedVideos += found
                }
            }
            _askMusicState.value = AskMusicUiState.Success(playlist, isQueueing = false)
            if (resolvedVideos.isEmpty()) {
                _statusMessage.value = "Could not find playable YouTube matches for those tracks."
                return@launch
            }
            playVideo(resolvedVideos.first(), expandPlayer = true)
            resolvedVideos.drop(1).forEach { addToQueue(it) }
            _statusMessage.value = "Queued ${resolvedVideos.size} tracks from \"${playlist.playlistTitle}\""
        }
    }

    fun searchAndPlayTrack(query: String) {
        _selectedDestination.value = AppDestination.DISCOVER
        submitSearch(query)
    }
}
