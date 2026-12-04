# PixelGlory — Perbaikan AMOLED dan posisi kartu Tema

## Dasar patch
Patch ini dibuat langsung dari `PixelGlory_Theme_Magenta_LightDark.zip` yang diberikan sebagai versi terbaru. Perubahan dibatasi pada token warna tema, inisialisasi mode DayNight, warna system bars, pengaturan Tema, dan posisi kartu Tema.

**Tidak diubah:** `Quantizer.kt`, planner, `DrawService.kt`, deteksi, algoritma/fitur FAST dan ACCURATE, maupun alur gambar di service.

## Perubahan

### 1. AMOLED sekarang mengalir melalui token tema
- Ditambahkan `res/values/attrs.xml` dengan atribut `pgBg`, `pgCard`, `pgTile`, `pgStroke`, dan `pgHeader`.
- `Theme.PixelGlory` menghubungkan atribut tersebut ke warna standar (values/values-night).
- `Theme.PixelGlory.Black` menimpa token permukaan untuk AMOLED:
  - `pgBg = #000000`
  - `pgHeader = #111111`
  - `pgCard = #0B0B0B`
  - `pgTile = #171217`
  - `pgStroke = #59404D`
- Root `activity_main.xml`, bar aksi bawah, drawable permukaan (`bg_header`, `bg_tile`, `bg_field`, `bg_pill`, `bg_preview`), dan `Widget.PG.Card` kini menggunakan atribut tema, bukan warna `@color/pg_*` langsung.
- Floating preview memakai `pgCard`, sehingga tidak menyatu dengan latar AMOLED.
- Spinner dropdown memakai `?attr/pgCard`; Material surface/dialog mengikuti `colorSurface = ?attr/pgCard`.

### 2. Inisialisasi tema sebelum Activity
- Ditambahkan `PixelGloryApp : Application` dan didaftarkan lewat `android:name` di manifest.
- `PixelGloryApp.onCreate()` memuat `Session` dan menetapkan `AppCompatDelegate.setDefaultNightMode(...)` sebelum `MainActivity` dibuat.
- `MainActivity` memilih `Theme.PixelGlory.Black` sebelum `super.onCreate()` hanya bila tema efektif gelap dan preferensi AMOLED aktif.
- Pergantian mode Terang/Gelap/Ikuti sistem hanya memanggil `setDefaultNightMode`; tidak ada `recreate()` manual tambahan untuk perubahan mode. AppCompat menangani perubahan konfigurasi Activity.
- Pergantian saklar AMOLED tetap memanggil `recreate()` satu kali karena overlay tema perlu diterapkan, tanpa memanggil reset pada DrawService.
- Status bar mengambil `pgHeader`, navigation bar mengambil `pgBg`; ikon bar terang/gelap mengikuti konfigurasi UI Activity yang benar-benar aktif.
- `isEffectiveDark()` membaca `resources.configuration` milik Activity, bukan `applicationContext`. Status enabled saklar diperbarui lagi di `onResume()`.

### 3. Kartu Tema dipindah ke bawah
- Kartu Tema dipindah setelah kartu konten terakhir, tepat sebelum teks footer di dalam `ScrollView`.
- ID `spThemeMode`, `swAmoled`, dan `scrollMain` tidak berubah.
- Tidak ada spacer/ruang kosong baru di awal layar.
- Penyimpanan/pemulihan `pg_scroll_y` dan `pg_advanced_open` tetap dipertahankan. Karena posisi scroll disimpan saat Activity dibuat ulang, saat pengguna mengganti tema dari kartu paling bawah, posisi itu dipulihkan kembali.

## Nilai warna efektif

| Properti | Terang | Gelap biasa | Gelap AMOLED |
|---|---|---|---|
| Latar root | `#FFFAFD` | `#121212` | `#000000` |
| Kartu | `#FFFFFF` | `#1B1B1B` | `#0B0B0B` |
| App bar | `#F8E6F0` | `#111111` | `#111111` |
| Status bar | `#F8E6F0` | `#111111` | `#111111` |
| Navigation bar | `#FFFAFD` | `#121212` | `#000000` |
| Teks utama | `#24151C` | `#FFFFFF` | `#FFFFFF` |
| Aksen | `#B8004F` | `#F2287B` | `#F2287B` |
| Tile | `#FCEEF4` | `#252025` | `#171217` |
| Stroke | `#E7C8D7` | `#51434B` | `#59404D` |

## Rasio kontras
Perhitungan memakai rumus relative luminance WCAG 2.1 untuk warna solid yang tercantum di atas.

| Pasangan | Terang | Gelap biasa | Gelap AMOLED |
|---|---:|---:|---:|
| Teks utama / latar | 16.97:1 | 18.73:1 | 21.00:1 |
| Teks utama / kartu | 17.51:1 | 17.22:1 | 19.68:1 |
| Aksen / latar | 6.46:1 | 4.79:1 | 5.36:1 |
| Teks tombol aksen / aksen | 6.66:1 | 4.92:1 | 4.92:1 |

Semua pasangan utama tersebut melewati 4.5:1. Teks sekunder juga di atas 4.5:1 terhadap latar: 5.16:1 (terang), 8.64:1 (gelap), dan 9.68:1 (AMOLED).

## Audit grep warna hardcode

### Referensi langsung ke token permukaan lama
Perintah audit:

```sh
rg -n '@color/pg_(bg|card|tile|stroke|header_)|R\\.color\\.pg_(bg|card|tile|stroke|header_)' app/src/main
```

Hasil tersisa hanya satu lokasi, yaitu deklarasi penghubung token di `res/values/themes.xml`:

```xml
<item name="pgBg">@color/pg_bg</item>
<item name="pgCard">@color/pg_card</item>
<item name="pgTile">@color/pg_tile</item>
<item name="pgStroke">@color/pg_stroke</item>
<item name="pgHeader">@color/pg_header_start</item>
```

Ini memang disengaja: warna `values`/`values-night` adalah sumber nilai untuk atribut tema standar; layout, drawable, style kartu, dan Kotlin tidak lagi membaca warna permukaan tersebut secara langsung.

### Hardcode yang tetap dipertahankan
- `MainActivity.kt`: hijau/kuning/merah untuk indikator titik/hasil deteksi dan putih transparan untuk garis bantu deteksi. Ini warna status visual deteksi, bukan latar/kartu tema.
- `DrawService.kt`: latar translucent gelap `0xCC15101F`, stroke aksen `0x66F2287B`, dan teks `0xFFEDE9FE` pada bar melayang. Dipertahankan sengaja agar kontrol tetap terbaca di atas game dan karena DrawService diminta tidak diubah.
- `CircleIconButton.kt`: fill/outline pale lavender untuk tombol custom di bar melayang. Ini bukan latar Activity; dipertahankan bersama tampilan overlay DrawService.
- Drawable ikon/logo/launcher: putih pada ikon aksi, serta warna identitas logo/launcher yang sudah ada. Bukan permukaan aplikasi; logo/launcher memang boleh tetap.
- `ic_arrow_down.xml`: warna ikon panah tetap; bukan latar/kartu.

Tidak ada sisa `@color/pg_bg`, `pg_card`, `pg_tile`, `pg_stroke`, atau `pg_header_*` langsung pada layout/drawable/style/Kotlin selain deklarasi token tema di atas.

## Telusur skenario

1. **Pilih Gelap lalu aktifkan AMOLED:** mode malam diatur oleh AppCompat; ketika saklar diaktifkan, Activity dibuat ulang satu kali dan memilih `Theme.PixelGlory.Black` sebelum `super.onCreate()`. Root menjadi `#000000`; kartu tetap `#0B0B0B` dan app/status bar `#111111`.
2. **Pilih Terang:** `isEffectiveDark()` false; saklar AMOLED disabled. Jika preferensi AMOLED sebelumnya true, nilainya tetap tersimpan tetapi tidak diterapkan saat tema efektif terang.
3. **Ikuti sistem lalu sistem berubah ke gelap:** AppCompat `MODE_NIGHT_FOLLOW_SYSTEM` mengikuti konfigurasi sistem. Activity menerima perubahan uiMode; pada Activity baru, AMOLED overlay diterapkan bila saklar tersimpan aktif. `onResume()` memperbarui status enabled saklar.
4. **Cold start dengan pilihan tersimpan:** `PixelGloryApp` memuat preferensi dan mengatur DayNight sebelum Activity; `MainActivity` memilih overlay AMOLED sebelum `super.onCreate()`. Tidak ada perubahan mode malam yang baru dilakukan setelah `setContentView`, sehingga jalur salah-tema awal dihindari.
5. **Ganti tema saat DrawService sedang menggambar:** listener tema tidak memanggil `DrawService.resetRun()`, `stopSelf()`, atau aksi service lain. Service tidak direcreate bersama Activity. URI gambar tetap di `Session.lastImageUri`, dan `MainActivity` memuat ulang gambar dari URI tersebut saat Activity dibuat ulang. `pg_scroll_y` dan `pg_advanced_open` tetap disimpan.

Catatan: `lifecycleScope` milik Activity memang dibatalkan saat Activity direcreate; jika proses kuantisasi preview sedang berlangsung, Activity baru memuat ulang URI gambar dan memulai ulang preview. Ini bukan pemanggilan reset DrawService. Pengujian runtime diperlukan untuk memastikan perilaku pada perangkat.

## Pemeriksaan yang dijalankan

- XML well-formed: **26 file, 0 error**.
- Referensi resource pada XML: **0 referensi hilang** menurut pemeriksa lokal (memperlakukan style Widget Material3 sebagai resource eksternal dependency).
- Referensi `R.id`, `R.string`, `R.color`, `R.drawable`, `R.style`, `R.array`, `R.layout`, dan `R.xml` yang ditemukan di Kotlin: **tidak ada yang hilang** menurut pemeriksa lokal.
- Atribut tema kustom yang dipakai: `pgBg`, `pgCard`, `pgTile`, `pgStroke`, `pgHeader`; semuanya terdefinisi.
- `PixelGloryApp.kt`: berhasil dikompilasi dengan `kotlinc` memakai stub minimal untuk `Application`, `AppCompatDelegate`, dan `Session` (warning hanya parameter stub tidak terpakai).
- Grep langsung warna permukaan: hanya deklarasi token pada `themes.xml` yang tersisa.
- Mockup statis tiga palet dibuat untuk membandingkan warna terang, gelap, dan AMOLED. Mockup bukan hasil render Android.

## Belum dijalankan

- `gradle assembleDebug`: **tidak dijalankan**, karena Gradle/Android SDK tidak tersedia di lingkungan ini.
- Kompilasi penuh `MainActivity.kt` terhadap AndroidX/Material/Android SDK: belum dilakukan.
- Uji di HP, perubahan tema saat service menggambar, dan cold start visual: belum dilakukan.

**Status keluaran:** source project yang dipatch; bukan APK dan belum dinyatakan siap instal.
