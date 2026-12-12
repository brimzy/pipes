package com.nazcarbon.music.data

import android.content.Context
import org.json.JSONObject

/** Device-local outcomes keyed by Spotify recording, independent of playlist position. */
internal class RecordingHistory(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        private const val DAY = 86_400_000L
        private val lock = Any()
        private val videoId = Regex("[A-Za-z0-9_-]{11}")

        fun open(context: Context): RecordingHistory {
            val prefs = context.getSharedPreferences("recording_history", Context.MODE_PRIVATE)
            return RecordingHistory({ prefs.getString(it, null) }, { key, value ->
                val editor = prefs.edit()
                if (!prefs.contains(key)) {
                    val entries = prefs.all
                    if (entries.size >= 2048) {
                        entries.entries.sortedBy { entry ->
                            runCatching { JSONObject(entry.value.toString()).optLong("updated") }.getOrDefault(0)
                        }.take(128).forEach { editor.remove(it.key) }
                    }
                }
                editor.putString(key, value).apply()
            })
        }
    }

    data class Choices(val preferred: String?, val deprioritized: Set<String>)

    private fun load(key: String) = runCatching { JSONObject(read(key) ?: "{}") }.getOrElse { JSONObject() }
    private fun page(id: String) = "https://www.youtube.com/watch?v=$id"

    fun choices(key: String): Choices {
        val data = load(key)
        val time = now()
        val failures = data.optJSONObject("failures") ?: JSONObject()
        val avoid = failures.keys().asSequence().filter { id ->
            val entry = failures.optJSONObject(id)
            entry != null && entry.optInt("count") >= 2 && time - entry.optLong("at") in 0 until DAY
        }.map(::page).toSet()
        val preferred = data.optString("video").takeIf {
            videoId.matches(it) && time - data.optLong("played") in 0 until 30 * DAY
        }?.let(::page)?.takeUnless { it in avoid }
        return Choices(preferred, avoid)
    }

    fun played(track: MusicTrack) {
        if (track.streamUrl.startsWith("https://")) record(track, true)
    }

    fun failed(track: MusicTrack) = record(track, false)

    private fun record(track: MusicTrack, success: Boolean) {
        val key = RecordingPlayback.searchSource(track)?.pageUrl ?: return
        val id = YouTubeLinks.parse(track.pageUrl)?.videoId ?: return
        synchronized(lock) {
            val data = load(key)
            val time = now()
            val failures = data.optJSONObject("failures") ?: JSONObject()
            if (success) {
                data.put("video", id).put("played", time)
                failures.remove(id)
            } else {
                val previous = failures.optJSONObject(id)
                val repeated = previous != null && time - previous.optLong("at") in 0 until DAY
                failures.put(id, JSONObject().put("at", time).put("count", if (repeated) 2 else 1))
                if (failures.length() > 8) {
                    failures.remove(failures.keys().asSequence().minBy { failures.optJSONObject(it)?.optLong("at") ?: 0 })
                }
            }
            write(key, data.put("failures", failures).put("updated", time).toString())
        }
    }
}
