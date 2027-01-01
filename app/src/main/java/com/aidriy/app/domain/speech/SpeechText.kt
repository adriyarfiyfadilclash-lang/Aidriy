package com.aidriy.app.domain.speech

import com.aidriy.app.domain.markdown.Markdown
import com.aidriy.app.domain.markdown.MarkdownInline
import com.aidriy.app.domain.markdown.MdBlock

/**
 * Prepares Indonesian text for the voice model. The model reads words well but guesses at digits
 * and symbols, so numbers, money, dates and common abbreviations are written out first.
 */
object SpeechText {

    /** Longest piece sent to the model at once (same limit as the model's reference code). */
    const val MAX_CHUNK = 300

    /** Pieces shorter than this are joined with the next paragraph: very short input sounds unstable. */
    private const val MIN_CHUNK = 80

    private val ones = listOf(
        "nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas",
    )
    private val months = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober",
        "November", "Desember",
    )
    private val scaleWords = mapOf(
        "rb" to "ribu", "ribu" to "ribu", "jt" to "juta", "juta" to "juta",
        "miliar" to "miliar", "milyar" to "miliar", "triliun" to "triliun",
    )
    private val units = mapOf(
        "km" to "kilometer", "cm" to "sentimeter", "mm" to "milimeter", "m" to "meter",
        "kg" to "kilogram", "mg" to "miligram", "g" to "gram", "gr" to "gram",
        "ml" to "mililiter", "l" to "liter", "gb" to "gigabita", "mb" to "megabita",
        "°c" to "derajat selsius",
    )
    private val abbreviations = mapOf(
        "yg" to "yang", "dgn" to "dengan", "utk" to "untuk", "tdk" to "tidak", "krn" to "karena",
        "dlm" to "dalam", "pd" to "pada", "tsb" to "tersebut", "sdh" to "sudah", "blm" to "belum",
        "jgn" to "jangan", "dll" to "dan lain-lain", "dsb" to "dan sebagainya", "dst" to "dan seterusnya",
        "dkk" to "dan kawan-kawan", "s/d" to "sampai dengan", "hlm" to "halaman", "tgl" to "tanggal",
    )

    private const val NUM = """\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?"""
    private const val START = """(?<![\p{L}\d.,])"""
    private const val END = """(?![\p{L}\d])"""

    private val urlRe = Regex("""(?:https?://|www\.)\S+""")
    private val moneyRe = Regex(
        """(?<!\p{L})(?:Rp|IDR)\.?\s*($NUM)(?:\s*(rb|ribu|jt|juta|miliar|milyar|triliun)$END)?(?:,-)?""",
        RegexOption.IGNORE_CASE,
    )
    private val dateRe = Regex("""$START(\d{1,2})[/-](\d{1,2})[/-](\d{4})$END""")
    private val isoDateRe = Regex("""$START(\d{4})-(\d{2})-(\d{2})$END""")
    private val clockRe = Regex("""$START([01]?\d|2[0-3]):([0-5]\d)$END""")
    private val spokenClockRe = Regex("""\b(pukul|jam)\s+([01]?\d|2[0-3])[.:]([0-5]\d)$END""", RegexOption.IGNORE_CASE)
    private val percentRe = Regex("""$START($NUM)\s*%""")
    private val ordinalRe = Regex("""\bke-(\d{1,9})$END""", RegexOption.IGNORE_CASE)
    private val timesRe = Regex("""$START(\d{1,9})\s?x$END""", RegexOption.IGNORE_CASE)
    private val rangeRe = Regex("""(?<=\d)\s?[-–]\s?(?=\d)""")
    private val phoneRe = Regex("""(?<![\p{L}\d.,])\+?\d{2,4}(?:-\d{3,4}){2,}$END""")
    private val scaledRe = Regex("""$START($NUM)\s?(rb|jt)$END""", RegexOption.IGNORE_CASE)
    private val unitRe = Regex("""$START($NUM)\s?(km|cm|mm|kg|mg|gr|ml|gb|mb|°c|m|g|l)$END""", RegexOption.IGNORE_CASE)
    private val negativeRe = Regex("""(?<![\p{L}\d])-(?=\d)""")
    private val numberRe = Regex(NUM)
    private val abbreviationRe = Regex(
        """(?<![\p{L}\d])(s/d|${(abbreviations.keys - "s/d").joinToString("|")})$END""",
        RegexOption.IGNORE_CASE,
    )
    private val sentenceEnd = Regex("""(?<=[.!?…])\s+""")

    /** Numbers up to 999 triliun; longer ones are read digit by digit. */
    fun numberWords(n: Long): String = when {
        n < 0 -> "minus " + numberWords(-n)
        n < 12 -> ones[n.toInt()]
        n < 20 -> ones[(n - 10).toInt()] + " belas"
        n < 100 -> join(ones[(n / 10).toInt()] + " puluh", n % 10)
        n < 200 -> join("seratus", n - 100)
        n < 1_000 -> join(ones[(n / 100).toInt()] + " ratus", n % 100)
        n < 2_000 -> join("seribu", n - 1_000)
        n < 1_000_000 -> join(numberWords(n / 1_000) + " ribu", n % 1_000)
        n < 1_000_000_000 -> join(numberWords(n / 1_000_000) + " juta", n % 1_000_000)
        n < 1_000_000_000_000 -> join(numberWords(n / 1_000_000_000) + " miliar", n % 1_000_000_000)
        else -> join(numberWords(n / 1_000_000_000_000) + " triliun", n % 1_000_000_000_000)
    }

    private fun join(head: String, rest: Long) = if (rest == 0L) head else head + " " + numberWords(rest)

    private fun digits(s: String) = s.filter(Char::isDigit).map { ones[it - '0'] }.joinToString(" ")

    /** Reads "1.250.000", "3,5", "3.5", "0812" the way an Indonesian reader would. */
    private fun spoken(raw: String): String {
        val grouped = Regex("""\d{1,3}(\.\d{3})+(,\d+)?""").matches(raw)
        val s = if (grouped) raw.replace(".", "") else raw
        val separator = s.indexOfFirst { it == ',' || it == '.' }
        val whole = if (separator < 0) s else s.substring(0, separator)
        val head = if (whole.length > 15 || (whole.length > 1 && whole[0] == '0')) digits(whole) else numberWords(whole.toLong())
        if (separator < 0) return head
        return head + (if (s[separator] == ',') " koma " else " titik ") + digits(s.substring(separator + 1))
    }

    private fun date(day: String, month: String, year: String): String? {
        val d = day.toInt()
        val m = month.toInt()
        return if (d in 1..31 && m in 1..12) "${numberWords(d.toLong())} ${months[m - 1]} ${numberWords(year.toLong())}" else null
    }

    private fun clock(hour: String, minute: String): String {
        val h = numberWords(hour.toLong())
        return if (minute == "00") h else h + " " + (if (minute[0] == '0') digits(minute) else numberWords(minute.toLong()))
    }

    /** Writes digits, symbols and abbreviations out as words. */
    fun normalize(text: String): String {
        var t = text.replace('\u00A0', ' ')
        t = urlRe.replace(t) { m -> "tautan" + m.value.takeLastWhile { it in ".,!?;:)" } }
        t = moneyRe.replace(t) { m ->
            val scale = scaleWords[m.groupValues[2].lowercase()]
            listOfNotNull(spoken(m.groupValues[1]), scale, "rupiah").joinToString(" ")
        }
        t = dateRe.replace(t) { m -> date(m.groupValues[1], m.groupValues[2], m.groupValues[3]) ?: m.value }
        t = isoDateRe.replace(t) { m -> date(m.groupValues[3], m.groupValues[2], m.groupValues[1]) ?: m.value }
        t = spokenClockRe.replace(t) { m -> m.groupValues[1] + " " + clock(m.groupValues[2], m.groupValues[3]) }
        t = clockRe.replace(t) { m -> clock(m.groupValues[1], m.groupValues[2]) }
        t = phoneRe.replace(t) { m -> m.value.split('-').joinToString(", ") { digits(it) } }
        t = percentRe.replace(t) { m -> spoken(m.groupValues[1]) + " persen" }
        t = ordinalRe.replace(t) { m -> if (m.groupValues[1] == "1") "pertama" else "ke" + numberWords(m.groupValues[1].toLong()) }
        t = rangeRe.replace(t, " sampai ")
        t = timesRe.replace(t) { m -> numberWords(m.groupValues[1].toLong()) + " kali" }
        t = scaledRe.replace(t) { m -> spoken(m.groupValues[1]) + " " + scaleWords.getValue(m.groupValues[2].lowercase()) }
        t = unitRe.replace(t) { m -> spoken(m.groupValues[1]) + " " + units.getValue(m.groupValues[2].lowercase()) }
        t = negativeRe.replace(t, "minus ")
        t = numberRe.replace(t) { m -> spoken(m.value) }
        t = abbreviationRe.replace(t) { m -> abbreviations.getValue(m.value.lowercase()) }
        return t.replace("&", " dan ").replace("+", " tambah ").replace("=", " sama dengan ")
            .replace(Regex("[ \\t]+"), " ").trim()
    }

    /** A note as it should be read aloud: no Markdown markers, code, images or dividers. */
    fun fromMarkdown(markdown: String): String =
        Markdown.parse(markdown).mapNotNull(::blockText).filter { it.isNotBlank() }.joinToString("\n\n")

    private fun blockText(block: MdBlock): String? = when (block) {
        is MdBlock.Heading -> sentence(MarkdownInline.plain(block.text))
        is MdBlock.Paragraph -> MarkdownInline.plain(block.text)
        is MdBlock.ListBlock -> block.items.joinToString("\n") { sentence(MarkdownInline.plain(it.text)) }
        is MdBlock.Quote -> fromMarkdown(block.text)
        is MdBlock.Callout -> listOf(sentence(MarkdownInline.plain(block.title)), fromMarkdown(block.text))
            .filter { it.isNotBlank() }.joinToString("\n")
        is MdBlock.Table -> (listOf(block.header) + block.rows).joinToString("\n") { row ->
            sentence(row.filter { it.isNotBlank() }.joinToString(", ") { MarkdownInline.plain(it) })
        }
        is MdBlock.Code, is MdBlock.Image, is MdBlock.Toc, MdBlock.Divider -> null
    }

    private fun sentence(s: String): String {
        val t = s.trim()
        return if (t.isEmpty() || t.last() in ".!?:;,…") t else "$t."
    }

    /** Splits into pieces of at most [max] characters, at sentence ends where possible. */
    fun split(text: String, max: Int = MAX_CHUNK): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.any(Char::isLetterOrDigit)) out += current.toString().trim()
            current.clear()
        }
        fun add(piece: String) {
            if (current.isNotEmpty() && current.length + 1 + piece.length > max) flush()
            if (current.isNotEmpty()) current.append(' ')
            current.append(piece)
        }
        for (paragraph in text.split(Regex("""\n\s*\n"""))) {
            if (current.length >= MIN_CHUNK) flush()
            for (line in paragraph.lines()) {
                // A line without end punctuation inside a paragraph is a wrapped or listed line: pause there.
                for (s in sentenceEnd.split(sentence(line)).filter { it.isNotBlank() }) {
                    if (s.length <= max) add(s) else breakLong(s, max).forEach(::add)
                }
            }
        }
        flush()
        return out
    }

    private fun breakLong(sentence: String, max: Int): List<String> {
        val out = mutableListOf<String>()
        var rest = sentence
        while (rest.length > max) {
            val window = rest.substring(0, max)
            val comma = window.lastIndexOf(", ") + 1
            val cut = when {
                comma > max / 3 -> comma
                window.lastIndexOf(' ') > 0 -> window.lastIndexOf(' ')
                else -> max
            }
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }
}
