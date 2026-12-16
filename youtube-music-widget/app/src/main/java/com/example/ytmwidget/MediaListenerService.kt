package com.example.ytmwidget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.MediaMetadata
import android.service.notification.NotificationListenerService

/**
 * Layanan ini tidak membaca notifikasi. Ia hanya diperlukan agar Android mengizinkan
 * aplikasi membaca MediaSession (judul, artis, sampul, status putar) dari YouTube Music
 * dan memperbarui widget secara langsung.
 */
class MediaListenerService : NotificationListenerService() {

    private val component by lazy { ComponentName(this, MediaListenerService::class.java) }
    private val tracked = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            track(controllers)
            MusicWidgetProvider.refresh(this)
        }

    // Perubahan volume (tombol fisik / panel sistem) -> segarkan slider di widget
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            MusicWidgetProvider.refresh(this@MediaListenerService)
        }
    }

    override fun onListenerConnected() {
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(volumeReceiver, filter)
        }
        val msm = getSystemService(MediaSessionManager::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component)
            track(msm.getActiveSessions(component))
        } catch (_: SecurityException) {
        }
        MusicWidgetProvider.refresh(this)
    }

    override fun onListenerDisconnected() {
        try { unregisterReceiver(volumeReceiver) } catch (_: IllegalArgumentException) { }
        getSystemService(MediaSessionManager::class.java)
            .removeOnActiveSessionsChangedListener(sessionsListener)
        track(emptyList())
        MusicWidgetProvider.refresh(this)
    }

    private fun track(controllers: List<MediaController>?) {
        val ytm = controllers.orEmpty().filter { it.packageName == MusicController.YTM_PACKAGE }
        val liveTokens = ytm.map { it.sessionToken }.toSet()

        tracked.keys.filter { it !in liveTokens }.forEach { token ->
            tracked.remove(token)?.let { (c, cb) -> c.unregisterCallback(cb) }
        }
        ytm.forEach { c ->
            if (c.sessionToken in tracked) return@forEach
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) =
                    MusicWidgetProvider.refresh(this@MediaListenerService)

                override fun onPlaybackStateChanged(state: PlaybackState?) =
                    MusicWidgetProvider.refresh(this@MediaListenerService)

                override fun onSessionDestroyed() =
                    MusicWidgetProvider.refresh(this@MediaListenerService)
            }
            c.registerCallback(cb)
            tracked[c.sessionToken] = c to cb
        }
    }
}
