package id.nexrify.music.data.search

import id.nexrify.music.data.model.Track
import id.nexrify.music.data.search.SearchContext.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uji logika murni Search Context Lock. Jalankan: ./gradlew testDebugUnitTest */
class SearchContextTest {

    private fun track(title: String, artist: String = "Various", id: String = title) =
        Track(id = id, url = "https://www.youtube.com/watch?v=$id", title = title, artist = artist, thumbnailUrl = "")

    @Test
    fun parse_DJSadIndonesia_membacaGenreMoodBahasa() {
        val ctx = SearchContext.parse("DJ Sad Indonesia")
        assertEquals(setOf("dj"), ctx.genres)
        assertEquals(setOf("sad"), ctx.moods)
        assertEquals("id", ctx.language)
        assertTrue(ctx.isDescriptive)
    }

    @Test
    fun parse_judulBiasa_bukanKonteksDeskriptif() {
        val ctx = SearchContext.parse("Lathi Weird Genius")
        assertFalse(ctx.isDescriptive)
        assertEquals(listOf("lathi", "weird", "genius"), ctx.keywords)
    }

    @Test
    fun relevansi_DJSad_memprioritaskanDJSlowDanRemixSad() {
        val ctx = SearchContext.parse("DJ Sad")
        assertTrue(SearchContext.relevance(ctx, track("DJ Sad Slow Remix")) >= 0.9)
        assertTrue(SearchContext.relevance(ctx, track("DJ Slow Sad Version")) >= 0.9)
        assertTrue(SearchContext.relevance(ctx, track("DJ Sedih Galau Viral")) >= 0.9)
    }

    @Test
    fun relevansi_DJSad_menolakLaguHappy() {
        val ctx = SearchContext.parse("DJ Sad")
        assertFalse(SearchContext.acceptableForAutoplay(ctx, track("DJ Happy Party Dugem"), relaxed = true))
        assertFalse(SearchContext.acceptableForAutoplay(ctx, track("Lagu Semangat Pagi Ceria"), relaxed = true))
    }

    @Test
    fun autoplay_konteksNonDeskriptif_tidakMenyaring() {
        val ctx = SearchContext.parse("Lathi Weird Genius")
        assertTrue(SearchContext.acceptableForAutoplay(ctx, track("Apa Saja")))
        assertTrue(SearchContext.acceptableForAutoplay(null, track("Apa Saja")))
    }

    @Test
    fun filter_ketatDulu_longgarHanyaKalauKurang() {
        val ctx = SearchContext.parse("DJ Sad")
        val many = listOf("DJ Sad A", "DJ Sad B", "DJ Sad C", "DJ Remix Terbaru").map { track(it) }
        // 3 hasil ketat tersedia: yang longgar (tanpa mood) tidak ikut.
        assertEquals(listOf("DJ Sad A", "DJ Sad B", "DJ Sad C"), SearchContext.filterForAutoplay(ctx, many).map { it.title })
        val few = listOf("DJ Sad A", "DJ Remix Terbaru", "DJ Happy Party").map { track(it) }
        // Hanya 1 ketat: longgar ditambahkan, tapi lagu bermood bertentangan tetap ditolak.
        assertEquals(listOf("DJ Sad A", "DJ Remix Terbaru"), SearchContext.filterForAutoplay(ctx, few).map { it.title })
    }

    @Test
    fun urutan_sortByRelevance_stabilUntukSkorSama() {
        val ctx = SearchContext.parse("DJ Sad")
        val list = listOf(track("DJ Remix X"), track("DJ Sad Y"), track("DJ Remix Z"))
        val sorted = SearchContext.sortByRelevance(ctx, list).map { it.title }
        assertEquals(listOf("DJ Sad Y", "DJ Remix X", "DJ Remix Z"), sorted)
    }

    @Test
    fun konteks_menyimpanSumberDanJangkar() {
        val anchor = track("DJ Sad Anchor", artist = "Artis A", id = "anchor1")
        val ctx = SearchContext.parse("DJ Sad", Source.SEARCH, anchor)
        assertEquals("anchor1", ctx.anchorTrackId)
        assertEquals("Artis A", ctx.anchorArtist)
        assertEquals(Source.SEARCH, ctx.source)
    }
}
