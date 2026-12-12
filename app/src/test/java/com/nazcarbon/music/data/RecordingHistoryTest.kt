package com.nazcarbon.music.data

import org.junit.Assert.*
import org.junit.Test

class RecordingHistoryTest {
    private val storage = mutableMapOf<String, String>()
    private var time = 1_800_000_000_000L
    private val day = 86_400_000L
    private fun open() = RecordingHistory(storage::get, { key, value -> storage[key] = value }, { time })
    private val source = MusicTrack("spotify:abc:1", "Song", "Artist", 226, "", "", "spotify-search:abc")
    private val first = source.copy(pageUrl = "https://www.youtube.com/watch?v=psuGCpXaDMU", streamUrl = "https://cdn/secret")
    private val other = first.copy(pageUrl = "https://www.youtube.com/watch?v=c-03LZrmMvA")

    @Test fun `confirmed page survives restart and playlist reordering without storing stream URLs`() {
        open().played(first)
        val restarted = NewPipeMusicSource(open())
        val moved = source.copy(id = "spotify:abc:99:2")
        assertEquals(moved.copy(pageUrl = first.pageUrl), restarted.playableTrack(moved))
        assertNull(open().choices("spotify-search:different").preferred)
        assertFalse(storage.values.single().contains("secret"))
        time += 30 * day
        assertNull(open().choices(source.pageUrl).preferred)
    }

    @Test fun `repeated failures demote one upload until success or timeout`() {
        val history = open()
        history.played(first)
        history.failed(first)
        assertEquals(first.pageUrl, open().choices(source.pageUrl).preferred)
        open().failed(first)
        val after = history.choices(source.pageUrl)
        assertNull(after.preferred)
        assertEquals(setOf(first.pageUrl), after.deprioritized)
        history.played(other)
        assertEquals(other.pageUrl, NewPipeMusicSource(open()).playableTrack(source).pageUrl)
        history.played(first)
        assertTrue(history.choices(source.pageUrl).deprioritized.isEmpty())
        repeat(2) { history.failed(first) }
        time += day
        assertTrue(history.choices(source.pageUrl).deprioritized.isEmpty())
        history.failed(first)
        assertTrue(history.choices(source.pageUrl).deprioritized.isEmpty())
    }

    @Test fun `preloading and downloads do not count as listening`() {
        val history = open()
        val cache = PlaybackStreamCache { first }
        val uri = PlaybackStreams.encode(source)
        cache.resolve(uri)
        assertEquals(first, cache.resolvedTrack(uri))
        history.played(first.copy(streamUrl = "content://downloads/song"))
        history.played(first.copy(id = first.pageUrl))
        history.played(source)
        assertTrue(storage.isEmpty())
        history.played(cache.resolvedTrack(uri)!!)
        cache.invalidate(uri)
        assertNull(cache.resolvedTrack(uri))
        assertEquals(first.pageUrl, history.choices(source.pageUrl).preferred)
    }

    @Test fun `malformed preferences are ignored and never become stream targets`() {
        storage[source.pageUrl] = "{"
        assertNull(open().choices(source.pageUrl).preferred)
        storage[source.pageUrl] = """{"video":"https://example.com","played":$time}"""
        assertNull(open().choices(source.pageUrl).preferred)
        open().played(other)
        assertEquals(other.pageUrl, open().choices(source.pageUrl).preferred)
    }
}
