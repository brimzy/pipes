package com.nazcarbon.music

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.SystemClock
import androidx.media3.common.Player
import com.nazcarbon.music.data.*
import kotlinx.coroutines.*
import java.util.Calendar

internal data class Listen(val time: Long, val song: MusicTrack)

internal class Journal(context: Context) : SQLiteOpenHelper(context.applicationContext, "replay.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE plays(at INTEGER, song TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(event: Listen) {
        writableDatabase.execSQL("INSERT INTO plays VALUES(?,?)", arrayOf<Any>(event.time, PlaybackStreams.encode(event.song)))
    }

    fun clear() = writableDatabase.delete("plays", null, null)

    fun read(): List<Listen> = readableDatabase.rawQuery("SELECT at,song FROM plays ORDER BY rowid DESC", null).use {
        buildList {
            while (it.moveToNext()) {
                val time = it.getLong(0)
                PlaybackStreams.decode(it.getString(1))?.let { song -> add(Listen(time, song)) }
            }
        }
    }
}

internal fun mix(favorites: List<MusicTrack>, fresh: List<MusicTrack>, discovery: Float): List<MusicTrack> {
    val known = favorites.distinctBy { it.id }
    val ids = known.mapTo(hashSetOf()) { it.id }
    val new = fresh.distinctBy { it.id }.filter { it.id !in ids }
    if (discovery <= 0f && known.isNotEmpty()) return known.take(24)
    if (discovery >= 1f && new.isNotEmpty()) return new.take(24)
    var i = 0
    var j = 0
    return buildList {
        while (size < 24 && (i < known.size || j < new.size)) {
            if (j < new.size && (i == known.size || j < (size + 1) * discovery)) add(new[j++])
            else add(known[i++])
        }
    }
}

internal fun listeningHour(events: List<Listen>): Int? {
    val calendar = Calendar.getInstance()
    return events.groupingBy {
        calendar.timeInMillis = it.time
        calendar.get(Calendar.HOUR_OF_DAY)
    }.eachCount().maxByOrNull { it.value }?.key
}

internal object SleepTimer {
    var deadline = 0L
    val remaining get() = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    val fading get() = deadline != 0L && remaining <= 15000
    fun schedule(minutes: Int) {
        deadline = if (minutes == 0) 0 else SystemClock.elapsedRealtime() + minutes * 60000L
    }
    suspend fun monitor(player: Player) {
        var original: Float? = null
        try {
            while (true) {
                if (fading) {
                    if (original == null) original = player.volume
                    player.volume = original * remaining / 15000f
                    if (remaining == 0L) {
                        player.pause()
                        deadline = 0
                    }
                }
                if (!fading) {
                    original?.let { player.volume = it }
                    original = null
                }
                delay(if (fading) 100 else 500)
            }
        } finally {
            deadline = 0
            original?.let { player.volume = it }
        }
    }
}

internal data class Bookmark(
    val songs: List<MusicTrack>, val index: Int, val position: Long, val shuffle: Boolean, val repeat: Int
) {
    fun encode() = org.json.JSONObject()
        .put("queue", PlaylistStore.encode(listOf(MusicPlaylist("Queue", songs))))
        .put("index", index).put("position", position).put("shuffle", shuffle).put("repeat", repeat).toString()

    companion object {
        fun decode(value: String): Bookmark? = runCatching {
            val json = org.json.JSONObject(value)
            val songs = PlaylistStore.decode(json.getString("queue")).single().tracks
            val index = json.getInt("index")
            require(index in songs.indices)
            Bookmark(songs, index, json.getLong("position"), json.getBoolean("shuffle"), json.getInt("repeat"))
        }.getOrNull()
    }
}

// Owned by the playback service. All actions run on the player's main looper.
internal data class FlowSettings(val mood: String, val discovery: Float, val familiar: List<MusicTrack>)

internal object ListeningActions {
    var snapshot: (() -> Bookmark?)? = null
    var restore: ((Bookmark) -> Unit)? = null
    var flow: ((List<MusicTrack>, FlowSettings) -> Unit)? = null
    var inspect: (() -> String)? = null
    var undo: (() -> Boolean)? = null
    var player: Player? = null
    fun clear() {
        undo = null
        snapshot = null
        restore = null
        flow = null
        inspect = null
        player = null
    }
}

@androidx.media3.common.util.UnstableApi
internal class QueueEdit(private val player: androidx.media3.exoplayer.ExoPlayer) {
    private fun items() = List(player.mediaItemCount) { player.getMediaItemAt(it) }
    private val before = items()
    private val current = player.currentMediaItemIndex
    private val order = player.playbackOrder()
    private val shuffle = player.shuffleModeEnabled

    fun finish(): () -> Boolean {
        val after = items()
        val nextOrder = player.playbackOrder()
        val index = player.currentMediaItemIndex
        return {
            if (player !== ListeningActions.player || player.currentMediaItemIndex != index ||
                player.shuffleModeEnabled != shuffle || items() != after || player.playbackOrder() != nextOrder ||
                current !in before.indices || after.getOrNull(index)?.mediaId != before[current].mediaId) false
            else {
                player.replaceMediaItems(index + 1, player.mediaItemCount, before.drop(current + 1))
                if (shuffle) {
                    player.replaceMediaItems(0, index, before.take(current))
                    player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
                }
                true
            }
        }
    }
}
