package com.nazcarbon.music.data

import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

internal fun Throwable.requiresYouTubeVerification(): Boolean =
    generateSequence(this) { it.cause }.take(12).any { it is SignInConfirmNotBotException }

internal const val VERIFY_YOUTUBE = "YouTube requires verification. Open YouTube Music to play there."

internal fun MusicTrack.youtubeMusicUrl(): String {
    val video = YouTubeLinks.parse(pageUrl)?.videoId
    return if (video != null) "https://music.youtube.com/watch?v=$video"
    else "https://music.youtube.com/search?q=" + java.net.URLEncoder.encode("$title $artist", "UTF-8")
}

// Share short-lived results across the activity and playback service. Never hold
// the cache lock while fetching a song or waiting for another request.
internal class PlaybackSources<T : Any>(private val clock: () -> Long = System::nanoTime) {
    private val entries = object : LinkedHashMap<String, Pair<Long, T>>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, T>>?) = size > 64
    }
    private val pending = mutableMapOf<String, CompletableFuture<T>>()

    fun get(page: String, refresh: Boolean = false, load: () -> T): T {
        val key = YouTubeLinks.parse(page)?.videoUrl ?: page
        val mine = CompletableFuture<T>()
        val existing = synchronized(entries) {
            if (refresh) entries.remove(key)
            entries[key]?.let { if (clock() - it.first < 600_000_000_000L) return it.second }
            pending[key].also { if (it == null) pending[key] = mine }
        }
        if (existing != null) return try { existing.get() }
            catch (failure: ExecutionException) { throw failure.cause ?: failure }
        try {
            val result = load()
            synchronized(entries) { entries[key] = clock() to result }
            mine.complete(result)
            return result
        } catch (failure: Throwable) {
            mine.completeExceptionally(failure)
            throw failure
        } finally {
            synchronized(entries) { pending.remove(key) }
        }
    }
}
