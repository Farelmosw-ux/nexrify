package id.nexrify.music.data.search

import id.nexrify.music.data.search.LyricsMatcher.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uji logika murni Lyrics Matching Engine. Fixture lirik di sini karangan sendiri hanya untuk menguji algoritma. */
class LyricsMatcherTest {

    private val doc = LyricsMatcher.prepare(
        """
        Walking down the empty street tonight
        I wanna be yours, I wanna be yours
        Counting every star above the light
        Don't you know that you're the only one
        Kita pernah berjalan di bawah hujan
        """.trimIndent()
    )

    private fun lyric(q: String) = LyricsMatcher.matchLyrics(LyricsMatcher.tokenize(q), doc)

    @Test fun normalize_abaikanTandaBacaHurufBesarDanSpasi() {
        assertEquals("i wanna be yours", LyricsMatcher.normalize("  I  WANNA, be -- yours!! "))
        assertEquals("dont you know", LyricsMatcher.normalize("Don't you know"))
        assertEquals("cafe", LyricsMatcher.normalize("Café"))
    }

    @Test fun exact_fraseCocokPersis() {
        val m = lyric("i wanna be yours")
        assertNotNull(m)
        assertEquals(Kind.EXACT_LYRIC, m!!.kind)
        assertTrue(m.score >= 0.97)
        assertTrue(m.snippet.first().contains("wanna be yours", ignoreCase = true))
    }

    @Test fun exact_caseDanTandaBacaTidakPengaruh() {
        val a = lyric("I WANNA BE YOURS")!!
        val b = lyric("i...wanna   be, yours")!!
        assertEquals(a.score, b.score, 1e-9)
    }

    @Test fun partial_sebagianFrasa() {
        val m = lyric("empty street")
        assertNotNull(m)
        assertEquals(Kind.EXACT_LYRIC, m!!.kind) // dua kata itu memang berurutan di lirik
        val p = lyric("empty tonight street")
        assertNotNull(p)
        assertEquals(Kind.PARTIAL_LYRIC, p!!.kind)
        assertTrue(p.score >= LyricsMatcher.MIN_LYRIC_SCORE)
    }

    @Test fun typo_salahKetikSederhanaMasihCocok() {
        val m = lyric("i wana be yors")
        assertNotNull(m)
        assertTrue(m!!.score >= 0.7)
        val t = lyric("walkign down the empyt street")
        assertNotNull(t)
    }

    @Test fun typo_tidakMengecohKataPendek() {
        // "bee" vs "be": kata di bawah 4 huruf harus persis.
        assertEquals(0.0, LyricsMatcher.tokenSim("bee", "be", false), 0.0)
    }

    @Test fun awalan_kataTerakhirSaatMasihMengetik() {
        val m = lyric("i wanna be you")
        assertNotNull(m)
        assertTrue(m!!.score >= 0.8)
    }

    @Test fun tidakCocok_kueriAsingDitolak() {
        assertNull(lyric("quantum spaghetti rocket"))
        assertNull(lyric("the you"))
    }

    @Test fun kataUmumSajaTidakCukup() {
        // Hanya "the", "you", "i" cocok: tidak boleh dianggap cocok lirik.
        val m = lyric("the you i banana")
        assertTrue(m == null || m.score < 0.6)
    }

    @Test fun lintasBaris_fraseDiAntaraDuaBaris() {
        val m = lyric("empty street tonight i wanna")
        assertNotNull(m)
        assertEquals(Kind.EXACT_LYRIC, m!!.kind)
        assertEquals(2, m.snippet.size)
    }

    @Test fun satuKata_dibatasiTidakPernahDianggapSangatCocok() {
        val m = lyric("hujan")
        assertNotNull(m)
        assertTrue(m!!.score <= 0.62)
    }

    @Test fun bahasaIndonesia_cocok() {
        val m = lyric("berjalan di bawah hujan")
        assertNotNull(m)
        assertEquals(Kind.EXACT_LYRIC, m!!.kind)
    }

    @Test fun trackTanpaLirik_tidakPernahMengakuCocokLirik() {
        val m = LyricsMatcher.matchTrack("i wanna be yours", "Some Other Song", "Some Artist", null)
        assertTrue(!m.isLyricBased)
        assertTrue(m.snippet.isEmpty())
    }

    @Test fun judulPersis_kunciKeJudul() {
        val m = LyricsMatcher.matchTrack("some other song", "Some Other Song", "Some Artist", null)
        assertEquals(Kind.TITLE, m.kind)
        assertEquals(1.0, m.score, 1e-9)
    }

    @Test fun artis_cocokNamaArtis() {
        val m = LyricsMatcher.matchTrack("some artist", "Another Title", "Some Artist", null)
        assertEquals(Kind.ARTIST, m.kind)
        assertTrue(m.score > 0.6)
    }

    @Test fun kombinasi_judulPlusLirik() {
        val m = LyricsMatcher.matchTrack("midnight city wanna be yours", "Midnight City", "Band X", doc)
        assertEquals(Kind.COMBINED, m.kind)
        assertTrue(m.score > 0.8)
        assertTrue(m.snippet.isNotEmpty())
    }

    @Test fun peringkat_liricPersisMengalahkanJudulMiripSaja() {
        val withLyric = LyricsMatcher.matchTrack("i wanna be yours", "Unrelated Name", "Nobody", doc)
        val titleOnly = LyricsMatcher.matchTrack("i wanna be yours", "I Wanna Be", "Nobody", null)
        assertTrue(withLyric.score > titleOnly.score)
        assertEquals(Kind.EXACT_LYRIC, withLyric.kind)
    }

    @Test fun sorotan_kataYangCocokDitandai() {
        val r = LyricsMatcher.highlightRanges("I wanna be yours, I wanna be yours", "wanna be yours")
        assertTrue(r.isNotEmpty())
        val text = "I wanna be yours"
        val marked = LyricsMatcher.highlightRanges(text, "wanna be yours").map { text.substring(it) }
        assertEquals(listOf("wanna", "be", "yours"), marked)
    }

    @Test fun looksLikeLyricQuery() {
        assertTrue(LyricsMatcher.looksLikeLyricQuery("i wanna be yours"))
        assertTrue(!LyricsMatcher.looksLikeLyricQuery("arctic monkeys"))
    }

    @Test fun editDistance_transposisiDihitungSatu() {
        assertEquals(1, LyricsMatcher.editDistance("walkign", "walking", 2))
        assertEquals(3, LyricsMatcher.editDistance("abcdef", "uvwxyz", 2))
    }
}
