# Peta recon: ElevenLabs (Android)

- **Cakupan:** Text to Speech (TTS), pemilihan suara, riwayat, dan ekspor.
- **Untuk:** pemilik NotesByAdriy. Asumsi: dibuat sebagai fitur di dalam aplikasi ini, belum dikonfirmasi.
- **Tanggal:** 2027-01-01

## Baca dulu: batasan hukum

[Kebijakan penggunaan](https://elevenlabs.io/use-policy) ElevenLabs bagian 12 melarang:

- memakai layanan atau hasil audionya untuk meneliti atau mengembangkan produk yang bersaing;
- membuat klien atau wrapper yang memberi orang lain akses di luar ketentuan;
- rekayasa balik, scraping, dan penggunaan komersial dengan paket gratis.

[Ketentuan layanan](https://elevenlabs.io/terms-of-use) juga menyebut situs web sebagai bagian dari layanan, dan mengklaim tampilan layanannya sebagai merek dagang.

Akibatnya untuk proyek ini:

1. **Jangan memakai API ElevenLabs** sebagai mesin suara aplikasi yang bersaing, kecuali ada izin tertulis.
2. **Jangan memakai akun ElevenLabs** untuk melengkapi peta ini. Akun tidak dipakai di recon ini.
3. Beberapa halaman publik situs dan dokumentasinya sudah dibaca sebelum klausul ini ditemukan. Pembacaan dihentikan setelahnya; tambahan berikutnya hanya dari Google Play.
4. Desain harus dibuat sendiri, bukan meniru tampilannya.

Ini bukan nasihat hukum. Konsultasikan sebelum menjual aplikasi.

## Sumber

| # | Sumber | URL | Isi |
|---|---|---|---|
| 1 | Google Play | https://play.google.com/store/apps/details?id=io.elevenlabs.coreapp | Deskripsi dan 8 tangkapan layar (bergambar iPhone) |
| 2 | Fitur aplikasi mobile | https://elevenlabs.io/docs/help-center/product/mobile-apps/eleven-labs-for-ios-and-android/what-features-are-available-in-the-eleven-labs-mobile-app | Fitur mobile dan khusus web |
| 3 | Panduan TTS | https://elevenlabs.io/docs/eleven-creative/playground/text-to-speech | Pengaturan, riwayat, unduhan (web) |
| 4 | Panduan pustaka suara | https://elevenlabs.io/docs/eleven-creative/voices/voice-library | Filter, contoh suara, simpan suara (web) |
| 5 | Panduan kloning | https://elevenlabs.io/docs/eleven-creative/voices/voice-cloning/instant-voice-cloning | Langkah dan persetujuan (web) |
| 6 | Panduan desain suara | https://elevenlabs.io/docs/eleven-creative/voices/voice-design | Tiga pilihan per permintaan (web) |
| 7 | Harga API | https://elevenlabs.io/pricing/api | Harga dan batas karakter |
| 8 | Dokumentasi API publik | https://elevenlabs.io/docs/api-reference/history/list | Bukti model data |

Tangkapan layar tidak disimpan di repo ini karena repo bersifat publik.

## Alur inti

Pengguna menempel naskah, memilih suara, menekan satu tombol, lalu membagikan audionya ke aplikasi edit video.

## Layar

Bukti: **lihat** = tampak di Google Play, **dok** = tertulis di dokumentasi, **duga** = tebakan.

| ID | Layar | Cara membuka | Komponen utama | State yang diketahui | Bukti |
|---|---|---|---|---|---|
| S01 | Beranda | Tab Beranda | Tombol buat baru, kartu promo, kisi proyek terbaru, avatar dengan cincin, navigasi bawah | Terisi | lihat |
| S02 | Editor naskah | Buat baru | Chip suara per blok, teks, label emosi, tambah pembicara, tombol pengaturan, tombol buat, ikon riwayat | Satu dan banyak pembicara | lihat |
| S03 | Sheet pilih suara | Ketuk chip suara | Cari, filter, chip Suara saya/Jelajahi, tambah suara, baris suara dengan hati, tombol pilih | Terisi | lihat |
| S04 | Filter suara | Ikon filter di S03 | Bahasa, aksen, gender, usia, kategori | Belum terlihat | dok (web) |
| S05 | Pengaturan suara | Ikon pengaturan di S02 | Model, stabilitas, kemiripan, gaya, kecepatan | Belum terlihat | dok (web) |
| S06 | Hasil dan pemutar | Setelah tombol buat | Putar/jeda, unduh, bagikan | Belum terlihat | dok, tata letak duga |
| S07 | Riwayat | Ikon jam di S02 | Daftar hasil, putar, unduh | Belum terlihat | ikon lihat, isi dok |
| S08 | Desain suara | Tambah suara di S03 | Kolom deskripsi, chip contoh, tombol buat suara | Kosong | lihat |
| S09 | Kloning suara instan | Tambah suara di S03 | Gelombang rekaman, waktu, ulang, jeda, lanjut | Merekam | lihat |
| S10 | Masuk | Pertama dibuka | Tidak diketahui | Belum terlihat | duga |
| S11 | Langganan dan kredit | Avatar | Sisa kredit, paket | Belum terlihat | duga |

State kosong, memuat, gagal, offline, dan kuota habis tidak ditemukan di sumber publik. Semuanya harus kita rancang sendiri.

## Alur

Jumlah ketukan adalah perkiraan dari tata letak, bukan hasil mencoba aplikasinya.

```
F01 Membuat voiceover
    S01 -> S02 -> (S03) -> S02 -> S06
    ketukan: sekitar 2 dengan suara terakhir, sekitar 4 bila ganti suara
    kasus tepi: naskah kosong, naskah terlalu panjang, offline, kuota habis

F02 Mencari dan memilih suara
    S02 -> S03 -> S04 -> S03 -> S02
    kasus tepi: tidak ada hasil, contoh gagal diputar, suara ditarik pemiliknya

F03 Dialog beberapa pembicara
    S02 -> tambah pembicara -> S03 -> S02 -> S06
    kasus tepi: blok kosong, pembicara dihapus, suara tidak cocok dengan model

F04 Membagikan atau menyimpan audio
    S06 -> lembar bagikan Android
    kasus tepi: penyimpanan penuh, aplikasi tujuan menolak format

F05 Memakai lagi hasil lama
    S02 -> S07 -> S06
    kasus tepi: riwayat kosong, berkas audio hilang

F06 Membuat suara dari deskripsi
    S03 -> S08 -> pilih satu dari tiga contoh -> S02

F07 Mengkloning suara sendiri
    S03 -> S09 -> pernyataan izin -> nama -> S02
    kasus tepi: izin mikrofon ditolak, rekaman terlalu pendek
```

## Komponen

| Komponen | Varian | State yang perlu dibuat | Dipakai di |
|---|---|---|---|
| Tombol utama | Lebar penuh, ringkas | Normal, nonaktif, memuat | S01, S02, S03, S08, S09 |
| Chip suara | Per pembicara | Normal, suara tidak tersedia | S02 |
| Label emosi | Di dalam teks | Normal, terpilih | S02 |
| Baris suara | Suara saya, jelajahi | Normal, diputar, terpilih, favorit | S03 |
| Chip filter | Ikon, teks | Aktif, tidak aktif | S03, S04 |
| Bottom sheet | Tinggi penuh | Memuat, kosong, gagal | S03, S04, S05, S08, S09 |
| Slider | Kecepatan, stabilitas | Normal, nonaktif | S05 |
| Kartu proyek | Kisi | Normal, diputar | S01 |
| Pemutar audio | Hasil, contoh suara | Memuat, putar, jeda, gagal | S03, S06, S07 |
| Perekam | Gelombang suara | Siap, merekam, jeda, izin ditolak | S09 |

## Model data (dugaan)

```
Voice         id, engine, name, description, language, accent, gender, age,
              category, preview_url, is_favorite
              bukti: S03, S04, dokumentasi API | keyakinan: tinggi

SpeechProject id, title, created_at, updated_at
              bukti: kisi proyek S01 | keyakinan: sedang

SpeechBlock   id, project_id, position, voice_id, text
              bukti: blok per pembicara S02 | keyakinan: tinggi

Generation    id, project_id, engine, model_id, character_count, settings (json),
              state, format, duration_ms, audio_path, created_at
              bukti: dokumentasi riwayat API | keyakinan: sedang

VoiceSettings speed, stability, similarity, style
              bukti: dokumentasi API | keyakinan: tinggi

Subscription  plan, credits_used, credits_limit, resets_at
              bukti: dokumentasi API | keyakinan: sedang; tidak perlu bila pengguna memakai API key sendiri
```

Relasi: SpeechProject 1-n SpeechBlock, SpeechProject 1-n Generation, Voice 1-n SpeechBlock.

## Matriks fitur

Lihat `features.csv`. Wajib: 13, sebaiknya: 9, opsional: 4, dilewati: 5.

## Patokan harga dan batas

- Model v4, v3, dan Multilingual v2: $0,08 per 1.000 karakter. Flash dan Turbo: $0,04.
- Batas v4 tidak konsisten di sumber mereka: 100.000 karakter di halaman model, 10.000 di halaman harga.

## Yang tidak bisa ditiru

- Model suara dan kualitasnya.
- Katalog suara komunitas, beserta izin para pemilik suaranya.
- Nama, logo, teks, ilustrasi, dan tampilan khasnya.

## Mesin suara pengganti

| Pilihan | Kelebihan | Kekurangan |
|---|---|---|
| TextToSpeech bawaan Android | Gratis, bisa offline, tanpa API key | Kualitas tergantung HP; tanpa kloning dan label emosi |
| API TTS lain dengan key pengguna | Lebih natural; cocok dengan pola API key yang sudah ada | Berbayar; ketentuan tiap penyedia harus dicek |
| Model open source di server sendiri | Kendali penuh | Biaya server; lisensi model dan suara harus dicek |

Saran: mulai dari suara bawaan Android, lalu tambahkan satu penyedia lewat antarmuka mesin suara yang sama.

## Ukuran

- Layar 11, alur 7, entitas 6.
- **Perkiraan: M (beberapa minggu)** untuk fitur wajib dan sebagian besar fitur sebaiknya.
- Bagian tersulit:
  1. Kualitas suara Bahasa Indonesia tanpa model ElevenLabs.
  2. Naskah panjang dan dialog: memecah teks, menggabungkan audio, melanjutkan setelah gagal.
  3. Katalog suara dari beberapa mesin dengan kemampuan berbeda.

Yang sudah ada di NotesByAdriy dan bisa dipakai lagi: penyimpanan API key terenkripsi, pola adapter penyedia AI, Room, FileProvider untuk berbagi, dan Supabase.

## Keputusan yang masih terbuka

1. Fitur di dalam NotesByAdriy (disarankan) atau aplikasi terpisah?
2. Penyedia suara kedua setelah suara bawaan Android.
