package com.example

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.account.AccountRepository
import com.example.firebase.configureAppCheck
import com.example.ui.AppDestination
import com.example.ui.StreamScopeViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.requestYouTubeAuthorization
import com.example.ui.auth.signOutWithCleanup
import com.example.ui.components.PlayerHost
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AskAiScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.theme.StreamScopeTheme
import com.google.android.gms.auth.api.identity.Identity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow

private const val TAG = "MainActivity"

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {

    private val pipModeFlow = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            StreamScopeTheme {
                val isInPipMode by pipModeFlow.collectAsStateWithLifecycle()
                AppContent(
                    isInPipMode = isInPipMode,
                    isPipSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                    onEnterPip = { enterPipMode() }
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeFlow.value = isInPictureInPictureMode
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

@Composable
private fun AppContent(
    isInPipMode: Boolean,
    isPipSupported: Boolean,
    onEnterPip: () -> Unit,
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val displayName = user.displayName ?: user.email ?: "StreamScope User"
            val vm: StreamScopeViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        StreamScopeViewModel(
                            accountRepository = AccountRepository(db, auth),
                            currentUserId = user.uid,
                            displayName = displayName
                        )
                    }
                }
            )

            LaunchedEffect(isInPipMode) {
                vm.updatePipMode(isInPipMode)
            }

            AuthenticatedStreamScopeApp(
                viewModel = vm,
                displayName = displayName,
                email = user.email,
                isPipSupported = isPipSupported,
                onEnterPip = onEnterPip
            )
        }
    }
}

@Composable
private fun AuthenticatedStreamScopeApp(
    viewModel: StreamScopeViewModel,
    displayName: String,
    email: String?,
    isPipSupported: Boolean,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val selectedDestination by viewModel.selectedDestination.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedPreset by viewModel.selectedPreset.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val youtubeAccountState by viewModel.youtubeAccountState.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val savedVideos by viewModel.savedVideos.collectAsStateWithLifecycle()
    val activeVideo by viewModel.activeVideo.collectAsStateWithLifecycle()
    val upNextQueue by viewModel.upNextQueue.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val sleepTimerRemainingSec by viewModel.sleepTimerRemainingSec.collectAsStateWithLifecycle()
    val isInPipMode by viewModel.isInPipMode.collectAsStateWithLifecycle()
    val qaState by viewModel.qaState.collectAsStateWithLifecycle()
    val askMusicState by viewModel.askMusicState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var hasTriedSilentYouTubeAuth by remember { mutableStateOf(false) }

    val authConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val act = activity ?: return@rememberLauncherForActivityResult
        try {
            val result = Identity.getAuthorizationClient(act)
                .getAuthorizationResultFromIntent(activityResult.data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                viewModel.onYouTubeTokenAcquired(token)
            } else {
                viewModel.onYouTubeAuthorizationError("YouTube authorization cancelled.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "YouTube consent resolution failed", e)
            viewModel.onYouTubeAuthorizationError(e.localizedMessage ?: "YouTube authorization failed.")
        }
    }

    val connectYouTubeAccount: () -> Unit = {
        val act = activity
        if (act != null) {
            requestYouTubeAuthorization(
                activity = act,
                onAccessToken = { token -> viewModel.onYouTubeTokenAcquired(token) },
                onNeedConsent = { authResult ->
                    val pendingIntent = authResult.pendingIntent
                    if (pendingIntent != null) {
                        authConsentLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    } else {
                        viewModel.onYouTubeAuthorizationError("Missing consent intent from Play Services.")
                    }
                },
                onError = { msg -> viewModel.onYouTubeAuthorizationError(msg) }
            )
        }
    }

    // Attempt silent YouTube token fetch once for already-authorized accounts
    LaunchedEffect(Unit) {
        if (!hasTriedSilentYouTubeAuth && activity != null) {
            hasTriedSilentYouTubeAuth = true
            requestYouTubeAuthorization(
                activity = activity,
                onAccessToken = { token -> viewModel.onYouTubeTokenAcquired(token) },
                onNeedConsent = { /* Wait for explicit user tap on Connect YouTube Account */ },
                onError = { /* Keep NotConnected state quietly until user taps Connect */ }
            )
        }
    }

    LaunchedEffect(statusMessage) {
        val message = statusMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearStatusMessage()
        }
    }

    BackHandler(enabled = activeVideo != null && playerState.isExpanded && !isInPipMode) {
        viewModel.toggleExpandedPlayer(false)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !isInPipMode && !(activeVideo != null && playerState.isExpanded)) {
                    StreamScopeBottomBar(
                        selected = selectedDestination,
                        queueCount = upNextQueue.size,
                        onSelect = viewModel::selectDestination
                    )
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!isInPipMode) Modifier.statusBarsPadding() else Modifier)
                ) {
                    if (useRail && !isInPipMode && !(activeVideo != null && playerState.isExpanded)) {
                        StreamScopeNavRail(
                            selected = selectedDestination,
                            queueCount = upNextQueue.size,
                            onSelect = viewModel::selectDestination
                        )
                    }

                    val miniPlayerExtra = if (activeVideo != null && !playerState.isExpanded) 74.dp else 0.dp
                    val contentBottomPadding = PaddingValues(
                        bottom = miniPlayerExtra + if (useRail) 16.dp else 0.dp
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedDestination) {
                            AppDestination.DISCOVER -> DiscoverScreen(
                                searchQuery = searchQuery,
                                selectedPreset = selectedPreset,
                                searchState = searchState,
                                activeVideoId = activeVideo?.id,
                                onQueryChange = viewModel::onSearchQueryChanged,
                                onSubmitSearch = { viewModel.submitSearch() },
                                onClearSearch = viewModel::clearSearch,
                                onSelectPreset = viewModel::loadPreset,
                                onPlayVideo = { viewModel.playVideo(it, expandPlayer = true) },
                                onAddToQueue = viewModel::addToQueue,
                                onConnectYouTube = connectYouTubeAccount,
                                bottomContentPadding = contentBottomPadding
                            )

                            AppDestination.QUEUE -> QueueScreen(
                                activeVideo = activeVideo,
                                upNextQueue = upNextQueue,
                                sleepTimerRemainingSec = sleepTimerRemainingSec,
                                onPlayVideo = { viewModel.playVideo(it, expandPlayer = true) },
                                onPlayNext = viewModel::playNextInQueue,
                                onRemoveFromQueue = viewModel::removeFromQueue,
                                onClearQueue = viewModel::clearQueue,
                                onCancelSleepTimer = { viewModel.setSleepTimerMinutes(null) },
                                bottomContentPadding = contentBottomPadding
                            )

                            AppDestination.ASK_AI -> AskAiScreen(
                                activeVideo = activeVideo,
                                qaState = qaState,
                                askMusicState = askMusicState,
                                onSendQaPrompt = viewModel::sendQaPrompt,
                                onGenerateMusicPlaylist = viewModel::generateAskMusicPlaylist,
                                onPlayPlaylistFromYouTube = viewModel::playOrQueuePlaylistFromYouTube,
                                onSearchTrackQuery = viewModel::searchAndPlayTrack,
                                bottomContentPadding = contentBottomPadding
                            )

                            AppDestination.ACCOUNT -> AccountScreen(
                                displayName = displayName,
                                email = email,
                                userProfile = userProfile,
                                youtubeAccountState = youtubeAccountState,
                                savedVideos = savedVideos,
                                onConnectYouTube = connectYouTubeAccount,
                                onRefreshYouTube = viewModel::refreshYouTubeAccount,
                                onOpenPlaylist = viewModel::openYouTubePlaylist,
                                onSearchChannel = viewModel::searchAndPlayTrack,
                                onPlayVideo = { viewModel.playVideo(it, expandPlayer = true) },
                                onSignOut = {
                                    viewModel.closePlayer()
                                    signOutWithCleanup(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                },
                                bottomContentPadding = contentBottomPadding
                            )
                        }
                    }
                }

                val currentVideo = activeVideo
                if (currentVideo != null) {
                    val overlayModifier = if (playerState.isExpanded || isInPipMode) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .then(
                                if (useRail) {
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                } else {
                                    Modifier
                                }
                            )
                    }

                    PlayerHost(
                        activeVideo = currentVideo,
                        playerState = playerState,
                        controller = viewModel.playerController,
                        callbacks = viewModel.playerCallbacks,
                        hasNextInQueue = upNextQueue.isNotEmpty(),
                        sleepTimerRemainingSec = sleepTimerRemainingSec,
                        isInPipMode = isInPipMode,
                        isPipSupported = isPipSupported,
                        onToggleExpand = viewModel::toggleExpandedPlayer,
                        onClose = viewModel::closePlayer,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSeekBy = viewModel::seekBy,
                        onSeekTo = viewModel::seekTo,
                        onSetSpeed = viewModel::setPlaybackRate,
                        onToggleCaptions = viewModel::toggleCaptions,
                        onNextInQueue = viewModel::playNextInQueue,
                        onSetSleepTimer = viewModel::setSleepTimerMinutes,
                        onEnterPip = onEnterPip,
                        onAskAiAboutVideo = {
                            viewModel.toggleExpandedPlayer(false)
                            viewModel.selectDestination(AppDestination.ASK_AI)
                        },
                        onAddToQueue = viewModel::addToQueue,
                        modifier = overlayModifier
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamScopeBottomBar(
    selected: AppDestination,
    queueCount: Int,
    onSelect: (AppDestination) -> Unit
) {
    NavigationBar(
        windowInsets = WindowInsets.navigationBars
    ) {
        NavigationBarItem(
            selected = selected == AppDestination.DISCOVER,
            onClick = { onSelect(AppDestination.DISCOVER) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.DISCOVER) Icons.Rounded.Explore else Icons.Outlined.Explore,
                    contentDescription = stringResource(R.string.nav_discover)
                )
            },
            label = { Text(stringResource(R.string.nav_discover)) },
            modifier = Modifier.testTag("nav_discover")
        )
        NavigationBarItem(
            selected = selected == AppDestination.QUEUE,
            onClick = { onSelect(AppDestination.QUEUE) },
            icon = {
                BadgedBox(
                    badge = {
                        if (queueCount > 0) {
                            Badge { Text(queueCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (selected == AppDestination.QUEUE) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = stringResource(R.string.nav_queue)
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_queue)) },
            modifier = Modifier.testTag("nav_queue")
        )
        NavigationBarItem(
            selected = selected == AppDestination.ASK_AI,
            onClick = { onSelect(AppDestination.ASK_AI) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.ASK_AI) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome,
                    contentDescription = stringResource(R.string.nav_ask_ai)
                )
            },
            label = { Text(stringResource(R.string.nav_ask_ai)) },
            modifier = Modifier.testTag("nav_ask_ai")
        )
        NavigationBarItem(
            selected = selected == AppDestination.ACCOUNT,
            onClick = { onSelect(AppDestination.ACCOUNT) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.ACCOUNT) Icons.Rounded.AccountCircle else Icons.Outlined.AccountCircle,
                    contentDescription = stringResource(R.string.nav_account)
                )
            },
            label = { Text(stringResource(R.string.nav_account)) },
            modifier = Modifier.testTag("nav_account")
        )
    }
}

@Composable
private fun StreamScopeNavRail(
    selected: AppDestination,
    queueCount: Int,
    onSelect: (AppDestination) -> Unit
) {
    NavigationRail(
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        NavigationRailItem(
            selected = selected == AppDestination.DISCOVER,
            onClick = { onSelect(AppDestination.DISCOVER) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.DISCOVER) Icons.Rounded.Explore else Icons.Outlined.Explore,
                    contentDescription = stringResource(R.string.nav_discover)
                )
            },
            label = { Text(stringResource(R.string.nav_discover)) },
            modifier = Modifier.testTag("rail_discover")
        )
        NavigationRailItem(
            selected = selected == AppDestination.QUEUE,
            onClick = { onSelect(AppDestination.QUEUE) },
            icon = {
                BadgedBox(
                    badge = {
                        if (queueCount > 0) {
                            Badge { Text(queueCount.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (selected == AppDestination.QUEUE) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = stringResource(R.string.nav_queue)
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_queue)) },
            modifier = Modifier.testTag("rail_queue")
        )
        NavigationRailItem(
            selected = selected == AppDestination.ASK_AI,
            onClick = { onSelect(AppDestination.ASK_AI) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.ASK_AI) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome,
                    contentDescription = stringResource(R.string.nav_ask_ai)
                )
            },
            label = { Text(stringResource(R.string.nav_ask_ai)) },
            modifier = Modifier.testTag("rail_ask_ai")
        )
        NavigationRailItem(
            selected = selected == AppDestination.ACCOUNT,
            onClick = { onSelect(AppDestination.ACCOUNT) },
            icon = {
                Icon(
                    imageVector = if (selected == AppDestination.ACCOUNT) Icons.Rounded.AccountCircle else Icons.Outlined.AccountCircle,
                    contentDescription = stringResource(R.string.nav_account)
                )
            },
            label = { Text(stringResource(R.string.nav_account)) },
            modifier = Modifier.testTag("rail_account")
        )
    }
}
