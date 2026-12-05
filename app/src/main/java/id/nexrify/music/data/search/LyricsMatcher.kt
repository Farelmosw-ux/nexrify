package id.nexrify.music.data.search

import java.text.Normalizer

/**
 * Lyrics Matching Engine (logika murni, tanpa Android, bisa diuji dengan JUnit).
 *
 * Yang dikerjakan:
 *  - exact lyric matching       : frasa kueri persis ada di satu baris atau beberapa baris berurutan,
 *  - partial lyric matching     : sebagian kata kueri ada di jendela 1..3 baris,
 *  - phrase similarity          : kata kueri muncul berurutan dan berdekatan (rentetan terpanjang) bernilai lebih,
 *  - keyword relevance          : kata isi (bukan kata sambung) bernilai lebih besar dari kata umum,
 *  - case-insensitive           : semua dinormalkan ke huruf kecil tanpa aksen,
 *  - abaikan tanda baca/spasi   : "I wanna be, yours!!" sama dengan "i  wanna   be yours",
 *  - toleransi salah ketik      : jarak edit 1 (kata 4-7 huruf) atau 2 (8+ huruf), transposisi dihitung satu,
 *  - kata terakhir sebagai awalan: saat pengguna masih mengetik ("i wanna be you" cocok dengan "yours"),
 *  - kombinasi judul + artis + lirik: kata kueri yang sudah dijelaskan judul/artis tidak wajib ada di lirik.
 *
 * Tidak ada data di sini. Skor hanya dihitung dari teks yang diberikan pemanggil; tidak ada lirik atau judul karangan.
 */
object LyricsMatcher {

    /** Skor minimum agar lirik dianggap cocok dengan kueri. */
    const val MIN_LYRIC_SCORE = 0.50

    enum class Kind {
        /** Frasa kueri persis ada di lirik. */
        EXACT_LYRIC,
        /** Sebagian kueri / mirip frasa ada di lirik. */
        PARTIAL_LYRIC,
        /** Kueri cocok dengan judul. */
        TITLE,
        /** Kueri cocok dengan nama artis. */
        ARTIST,
        /** Sebagian kueri dijelaskan judul/artis, sisanya cocok di lirik. */
        COMBINED,
        NONE
    }

    /** Lirik yang sudah disiapkan (token per baris) supaya pencarian berulang tidak menormalkan ulang. */
    class Doc(val lines: List<String>, internal val tokens: List<List<String>>) {
        val isEmpty: Boolean get() = tokens.none { it.isNotEmpty() }
    }

    data class Match(
        /** 0..1. */
        val score: Double,
        val kind: Kind,
        /** Satu sampai dua baris asli sebagai potongan yang cocok (hanya kalau kecocokan berasal dari lirik). */
        val snippet: List<String> = emptyList(),
        /** Indeks baris pertama potongan di lirik, -1 kalau tidak ada. */
        val lineIndex: Int = -1,
        /** Berapa baris berbeda yang sama kuat cocoknya (bait yang berulang). */
        val occurrences: Int = 0
    ) {
        val isLyricBased: Boolean get() = kind == Kind.EXACT_LYRIC || kind == Kind.PARTIAL_LYRIC || kind == Kind.COMBINED
    }

    private val STOP_WORDS = setOf(
        // Inggris
        "the", "a", "an", "i", "you", "me", "my", "we", "he", "she", "it", "to", "of", "in", "on", "and", "is", "am", "are", "be",
        "so", "do", "oh", "yeah", "na", "la", "im", "ill", "its", "that", "this", "for", "with", "at", "or", "but", "if",
        // Indonesia
        "yang", "dan", "di", "ke", "aku", "kamu", "dia", "ku", "mu", "itu", "ini", "dengan", "untuk", "dari", "ada", "tak", "kau"
    )

    // ---------------------------------------------------------------- normalisasi

    /** Huruf kecil, tanpa aksen, tanda baca jadi spasi (apostrof dihapus: "don't" menjadi "dont"), spasi berlebih dirapikan. */
    fun normalize(s: String): String {
        if (s.isEmpty()) return ""
        val noMarks = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
        val sb = StringBuilder(noMarks.length)
        for (ch in noMarks.lowercase()) {
            when {
                ch == '\'' || ch == '’' || ch == '‘' || ch == '`' -> {}
                ch.isLetterOrDigit() -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString().replace(SPACES, " ").trim()
    }

    fun tokenize(s: String): List<String> = normalize(s).let { if (it.isEmpty()) emptyList() else it.split(' ') }

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")

    fun prepare(lines: List<String>): Doc {
        val kept = lines.filter { tokenize(it).isNotEmpty() }
        return Doc(kept, kept.map { tokenize(it) })
    }

    fun prepare(plainText: String): Doc = prepare(plainText.lines())

    // ---------------------------------------------------------------- kemiripan kata

    /** Jarak edit terbatas (Damerau-Levenshtein versi OSA). Mengembalikan max+1 kalau melebihi batas. */
    internal fun editDistance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    private fun typoBudget(len: Int): Int = when {
        len < 4 -> 0
        len < 8 -> 1
        else -> 2
    }

    /**
     * Seberapa mirip dua kata: 1.0 sama, [FUZZY] salah ketik kecil, [PREFIX] awalan (hanya kalau [allowPrefix]), 0 tidak cocok.
     */
    private const val FUZZY = 0.85
    private const val PREFIX = 0.9

    internal fun tokenSim(q: String, t: String, allowPrefix: Boolean): Double {
        if (q == t) return 1.0
        if (allowPrefix && q.length >= 3 && t.length > q.length && t.startsWith(q)) return PREFIX
        val budget = typoBudget(minOf(q.length, t.length))
        if (budget == 0) return 0.0
        return if (editDistance(q, t, budget) <= budget) FUZZY else 0.0
    }

    private fun weight(token: String): Double = if (token in STOP_WORDS || token.length <= 1) 0.4 else 1.0

    // ---------------------------------------------------------------- pencocokan jendela

    private class WindowScore(val score: Double, val matchedWeight: Double)

    /**
     * Nilai satu jendela token terhadap kueri.
     * - cov  : bobot kata kueri yang ditemukan (kata isi bernilai lebih dari kata umum, salah ketik sedikit lebih kecil),
     * - run  : rentetan terpanjang kata kueri yang muncul berurutan dan berdekatan (kemiripan frasa).
     * Kecocokan hanya kata umum ("the", "i", "you") dibatasi rendah supaya tidak mengalahkan kata isi.
     */
    private fun scoreWindow(q: List<String>, window: List<String>, lastIsPrefix: Boolean): WindowScore {
        if (q.isEmpty() || window.isEmpty()) return WindowScore(0.0, 0.0)
        val totalW = q.sumOf { weight(it) }
        // sim[i][j] = kemiripan token kueri i dengan token jendela j
        val sim = Array(q.size) { i ->
            DoubleArray(window.size) { j -> tokenSim(q[i], window[j], lastIsPrefix && i == q.lastIndex) }
        }
        var covW = 0.0
        var contentHit = false
        for (i in q.indices) {
            val best = sim[i].maxOrNull() ?: 0.0
            if (best > 0.0) {
                covW += weight(q[i]) * best
                if (weight(q[i]) >= 1.0) contentHit = true
            }
        }
        val cov = covW / totalW
        // Rentetan berurutan: kata kueri i, i+1, ... cocok dengan kata jendela j, j+1, ...
        var bestRun = 0.0
        for (i in q.indices) for (j in window.indices) {
            var k = 0
            var w = 0.0
            while (i + k < q.size && j + k < window.size && sim[i + k][j + k] > 0.0) {
                w += weight(q[i + k]) * sim[i + k][j + k]
                k++
            }
            if (w > bestRun) bestRun = w
        }
        val run = bestRun / totalW
        var score = 0.5 * cov + 0.5 * run
        if (!contentHit && q.any { weight(it) >= 1.0 }) score = minOf(score, 0.35)
        return WindowScore(score.coerceIn(0.0, 1.0), covW)
    }

    private fun containsPhrase(hay: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || needle.size > hay.size) return false
        for (s in 0..hay.size - needle.size) {
            var ok = true
            for (k in needle.indices) if (hay[s + k] != needle[k]) { ok = false; break }
            if (ok) return true
        }
        return false
    }

    /**
     * Cocokkan [queryTokens] dengan isi lirik. Jendela 1..3 baris berurutan dicoba (frasa sering melintasi baris).
     * Mengembalikan null kalau tidak ada yang melewati [MIN_LYRIC_SCORE].
     */
    fun matchLyrics(queryTokens: List<String>, doc: Doc, lastIsPrefix: Boolean = true): Match? {
        if (queryTokens.isEmpty() || doc.isEmpty) return null
        var best = 0.0
        var bestStart = -1
        var bestLen = 1
        var exact = false
        val scores = ArrayList<Pair<Int, Double>>()
        val n = doc.tokens.size
        for (start in 0 until n) {
            var joined = ArrayList<String>()
            for (len in 1..3) {
                val idx = start + len - 1
                if (idx >= n) break
                joined = ArrayList(joined).also { it.addAll(doc.tokens[idx]) }
                val isExact = containsPhrase(joined, queryTokens)
                val sc = if (isExact) 1.0 - (len - 1) * 0.02 else scoreWindow(queryTokens, joined, lastIsPrefix).score
                // Jendela yang lebih panjang hanya menang kalau benar benar lebih baik (hindari mengencerkan potongan).
                if (sc > best + 1e-9 || (isExact && !exact && sc >= best)) {
                    best = sc; bestStart = start; bestLen = len; exact = isExact
                }
                if (sc >= MIN_LYRIC_SCORE && len == 1) scores.add(start to sc)
            }
        }
        // Satu kata saja terlalu lemah untuk disebut "lirik persis": batasi.
        if (queryTokens.size == 1) best = minOf(best, 0.62)
        if (best < MIN_LYRIC_SCORE || bestStart < 0) return null
        // Kueri yang seluruhnya kata umum ("the you") hanya sah kalau frasanya persis ada; tebakan parsial terlalu longgar.
        if (!exact && queryTokens.none { weight(it) >= 1.0 }) return null
        // Bait berulang (chorus): sedikit bonus bila baris lain juga sama kuatnya.
        val repeats = scores.count { it.second >= best - 0.05 }
        val bonus = if (repeats > 1) minOf(0.04, 0.01 * (repeats - 1)) else 0.0
        val finalScore = minOf(1.0, best + bonus)
        // Potongan: baris yang cocok, plus baris sesudahnya kalau pendek, maksimal 2 baris dan ~160 karakter.
        val snippetEnd = minOf(doc.lines.size, bestStart + maxOf(bestLen, 1))
        val snippet = ArrayList<String>()
        var chars = 0
        for (i in bestStart until snippetEnd) {
            if (snippet.size >= 2) break
            val l = doc.lines[i].trim()
            if (chars + l.length > 160 && snippet.isNotEmpty()) break
            snippet.add(l); chars += l.length
        }
        return Match(
            score = finalScore,
            kind = if (exact) Kind.EXACT_LYRIC else Kind.PARTIAL_LYRIC,
            snippet = snippet,
            lineIndex = bestStart,
            occurrences = maxOf(1, repeats)
        )
    }

    // ---------------------------------------------------------------- metadata

    /** Kata kueri (indeks) yang dijelaskan oleh [metaTokens] (judul atau artis). */
    private fun coveredBy(q: List<String>, metaTokens: List<String>, lastIsPrefix: Boolean): Set<Int> {
        val out = HashSet<Int>()
        for (i in q.indices) {
            val allowPrefix = lastIsPrefix && i == q.lastIndex
            if (metaTokens.any { tokenSim(q[i], it, allowPrefix) > 0.0 }) out += i
        }
        return out
    }

    /**
     * Nilai satu lagu terhadap kueri dari judul, artis, dan (kalau ada) lirik.
     * [doc] null = lirik belum/tidak tersedia; hasilnya hanya bisa berbasis judul/artis dan TIDAK PERNAH mengaku cocok di lirik.
     */
    fun matchTrack(query: String, title: String, artist: String, doc: Doc?, lastIsPrefix: Boolean = true): Match {
        val q = tokenize(query)
        if (q.isEmpty()) return Match(0.0, Kind.NONE)
        val titleTokens = tokenize(title)
        val artistTokens = tokenize(artist)

        val inTitle = coveredBy(q, titleTokens, lastIsPrefix)
        val inArtist = coveredBy(q, artistTokens, lastIsPrefix)
        val inMeta = inTitle + inArtist
        val metaW = inMeta.sumOf { weight(q[it]) } / q.sumOf { weight(it) }

        // 1) Kecocokan lirik penuh.
        val lyric = doc?.let { matchLyrics(q, it, lastIsPrefix) }

        // 2) Kombinasi: sebagian kata dijelaskan judul/artis, sisanya dicari di lirik.
        var combined: Match? = null
        if (doc != null && inMeta.isNotEmpty() && inMeta.size < q.size) {
            val rest = q.filterIndexed { i, _ -> i !in inMeta }
            val restMatch = matchLyrics(rest, doc, lastIsPrefix && (q.lastIndex !in inMeta))
            if (restMatch != null) {
                val restW = rest.sumOf { weight(it) } / q.sumOf { weight(it) }
                val sc = metaW + restW * restMatch.score
                combined = restMatch.copy(score = minOf(1.0, sc), kind = Kind.COMBINED)
            }
        }

        // 3) Judul/artis saja.
        val titleScore = if (inTitle.isNotEmpty()) {
            val w = inTitle.sumOf { weight(q[it]) } / q.sumOf { weight(it) }
            val exactTitle = normalize(title) == q.joinToString(" ")
            if (exactTitle) 1.0 else w * 0.9
        } else 0.0
        val artistScore = if (inArtist.isNotEmpty()) inArtist.sumOf { weight(q[it]) } / q.sumOf { weight(it) } * 0.8 else 0.0
        val metaOnlyScore = maxOf(titleScore, artistScore, if (inMeta.size == q.size) metaW * 0.9 else metaW * 0.7)
        val metaKind = if (titleScore >= artistScore && inTitle.isNotEmpty()) Kind.TITLE else if (inArtist.isNotEmpty()) Kind.ARTIST else Kind.NONE

        val candidates = listOfNotNull(
            lyric,
            combined,
            if (metaKind != Kind.NONE && metaOnlyScore >= 0.3) Match(metaOnlyScore.coerceIn(0.0, 1.0), metaKind) else null
        )
        return candidates.maxByOrNull { it.score } ?: Match(0.0, Kind.NONE)
    }

    // ---------------------------------------------------------------- tampilan

    /** Apakah kueri berbentuk potongan lirik (3 kata atau lebih), bukan sekadar judul pendek atau nama artis. */
    fun looksLikeLyricQuery(query: String): Boolean = tokenize(query).size >= 3

    /**
     * Rentang karakter di [text] yang cocok dengan kata kueri, untuk disorot di UI.
     * Memakai kemiripan yang sama dengan pencocokan, jadi sorotan konsisten dengan skor.
     */
    fun highlightRanges(text: String, query: String): List<IntRange> {
        val q = tokenize(query)
        if (q.isEmpty() || text.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        for (m in WORD.findAll(text)) {
            val w = normalize(m.value)
            if (w.isEmpty()) continue
            val hit = q.indices.any { i -> tokenSim(q[i], w, i == q.lastIndex) > 0.0 && (weight(q[i]) >= 1.0 || q.size <= 3) }
            if (hit) out += m.range
        }
        return out
    }

    private val WORD = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’]*")
}
