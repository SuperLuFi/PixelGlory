# PixelGlory untuk Android

_by SuperLuFi - VikingGlory_

Port dari PixelGlory (Python/Windows) ke Android. Gambar diubah jadi pixel-art berpalet Durango
(16/32/64/128 piksel), lalu digambar otomatis dengan mengetuk layar lewat AccessibilityService.

## Cara pakai
1. Buka aplikasi, pilih gambar, atur ukuran/level warna/kecepatan.
2. Tekan **Mulai**. Jika diminta, aktifkan layanan aksesibilitas PixelGlory
   (Android 13+: Info aplikasi > ⋮ > "Izinkan setelan terbatas" dulu).
3. Muncul bar melayang berisi 3 tombol (bisa digeser):
   - **Ikon kotak (canvas)**: seret di layar untuk menandai area canvas game. Ada grid sesuai ukuran kanvas untuk membantu mengepaskan.
   - **Ikon palet**: seret untuk menandai area palet warna game.
   - **Play/Pause**: mulai, jeda, lanjut. Cincin di sekeliling = progres. **Tekan lama** = berhenti dan tutup bar.
   - **Ikon stop (merah)**: hentikan gambar dan buang progres, jadi play berikutnya mulai dari awal.
4. Titik hijau kecil di ikon = area sudah diatur (tersimpan, tidak perlu diulang tiap kali).

### Gambar baru
Di aplikasi: **Hentikan** (stop + reset progres), **Reset gambar** (kosongkan gambar), atau langsung **Pilih gambar** baru. Memilih gambar baru atau menekan **Mulai** selalu membuang antrean lama.

Geser bar supaya tidak menutupi area canvas atau palet, karena ketukan akan mengenai bar.

## Build APK
**Android Studio**: File > Open folder ini, tunggu sync, lalu Build > Build APK(s).
APK ada di `app/build/outputs/apk/debug/app-debug.apk`.

**Tanpa komputer (GitHub Actions)**: upload folder ini ke repo GitHub, buka tab Actions > "Build APK" >
Run workflow. Unduh artifact `PixelGlory-debug-apk`.

## Yang dibawa dari versi Python
Palet 60 warna, geometri heksagon palet, quantizer (tajam/halus/dither Floyd-Steinberg), perencana antrean
(urutan warna, gulir palet, klik 2x), dan sinkronisasi ulang palet setelah jeda.

## Belum dibawa
Hotkey Shift+S/Shift+P (diganti tombol bar), impor/ekspor XD-Code, tema gelap/terang manual (mengikuti sistem).
