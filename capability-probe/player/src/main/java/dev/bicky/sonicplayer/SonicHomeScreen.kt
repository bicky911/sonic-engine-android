package dev.bicky.sonicplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsSnapshot
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsStore
import dev.bicky.sonicplayer.library.LocalAudioTrack
import kotlinx.coroutines.delay

private val PageBackground = Color(0xFF0B1015)
private val PanelBackground = Color(0xFF151E25)
private val RaisedPanel = Color(0xFF1B2831)
private val AccentMint = Color(0xFF8CE2C8)
private val MainText = Color(0xFFF0F5F4)
private val MutedText = Color(0xFF9BAEAA)
private val WarningText = Color(0xFFFFC38D)

@Composable
fun SonicPlayerTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = AccentMint,
        onPrimary = Color(0xFF09251E),
        secondary = Color(0xFFB4C8FF),
        background = PageBackground,
        onBackground = MainText,
        surface = PanelBackground,
        onSurface = MainText,
        surfaceVariant = RaisedPanel,
        onSurfaceVariant = MutedText,
        error = Color(0xFFFFB4AB)
    )

    MaterialTheme(colorScheme = colors, content = content)
}

private const val MAX_TEST_VOLUME = 0.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SonicHomeScreen(
    tracks: List<LocalAudioTrack>,
    controller: MediaController?,
    screenMessage: String?,
    onAddMusic: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onTogglePlayback: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onCopyDiagnostics: () -> Unit
) {
    var currentTitle by remember(controller) {
        mutableStateOf(controller?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty())
    }
    var currentMediaId by remember(controller) {
        mutableStateOf(controller?.currentMediaItem?.mediaId)
    }
    var isPlaying by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var positionMs by remember(controller) { mutableLongStateOf(0L) }
    var durationMs by remember(controller) { mutableLongStateOf(0L) }
    var isSeeking by remember(controller) { mutableStateOf(false) }
    var seekPosition by remember(controller) { mutableFloatStateOf(0f) }
    var playbackError by remember(controller) { mutableStateOf<String?>(null) }
    var volume by remember(controller) {
        mutableFloatStateOf(controller?.volume ?: 0.08f)
    }
    var diagnostics by remember { mutableStateOf(AudioDiagnosticsStore.snapshot) }

    LaunchedEffect(Unit) {
        while (true) {
            diagnostics = AudioDiagnosticsStore.snapshot
            delay(1_000L)
        }
    }

    val refreshPlaybackState = {
        currentTitle = controller?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        currentMediaId = controller?.currentMediaItem?.mediaId
        isPlaying = controller?.isPlaying == true
        durationMs = controller?.duration?.takeIf { it > 0L } ?: 0L
        val observedVolume = controller?.volume ?: volume
        volume = observedVolume.coerceIn(0f, MAX_TEST_VOLUME)
        if (controller != null && controller.volume != volume) {
            controller.volume = volume
        }
        AudioDiagnosticsStore.recordPlayerVolume(volume)
        val playerState = when (controller?.playbackState) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "UNKNOWN"
        }
        AudioDiagnosticsStore.recordPlaybackStatus(
            state = playerState,
            playWhenReady = controller?.playWhenReady == true,
            isPlaying = isPlaying,
            error = playbackError
        )
        if (!isSeeking) {
            positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        }
    }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                playbackError = null
                refreshPlaybackState()
            }

            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                refreshPlaybackState()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                refreshPlaybackState()
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.localizedMessage ?: "This file could not be played."
                refreshPlaybackState()
            }
        }

        controller?.addListener(listener)
        refreshPlaybackState()
        onDispose { controller?.removeListener(listener) }
    }

    LaunchedEffect(controller, isSeeking) {
        while (controller != null) {
            refreshPlaybackState()
            delay(500L)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        androidx.compose.material3.Scaffold(
            containerColor = PageBackground,
            topBar = {
                TopAppBar(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "sonic",
                                color = MainText,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.8).sp
                            )
                            Text(
                                text = "LOCAL MUSIC PLAYER",
                                color = MutedText,
                                fontSize = 9.sp,
                                letterSpacing = 1.8.sp
                            )
                        }
                    },
                    actions = {
                        Text(
                            text = "OFFLINE",
                            color = AccentMint,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(end = 18.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground)
                )
            },
            bottomBar = {
                NowPlayingBar(
                    title = currentTitle.ifBlank { "Nothing playing" },
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    isSeeking = isSeeking,
                    seekPosition = seekPosition,
                    onSeekChanged = {
                        isSeeking = true
                        seekPosition = it
                    },
                    onSeekFinished = {
                        controller?.seekTo(seekPosition.toLong())
                        positionMs = seekPosition.toLong()
                        isSeeking = false
                    },
                    onTogglePlayback = onTogglePlayback,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    volume = volume,
                    onVolumeChanged = { next ->
                        val limited = next.coerceIn(0f, MAX_TEST_VOLUME)
                        volume = limited
                        controller?.volume = limited
                        AudioDiagnosticsStore.recordPlayerVolume(limited)
                    },
                    enabled = controller != null
                )
            }
        ) { contentPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "YOUR LIBRARY",
                                color = AccentMint,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.8.sp
                            )
                            Text(
                                text = if (tracks.isEmpty()) "Start with your music" else "${tracks.size} audio file(s)",
                                color = MainText,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = onAddMusic,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentMint,
                                contentColor = Color(0xFF09251E)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text("+  Add music", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (!screenMessage.isNullOrBlank()) {
                    item {
                        MessageCard(message = screenMessage, warning = false)
                    }
                }

                if (!playbackError.isNullOrBlank()) {
                    item {
                        MessageCard(message = playbackError.orEmpty(), warning = true)
                    }
                }

                if (tracks.isEmpty()) {
                    item {
                        EmptyLibraryCard(onAddMusic = onAddMusic)
                    }
                } else {
                    item {
                        Text(
                            text = "TRACKS",
                            color = MutedText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    itemsIndexed(tracks, key = { _, track -> track.uri.toString() }) { index, track ->
                        TrackRow(
                            track = track,
                            index = index,
                            selected = currentMediaId == track.uri.toString(),
                            isPlaying = isPlaying && currentMediaId == track.uri.toString(),
                            onClick = { onPlayTrack(index) }
                        )
                    }
                }

                item {
                    OutputPathCard()
                }

                item {
                    AudioDiagnosticsCard(
                        snapshot = diagnostics,
                        onCopyDiagnostics = onCopyDiagnostics
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(onAddMusic: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(RaisedPanel),
                contentAlignment = Alignment.Center
            ) {
                Text("♫", color = AccentMint, fontSize = 30.sp)
            }
            Text(
                text = "Your music, your device.",
                color = MainText,
                fontSize = 21.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Choose audio files stored on your phone or in a location you can access. Sonic keeps your library local.",
                color = MutedText,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
            Button(
                onClick = onAddMusic,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentMint,
                    contentColor = Color(0xFF09251E)
                )
            ) {
                Text("Choose audio files")
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: LocalAudioTrack,
    index: Int,
    selected: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Color(0xFF1B302E) else PanelBackground
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (selected) Color(0xFF244B43) else RaisedPanel),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isPlaying) "♫" else "%02d".format(index + 1),
                    color = if (selected) AccentMint else MutedText,
                    fontSize = if (isPlaying) 20.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = track.title,
                    color = MainText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (selected && isPlaying) "PLAYING" else "LOCAL FILE",
                    color = if (selected) AccentMint else MutedText,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp
                )
            }
            Text("›", color = MutedText, fontSize = 25.sp)
        }
    }
}

@Composable
private fun AudioDiagnosticsCard(
    snapshot: AudioDiagnosticsSnapshot,
    onCopyDiagnostics: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBackground)
    ) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                text = "HARDWARE TEST REPORT",
                color = AccentMint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            DiagnosticRow("USB target", snapshot.preferredUsbDevice)
            DiagnosticRow("Decoded PCM", snapshot.sourcePcmFormat)
            DiagnosticRow("Output config", snapshot.configuredOutput)
            DiagnosticRow("AudioOutput", snapshot.runtimeOutput)
            DiagnosticRow("Mixer", snapshot.mixerPreference)
            DiagnosticRow("Active route", snapshot.activeRoute)
            Button(
                onClick = onCopyDiagnostics,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentMint,
                    contentColor = Color(0xFF09251E)
                ),
                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 9.dp)
            ) {
                Text("Copy diagnostic report", fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = "Bit-perfect is not verified. The report separates Android API observations from the actual USB/DAC signal path.",
                color = MutedText,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = MutedText,
            fontSize = 11.sp,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = value,
            color = MainText,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun OutputPathCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBackground)
    ) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "AUDIO OUTPUT",
                color = AccentMint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                text = "Android manages your selected output",
                color = MainText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "USB sinks are selected as the preferred Android AudioTrack route when detected. Playback still uses Android AudioTrack/HAL; direct UAC transport and end-to-end bit-perfect verification are not implemented.",
                color = MutedText,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun MessageCard(message: String, warning: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (warning) Color(0xFF38271D) else RaisedPanel
        )
    ) {
        Text(
            text = message,
            color = if (warning) WarningText else MutedText,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(13.dp)
        )
    }
}

@Composable
private fun NowPlayingBar(
    title: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isSeeking: Boolean,
    seekPosition: Float,
    onSeekChanged: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onTogglePlayback: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    volume: Float,
    onVolumeChanged: (Float) -> Unit,
    enabled: Boolean
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = RaisedPanel)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NOW PLAYING",
                        color = AccentMint,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = title,
                        color = MainText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextControl("⏮", enabled, onPrevious)
                TextControl(if (isPlaying) "Ⅱ" else "▶", enabled, onTogglePlayback, emphasized = true)
                TextControl("⏭", enabled, onNext)
            }

            val sliderMax = durationMs.toFloat().coerceAtLeast(1f)
            val sliderValue = if (isSeeking) seekPosition else positionMs.toFloat()
            Slider(
                value = sliderValue.coerceIn(0f, sliderMax),
                onValueChange = onSeekChanged,
                onValueChangeFinished = onSeekFinished,
                valueRange = 0f..sliderMax,
                enabled = enabled && durationMs > 0L
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    PlaybackTextFormatter.formatTime(if (isSeeking) seekPosition.toLong() else positionMs),
                    color = MutedText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.weight(1f))
                Text(PlaybackTextFormatter.formatTime(durationMs), color = MutedText, fontSize = 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "APP VOLUME",
                    color = MutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(78.dp)
                )
                Slider(
                    value = volume.coerceIn(0f, MAX_TEST_VOLUME),
                    onValueChange = onVolumeChanged,
                    valueRange = 0f..MAX_TEST_VOLUME,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${(volume * 100f).toInt()}%",
                    color = MainText,
                    fontSize = 11.sp,
                    modifier = Modifier.width(38.dp),
                    textAlign = TextAlign.End
                )
            }
            Text(
                "Temporary test-build limit: 50% app gain. Start low.",
                color = MutedText,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun TextControl(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    emphasized: Boolean = false
) {
    Box(
        modifier = Modifier
            .padding(start = 5.dp)
            .size(if (emphasized) 38.dp else 32.dp)
            .clip(CircleShape)
            .background(if (emphasized) AccentMint else PanelBackground)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (emphasized) Color(0xFF09251E) else MainText,
            fontSize = if (emphasized) 16.sp else 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
