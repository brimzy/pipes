package com.nazcarbon.music.data

internal object PlaybackOrder {
    fun upcoming(order: List<Int>, current: Int): List<Int> {
        val position = order.indexOf(current)
        return if (position < 0) emptyList() else order.drop(position + 1)
    }

    inline fun upcoming(count: Int, current: Int, limit: Int, next: (Int) -> Int): List<Int> = buildList {
        if (current !in 0 until count) return@buildList
        var index = current
        while (size < minOf(count - 1, limit)) {
            index = next(index)
            if (index !in 0 until count) break
            add(index)
        }
    }

    fun existingUpcoming(ids: List<String>, order: List<Int>, current: Int, id: String): Int? =
        upcoming(order, current).firstOrNull { ids[it] == id }

    /** Moves reorder the timeline without resetting the playing recording or its position. */
    fun movesTo(order: List<Int>): List<Pair<Int, Int>> {
        require(order.toSet() == order.indices.toSet())
        val entries = order.indices.toMutableList()
        return buildList {
            order.forEachIndexed { destination, original ->
                val from = entries.indexOf(original)
                if (from != destination) {
                    entries.add(destination, entries.removeAt(from))
                    add(from to destination)
                }
            }
        }
    }

    fun sequence(tracks: List<MusicTrack>, selected: MusicTrack, shuffle: Boolean): List<MusicTrack> {
        val unique = tracks.distinctBy { it.id }
        return if (shuffle) listOf(selected) + unique.filterNot { it.id == selected.id }
        else unique.dropWhile { it.id != selected.id }.ifEmpty { listOf(selected) }
    }
}
