# Perbaikan preview melayang

- Jendela preview muncul begitu jari menyentuh slider Color Boost / Dither (sebelumnya baru muncul setelah slider digeser, sehingga tap atau menahan diam tidak menampilkan apa pun).
- Setelah jari dilepas, preview bertahan 0,7 dtk supaya hasil kuantisasi terbaru sempat terlihat, lalu memudar.
- Kuantisasi lama sekarang dibatalkan saat slider berubah lagi (`isCancelled` di `Quantizer.quantize`), jadi hasil terbaru tidak tertahan di belakang hitungan 128×128 yang usang.
- Posisi, jarak 56 dp, dan sisi berlawanan dari slider tidak diubah.
- Belum di-build dengan Gradle dan belum diuji di perangkat.

## Kecepatan
- Pencocokan warna Pro (LAB) kini menyaring 6 kandidat dengan jarak Lab Euclidean, lalu CIEDE2000 hanya pada 6 itu (sebelumnya 256). Hasil nyaris sama, jauh lebih cepat.
- Pencocokan RGB tidak lagi membuat array per piksel.
