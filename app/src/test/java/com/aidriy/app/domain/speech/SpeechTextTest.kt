package com.aidriy.app.domain.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    private fun check(input: String, expected: String) = assertEquals(expected, SpeechText.normalize(input))

    @Test
    fun numberWords() {
        val cases = mapOf(
            0L to "nol", 10L to "sepuluh", 11L to "sebelas", 12L to "dua belas", 20L to "dua puluh", 21L to "dua puluh satu",
            100L to "seratus", 111L to "seratus sebelas", 1_000L to "seribu", 1_945L to "seribu sembilan ratus empat puluh lima",
            2_026L to "dua ribu dua puluh enam", 1_000_000L to "satu juta", 100_000L to "seratus ribu",
        )
        cases.forEach { (n, words) -> assertEquals(words, SpeechText.numberWords(n)) }
    }

    @Test
    fun money() {
        check("Harganya Rp15.000.", "Harganya lima belas ribu rupiah.")
        check("Rp 1,5 juta", "satu koma lima juta rupiah")
        check("rp25rb aja", "dua puluh lima ribu rupiah aja")
        check("Rp1.250.000,-", "satu juta dua ratus lima puluh ribu rupiah")
    }

    @Test
    fun datesAndTimes() {
        check("Tanggal 5/12/2026", "Tanggal lima Desember dua ribu dua puluh enam")
        check("2026-08-17", "tujuh belas Agustus dua ribu dua puluh enam")
        check("pukul 08.30 pagi", "pukul delapan tiga puluh pagi")
        check("jam 19:05", "jam sembilan belas nol lima")
        check("mulai 07:00", "mulai tujuh")
    }

    @Test
    fun numbersInText() {
        check("naik 25% dan 3,5 kali", "naik dua puluh lima persen dan tiga koma lima kali")
        check("5-10 menit", "lima sampai sepuluh menit")
        check("lari 2x sejauh 5 km", "lari dua kali sejauh lima kilometer")
        check("hari ke-3", "hari ketiga")
        check("suhu -5", "suhu minus lima")
        check("HP 0812-3456-7890", "HP nol delapan satu dua, tiga empat lima enam, tujuh delapan sembilan nol")
        check("versi 3.5", "versi tiga titik lima")
        check("Ada 3. Lalu 4, lalu 5.", "Ada tiga. Lalu empat, lalu lima.")
    }

    @Test
    fun abbreviationsAndLinks() {
        check("yg baik, dll.", "yang baik, dan lain-lain.")
        check("buka https://contoh.id/a?b=1.", "buka tautan.")
        check("kopi & teh", "kopi dan teh")
        check("buku-buku itu", "buku-buku itu")
    }

    @Test
    fun hugeNumbersDoNotCrash() {
        assertTrue(SpeechText.normalize("99999999999999999999999").startsWith("sembilan sembilan"))
    }

    @Test
    fun markdownIsReadWithoutMarkers() {
        val text = SpeechText.fromMarkdown("# Judul\n\n**Tebal** dan *miring*.\n\n- satu\n- dua\n\n```kotlin\nval x = 1\n```\n\n---")
        assertEquals("Judul.\n\nTebal dan miring.\n\nsatu.\ndua.", text)
    }

    @Test
    fun splitKeepsEveryWordWithinTheLimit() {
        val text = (1..60).joinToString(" ") { "Kalimat nomor sekian ini cukup panjang, untuk diuji." } + "\n\n" + "kata ".repeat(200)
        val chunks = SpeechText.split(text)
        assertTrue(chunks.all { it.length <= SpeechText.MAX_CHUNK })
        val words = { s: String -> s.split(Regex("\\W+")).filter { it.isNotBlank() } }
        assertEquals(words(text), words(chunks.joinToString(" ")))
    }

    @Test
    fun splitIgnoresTextWithoutWords() {
        assertEquals(emptyList<String>(), SpeechText.split("  ...\n\n!!"))
        assertEquals(listOf("Halo dunia."), SpeechText.split("Halo dunia"))
    }

    @Test
    fun longWordWithoutSpacesIsCut() {
        assertEquals(listOf(300, 300, 101), SpeechText.split("a".repeat(700)).map { it.length })
    }
}
