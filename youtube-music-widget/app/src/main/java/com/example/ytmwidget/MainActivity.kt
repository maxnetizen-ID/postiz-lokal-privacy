package com.example.ytmwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Layar pengaturan sederhana: beri izin, tambah widget, buka YouTube Music. */
class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = "Widget YouTube Music"
            textSize = 24f
        })
        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, pad / 2, 0, pad)
        }
        root.addView(status)

        root.addView(button("1. Beri akses notifikasi") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(TextView(this).apply {
            text = "Cari \"${getString(R.string.app_name)}\" lalu aktifkan. Aplikasi ini tidak membaca " +
                "isi notifikasi Anda; izin ini hanya dipakai untuk membaca lagu yang sedang " +
                "diputar di YouTube Music agar judul, artis, dan sampul tampil di widget.\n\n" +
                "Jika tombolnya abu-abu (Android 13+, APK di luar Play Store): buka Info aplikasi " +
                "> titik tiga (kanan atas) > \"Izinkan setelan terbatas\", lalu ulangi."
            textSize = 13f
            setPadding(0, pad / 4, 0, pad)
        })

        root.addView(button("2. Tambahkan widget ke layar utama") { pinWidget() })
        root.addView(button("Buka info aplikasi (setelan terbatas / baterai)") {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        })
        root.addView(button("Buka YouTube Music") {
            val i = MusicController.launchIntent(this)
            if (i != null) startActivity(i)
            else Toast.makeText(this, "YouTube Music belum terpasang", Toast.LENGTH_SHORT).show()
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (MusicController.isListenerEnabled(this))
            "Status: akses notifikasi AKTIF. Widget akan menampilkan lagu yang diputar."
        else
            "Status: akses notifikasi belum aktif. Tombol widget tetap bisa dipakai, " +
                "tetapi judul/sampul belum muncul."
        MusicWidgetProvider.refresh(this)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun pinWidget() {
        val mgr = getSystemService(AppWidgetManager::class.java)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, MusicWidgetProvider::class.java), null, null)
        } else {
            Toast.makeText(
                this,
                "Tekan lama layar utama > Widget > ${getString(R.string.widget_label)}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
