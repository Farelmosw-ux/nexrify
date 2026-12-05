package id.nexrify.music.data.search

import id.nexrify.music.data.lyrics.LyricLine
import id.nexrify.music.data.lyrics.LyricsData
import id.nexrify.music.data.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Uji orkestrasi dengan sumber lirik palsu KHUSUS UJI (tidak dipakai di aplikasi). Fixture lirik karangan sendiri. */
class LyricsSearchEngineTest {

    private fun track(id: String, title: String, artist: String) =
        Track(id = id, url = "https://www.youtube.com/watch?v=$id", title = title, artist = artist, thumbnailUrl = "")

    private fun lyrics(id: String, vararg lines: String) =
        LyricsData(id, "t", "a", lines.mapIndexed { i, l -> LyricLine(i * 1000L, l) }, isSynced = false)

    private class FakeSource(
        val cache: Map<String, LyricsData> = emptyMap(),
        val remote: Map<String, LyricsData> = emptyMap(),
        val empty: Set<String> = emptySet(),
        val failing: Set<String> = emptySet()
    ) : LyricsSource {
        val fetches = AtomicInteger(0)
        override fun peek(trackId: String) = cache[trackId]
        override fun knownWithoutLyrics(trackId: String) = trackId in empty
        override suspend fun fetch(track: Track, failed: AtomicBoolean): LyricsData? {
            fetches.incrementAndGet()
            if (track.id in failing) { failed.set(true); return null }
            return remote[track.id]
        }
    }

    private val a = track("a", "Song A", "Artist A")
    private val b = track("b", "Song B", "Artist B")
    private val c = track("c", "Song C", "Artist C")

    @Test fun lirikCocok_diurutkanDanDiberiSnippet() = runBlocking {
        val src = FakeSource(remote = mapOf(
            "a" to lyrics("a", "walking alone tonight", "I wanna be yours forever"),
            "b" to lyrics("b", "nothing related here at all", "just other words")
        ))
        val out = LyricsSearchEngine(src).search("i wanna be yours", listOf(b, a, c))
        assertEquals("a", out.lyricHits.first().track.id)
        assertTrue(out.lyricHits.first().match.snippet.isNotEmpty())
        assertEquals(1, out.lyricHits.size)
        assertEquals(LyricsStatus.VERIFIED, out.lyricHits.first().status)
        assertEquals(2, out.verified)
        assertEquals(1, out.noLyrics) // c: sumber menjawab kosong
    }

    @Test fun laguTanpaLirik_tidakPernahDiklaimCocokLirik() = runBlocking {
        val out = LyricsSearchEngine(FakeSource()).search("i wanna be yours", listOf(a, b))
        assertTrue(out.lyricHits.isEmpty())
        assertEquals(0, out.verified)
        assertFalse(out.sourceUnavailable)
    }

    @Test fun semuaPermintaanGagal_sumberDianggapTidakTersedia() = runBlocking {
        val src = FakeSource(failing = setOf("a", "b"))
        val out = LyricsSearchEngine(src).search("i wanna be yours", listOf(a, b))
        assertTrue(out.sourceUnavailable)
        assertEquals(2, out.failed)
    }

    @Test fun cacheDipakaiTanpaJaringan() = runBlocking {
        val src = FakeSource(cache = mapOf("a" to lyrics("a", "I wanna be yours forever")))
        val out = LyricsSearchEngine(src).search("i wanna be yours", listOf(a))
        assertEquals(0, src.fetches.get())
        assertEquals("a", out.lyricHits.first().track.id)
    }

    @Test fun koleksiPengguna_hanyaDariCacheLokal() = runBlocking {
        val src = FakeSource(cache = mapOf("c" to lyrics("c", "I wanna be yours forever")))
        val out = LyricsSearchEngine(src).search("i wanna be yours", emptyList(), library = listOf(c, b))
        assertEquals(0, src.fetches.get()) // koleksi tidak memicu jaringan
        assertEquals("c", out.lyricHits.first().track.id)
        assertTrue(out.lyricHits.first().fromLibrary)
    }

    @Test fun rateLimiter_membatasiPermintaanJaringan() = runBlocking {
        var now = 0L
        val limiter = LyricsRateLimiter(max = 2, windowMs = 1000, now = { now })
        val src = FakeSource(remote = mapOf("a" to lyrics("a", "x y z")))
        val out = LyricsSearchEngine(src, limiter).search("i wanna be yours", listOf(a, b, c))
        assertEquals(2, src.fetches.get())
        assertTrue(out.throttled)
        now = 2000
        assertTrue(limiter.tryAcquire())
    }

    @Test fun paginasi_loadMoreMemeriksaKandidatBerikutnya() = runBlocking {
        val many = (1..8).map { track("t$it", "Song $it", "Artist $it") }
        val src = FakeSource(remote = mapOf("t8" to lyrics("t8", "I wanna be yours forever")))
        val engine = LyricsSearchEngine(src, maxNetworkChecks = 3)
        val first = engine.search("i wanna be yours", many)
        assertEquals(3, src.fetches.get())
        assertEquals(5, first.pending.size)
        assertTrue(first.lyricHits.isEmpty())
        val second = engine.loadMore(first, batchSize = 5)
        assertEquals(8, src.fetches.get())
        assertTrue(second.pending.isEmpty())
        assertEquals("t8", second.lyricHits.first().track.id)
    }

    @Test fun gabunganJudulDanLirik() = runBlocking {
        val src = FakeSource(remote = mapOf("a" to lyrics("a", "I wanna be yours forever")))
        val out = LyricsSearchEngine(src).search("song a wanna be yours", listOf(a, b))
        val top = out.hits.first()
        assertEquals("a", top.track.id)
        assertEquals(LyricsMatcher.Kind.COMBINED, top.match.kind)
        assertNotNull(top.match.snippet)
    }
}
