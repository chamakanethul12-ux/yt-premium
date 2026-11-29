package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.youtube.VideoItem
import com.example.ui.PlayerUiState
import com.example.ui.player.YouTubeIFramePlayer
import com.example.ui.player.YouTubePlayerCallbacks
import com.example.ui.player.YouTubePlayerController

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerHost(
    activeVideo: VideoItem,
    playerState: PlayerUiState,
    controller: YouTubePlayerController,
    callbacks: YouTubePlayerCallbacks,
    hasNextInQueue: Boolean,
    sleepTimerRemainingSec: Int?,
    isInPipMode: Boolean,
    isPipSupported: Boolean,
    onToggleExpand: (Boolean) -> Unit,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Double) -> Unit,
    onSeekTo: (Double) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleCaptions: () -> Unit,
    onNextInQueue: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onEnterPip: () -> Unit,
    onAskAiAboutVideo: () -> Unit,
    onAddToQueue: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val playerViewport = remember(controller, callbacks) {
        movableContentOf<String, Modifier> { videoId, viewportModifier ->
            YouTubeIFramePlayer(
                videoId = videoId,
                controller = controller,
                callbacks = callbacks,
                modifier = viewportModifier
            )
        }
    }

    if (isInPipMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            playerViewport(
                activeVideo.id,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
        }
        return
    }

    if (playerState.isExpanded) {
        ExpandedPlayerScreen(
            activeVideo = activeVideo,
            playerState = playerState,
            hasNextInQueue = hasNextInQueue,
            sleepTimerRemainingSec = sleepTimerRemainingSec,
            isPipSupported = isPipSupported,
            playerContent = { viewportModifier -> playerViewport(activeVideo.id, viewportModifier) },
            onCollapse = { onToggleExpand(false) },
            onClose = onClose,
            onTogglePlayPause = onTogglePlayPause,
            onSeekBy = onSeekBy,
            onSeekTo = onSeekTo,
            onSetSpeed = onSetSpeed,
            onToggleCaptions = onToggleCaptions,
            onNextInQueue = onNextInQueue,
            onSetSleepTimer = onSetSleepTimer,
            onEnterPip = onEnterPip,
            onAskAiAboutVideo = onAskAiAboutVideo,
            onAddToQueue = { onAddToQueue(activeVideo) },
            modifier = modifier
        )
    } else {
        MiniPlayerBar(
            activeVideo = activeVideo,
            playerState = playerState,
            playerContent = { viewportModifier -> playerViewport(activeVideo.id, viewportModifier) },
            onExpand = { onToggleExpand(true) },
            onTogglePlayPause = onTogglePlayPause,
            onClose = onClose,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedPlayerScreen(
    activeVideo: VideoItem,
    playerState: PlayerUiState,
    hasNextInQueue: Boolean,
    sleepTimerRemainingSec: Int?,
    isPipSupported: Boolean,
    playerContent: @Composable (Modifier) -> Unit,
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Double) -> Unit,
    onSeekTo: (Double) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleCaptions: () -> Unit,
    onNextInQueue: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onEnterPip: () -> Unit,
    onAskAiAboutVideo: () -> Unit,
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var sleepMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("collapse_player_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_collapse_player)
                    )
                }

                Text(
                    text = activeVideo.channelTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isPipSupported) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.cd_pip)
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_player_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_player)
                        )
                    }
                }
            }

            // 16:9 Official YouTube IFrame Player
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                playerContent(Modifier.fillMaxSize())
            }

            // Progress Slider & Transport Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                val duration = playerState.durationSec.coerceAtLeast(1.0)
                val current = playerState.currentTimeSec.coerceIn(0.0, duration)

                Slider(
                    value = current.toFloat(),
                    onValueChange = { onSeekTo(it.toDouble()) },
                    valueRange = 0f..duration.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_seek_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatSeconds(current),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (playerState.durationSec > 0) formatSeconds(playerState.durationSec) else activeVideo.durationFormatted,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (playerState.playerErrorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = playerState.playerErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Transport buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSeekBy(-10.0) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("rewind_10_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = stringResource(R.string.cd_rewind_10),
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (playerState.isPlaying) R.string.cd_pause_video else R.string.cd_play_video
                            ),
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = { onSeekBy(10.0) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("forward_10_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = stringResource(R.string.cd_forward_10),
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = onNextInQueue,
                        enabled = hasNextInQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("next_queue_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next_video),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Utility Chips Row: Speed, Sleep Timer, Captions, Queue, Ask AI
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box {
                        AssistChip(
                            onClick = { speedMenuExpanded = true },
                            label = { Text("${playerState.playbackRate}x") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speed_button")
                        )
                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false }
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { rate ->
                                DropdownMenuItem(
                                    text = { Text("${rate}x") },
                                    onClick = {
                                        onSetSpeed(rate)
                                        speedMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        val timerLabel = if (sleepTimerRemainingSec != null) {
                            "${sleepTimerRemainingSec / 60}m timer"
                        } else {
                            "Sleep timer"
                        }
                        AssistChip(
                            onClick = { sleepMenuExpanded = true },
                            label = { Text(timerLabel) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Bedtime, contentDescription = stringResource(R.string.cd_sleep_timer), modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sleep_timer_button")
                        )
                        DropdownMenu(
                            expanded = sleepMenuExpanded,
                            onDismissRequest = { sleepMenuExpanded = false }
                        ) {
                            listOf(null to "Off", 5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (mins, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        onSetSleepTimer(mins)
                                        sleepMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    AssistChip(
                        onClick = onToggleCaptions,
                        label = { Text(if (playerState.captionsEnabled) "CC On" else "CC") },
                        leadingIcon = {
                            Icon(Icons.Rounded.ClosedCaption, contentDescription = stringResource(R.string.cd_captions), modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("captions_button")
                    )

                    AssistChip(
                        onClick = onAddToQueue,
                        label = { Text("Queue") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                FilledTonalButton(
                    onClick = onAskAiAboutVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("ask_ai_about_video_button")
                ) {
                    Icon(imageVector = Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ask Gemini AI about this video")
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = activeVideo.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = listOfNotNull(
                        activeVideo.channelTitle.takeIf { it.isNotBlank() },
                        activeVideo.viewCountFormatted.takeIf { it.isNotBlank() },
                        activeVideo.publishedAt.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (activeVideo.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = activeVideo.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.official_player_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    activeVideo: VideoItem,
    playerState: PlayerUiState,
    playerContent: @Composable (Modifier) -> Unit,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
            .testTag("mini_player_bar"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp
    ) {
        Column {
            val progress = if (playerState.durationSec > 0) {
                (playerState.currentTimeSec / playerState.durationSec).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                ) {
                    playerContent(Modifier.fillMaxSize())
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeVideo.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeVideo.channelTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mini_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playerState.isPlaying) R.string.cd_pause_video else R.string.cd_play_video
                        )
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mini_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_player)
                    )
                }
            }
        }
    }
}

private fun formatSeconds(seconds: Double): String {
    val total = seconds.toInt().coerceAtLeast(0)
    val hrs = total / 3600
    val mins = (total % 3600) / 60
    val secs = total % 60
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}
