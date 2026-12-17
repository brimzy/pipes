package com.nazcarbon.music.data

import java.net.URI
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal object PlaylistFiles {
    const val MIME_TYPE = "application/json"
    const val MAX_BYTES = 16 * 1024 * 1024
    private const val FORMAT = "pipes-playlists"
    private const val VERSION = 1
    private const val MISSING_AUDIO = "pipes-local:"
    private val spotifyPlaylistId = Regex("[A-Za-z0-9]{22}")
    private val spotifyTrackId = Regex("spotify:([A-Za-z0-9]+):[0-9]+(?::[0-9]+)?")
    private val localTrackId = Regex("pipes-local:[0-9a-f-]{36}")
    private val imageHosts = setOf("i.ytimg.com", "img.youtube.com", "i.scdn.co", "lh3.googleusercontent.com", "yt3.ggpht.com")

    fun encode(playlists: List<MusicPlaylist>, backup: Boolean): String {
        val portable = playlists.map { playlist ->
            playlist.copy(
                tracks = playlist.tracks.mapIndexed { index, track ->
                    if (OfflinePlayback.isLocal(track) || track.id.startsWith("download:") || needsAudio(track)) {
                        val id = track.id.takeIf { it.startsWith(MISSING_AUDIO) } ?: run {
                            val key = "${playlist.name}\n${track.title}\n${track.artist}\n${track.durationSeconds}\n$index"
                            "$MISSING_AUDIO${UUID.nameUUIDFromBytes(key.toByteArray())}"
                        }
                        track.copy(id = id, pageUrl = id, thumbnailUrl = "", streamUrl = "")
                    } else track
                },
                artworkUri = "",
                spotifyPlaylistId = if (backup) playlist.spotifyPlaylistId else "",
                spotifyTrackIds = if (backup) playlist.spotifyTrackIds else emptyList(),
                lastSpotifySync = if (backup) playlist.lastSpotifySync else 0,
            )
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("playlists", JSONArray(PlaylistStore.encode(portable)))
            .toString()
    }

    fun decode(json: String): List<MusicPlaylist> {
        val file = JSONObject(json)
        require(file.getString("format") == FORMAT) { "Choose a Pipes playlist JSON file." }
        require(file.getInt("version") == VERSION) { "This playlist file needs a newer version of Pipes." }
        val entries = file.getJSONArray("playlists")
        val decoded = PlaylistStore.decode(entries.toString())
        require(decoded.size == entries.length()) { "The playlist file contains an invalid collection." }
        return decoded.mapIndexed { index, collection ->
            require(collection.tracks.size == entries.getJSONObject(index).getJSONArray("tracks").length()) {
                "The playlist file contains an invalid song."
            }
            require(collection.tracks.map { it.id }.toSet().size == collection.tracks.size) {
                "The playlist file contains duplicate song IDs."
            }
            val tracks = collection.tracks.map(::validateTrack)
            val source = collection.spotifyPlaylistId.takeIf(spotifyPlaylistId::matches).orEmpty()
            val owned = if (source.isBlank()) emptyList() else {
                tracks.filter { track -> spotifyTrackId.matches(track.id) && track.id in collection.spotifyTrackIds }.map { it.id }
            }
            collection.copy(
                name = collection.name.trim().take(80),
                artworkUri = "",
                spotifyPlaylistId = source,
                spotifyTrackIds = owned,
                tracks = tracks,
            )
        }
    }

    fun newCollections(existing: List<MusicPlaylist>, imported: List<MusicPlaylist>): List<MusicPlaylist> = buildList {
        val used = existing.toMutableList()
        for (collection in imported) {
            val source = collection.spotifyPlaylistId
            val copy = if (source.isNotBlank() && used.any { it.spotifyPlaylistId == source }) {
                collection.copy(spotifyPlaylistId = "", spotifyTrackIds = emptyList(), lastSpotifySync = 0)
            } else collection
            var name = copy.name
            var number = 2
            while (true) {
                val collision = used.firstOrNull { it.name.equals(name, ignoreCase = true) }
                if (collision == null) {
                    val added = copy.copy(name = name)
                    used += added
                    add(added)
                    break
                }
                if (collision.isAlbum == copy.isAlbum &&
                    collision.tracks.map { it.id } == copy.tracks.map { it.id }
                ) break
                val suffix = " (${number++})"
                name = copy.name.take(80 - suffix.length) + suffix
            }
        }
    }

    fun needsAudio(track: MusicTrack): Boolean = track.pageUrl.startsWith(MISSING_AUDIO)

    private fun validateTrack(track: MusicTrack): MusicTrack {
        val spotifyId = spotifyTrackId.matchEntire(track.id)?.groupValues?.get(1)
        val page = when {
            Audius.isPage(track.id) && track.pageUrl == track.id -> track.pageUrl
            localTrackId.matches(track.id) && track.id == track.pageUrl -> track.pageUrl
            spotifyId != null && track.pageUrl == "spotify-search:$spotifyId" -> track.pageUrl
            YouTubeLinks.parse(track.id)?.videoId != null -> YouTubeLinks.parse(track.pageUrl)?.videoUrl
            else -> null
        }
        requireNotNull(page) { "The playlist file contains an unsupported song source." }
        return track.copy(pageUrl = page, thumbnailUrl = track.thumbnailUrl.takeIf { trustedUrl(it, imageHosts) }.orEmpty())
    }

    private fun trustedUrl(value: String, hosts: Set<String>): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && uri.host in hosts && uri.userInfo == null && uri.port == -1
    }.getOrDefault(false)
}
