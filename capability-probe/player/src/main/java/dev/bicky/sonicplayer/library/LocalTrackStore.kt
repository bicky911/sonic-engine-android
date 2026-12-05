package dev.bicky.sonicplayer.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64

data class LocalAudioTrack(
    val uri: Uri,
    val title: String
)

class LocalTrackStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return

        val stored = readUris().toMutableList()
        val known = stored.mapTo(mutableSetOf()) { it.toString() }

        uris.forEach { uri ->
            if (known.add(uri.toString())) {
                stored += uri
            }
        }

        preferences.edit()
            .putString(KEY_TRACKS, stored.joinToString("\n") { encode(it) })
            .apply()
    }

    fun load(): List<LocalAudioTrack> = readUris().map { uri ->
        LocalAudioTrack(uri = uri, title = resolveTitle(uri))
    }

    private fun readUris(): List<Uri> {
        val encoded = preferences.getString(KEY_TRACKS, "").orEmpty()
        if (encoded.isBlank()) return emptyList()

        return encoded.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { value ->
                runCatching {
                    val bytes = Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP)
                    Uri.parse(bytes.toString(Charsets.UTF_8))
                }.getOrNull()
            }
            .distinctBy(Uri::toString)
            .toList()
    }

    private fun encode(uri: Uri): String =
        Base64.encodeToString(
            uri.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP
        )

    private fun resolveTitle(uri: Uri): String {
        val displayName = runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
            }
        }.getOrNull()

        val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "Audio file"
        return TrackTitleFormatter.fromDisplayName(displayName ?: fallback)
    }

    companion object {
        private const val PREFERENCES_NAME = "sonic_local_library"
        private const val KEY_TRACKS = "selected_audio_uris"
    }
}

object TrackTitleFormatter {
    fun fromDisplayName(displayName: String): String {
        val fileName = displayName.substringAfterLast('/').trim()
        val withoutExtension = fileName.substringBeforeLast('.', fileName).ifBlank { fileName }
        return withoutExtension.replace('_', ' ').trim().ifBlank { "Audio file" }
    }
}
