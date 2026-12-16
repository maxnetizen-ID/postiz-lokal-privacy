package com.example.ytmwidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.view.KeyEvent

/** Cari & kendalikan sesi media milik YouTube Music. */
object MusicController {
    const val YTM_PACKAGE = "com.google.android.apps.youtube.music"

    /** Apakah pengguna sudah memberi "Akses notifikasi" ke aplikasi ini? */
    fun isListenerEnabled(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?: return false
        return flat.split(":").any {
            ComponentName.unflattenFromString(it)?.packageName == ctx.packageName
        }
    }

    /** Sesi media YouTube Music yang aktif, atau null (belum jalan / belum ada izin). */
    fun find(ctx: Context): MediaController? {
        if (!isListenerEnabled(ctx)) return null
        return try {
            ctx.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(ctx, MediaListenerService::class.java))
                .firstOrNull { it.packageName == YTM_PACKAGE }
        } catch (e: SecurityException) {
            null
        }
    }

    fun isPlaying(c: MediaController?): Boolean {
        val s = c?.playbackState?.state ?: return false
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
    }

    fun launchIntent(ctx: Context): Intent? =
        ctx.packageManager.getLaunchIntentForPackage(YTM_PACKAGE)

    /** Cadangan bila belum ada izin: kirim tombol media ke sesi media teratas. */
    fun sendMediaKey(ctx: Context, keyCode: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}
