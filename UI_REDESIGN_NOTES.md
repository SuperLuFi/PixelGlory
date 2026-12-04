# Perapian UI Android (tema, ikon, pengaturan, jendela play)

## Tema dan ikon
- Tema Royal Violet + Emas (gelap dan terang) di `values/colors.xml` dan `values-night/colors.xml`.
- Ikon adaptif: mahkota pixel emas di atas latar ungu gelap (`drawable/ic_launcher_*`, `mipmap-anydpi-v26`), lengkap dengan lapisan monokrom untuk ikon bertema Android 13+. Logo header (`ic_logo`) memakai mahkota yang sama.

## Pengaturan
- Mode palet dinamai **Klasik · 60 warna** dan **Pro · 256 warna**. Default Pro.
- Level 1-5 memakai keterangan jumlah warna dan hanya tampil di Klasik.
- **Klasik masih dikunci** (`classicAvailable = false` di MainActivity): build ini belum punya cara mengkalibrasi palet 60 warna (hasil deteksi screenshot hanya untuk palet Pro).
- Slider teknis (Move settle, Click hold, After release, Drag hold/settle, ease-out, mode tes, metode pencocokan, jeda ketukan halus, hitung mundur) disembunyikan di **Lanjutan**.
- **Kecepatan klik** punya 5 tingkat: Sangat pelan 0,20 dtk, Pelan 0,12, Normal 0,08, Cepat 0,05, Sangat cepat 0,03 (default Normal).
- Pengaturan di-"foto" (`RunCfg`) saat Mulai dan saat lanjut dari jeda. Mengubah pengaturan saat run berjalan memunculkan pesan "berlaku saat dilanjutkan dari jeda atau Mulai berikutnya"; di luar run muncul "Tersimpan".
- Android di bawah 11: Pro ditolak dengan pesan jelas (butuh screenshot aksesibilitas).

## Jendela play
- Mode penuh: play/pause, stop, tombol − dan + (kecepatan, langsung berlaku), timer sisa waktu, tombol lipat.
- Mode mini: play, timer, tombol buka lipatan. Pilihan lipat tersimpan.
- Satu warna ikon, bentuk berbeda per tombol, latar kaca gelap ±80% opak.
- Timer: perkiraan awal dari `Estimate`, lalu dikoreksi dengan kecepatan nyata. Pause menghentikan timer, Stop mengembalikannya ke perkiraan awal, selesai menampilkan "Selesai ✓".

## Status verifikasi
- Semua XML valid, semua id/array/drawable/warna yang dipakai Kotlin ada.
- Compiler Kotlin 2.0.21 dijalankan tanpa android.jar: tidak ada kesalahan sintaks, dan tidak ada referensi yang tidak terselesaikan selain kelas Android/AndroidX.
- Belum di-build dengan Gradle dan belum diuji di perangkat.
