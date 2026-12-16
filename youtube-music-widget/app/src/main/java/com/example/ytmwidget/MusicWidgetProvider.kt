package com.example.ytmwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.media.AudioManager
import android.media.MediaMetadata
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.KeyEvent
import android.widget.RemoteViews
import kotlin.math.min

class MusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, buildViews(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (val action = intent.action) {
            ACTION_PREV, ACTION_PLAY_PAUSE, ACTION_NEXT -> {
                handle(context, action)
                refresh(context)
            }
            ACTION_VOLUME -> {
                setVolumeLevel(context, intent.getIntExtra(EXTRA_LEVEL, 0))
                refresh(context)
            }
            ACTION_MUTE -> {
                val am = context.getSystemService(AudioManager::class.java)
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
                refresh(context)
            }
        }
    }

    private fun handle(ctx: Context, action: String) {
        val controller = MusicController.find(ctx)
        if (controller != null) {
            val t = controller.transportControls
            when (action) {
                ACTION_PREV -> t.skipToPrevious()
                ACTION_NEXT -> t.skipToNext()
                else -> if (MusicController.isPlaying(controller)) t.pause() else t.play()
            }
        } else {
            val key = when (action) {
                ACTION_PREV -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                ACTION_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            MusicController.sendMediaKey(ctx, key)
        }
    }

    /** posisi 0..VOLUME_CELLS-1 -> volume media (STREAM_MUSIC), tanpa menampilkan panel volume sistem. */
    private fun setVolumeLevel(ctx: Context, pos: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val vol = Math.round(pos.coerceIn(0, VOLUME_CELLS - 1) * max / (VOLUME_CELLS - 1).toFloat())
        if (vol > 0 && am.isStreamMute(AudioManager.STREAM_MUSIC)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        }
        am.setStreamVolume(AudioManager.STREAM_MUSIC, vol.coerceIn(0, max), 0)
    }

    companion object {
        const val ACTION_VOLUME = "com.example.ytmwidget.VOLUME"
        const val ACTION_MUTE = "com.example.ytmwidget.MUTE"
        const val EXTRA_LEVEL = "level"
        const val VOLUME_CELLS = 8
        private val VOLUME_BARS = intArrayOf(
            R.id.vol_1, R.id.vol_2, R.id.vol_3, R.id.vol_4,
            R.id.vol_5, R.id.vol_6, R.id.vol_7, R.id.vol_8
        )

        const val ACTION_PREV = "com.example.ytmwidget.PREV"
        const val ACTION_PLAY_PAUSE = "com.example.ytmwidget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.ytmwidget.NEXT"

        private const val ART_SIZE_PX = 240
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, MusicWidgetProvider::class.java))
            if (ids.isEmpty()) return
            mgr.updateAppWidget(ids, buildViews(ctx))
        }

        private fun broadcast(ctx: Context, action: String, req: Int): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, req,
                Intent(ctx, MusicWidgetProvider::class.java).setAction(action),
                FLAGS
            )

        fun buildViews(ctx: Context): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_music)
            val listenerOn = MusicController.isListenerEnabled(ctx)
            val controller = MusicController.find(ctx)
            val meta = controller?.metadata

            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)

            // Satu baris: "Judul – Artis" (judul tebal, artis lebih pudar)
            val line = SpannableStringBuilder()
            if (!title.isNullOrBlank()) {
                line.append(title)
                line.setSpan(StyleSpan(Typeface.BOLD), 0, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (!artist.isNullOrBlank()) {
                    val start = line.length
                    line.append(" – ").append(artist)
                    line.setSpan(
                        ForegroundColorSpan(0xB3FFFFFF.toInt()), start, line.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            } else {
                line.append(ctx.getString(R.string.w_title_idle)).append(" – ").append(
                    ctx.getString(if (listenerOn) R.string.w_sub_nothing else R.string.w_sub_setup)
                )
            }
            rv.setTextViewText(R.id.title, line)

            val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (art != null) rv.setImageViewBitmap(R.id.art, roundedSquare(art, ART_SIZE_PX))
            else rv.setImageViewResource(R.id.art, R.drawable.art_placeholder)

            rv.setImageViewResource(
                R.id.btn_play,
                if (MusicController.isPlaying(controller)) R.drawable.ic_pause else R.drawable.ic_play
            )

            rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ctx, ACTION_PREV, 1))
            rv.setOnClickPendingIntent(R.id.btn_play, broadcast(ctx, ACTION_PLAY_PAUSE, 2))
            rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, ACTION_NEXT, 3))

            // Slider volume: 8 batang yang bisa diketuk (widget tidak mendukung seret)
            val am = ctx.getSystemService(AudioManager::class.java)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val muted = am.isStreamMute(AudioManager.STREAM_MUSIC)
            val cur = if (muted) 0 else am.getStreamVolume(AudioManager.STREAM_MUSIC)
            // Garis tipis + bulatan: sel sebelum bulatan = garis putih, sesudahnya = garis pudar
            val thumb = Math.round(cur * (VOLUME_CELLS - 1) / max.toFloat())
            VOLUME_BARS.forEachIndexed { i, id ->
                rv.setImageViewResource(
                    id,
                    when {
                        i < thumb -> R.drawable.seg_on
                        i == thumb -> R.drawable.seg_thumb
                        else -> R.drawable.seg_off
                    }
                )
                val pi = PendingIntent.getBroadcast(
                    ctx, 10 + i,
                    Intent(ctx, MusicWidgetProvider::class.java)
                        .setAction(ACTION_VOLUME).putExtra(EXTRA_LEVEL, i),
                    FLAGS
                )
                rv.setOnClickPendingIntent(id, pi)
            }
            rv.setImageViewResource(
                R.id.vol_icon, if (cur == 0) R.drawable.ic_volume_off else R.drawable.ic_volume
            )
            rv.setOnClickPendingIntent(R.id.vol_icon, broadcast(ctx, ACTION_MUTE, 4))

            // Ketuk sampul / judul: buka YouTube Music (atau layar pengaturan bila belum disiapkan)
            val open = (if (listenerOn) MusicController.launchIntent(ctx) else null)
                ?: Intent(ctx, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(ctx, 0, open, FLAGS)
            rv.setOnClickPendingIntent(R.id.art, openPi)
            rv.setOnClickPendingIntent(R.id.title, openPi)
            return rv
        }

        /** Potong jadi persegi di tengah, perkecil, dan beri sudut membulat. */
        private fun roundedSquare(src: Bitmap, size: Int): Bitmap {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val side = min(src.width, src.height)
            val from = Rect(
                (src.width - side) / 2, (src.height - side) / 2,
                (src.width + side) / 2, (src.height + side) / 2
            )
            val to = RectF(0f, 0f, size.toFloat(), size.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val radius = size / 6f
            canvas.drawRoundRect(to, radius, radius, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(src, from, to, paint)
            return out
        }
    }
}
