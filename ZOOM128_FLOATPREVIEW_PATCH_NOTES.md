# PixelGlory patch: Zoom 128 + floating preview

## Basis
Patch lanjutan ini diterapkan langsung di atas `PixelGlory_Android_Zoom128_FloatPreview_Patch.zip` (arsip terakhir sebelum perbaikan ini). Arsip tersebut tidak menyertakan metadata Git, jadi commit `d908f47` tidak dapat diverifikasi dari ZIP.

## Perubahan
- Menambahkan `ZoomDetector.kt` dan `ZoomCalibration` untuk deteksi viewport zoom 200%, scrollbar kanan, dan verifikasi grid 128.
- Menyimpan/memuat kalibrasi zoom melalui `Session` SharedPreferences.
- Menambahkan planner dua tahap 64+64 baris, dengan aksi `VIEW` dan pemetaan koordinat tahap.
- Menyesuaikan estimasi durasi untuk dua tahap dan ukuran sel hasil kalibrasi.
- Mengubah `DrawService` agar memverifikasi posisi thumb scrollbar sebelum menggambar tiap tahap, memulihkan tahap setelah jeda, dan mengoreksi Y tahap kedua dari screenshot.
- Mengubah deteksi screenshot dan preview kalibrasi untuk mode 128; pemilihan 128 meminta zoom 200% manual.
- Menambahkan Floating Image Window untuk slider saturasi dan dither. Jendela diposisikan horizontal di tengah layar, di sisi vertikal berlawanan dari slider aktif, dengan jarak target sekitar 38 dp dan dibatasi area aman status/navigation bar. Gambar diperbarui dari hasil kuantisasi terbaru.
- Saat menyimpan kalibrasi kanvas normal, kalibrasi zoom lama dibersihkan agar tidak dipakai silang.

## Status verifikasi
- **Diterapkan:** perubahan source di atas.
- **Terkompilasi terbatas:** `ZoomDetector.kt` berhasil dikompilasi dengan stub Android `Bitmap`/`RectF`; ini bukan Android Gradle build.
- **Deteksi screenshot offline:** screenshot game yang dikirim pengguna diuji setelah diskalakan ke dimensi yang tercantum pada pesan error (2712×1220). Detektor baru berhasil menemukan kanvas 128 dengan lebar 1517 px, unit 11.85 px, track Y 245..1041, dan skor grid 128 sebesar 23.69. Ini memvalidasi perbaikan kasus screenshot tersebut secara offline, bukan semua perangkat.
- **Smoke test planner dari patch sebelumnya:** antrean dua tahap dan pemetaan baris sudah pernah lolos; belum diulang pada patch ini karena planner tidak diubah.
- **Belum diverifikasi:** `gradle assembleDebug`, integrasi Android penuh, gesture scrollbar pada perangkat, akurasi tap 128, serta posisi Floating Image Window pada layout perangkat.

## Catatan risiko
Detektor zoom masih memakai ambang warna kuning, asumsi posisi/ukuran bar, dan skor periodisitas grid dari spesifikasi Sonnet. Perbaikan trek kini memakai voting multi-kolom dan mulai mengukur setelah fringe antialias di bawah thumb. Screenshot game pengguna sekarang menjadi satu fixture offline. Uji pertama di perangkat tetap sebaiknya hanya kalibrasi dan Mode Tes; jangan langsung menjalankan gambar penuh.
