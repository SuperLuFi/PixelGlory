# PixelGlory — Mode Terang/Gelap + tema Magenta

## Perubahan
- Menambahkan pilihan tema **Ikuti sistem / Terang / Gelap** dan saklar **Hitam pekat (AMOLED)**.
- Preferensi disimpan di SharedPreferences `pixelglory` dengan key `themeMode` dan `amoled`. Pembacaan key baru memakai `runCatching` dan default aman (`system`, `false`) sehingga instalasi lama tetap kompatibel.
- AppCompatDelegate menerima mode sebelum Activity membuat layout. Tema AMOLED diterapkan saat mode efektif gelap, termasuk ketika pilihan mengikuti sistem.
- Mengubah token warna `pg_*` untuk tema terang dan gelap; tema gelap reguler menggunakan #121212, tema AMOLED memakai #000000. Header menjadi polos/pucat sesuai mode.
- Memasukkan pengaturan tema pada kartu baru di bagian atas layar. ScrollY dan status kartu Lanjutan disimpan saat Activity dibuat ulang.
- Warna header/status, surface, teks, section, tombol, kartu, pill, dan drawable umum mengikuti resource tema.
- Preview melayang memakai token gelap khusus; bar DrawService tetap berupa kaca gelap agar kontras di atas game, dengan garis aksen magenta. Fungsi bar tidak diubah.
- Warna hijau/kuning/merah pada overlay analisis deteksi tetap dipertahankan sebagai kode status/hasil analisis, bukan warna dekorasi tema.

## Batas perubahan
Tidak mengubah Quantizer, planner, DrawService flow/state/timer/touch, deteksi, maupun perintah menggambar. Pada DrawService hanya warna garis aksen visual diganti dari ungu ke magenta.

## Kontras WCAG (rasio dihitung dari token hex)
Rasio teks utama / latar, aksen / latar, dan teks tombol / aksen:

| Varian | Teks utama / latar | Aksen / latar | Teks tombol / aksen |
|---|---:|---:|---:|
| Terang (#FFFAFD) | 17.0:1 | 6.46:1 | 6.66:1 (putih) |
| Gelap (#121212) | 18.7:1 | 4.79:1 | 4.92:1 (#260010) |
| Gelap AMOLED (#000000) | 21.0:1 | 5.36:1 | 4.92:1 (#260010) |

Semua pasangan yang diuji melampaui 4.5:1. Rasio dihitung dengan rumus luminansi relatif WCAG dari warna token, bukan diukur dari hasil render perangkat.

## Pemeriksaan
- XML well-formed: dijalankan pada semua 25 file XML resource/manifest — lolos.
- Pengecekan referensi resource: dilakukan secara statis; hasil awal parser menganggap sebagian `@+id` dan style bertitik sebagai belum terdeklarasi, tetapi semua ID tersebut dideklarasikan pada layout dan style PG.* di `themes.xml`. Resource framework `android.R.layout.simple_spinner_dropdown_item` memang bawaan Android.
- Pemeriksaan warna hardcode: daftar sisa dicatat di jawaban. Tidak ada warna hardcode di layout utama; sisa ada di overlay deteksi, ikon/logo, dan bar aksesibilitas yang sengaja gelap di atas game.
- Build Android/Gradle: belum dijalankan; environment tidak menyediakan Gradle/Android SDK. Karena itu ZIP ini adalah source project, bukan APK siap instal.
- Uji di HP dan runtime UI: belum dijalankan. Tidak mengklaim bebas flash/recreate issue sampai diuji pada perangkat.

## Catatan implementasi
Perubahan mode memakai Activity recreate. DrawService merupakan AccessibilityService terpisah dan tidak dihentikan oleh pemanggilan `recreate()` pada MainActivity. Gambar dipulihkan melalui alur `Session.lastImageUri` yang sudah ada. Keberlanjutan sesi gambar aktif tetap perlu uji perangkat untuk memastikan perilaku OEM.
