package id.nexrify.music.data.search

import id.nexrify.music.data.lyrics.LyricsData
import id.nexrify.music.data.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean

/** Sumber lirik untuk memeriksa kandidat. Di aplikasi diisi LyricsRepository (LRCLIB lalu YouTube Music, dengan cache). */
interface LyricsSource {
    /** Lirik dari cache tanpa jaringan. Null = belum pernah diambil. */
    fun peek(trackId: String): LyricsData?
    /** Sudah terbukti (masih dalam masa cache) bahwa lagu ini tidak punya lirik. */
    fun knownWithoutLyrics(trackId: String): Boolean
    /** Ambil lirik lewat jaringan (cache dulu). [failed] di-set true kalau gagal karena jaringan/server, bukan karena memang kosong. */
    suspend fun fetch(track: Track, failed: AtomicBoolean): LyricsData?
}

/** Pembatas laju: paling banyak [max] permintaan dalam [windowMs]. Melindungi LRCLIB/YouTube Music dari banjir permintaan. */
class LyricsRateLimiter(
    private val max: Int,
    private val windowMs: Long,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val stamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val t = now()
        while (stamps.isNotEmpty() && t - stamps.first() >= windowMs) stamps.removeFirst()
        if (stamps.size >= max) return false
        stamps.addLast(t)
        return true
    }
}

enum class LyricsStatus {
    /** Lirik lagu ini sudah dibaca dan dicocokkan dengan kueri. */
    VERIFIED,
    /** Sumber menjawab dan lagu ini memang tidak punya lirik. */
    NO_LYRICS,
    /** Lirik gagal diambil (jaringan/server). Belum tentu tidak ada. */
    FAILED,
    /** Belum diperiksa (di luar jatah pemeriksaan atau dibatasi laju). */
    UNCHECKED
}

data class LyricHit(
    val track: Track,
    val match: LyricsMatcher.Match,
    val status: LyricsStatus,
    /** Berasal dari koleksi pengguna (favorit, playlist, unduhan), bukan dari hasil pencarian online. */
    val fromLibrary: Boolean = false
) {
    /** Persen kecocokan yang boleh ditampilkan. Hanya masuk akal untuk kecocokan berbasis lirik/judul/artis yang nyata. */
    val percent: Int get() = (match.score * 100).toInt().coerceIn(0, 100)
}

data class LyricSearchOutcome(
    val query: String,
    /** Urut dari paling relevan. Hanya yang benar benar cocok (lirik, judul, atau artis). */
    val hits: List<LyricHit>,
    /** Kandidat yang belum diperiksa liriknya; dipakai tombol "muat lebih banyak". */
    val pending: List<Track>,
    val candidateCount: Int,
    val verified: Int,
    val noLyrics: Int,
    val failed: Int,
    val unchecked: Int,
    val networkAttempts: Int,
    val throttled: Boolean
) {
    val lyricHits: List<LyricHit> get() = hits.filter { it.match.isLyricBased }
    /** Semua permintaan jaringan gagal dan tidak ada satu pun lirik yang bisa dibaca: sumber lirik sedang tidak bisa dipakai. */
    val sourceUnavailable: Boolean get() = networkAttempts > 0 && failed >= networkAttempts && verified == 0
}

/**
 * Orkestrasi pencarian lirik.
 *
 * Penemuan kandidat memakai pencarian yang sudah ada (YouTube Music). Mesin ini lalu MEMERIKSA lirik asli tiap kandidat
 * lewat [LyricsSource] dan mencocokkannya dengan [LyricsMatcher]. Lagu hanya disebut cocok-lirik kalau teks liriknya
 * benar benar terbaca dan cocok; tidak ada hasil, judul, artis, atau lirik yang dikarang.
 *
 * Beban dijaga: cache lirik (memori + disk) dipakai dulu, permintaan jaringan dibatasi per pencarian ([maxNetworkChecks]),
 * berjalan paralel terbatas ([concurrency]) dan lewat [limiter].
 */
class LyricsSearchEngine(
    private val source: LyricsSource,
    private val limiter: LyricsRateLimiter = LyricsRateLimiter(max = 45, windowMs = 60_000),
    private val maxNetworkChecks: Int = 12,
    private val concurrency: Int = 3
) {
    private val docCache = object : LinkedHashMap<String, LyricsMatcher.Doc>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsMatcher.Doc>?) = size > 300
    }

    private fun docFor(data: LyricsData): LyricsMatcher.Doc? {
        synchronized(docCache) { docCache[data.trackId]?.let { return it } }
        val doc = LyricsMatcher.prepare(data.lines.map { it.text })
        if (doc.isEmpty) return null
        synchronized(docCache) { docCache[data.trackId] = doc }
        return doc
    }

    private class Eval(
        val hits: List<LyricHit>,
        val verified: Int, val noLyrics: Int, val failed: Int, val unchecked: Int,
        val networkAttempts: Int, val throttled: Boolean
    )

    /**
     * @param candidates hasil pencarian online, urutan = urutan relevansi sumber. Boleh diperiksa lewat jaringan.
     * @param library    lagu koleksi pengguna. Hanya diperiksa lewat cache lirik lokal (tanpa jaringan), jadi bisa dipakai offline.
     */
    suspend fun search(query: String, candidates: List<Track>, library: List<Track> = emptyList()): LyricSearchOutcome {
        val online = candidates.filter { it.id.isNotBlank() }.distinctBy { it.id }
        val onlineIds = online.mapTo(HashSet()) { it.id }
        val lib = library.filter { it.id.isNotBlank() && it.id !in onlineIds }.distinctBy { it.id }

        val first = online.take(maxNetworkChecks)
        val rest = online.drop(maxNetworkChecks)
        val evalOnline = evaluate(query, first, allowNetwork = true, fromLibrary = false)
        // Sisa kandidat dan koleksi diperiksa dari cache saja; yang belum punya cache menunggu "muat lebih banyak".
        val evalRest = evaluate(query, rest, allowNetwork = false, fromLibrary = false)
        val evalLib = evaluate(query, lib, allowNetwork = false, fromLibrary = true)
        val pending = rest.filter { t -> source.peek(t.id) == null && !source.knownWithoutLyrics(t.id) }
        return assemble(query, listOf(evalOnline, evalRest, evalLib), pending, online.size + lib.size, emptyList())
    }

    /** Periksa [batch] kandidat tertunda berikutnya (paginasi), lalu gabungkan dengan hasil sebelumnya. */
    suspend fun loadMore(previous: LyricSearchOutcome, batchSize: Int = 10): LyricSearchOutcome {
        if (previous.pending.isEmpty()) return previous
        val batch = previous.pending.take(batchSize)
        val ev = evaluate(previous.query, batch, allowNetwork = true, fromLibrary = false)
        val doneIds = batch.mapTo(HashSet()) { it.id }
        val remaining = previous.pending.filter { it.id !in doneIds }
        val prior = Eval(previous.hits, previous.verified, previous.noLyrics, previous.failed, previous.unchecked, previous.networkAttempts, previous.throttled)
        // Kandidat yang baru diperiksa menggantikan catatan "belum diperiksa" sebelumnya.
        val merged = assemble(previous.query, listOf(prior, ev), remaining, previous.candidateCount, batch.map { it.id })
        return merged
    }

    private fun assemble(
        query: String, evals: List<Eval>, pending: List<Track>, candidateCount: Int, replaceIds: List<String>
    ): LyricSearchOutcome {
        val replace = replaceIds.toHashSet()
        val all = evals.flatMap { it.hits }
            .filter { !(it.track.id in replace && it.status == LyricsStatus.UNCHECKED) }
        // Satu lagu satu entri: ambil skor tertinggi.
        val byId = LinkedHashMap<String, LyricHit>()
        for (h in all) { val o = byId[h.track.id]; if (o == null || h.match.score > o.match.score) byId[h.track.id] = h }
        val ordered = byId.values.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<LyricHit>> { it.value.match.score }
                    .thenByDescending { it.value.match.isLyricBased }
                    .thenBy { it.index }
            ).map { it.value }
        return LyricSearchOutcome(
            query = query,
            hits = ordered,
            pending = pending,
            candidateCount = candidateCount,
            verified = evals.sumOf { it.verified },
            noLyrics = evals.sumOf { it.noLyrics },
            failed = evals.sumOf { it.failed },
            unchecked = pending.size,
            networkAttempts = evals.sumOf { it.networkAttempts },
            throttled = evals.any { it.throttled }
        )
    }

    private suspend fun evaluate(query: String, tracks: List<Track>, allowNetwork: Boolean, fromLibrary: Boolean): Eval {
        if (tracks.isEmpty()) return Eval(emptyList(), 0, 0, 0, 0, 0, false)
        class Slot(val track: Track) { var doc: LyricsMatcher.Doc? = null; var status = LyricsStatus.UNCHECKED }
        val slots = tracks.map { Slot(it) }
        val needFetch = ArrayList<Slot>()
        for (s in slots) {
            val cached = source.peek(s.track.id)
            when {
                cached != null -> { s.doc = docFor(cached); s.status = if (s.doc != null) LyricsStatus.VERIFIED else LyricsStatus.NO_LYRICS }
                source.knownWithoutLyrics(s.track.id) -> s.status = LyricsStatus.NO_LYRICS
                allowNetwork -> needFetch += s
            }
        }
        var attempts = 0
        var throttled = false
        if (needFetch.isNotEmpty()) {
            val gate = Semaphore(concurrency)
            coroutineScope {
                needFetch.map { s ->
                    async {
                        gate.withPermit {
                            if (!limiter.tryAcquire()) { throttled = true; return@withPermit }
                            synchronized(this@LyricsSearchEngine) { attempts++ }
                            val failed = AtomicBoolean(false)
                            val data = try { source.fetch(s.track, failed) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed.set(true); null }
                            when {
                                data != null -> { s.doc = docFor(data); s.status = if (s.doc != null) LyricsStatus.VERIFIED else LyricsStatus.NO_LYRICS }
                                failed.get() -> s.status = LyricsStatus.FAILED
                                else -> s.status = LyricsStatus.NO_LYRICS
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        var verified = 0; var noLyrics = 0; var failed = 0; var unchecked = 0
        val hits = ArrayList<LyricHit>()
        for (s in slots) {
            when (s.status) {
                LyricsStatus.VERIFIED -> verified++
                LyricsStatus.NO_LYRICS -> noLyrics++
                LyricsStatus.FAILED -> failed++
                LyricsStatus.UNCHECKED -> unchecked++
            }
            val m = LyricsMatcher.matchTrack(query, s.track.title, s.track.artist, s.doc)
            if (m.kind != LyricsMatcher.Kind.NONE && m.score >= LISTED_MIN) {
                hits += LyricHit(s.track, m, s.status, fromLibrary)
            }
        }
        return Eval(hits, verified, noLyrics, failed, unchecked, attempts, throttled)
    }

    companion object {
        /** Di bawah ini kecocokan judul/artis terlalu lemah untuk ditampilkan. */
        const val LISTED_MIN = 0.35
    }
}
