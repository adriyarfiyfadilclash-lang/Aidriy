# Arsitektur: fitur Suara di NotesByAdriy

Fungsi inti Text to Speech dari `recon.md`, dibuat dengan kode, tampilan, dan teks sendiri.

## Keputusan

Pemilik proyek meminta yang gratis, suaranya natural, banyak pilihan suara Indonesia, dan bukan suara robot atau Google.

| Pilihan | Hasil | Alasan |
|---|---|---|
| **Supertonic 3** di HP | Dipakai | Gratis tanpa kuota dan tanpa API key, mendukung Bahasa Indonesia, 10 suara (5 wanita, 5 pria), tanpa internet setelah diunduh |
| Suara bawaan Android | Dibatalkan | Umumnya suara Google, kualitas berbeda di tiap HP |
| Gemini TTS | Dibatalkan | Suara Google, kuota gratisnya memakai teks pengguna |
| Azure Speech | Tidak dipakai | Butuh akun dan key; gratisnya dibatasi 500.000 karakter per bulan |
| ElevenLabs | Tidak dipakai | Larangan di kebijakan mereka (lihat `recon.md`) |

Lisensi model: OpenRAIL-M. Boleh komersial, dengan larangan penggunaan tertentu yang wajib diteruskan ke pengguna. Dialog unduh memuat ringkasan dan tautannya. Model diunduh dari Hugging Face, tidak disertakan dalam APK.

## Stack

Kotlin, Compose, ONNX Runtime 1.26.0 (satu-satunya dependensi baru), `MediaCodec` + `MediaMuxer` untuk M4A, `MediaPlayer` untuk memutar. Tanpa server, tanpa login, tanpa perubahan database.

## Kode

| Berkas | Tugas |
|---|---|
| `domain/speech/SpeechText.kt` | Angka, uang, tanggal, singkatan menjadi kata; catatan Markdown menjadi teks; pemecahan per kalimat |
| `data/speech/SupertonicEngine.kt` | Menjalankan model |
| `data/speech/VoiceModelStore.kt` | Unduh 145 MB (139 MiB) sekali, bisa dilanjutkan, cek SHA-256 |
| `data/speech/AacWriter.kt` | Menulis M4A |
| `data/speech/SpeechRepository.kt` | Antrean satu pekerjaan, daftar hasil, simpan ke Berkas |
| `ui/speech/` | Satu layar: teks, suara, kecepatan, hasil |

## Data

Tidak ada tabel baru, jadi tidak ada risiko migrasi. Setiap hasil adalah dua berkas:

```
files/suara/<id>.m4a     audio
files/suara/<id>.json    judul, suara, durasi, waktu
files/suara_model/       model yang diunduh
```

Hasil hanya ada di HP. "Simpan ke Berkas" menyalinnya ke Berkas sehingga ikut cadangan dan sinkronisasi. Keluar akun dengan hapus data ikut menghapus `suara/`.

## Batasan saat ini

- Pekerjaan berjalan selama aplikasi hidup. Jika Android menutup aplikasi, rekaman yang sedang dibuat hilang; unduhan model dilanjutkan dari posisi terakhir.
- Maksimal 10.000 karakter per rekaman.
- Satu suara per rekaman; dialog dua orang belum ada.
- Singkatan yang dieja (misalnya KTP) dan angka Romawi belum diatur khusus.
- Kecepatan di HP sungguhan belum diukur.

## Berikutnya

1. Dialog banyak suara, ganti nama, ekspor WAV.
2. Foreground service untuk naskah panjang.
