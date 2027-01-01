# Arsitektur: fitur Suara di NotesByAdriy

Membangun ulang fungsi inti Text to Speech dari `recon.md` dengan kode, tampilan, dan teks sendiri. Nama "Suara" masih sementara.

## Keputusan utama

1. **Di dalam NotesByAdriy**, bukan aplikasi baru. Dibuka dari menu samping, akses cepat Beranda, dan menu catatan. Navigasi bawah tetap 5 tab.
2. **Tanpa server sendiri.** HP memanggil mesin suara langsung. Tidak ada rute API milik kita.
3. **Mesin pertama: TextToSpeech bawaan Android.** Gratis, tanpa API key.
4. **Mesin kedua: Gemini TTS** dengan API key pengguna yang sudah bisa disimpan aplikasi.
5. **API ElevenLabs tidak dipakai** karena larangan di kebijakan mereka (lihat `recon.md`).
6. **Hasil audio hanya lokal.** Supaya ikut cadangan dan sinkronisasi, pengguna menekan "Simpan ke Berkas".

## Stack

| Lapisan | Pilihan | Alasan |
|---|---|---|
| UI | Kotlin, Jetpack Compose, Material 3 | Sudah dipakai |
| Database | Room v6 (sekarang v5) | Sudah dipakai, migrasi tanpa hapus data |
| Mesin suara 1 | `android.speech.tts.TextToSpeech` | Bawaan Android |
| Mesin suara 2 | Gemini TTS lewat HTTPS | Mendukung Bahasa Indonesia, gaya bicara, dan dua pembicara |
| Pekerjaan latar | WorkManager | Sudah dipakai; lanjut setelah aplikasi ditutup |
| Encode audio | `MediaCodec` + `MediaMuxer`, AAC dalam M4A | Bawaan Android; sekitar 0,5 MB per menit pada 64 kbps |
| Pemutar | `MediaPlayer` | Cukup untuk putar, jeda, geser; tanpa dependensi baru |
| Penyimpanan key | `SecretStore` (Android Keystore) | Sudah dipakai |
| Login, bayar, email | Tidak ada untuk fitur ini | Pengguna memakai key sendiri |

Tidak ada dependensi Gradle baru.

### Mengapa Gemini, bukan OpenAI

| | Gemini TTS | OpenAI TTS |
|---|---|---|
| Bahasa Indonesia | Tercantum resmi | Ada, tetapi suara dioptimalkan untuk Inggris |
| Dua pembicara | Dalam satu permintaan | Tidak ditemukan di panduan yang dibaca |
| Kuota gratis | Ada | Tidak ditemukan di panduan yang dibaca |
| Arah ke depan | Model TTS aktif | Panduannya menyarankan Realtime API untuk integrasi baru |

Ketentuan Gemini yang berpengaruh ([sumber](https://ai.google.dev/gemini-api/terms)):

- Pengguna API minimal 18 tahun, dan aplikasi tidak boleh ditujukan untuk anak di bawah 18.
- API ditujukan untuk pengembang dengan tujuan profesional atau bisnis, bukan pemakaian konsumen. **Cek ulang sebelum merilis ke publik dengan pola API key pengguna.**
- Pada kuota gratis, Google memakai isi kiriman untuk pengembangan produk dan peninjau manusia bisa membacanya. Jangan mengirim catatan pribadi lewat kuota gratis.
- Di EEA, Swiss, dan Inggris hanya layanan berbayar yang boleh dipakai dalam aplikasi untuk pengguna.

## Struktur kode

```
domain/speech/
  SpeechModels.kt        Project, Block, Generation, VoiceInfo, EngineCapabilities
  SpeechEngine.kt        antarmuka mesin suara
  ScriptSplitter.kt      memecah naskah per kalimat (Kotlin murni, unit test)
  MarkdownToSpeech.kt    catatan -> teks yang enak dibaca (memakai parser Markdown yang ada)
data/speech/
  AndroidTtsEngine.kt    synthesizeToFile -> PCM
  GeminiTtsEngine.kt     HTTPS -> PCM
  PcmAudio.kt            baca header WAV, mono, resample ke 24 kHz, jeda antarblok
  AacEncoder.kt          PCM -> M4A
  SpeechRepository.kt    satu-satunya akses ke tabel speech_*
  SpeechWorker.kt        menjalankan satu Generation
ui/speech/
  SpeechHomeScreen, SpeechEditorScreen, VoiceSheet, VoiceSettingsSheet, ResultSheet
```

```kotlin
interface SpeechEngine {
    val id: SpeechEngineId
    suspend fun voices(): SpeechResult<List<VoiceInfo>>
    suspend fun capabilities(): EngineCapabilities
    /** Satu segmen naskah menjadi PCM 16-bit mono di [target]. Bisa dibatalkan. */
    suspend fun synthesize(segment: SpeechSegment, target: File): SpeechResult<PcmInfo>
}
```

`EngineCapabilities` menentukan kontrol mana yang tampil. Kontrol yang tidak didukung mesin disembunyikan, bukan dipalsukan:

| Kemampuan | Android | Gemini |
|---|---|---|
| Offline | Ya, bila data suara terpasang | Tidak |
| Slider kecepatan dan nada | Ya | Tidak; tempo lewat gaya bicara |
| Gaya bicara | Tidak | Ya |
| Banyak pembicara | Ya, disintesis per blok | Ya, disintesis per blok |
| Filter bahasa | Ya | Tidak perlu, bahasa dikenali otomatis |
| Filter gender | Tidak ada datanya | Hanya jika metadata resmi tersedia |
| Batas per segmen | `getMaxSpeechInputLength()` | Ditetapkan sendiri, mulai 2.000 karakter |

Sintesis per blok dipilih untuk kedua mesin supaya tidak terikat batas dua pembicara per permintaan Gemini.

## Skema

Empat tabel baru, lihat `schema.sql`. Aturan akses: data hanya ada di HP, dan cuma `SpeechRepository` yang menyentuh tabelnya.

| Tabel | Isi |
|---|---|
| `speech_projects` | Naskah beserta mesin, model, kecepatan, nada |
| `speech_blocks` | Blok teks per pembicara |
| `speech_generations` | Riwayat hasil dan status pekerjaan |
| `speech_favorite_voices` | Suara favorit per mesin |

- Daftar suara tidak disimpan di database. Selalu dibaca dari mesin, karena bisa berubah saat pengguna memasang data suara.
- `script_json` membekukan naskah saat tombol ditekan, jadi mengedit naskah tidak mengubah hasil yang sedang dibuat.
- `note_id` tanpa foreign key. Pemulihan cadangan menghapus semua catatan lalu memasukkannya lagi dengan id yang sama; `ON DELETE SET NULL` akan memutus hubungannya.

### Berkas

```
files/suara/<generationId>.m4a          hasil akhir
cache/suara/<generationId>/<n>.pcm      segmen sementara, dihapus setelah selesai
```

`file_paths.xml` perlu entri `suara/` agar hasil bisa dibagikan.

## API

Tidak ada endpoint milik sendiri. Operasi `SpeechRepository`:

| Operasi | Fungsi | Alur |
|---|---|---|
| `createProject(text?, noteId?)` | Naskah baru, kosong atau dari catatan | F01 |
| `saveBlocks(projectId, blocks)` | Simpan otomatis, satu transaksi | F01, F03 |
| `voices(engine, query, filter)` | Daftar dan pencarian suara | F02 |
| `previewVoice(voice)` | Contoh kalimat pendek, disimpan di cache | F02 |
| `toggleFavorite(engine, voiceId)` | Favorit | F02 |
| `generate(projectId)` | Bekukan naskah, buat baris, antrekan worker | F01 |
| `cancel(id)` / `retry(id)` | Batal; ulangi dari segmen yang gagal | F01 |
| `observeHistory()` | Riwayat | F05 |
| `rename(id)` / `delete(id)` | Baris dulu, lalu berkas | F05 |
| `exportTo(id, uri, format)` | M4A atau WAV ke lokasi pilihan pengguna | F04 |
| `saveToFiles(id)` | Salin ke Berkas; ikut sinkronisasi | F04 |

API luar yang dipakai, sesuai [dokumentasi resmi](https://ai.google.dev/gemini-api/docs/speech-generation):

| Method dan path | Input | Output |
|---|---|---|
| `POST generativelanguage.googleapis.com/v1beta/interactions` | model, teks, gaya, nama suara; key di header `x-goog-api-key` | Audio base64, diminta sebagai PCM 24 kHz |

ID model bawaan `gemini-3.8-flash-tts`, bisa diubah pengguna. Bentuk responsnya belum diuji dengan key sungguhan.

Pekerjaan latar: `SpeechWorker`, satu unique work per hasil, tanpa jadwal. Tidak ada webhook.

## Status pembuatan audio

```
QUEUED -> RUNNING -> DONE
             |-> FAILED     (bisa diulang dari segmen terakhir)
             |-> CANCELLED
```

## Bagian yang rawan

- **Proses mati di tengah jalan:** WorkManager membatasi pekerjaan biasa sekitar 10 menit. Worker melewati segmen yang sudah selesai saat dijalankan lagi. Segmen ditulis ke berkas `.tmp`, lalu diganti nama setelah utuh.
- **Biaya ganda:** tombol dinonaktifkan selama ada pekerjaan aktif. Segmen yang sudah berhasil tidak diminta ulang. Jika koneksi putus setelah Gemini memproses tetapi sebelum jawaban tiba, segmen itu bisa ditagih lagi.
- **Persetujuan pengiriman:** sebelum memakai Gemini pertama kali, dan setiap kali naskah berasal dari catatan, tampilkan bahwa teks dikirim ke Google.
- **Keluar akun:** `SyncManager.wipeLocalData()` mengosongkan semua tabel, tetapi hanya menghapus berkas di `berkas/`. Folder `suara/` dan cache-nya harus ikut dihapus, dan worker dibatalkan dulu.
- **Peringatan data lokal:** `SyncManager.hasLocalData()` perlu ikut menghitung naskah suara.
- **Suara tidak tersedia:** mesin bawaan bisa tidak punya Bahasa Indonesia atau datanya belum diunduh. Tampilkan tombol ke pengaturan suara Android.
- **Visibilitas paket Android 11+:** manifest butuh `<queries>` dengan `android.intent.action.TTS_SERVICE`.
- **Sample rate berbeda:** tiap suara bisa punya rate berbeda, jadi semua dinormalkan ke 24 kHz mono sebelum digabung.
- **Memori:** PCM dialirkan dari berkas. Satu jam PCM sekitar 173 MB, jadi ruang kosong diperiksa sebelum mulai.
- **Ukuran berkas:** Berkas menolak lebih dari 100 MB. M4A aman untuk sekitar 3 jam, WAV hanya sekitar 36 menit.
- **Format:** Android tidak punya encoder MP3 bawaan, jadi ekspornya M4A dan WAV.
- **Batas kuota Gemini:** tunggu lalu coba lagi secara bertahap, maksimal 3 kali, kemudian `FAILED` dengan pesan jelas.
- **Log:** isi naskah dan API key tidak pernah dicatat.
- **Audio buatan AI:** layar hasil menandai bahwa suaranya sintetis.

## Urutan kerja

### 1. Irisan vertikal: bukti jalan
- Layar: S02 dan S06 versi sederhana, satu blok, suara default Android.
- Data: migrasi v6, `SpeechWorker`, pemecah naskah, encoder M4A.
- Selesai bila: teks Indonesia menjadi M4A yang bisa diputar dan dibagikan, dalam mode pesawat jika data suara terpasang.

### 2. Fitur wajib
- S03 dan S04: pilih, cari, filter, dan contoh suara.
- S05: kecepatan. S07: riwayat. Simpan ke perangkat.
- Penghitung karakter; semua state kosong, gagal, dan offline.
- Pembersihan saat keluar akun.

### 3. Fitur sebaiknya
- "Jadikan audio" dari catatan, simpan ke Berkas, favorit, ganti nama, ekspor WAV.
- Dialog banyak pembicara dan S01.
- Gemini TTS: pilihan model, gaya bicara, layar persetujuan.

### 4. Opsional
- Desain suara lewat Gemini (S08). Kloning (S09) ditunda sampai aturan izin dan verifikasinya jelas.

### 5. Perbaikan dari replica-entrepreneur

## Pengujian

| Jenis | Yang diuji |
|---|---|
| Unit | Pemecah naskah, Markdown ke ucapan, PCM dan header WAV, mesin status, parser respons Gemini |
| Instrumented | Migrasi v5 ke v6 tanpa kehilangan catatan, hapus berantai, encoder M4A, lanjut setelah worker dihentikan |
| Manual di HP | Kualitas suara Indonesia, mode pesawat, berbagi ke aplikasi edit video |

Mesin palsu (`FakeSpeechEngine`) dipakai di CI, karena emulator belum tentu punya suara Indonesia.

### Syarat sebelum menulis migrasi v6

Repo ini belum menyimpan ekspor skema Room (`app/schemas` tidak ada; CI mengirimnya ke branch `ci-schemas`). Ambil `5.json` dari branch itu dan commit, supaya migrasi v5 ke v6 bisa diuji terhadap skema v5 yang sebenarnya.

`schema.sql` sudah dijalankan di SQLite desktop: empat tabel terbentuk dan hapus berantai berfungsi. Kecocokannya dengan entity Room baru terbukti saat build dan `MigrationTest` lulus.
