package com.nazcarbon.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.view.View
import coil.imageLoader
import coil.request.ImageRequest
import androidx.core.graphics.drawable.toBitmap

class PipesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) =
        refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        val player = ListeningActions.player
        when (intent.action) {
            "pipes.toggle" -> if (player?.playWhenReady == true) player.pause() else player?.play()
            "pipes.next" -> player?.seekToNext()
            "pipes.previous" -> player?.seekToPrevious()
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private var artRequest: coil.request.Disposable? = null
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PipesWidget::class.java))
            if (ids.isEmpty()) return
            val player = ListeningActions.player
            val song = player?.currentMediaItem?.mediaMetadata
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            val view = RemoteViews(context.packageName, R.layout.pipes_widget)
            view.setTextViewText(R.id.song, song?.title ?: "Open Pipes")
            view.setTextViewText(R.id.artist, song?.artist ?: "Your music, in motion.")
            view.setOnClickPendingIntent(R.id.info, open)
            val pause = player?.playWhenReady == true
            view.setImageViewResource(R.id.toggle, if (pause) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            view.setContentDescription(R.id.toggle, if (pause) "Pause" else "Play")
            for ((id, action) in listOf(R.id.previous to "previous", R.id.toggle to "toggle", R.id.next to "next")) {
                view.setOnClickPendingIntent(id, if (song == null) open else PendingIntent.getBroadcast(context, 0,
                    Intent(context, PipesWidget::class.java).setAction("pipes.$action"), PendingIntent.FLAG_IMMUTABLE))
            }
            artRequest?.dispose()
            val url = song?.artworkUri?.takeIf { it.scheme == "https" }
            val wide = mutableListOf<Int>()
            for (id in ids) {
                val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                val art = width >= 320 && url != null
                if (art) wide.add(id)
                view.setViewVisibility(R.id.cover, if (art) View.VISIBLE else View.GONE)
                view.setViewVisibility(R.id.previous, if (width < 235) View.GONE else View.VISIBLE)
                view.setViewVisibility(R.id.next, if (width < 180) View.GONE else View.VISIBLE)
                view.setOnClickPendingIntent(R.id.cover, open)
                manager.updateAppWidget(id, view)
            }
            if (wide.isNotEmpty()) {
                val app = context.applicationContext
                val request = ImageRequest.Builder(app).data(url).size(192).allowHardware(false).target { image ->
                    if (url == ListeningActions.player?.currentMediaItem?.mediaMetadata?.artworkUri) {
                        val art = RemoteViews(app.packageName, R.layout.pipes_widget)
                        art.setImageViewBitmap(R.id.cover, image.toBitmap(192, 192))
                        manager.partiallyUpdateAppWidget(wide.toIntArray(), art)
                    }
                }.build()
                artRequest = app.imageLoader.enqueue(request)
            }
        }
    }
}
