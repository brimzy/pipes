package com.nazcarbon.music.data

import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs

/** Only public full streams. Let the provider resolve a fresh stream on each open. */
internal object Audius {
    private const val API = "https://api.audius.co/v1/tracks"
    private val id = Regex("[A-Za-z0-9]{1,32}")
    fun isPage(page: String) = page.startsWith("audius:") && id.matches(page.removePrefix("audius:"))

    fun search(query: String): List<MusicTrack> {
        val text = URLEncoder.encode(query.trim().take(240), "UTF-8")
        val connection = URL("$API/search?query=$text&limit=15&app_name=Pipes").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 4000
            connection.readTimeout = 5000
            connection.setRequestProperty("Accept", "application/json")
            connection.inputStream.bufferedReader().use { parse(JSONObject(it.readText())) }
        } finally { connection.disconnect() }
    }

    internal fun parse(response: JSONObject): List<MusicTrack> = buildList {
        val rows = response.optJSONArray("data") ?: return@buildList
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val key = row.optString("id")
            val user = row.optJSONObject("user") ?: continue
            val artist = user.optString("name").trim()
            val title = row.optString("title").trim()
            val duration = row.optLong("duration")
            if (!id.matches(key) || title.isBlank() || artist.isBlank() || duration <= 0 ||
                !row.optBoolean("is_available") || !row.optBoolean("is_streamable") ||
                row.optBoolean("is_stream_gated", true) || row.optBoolean("is_unlisted") ||
                row.optBoolean("is_delete") || row.optBoolean("is_scheduled_release") ||
                row.optJSONObject("access")?.optBoolean("stream") != true) continue
            val page = "audius:$key"
            val cover = row.optJSONObject("artwork")?.optString("480x480").orEmpty()
                .takeIf { it.startsWith("https://") }.orEmpty()
            add(MusicTrack(page, title, artist, duration, cover, "", page))
        }
    }.distinctBy { it.id }

    fun stream(original: MusicTrack, match: MusicTrack): MusicTrack {
        require(isPage(match.pageUrl))
        val key = match.pageUrl.removePrefix("audius:")
        return original.copy(streamUrl = "$API/$key/stream?app_name=Pipes", audioQuality = "Audius",
            thumbnailUrl = original.thumbnailUrl.ifBlank { match.thumbnailUrl })
    }

    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    private val label = Regex("(?i)\\s*[\\[(](?:official )?(?:audio|music video|video|lyrics?)[\\])]\\s*$")
    private fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .lowercase().replace(punctuation, " ").trim()
    private fun artist(track: MusicTrack) = normalized(track.artist.removeSuffix(" - Topic"))
    private fun song(track: MusicTrack): String {
        val title = track.title.replace(label, "")
        return normalized(if (" - " in title && normalized(title.substringBefore(" - ")) == artist(track))
            title.substringAfter(" - ") else title)
    }

    fun match(track: MusicTrack, lookup: (String) -> List<MusicTrack> = ::search): MusicTrack? {
        val artist = artist(track)
        val title = song(track)
        if (track.durationSeconds <= 0 || artist.isBlank() || title.isBlank()) return null
        val candidate = lookup("$artist $title").filter {
            isPage(it.pageUrl) && abs(it.durationSeconds - track.durationSeconds) <= 3 &&
                artist(it) == artist && song(it) == title
        }.minByOrNull { abs(it.durationSeconds - track.durationSeconds) } ?: return null
        return stream(track, candidate)
    }
}

internal class PlaybackRouter(private val alternate: (MusicTrack) -> MusicTrack? = { Audius.match(it) }) {
    fun resolve(track: MusicTrack, lastAttempt: Boolean = false, primary: () -> MusicTrack): MusicTrack {
        if (OfflinePlayback.isLocal(track)) return track.copy(streamUrl = track.pageUrl)
        if (Audius.isPage(track.pageUrl)) return Audius.stream(track, track)
        if (PlaylistFiles.needsAudio(track)) return primary()
        // A CDN may reject a successfully extracted URL. Try the other catalog
        // before the last recovery attempt, even when extraction itself works.
        if (lastAttempt) {
            try { alternate(track)?.let { return it } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Still allow the primary recovery attempt. */ }
            return primary()
        }
        return try { primary() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (primaryFailure: Exception) {
            val result = try { alternate(track) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (other: Exception) {
                primaryFailure.addSuppressed(other)
                null
            }
            result ?: throw primaryFailure
        }
    }
}
