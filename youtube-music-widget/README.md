# Widget YouTube Music (Android / Samsung)

Widget layar utama 4×1 (setinggi widget asli) untuk **YouTube Music**: sampul album, judul, artis, dan tombol
⏮ ⏯ ⏭ dan slider volume media (garis + bulatan; ketuk di titik mana saja untuk mengatur, ketuk ikon speaker untuk bisu). Ketuk sampul/judul untuk membuka YouTube Music.

## Pasang di HP Samsung

1. Unduh `dist/YouTubeMusicWidget.apk` ke HP, buka, lalu izinkan "Instal aplikasi tidak dikenal"
   untuk browser/File Saya bila diminta. (APK ini ditandatangani dengan kunci *debug*.)
2. Buka aplikasi **Widget YT Music** → **1. Beri akses notifikasi** → aktifkan.
   - Jika tombolnya abu-abu (Android 13+ / One UI 5+): Info aplikasi → ⋮ → **Izinkan setelan terbatas**.
   - Izin ini hanya dipakai membaca *MediaSession* (lagu yang sedang diputar). Isi notifikasi tidak dibaca
     dan tidak ada izin internet.
3. **2. Tambahkan widget ke layar utama** (atau tekan lama layar utama → Widget → YouTube Music).
4. Agar widget tidak berhenti saat HP hemat daya: Setelan → Aplikasi → Widget YT Music → Baterai → **Tidak dibatasi**.

## Cara kerja

- `MediaListenerService` (NotificationListenerService) memantau sesi media YouTube Music
  (`com.google.android.apps.youtube.music`) dan memperbarui widget saat lagu/status berubah.
- `MusicWidgetProvider` menggambar widget (RemoteViews) dan meneruskan tombol ke
  `MediaController.transportControls`. Tanpa izin akses notifikasi, tombol tetap berfungsi lewat
  tombol media sistem, tetapi tidak bisa menampilkan judul/sampul dan bisa mengenai aplikasi musik lain.
- Jika YouTube Music belum berjalan, ketuk sampul untuk membukanya, lalu putar sekali.

## Build sendiri

```
./gradlew assembleDebug      # hasil: app/build/outputs/apk/debug/app-debug.apk
```
Perlu JDK 17+ dan Android SDK (platform 34). Atau buka folder ini di Android Studio.
