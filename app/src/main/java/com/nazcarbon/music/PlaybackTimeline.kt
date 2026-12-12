package com.nazcarbon.music

import androidx.media3.common.C
import androidx.media3.common.Player
import com.nazcarbon.music.data.PlaybackOrder

/** Traverse the actual shuffle order without wrapping repeat-all back to the start. */
internal fun Player.playbackOrder(): List<Int> = buildList {
    val timeline = currentTimeline
    val shuffled = shuffleModeEnabled
    val count = timeline.windowCount
    var index = timeline.getFirstWindowIndex(shuffled)
    while (index != C.INDEX_UNSET && size < count) {
        add(index)
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
    }
}

/** Only visit upcoming items. Autoplay needs to look ahead at most eleven tracks. */
internal fun Player.upcomingIndices(limit: Int = Int.MAX_VALUE): List<Int> {
    val timeline = currentTimeline
    val shuffled = shuffleModeEnabled
    return PlaybackOrder.upcoming(timeline.windowCount, currentMediaItemIndex, limit) { index ->
        timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
    }
}
