-- Migrasi Room v5 -> v6: fitur Suara (Text to Speech).
-- Hanya lokal: tidak ada trigger sync_dirty dan tidak ada tabel Supabase baru.
-- Waktu = epoch milidetik UTC (INTEGER), id = UUID (TEXT), sama seperti tabel lain.
-- Room tidak mengenal CHECK, jadi nilai enum dijaga di kode Kotlin.

CREATE TABLE IF NOT EXISTS `speech_projects` (
  `id` TEXT NOT NULL,
  `title` TEXT NOT NULL,
  `engine` TEXT NOT NULL,            -- android | gemini
  `model_id` TEXT,                   -- NULL untuk suara bawaan Android
  `speed` REAL NOT NULL,             -- 0.5 sampai 2.0
  `pitch` REAL NOT NULL,             -- 0.5 sampai 2.0
  `note_id` TEXT,                    -- catatan asal; sengaja tanpa foreign key
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  PRIMARY KEY(`id`)
);
CREATE INDEX IF NOT EXISTS `index_speech_projects_updated_at` ON `speech_projects` (`updated_at`);
CREATE INDEX IF NOT EXISTS `index_speech_projects_note_id` ON `speech_projects` (`note_id`);

CREATE TABLE IF NOT EXISTS `speech_blocks` (
  `id` TEXT NOT NULL,
  `project_id` TEXT NOT NULL,
  `position` INTEGER NOT NULL,
  `voice_id` TEXT,                   -- NULL = suara default mesin
  `style` TEXT,                      -- gaya bicara, hanya mesin yang mendukung
  `text` TEXT NOT NULL,
  PRIMARY KEY(`id`),
  FOREIGN KEY(`project_id`) REFERENCES `speech_projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_speech_blocks_project_id_position` ON `speech_blocks` (`project_id`, `position`);

CREATE TABLE IF NOT EXISTS `speech_generations` (
  `id` TEXT NOT NULL,
  `project_id` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `engine` TEXT NOT NULL,
  `model_id` TEXT,
  `script_json` TEXT NOT NULL,       -- salinan blok dan pengaturan saat tombol ditekan
  `character_count` INTEGER NOT NULL,
  `segments_total` INTEGER NOT NULL,
  `segments_done` INTEGER NOT NULL,
  `state` TEXT NOT NULL,             -- QUEUED | RUNNING | DONE | FAILED | CANCELLED
  `error` TEXT,                      -- kode kesalahan, bukan isi naskah
  `audio_path` TEXT,                 -- diisi hanya saat DONE
  `duration_ms` INTEGER,
  `size_bytes` INTEGER,
  `created_at` INTEGER NOT NULL,
  PRIMARY KEY(`id`),
  FOREIGN KEY(`project_id`) REFERENCES `speech_projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS `index_speech_generations_project_id_created_at` ON `speech_generations` (`project_id`, `created_at`);
CREATE INDEX IF NOT EXISTS `index_speech_generations_created_at` ON `speech_generations` (`created_at`);
CREATE INDEX IF NOT EXISTS `index_speech_generations_state` ON `speech_generations` (`state`);

CREATE TABLE IF NOT EXISTS `speech_favorite_voices` (
  `engine` TEXT NOT NULL,
  `voice_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  PRIMARY KEY(`engine`, `voice_id`)
);
