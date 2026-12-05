package dev.bicky.sonicplayer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.bicky.sonicplayer.library.LocalAudioTrack
import dev.bicky.sonicplayer.library.LocalTrackStore
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsFormatter
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsStore
import dev.bicky.sonicplayer.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor

class MainActivity : ComponentActivity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { command -> mainHandler.post(command) }

    private val trackStore by lazy(LazyThreadSafetyMode.NONE) { LocalTrackStore(this) }
    private val tracksState = mutableStateOf<List<LocalAudioTrack>>(emptyList())
    private val controllerState = mutableStateOf<MediaController?>(null)
    private val screenMessageState = mutableStateOf<String?>(null)

    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val audioFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selectedUris ->
            if (selectedUris.isNullOrEmpty()) return@registerForActivityResult

            selectedUris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }

            trackStore.add(selectedUris)
            tracksState.value = trackStore.load()
            screenMessageState.value =
                "Added ${selectedUris.size} file(s). Your selections stay in this device's library."
        }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        tracksState.value = trackStore.load()

        setContent {
            SonicPlayerTheme {
                SonicHomeScreen(
                    tracks = tracksState.value,
                    controller = controllerState.value,
                    screenMessage = screenMessageState.value,
                    onAddMusic = ::chooseAudioFiles,
                    onPlayTrack = ::playTrack,
                    onTogglePlayback = ::togglePlayback,
                    onPrevious = ::playPrevious,
                    onNext = ::playNext,
                    onCopyDiagnostics = ::copyAudioDiagnostics
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        connectPlaybackController()
    }

    override fun onStop() {
        val future = controllerFuture
        controllerFuture = null
        controllerState.value = null
        if (future != null) {
            MediaController.releaseFuture(future)
        }
        super.onStop()
    }

    private fun connectPlaybackController() {
        if (controllerFuture != null) return

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future

        future.addListener({
            if (controllerFuture !== future || isFinishing || isDestroyed) return@addListener

            val controller = runCatching { future.get() }.getOrNull()
            controllerState.value = controller
            screenMessageState.value = if (controller == null) {
                "The playback service could not connect. Reopen the app and try again."
            } else {
                null
            }
        }, mainExecutor)
    }

    private fun copyAudioDiagnostics() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(
                "Sonic audio diagnostics",
                AudioDiagnosticsFormatter.format(AudioDiagnosticsStore.snapshot)
            )
        )
        screenMessageState.value = "Audio diagnostics copied to clipboard."
    }

    private fun chooseAudioFiles() {
        audioFilePicker.launch(arrayOf("audio/*"))
    }

    private fun playTrack(index: Int) {
        val currentTracks = tracksState.value
        if (index !in currentTracks.indices) return

        val controller = controllerState.value
        if (controller == null) {
            screenMessageState.value = "The playback service is still connecting. Try the track again in a moment."
            return
        }

        val queue = currentTracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.uri.toString())
                .setUri(track.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .build()
                )
                .build()
        }

        runCatching {
            controller.setMediaItems(queue, index, 0L)
            controller.prepare()
            controller.play()
            screenMessageState.value = null
        }.onFailure { error ->
            screenMessageState.value = error.localizedMessage ?: "Could not start playback."
        }
    }

    private fun togglePlayback() {
        val controller = controllerState.value
        if (controller == null) {
            screenMessageState.value = "The playback service is not connected yet."
            return
        }

        if (controller.mediaItemCount == 0) {
            if (tracksState.value.isNotEmpty()) playTrack(0)
        } else if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
        }
    }

    private fun playPrevious() {
        val controller = controllerState.value ?: return
        if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else if (controller.mediaItemCount > 0) {
            controller.seekTo(0L)
        }
    }

    private fun playNext() {
        val controller = controllerState.value ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        }
    }
}
