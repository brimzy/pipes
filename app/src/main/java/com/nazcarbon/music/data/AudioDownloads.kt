package com.nazcarbon.music.data

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AudioDownload(
    val id: Long,
    val title: String,
    val artist: String,
    val category: String,
    val mimeType: String,
    val sourceTrackId: String = "",
)

data class AudioDownloadStatus(
    val status: Int,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val reason: Int = 0,
) {
    val progress: Float?
        get() = totalBytes.takeIf { it > 0 }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }
}

object AudioDownloads {
    private const val PREF_KEY = "audio_downloads"
    private const val CATEGORIES_PREF_KEY = "audio_download_categories"
    const val DEFAULT_CATEGORY = "Unsorted"
    private val supportedTypes = mapOf(
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "aiff" to "audio/aiff",
        "aif" to "audio/aiff",
        "alac" to "audio/alac",
    )

    fun validateUrl(value: String): Pair<Uri, String> {
        val uri = Uri.parse(value.trim())
        require(uri.scheme.equals("https", ignoreCase = true)) { "Use a secure HTTPS link to an audio file." }
        val parsed = java.net.URI(value.trim())
        require(parsed.host != null && parsed.host.equals(uri.host, ignoreCase = true) &&
            parsed.rawUserInfo == null && parsed.port == -1 && parsed.rawFragment == null && value.length <= 8192) {
            "Download links cannot contain credentials, custom ports, or fragments."
        }
        val host = uri.host?.lowercase().orEmpty()
        require(host.contains('.') && !host.endsWith(".local") && !host.endsWith(".localhost") &&
            host != "localhost" && !host.matches(Regex("[0-9.]+")) && ':' !in host) {
            "Use a public Internet download address."
        }
        require(host.isNotBlank()) { "Enter a valid audio file URL." }
        require(host != "youtube.com" && !host.endsWith(".youtube.com") && host != "youtu.be" && host != "music.youtube.com") {
            "YouTube Music offers compressed streams, not lossless audio downloads. Use a direct file link from a source that permits downloads."
        }
        require(host != "spotify.com" && !host.endsWith(".spotify.com") && host != "spoti.fi") {
            "Spotify links open in Spotify; Pipes can download direct audio files, not Spotify streams."
        }
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val mimeType = supportedTypes[extension]
        require(mimeType != null) { "Use a direct link ending in FLAC, WAV, MP3, M4A, AAC, OGG, OPUS, AIFF, or ALAC." }
        return uri to mimeType
    }

    fun enqueue(
        context: Context,
        manager: DownloadManager,
        url: String,
        title: String,
        artist: String,
        category: String,
        instagramVideo: Boolean = false,
    ): AudioDownload {
        val (uri, mimeType) = if (instagramVideo) {
            Uri.parse(InstagramDownloads.validateMediaUrl(url)) to "video/mp4"
        } else validateUrl(url)
        val cleanTitle = title.trim().ifBlank { uri.lastPathSegment?.substringBeforeLast('.') ?: "Audio download" }
        val cleanArtist = artist.trim().ifBlank { "Unknown artist" }
        val cleanCategory = category.trim().ifBlank { "Unsorted" }
        val extension = if (instagramVideo) "mp4" else uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val fileName = "${UUID.randomUUID()}.$extension"
        val request = DownloadManager.Request(uri)
            .setTitle(cleanTitle.take(200))
            .setDescription("$cleanArtist · $cleanCategory".take(300))
            .setMimeType(mimeType)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MUSIC, fileName)
        val id = manager.enqueue(request)
        return AudioDownload(id, cleanTitle, cleanArtist, cleanCategory, mimeType)
    }

    fun enqueueTrack(
        context: Context, manager: DownloadManager, track: MusicTrack,
        audio: ResolvedAudioDownload, category: String,
    ): AudioDownload {
        audio.validated()
        val cleanCategory = category.trim().ifBlank { DEFAULT_CATEGORY }
        require(cleanCategory.length <= 32) { "Category names can be up to 32 characters." }
        val request = DownloadManager.Request(Uri.parse(audio.url))
            .setTitle(track.title.take(200))
            .setDescription("${track.artist} · $cleanCategory".take(300))
            .setMimeType(audio.mimeType)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MUSIC, "${UUID.randomUUID()}.${audio.extension}")
        return AudioDownload(manager.enqueue(request), track.title, track.artist, cleanCategory, audio.mimeType, track.id)
    }

    fun load(preferences: SharedPreferences): List<AudioDownload> = runCatching {
        val json = JSONArray(preferences.getString(PREF_KEY, "[]"))
        (0 until json.length()).mapNotNull { index ->
            val item = json.optJSONObject(index) ?: return@mapNotNull null
            AudioDownload(
                id = item.getLong("id"),
                title = item.getString("title"),
                artist = item.getString("artist"),
                category = item.optString("category", "Unsorted"),
                mimeType = item.optString("mimeType", "audio/mpeg"),
                sourceTrackId = item.optString("sourceTrackId", ""),
            )
        }
    }.getOrDefault(emptyList())

    fun save(preferences: SharedPreferences, downloads: List<AudioDownload>) {
        val json = JSONArray().apply {
            downloads.forEach { download ->
                put(JSONObject().apply {
                    put("id", download.id)
                    put("title", download.title)
                    put("artist", download.artist)
                    put("category", download.category)
                    put("mimeType", download.mimeType)
                    put("sourceTrackId", download.sourceTrackId)
                })
            }
        }
        preferences.edit().putString(PREF_KEY, json.toString()).apply()
    }

    fun loadCategories(preferences: SharedPreferences, downloads: List<AudioDownload>): List<String> {
        val saved = runCatching {
            val json = JSONArray(preferences.getString(CATEGORIES_PREF_KEY, "[]"))
            (0 until json.length()).mapNotNull { json.optString(it).takeIf { value -> value.isNotBlank() } }
        }.getOrDefault(emptyList())
        return normalizedCategories(listOf(DEFAULT_CATEGORY) + saved + downloads.map { it.category })
    }

    fun addCategory(categories: List<String>, value: String): List<String> {
        val name = value.trim()
        require(name.isNotEmpty()) { "Enter a category name." }
        require(name.length <= 32) { "Category names can be up to 32 characters." }
        require(categories.none { it.equals(name, ignoreCase = true) }) { "That category already exists." }
        return normalizedCategories(categories + name)
    }

    fun removeCategory(categories: List<String>, downloads: List<AudioDownload>, value: String): Pair<List<String>, List<AudioDownload>> {
        require(!value.equals(DEFAULT_CATEGORY, ignoreCase = true)) { "Unsorted is the default category and can't be removed." }
        return normalizedCategories(categories.filterNot { it.equals(value, ignoreCase = true) }) to
            downloads.map { download ->
                if (download.category.equals(value, ignoreCase = true)) download.copy(category = DEFAULT_CATEGORY) else download
            }
    }

    fun saveCategories(preferences: SharedPreferences, categories: List<String>) {
        val json = JSONArray().apply { normalizedCategories(categories).forEach { put(it) } }
        preferences.edit().putString(CATEGORIES_PREF_KEY, json.toString()).apply()
    }

    private fun normalizedCategories(values: List<String>): List<String> {
        val clean = values.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        return listOf(DEFAULT_CATEGORY) + clean.filterNot { it.equals(DEFAULT_CATEGORY, ignoreCase = true) }
    }

    fun downloadedUri(context: Context, manager: DownloadManager, id: Long): Uri? = runCatching {
        val uri = manager.getUriForDownloadedFile(id) ?: return null
        context.contentResolver.openFileDescriptor(uri, "r")?.use { uri }
    }.getOrNull()

    fun resolveForPlayback(context: Context, track: MusicTrack, online: (MusicTrack) -> MusicTrack): MusicTrack {
        val manager = context.getSystemService(DownloadManager::class.java)
        val downloads = load(context.getSharedPreferences("pipes", Context.MODE_PRIVATE))
        return OfflinePlayback.resolve(track, { sourceId ->
            downloads.asSequence().filter { sourceId.isNotBlank() && it.sourceTrackId == sourceId }
                .mapNotNull { downloadedUri(context, manager, it.id)?.toString() }.firstOrNull()
        }) { missing ->
            val copy = com.nazcarbon.music.Waveforms.matchingDownload(context, missing.id, downloads) {
                downloadedUri(context, manager, it)
            }
            if (copy != null) missing.copy(streamUrl = copy, audioQuality = "Offline · identical audio")
            else online(missing)
        }
    }

    fun isQueuedOrDownloaded(context: Context, manager: DownloadManager, download: AudioDownload): Boolean =
        when (status(manager, download.id)?.status) {
            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> true
            DownloadManager.STATUS_SUCCESSFUL -> downloadedUri(context, manager, download.id) != null
            else -> false
        }

    fun status(manager: DownloadManager, id: Long): AudioDownloadStatus? = statuses(manager, listOf(id))[id]

    internal fun statuses(manager: DownloadManager, ids: List<Long>): Map<Long, AudioDownloadStatus?> {
        val results = mutableMapOf<Long, AudioDownloadStatus?>()
        for (batch in ids.chunked(200)) {
            runCatching {
                manager.query(DownloadManager.Query().setFilterById(*batch.toLongArray()))?.use { cursor ->
                    val rows = batch.associateWithTo(mutableMapOf<Long, AudioDownloadStatus?>()) { null }
                    val id = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                    val status = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                    val downloaded = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val total = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val reason = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                    while (cursor.moveToNext()) {
                        rows[cursor.getLong(id)] = AudioDownloadStatus(
                            cursor.getInt(status), cursor.getLong(downloaded), cursor.getLong(total), cursor.getInt(reason),
                        )
                    }
                    results.putAll(rows)
                }
            }
        }
        return results
    }
}
