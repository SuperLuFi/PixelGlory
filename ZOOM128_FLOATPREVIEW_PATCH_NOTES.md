# PixelGlory patch: Zoom 128 + floating preview

## Basis
Patch diterapkan pada source dari `PixelGlory_Android_UI_Refresh.zip` yang diterima 2026-12-04. Arsip ini tidak menyertakan metadata Git, jadi commit `d908f47` tidak dapat diverifikasi dari ZIP.

## Perubahan
- Menambahkan `ZoomDetector.kt` dan `ZoomCalibration` untuk deteksi viewport zoom 200%, scrollbar kanan, dan verifikasi grid 128.
- Menyimpan/memuat kalibrasi zoom melalui `Session` SharedPreferences.
- Menambahkan planner dua tahap 64+64 baris, dengan aksi `VIEW` dan pemetaan koordinat tahap.
- Menyesuaikan estimasi durasi untuk dua tahap dan ukuran sel hasil kalibrasi.
- Mengubah `DrawService` agar memverifikasi posisi thumb scrollbar sebelum menggambar tiap tahap, memulihkan tahap setelah jeda, dan mengoreksi Y tahap kedua dari screenshot.
- Mengubah deteksi screenshot dan preview kalibrasi untuk mode 128; pemilihan 128 meminta zoom 200% manual.
- Menambahkan preview mengambang saat slider saturasi dan dither digeser.
- Saat menyimpan kalibrasi kanvas normal, kalibrasi zoom lama dibersihkan agar tidak dipakai silang.

## Status verifikasi
- **Diterapkan:** perubahan source di atas.
- **Terkompilasi terbatas:** `ZoomDetector.kt` dan `ExtendedPlanner.kt` berhasil dikompilasi dengan stub Android `Bitmap`/`RectF` lokal; ini bukan Android Gradle build.
- **Smoke test planner:** lolos untuk antrean dua tahap dan pemetaan baris tahap pertama/kedua pada viewport yang sama.
- **Belum diverifikasi:** `gradle assembleDebug`, integrasi Android penuh, deteksi pada screenshot game nyata, gesture scrollbar pada perangkat, akurasi tap 128, serta preview melayang pada layout perangkat.

## Catatan risiko
Detektor zoom memakai ambang warna kuning, asumsi posisi/ukuran bar, dan skor periodisitas grid dari spesifikasi Sonnet. Belum ada screenshot zoom 200% nyata yang dipakai sebagai fixture. Uji pertama sebaiknya hanya kalibrasi dan Mode Tes; jangan langsung menjalankan gambar penuh.
