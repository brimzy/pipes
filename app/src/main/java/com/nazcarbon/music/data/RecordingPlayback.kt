package com.nazcarbon.music.data

import kotlinx.coroutines.CancellationException

/** Resolved items saved by older versions retain the Spotify ID even when the page is YouTube. */
internal object RecordingPlayback {
    private val spotifyId = Regex("spotify:([A-Za-z0-9]+):[0-9]+(?::[0-9]+)?")

    fun searchSource(track: MusicTrack): MusicTrack? {
        if (track.pageUrl.startsWith("spotify-search:")) return track
        val id = spotifyId.matchEntire(track.id)?.groupValues?.get(1) ?: return null
        if (YouTubeLinks.parse(track.pageUrl)?.videoId == null) return null
        return track.copy(pageUrl = "spotify-search:$id", streamUrl = "")
    }

    fun resolve(
        track: MusicTrack,
        attempt: Int,
        match: (MusicTrack, String?) -> MusicTrack,
        audio: (MusicTrack, Boolean) -> MusicTrack,
    ): MusicTrack {
        val source = searchSource(track)
        val primary = match(track, null)
        val alternateFormat = attempt % 2 == 1
        fun extract(candidate: MusicTrack): MusicTrack {
            val result = audio(candidate, alternateFormat)
            return if (source == null) result else result.copy(id = track.id, title = track.title, artist = track.artist)
        }
        // A player error occurs after extraction, when the CDN or decoder rejects the stream.
        if (attempt == 2 && source != null) {
            return extract(match(source, primary.pageUrl))
        }
        return try {
            extract(primary)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (source == null || failure.requiresYouTubeVerification()) throw failure
            try {
                extract(match(source, primary.pageUrl))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (alternateFailure: Exception) {
                if (alternateFailure.requiresYouTubeVerification()) throw alternateFailure
                failure.addSuppressed(alternateFailure)
                throw failure
            }
        }
    }

    fun <T> selectFormat(streams: List<T>, alternate: Boolean, bitrate: ((T) -> Int)? = null, format: (T) -> String?): T? {
        val best = streams.firstOrNull() ?: return null
        // NewPipe streams arrive in descending bitrate order. Prefer the lightest
        // known stream on a stall, keeping the usual codec fallback on ties.
        if (bitrate != null) {
            streams.lastOrNull { bitrate(it) in 1 until bitrate(best) }?.let { return it }
        }
        if (!alternate) return best
        return streams.firstOrNull { format(it) != format(best) } ?: streams.getOrNull(1) ?: best
    }
}
