package id.nexrify.music.data.search

import id.nexrify.music.data.model.Track

/**
 * Search Context Lock.
 *
 * Memahami maksud sebuah kata kunci ("DJ Sad Indonesia" = genre DJ, suasana sedih, bahasa Indonesia) lalu menilai
 * seberapa cocok sebuah lagu dengan maksud itu. Dipakai di dua tempat:
 *  1. peringkat hasil pencarian (kata seperti remix/slowed tidak lagi dianggap "noise" kalau memang diminta),
 *  2. penyaring autoplay dan radio selama sesi putar dari hasil pencarian itu masih aktif.
 *
 * Ini penilaian relevansi, bukan pencocokan kata kaku: lagu boleh tidak memuat kata kunci persis asal sinonimnya cocok.
 */
object SearchContext {

    enum class Source { SEARCH, PLAYLIST, COLLECTION, MANUAL }

    /** Konteks yang aktif selama sesi putar. Immutable: perubahan konteks = objek baru. */
    data class MusicContext(
        val query: String,
        val genres: Set<String>,
        val moods: Set<String>,
        val language: String?,
        /** Kata pembeda sisa (judul / artis) setelah genre, mood, dan bahasa dikeluarkan. */
        val keywords: List<String>,
        val source: Source,
        val anchorTrackId: String?,
        val anchorArtist: String?
    ) {
        /** Konteks deskriptif = ada genre, mood, atau bahasa yang diminta. Hanya konteks seperti ini yang menyaring autoplay. */
        val isDescriptive: Boolean get() = genres.isNotEmpty() || moods.isNotEmpty() || language != null
    }

    // Kelompok sinonim. Kunci = nama kanonik, nilai = kata/frasa yang dianggap sama.
    private val GENRES: Map<String, List<String>> = mapOf(
        "dj" to listOf("dj", "remix", "remixes", "mix", "dugem", "breakbeat", "funkot", "jedag jedug", "tiktok", "viral", "bass boosted", "slowed", "sped up", "speed up", "reverb", "re edit", "nightcore"),
        "lofi" to listOf("lofi", "lo fi", "chill", "study"),
        "acoustic" to listOf("akustik", "acoustic", "unplugged", "piano version"),
        "pop" to listOf("pop"),
        "rock" to listOf("rock", "metal", "punk", "grunge"),
        "dangdut" to listOf("dangdut", "koplo", "campursari", "pantura"),
        "hiphop" to listOf("hip hop", "hiphop", "rap", "trap"),
        "rnb" to listOf("rnb", "r&b", "soul"),
        "edm" to listOf("edm", "house", "techno", "trance", "electronic"),
        "jazz" to listOf("jazz", "bossa"),
        "indie" to listOf("indie", "folk"),
        "kpop" to listOf("kpop", "k pop"),
        "religi" to listOf("sholawat", "nasyid", "religi", "islami", "qasidah")
    )

    private val MOODS: Map<String, List<String>> = mapOf(
        "sad" to listOf("sad", "sedih", "galau", "patah hati", "broken", "baper", "melow", "mellow", "melankolis", "nangis", "tears", "cry", "luka", "kecewa", "rindu", "kehilangan", "lonely", "sendiri", "pilu", "slow"),
        "happy" to listOf("happy", "bahagia", "ceria", "semangat", "gembira", "fun", "party", "pesta", "joy"),
        "chill" to listOf("chill", "santai", "relax", "tenang", "calm", "healing"),
        "romantic" to listOf("romantis", "romantic", "cinta", "love", "sayang", "kasih", "jatuh cinta"),
        "energetic" to listOf("energetic", "workout", "gym", "pump", "hype", "gas")
    )

    // Mood yang saling bertentangan: lagu bermood B tidak cocok untuk konteks mood A.
    private val CONFLICTS: Map<String, Set<String>> = mapOf(
        "sad" to setOf("happy", "energetic"),
        "happy" to setOf("sad"),
        "chill" to setOf("energetic"),
        "romantic" to setOf(),
        "energetic" to setOf("sad", "chill")
    )

    private val LANGUAGES: Map<String, List<String>> = mapOf(
        "id" to listOf("indonesia", "indo", "indonesian", "lagu indonesia"),
        "en" to listOf("english", "inggris", "barat", "western"),
        "jw" to listOf("jawa", "javanese", "campursari", "ndx", "guyon waton", "denny caknan"),
        "su" to listOf("sunda", "sundanese"),
        "ko" to listOf("korea", "korean", "kpop", "k pop"),
        "ja" to listOf("jepang", "japan", "japanese", "jpop", "j pop"),
        "ms" to listOf("malaysia", "melayu", "malay")
    )

    // Kata sambung / tanpa makna yang tidak dihitung sebagai kata pembeda.
    private val STOP = setOf("lagu", "terbaru", "terbaik", "full", "album", "official", "video", "lirik", "lyrics", "music", "musik", "the", "a", "an", "of", "and", "dan", "yang", "di", "ke", "for", "versi", "song", "songs", "playlist", "kumpulan", "populer", "viral", "hits", "hit")

    /** Kata yang biasanya dianggap "noise" saat mencari judul asli, tapi sah kalau konteks memintanya. */
    fun allowedNoiseFor(ctx: MusicContext): Set<String> {
        val allowed = HashSet<String>()
        if ("dj" in ctx.genres) allowed += GENRES.getValue("dj")
        if ("lofi" in ctx.genres) allowed += listOf("lofi", "lo-fi", "slowed", "reverb")
        if ("acoustic" in ctx.genres) allowed += listOf("acoustic", "piano version", "live", "cover")
        if ("sad" in ctx.moods) allowed += listOf("slowed", "reverb", "lofi", "lo-fi", "acoustic", "piano version", "cover", "instrumental")
        return allowed
    }

    fun norm(s: String): String =
        s.lowercase().replace(Regex("[^\\p{L}\\p{N} &]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun containsPhrase(haystack: String, phrase: String): Boolean {
        val h = " $haystack "
        return h.contains(" $phrase ")
    }

    /** Baca maksud sebuah kata kunci pencarian. */
    fun parse(
        query: String,
        source: Source = Source.SEARCH,
        anchor: Track? = null
    ): MusicContext {
        val nq = norm(query)
        val genres = LinkedHashSet<String>()
        val moods = LinkedHashSet<String>()
        var language: String? = null
        val consumed = HashSet<String>()

        // "slow" ambigu: di antara kata DJ berarti gaya ("DJ Slow"), sendirian berarti mood sedih. Dua-duanya sudah di sinonim sad,
        // jadi cukup dipakai sebagai kata, tanpa memaksa mood sedih kalau pengguna hanya menulis "slow remix".
        for ((canon, syns) in GENRES) {
            val hit = syns.firstOrNull { containsPhrase(nq, it) }
            if (hit != null && (canon != "dj" || containsPhrase(nq, "dj") || containsPhrase(nq, "remix") || containsPhrase(nq, "dugem") || containsPhrase(nq, "funkot"))) {
                genres += canon
                syns.filter { containsPhrase(nq, it) }.forEach { consumed += it.split(" ") }
            }
        }
        for ((canon, syns) in MOODS) {
            val hits = syns.filter { containsPhrase(nq, it) }
            if (hits.isNotEmpty()) {
                moods += canon
                hits.forEach { consumed += it.split(" ") }
            }
        }
        for ((canon, syns) in LANGUAGES) {
            val hits = syns.filter { containsPhrase(nq, it) }
            if (hits.isNotEmpty() && language == null) {
                language = canon
                hits.forEach { consumed += it.split(" ") }
            }
        }
        val keywords = nq.split(" ")
            .filter { it.length >= 2 && it !in STOP && it !in consumed }
            .distinct()
        return MusicContext(
            query = query.trim(),
            genres = genres,
            moods = moods,
            language = language,
            keywords = keywords,
            source = source,
            anchorTrackId = anchor?.id,
            anchorArtist = anchor?.artist
        )
    }

    /**
     * Skor kecocokan 0..1 sebuah lagu terhadap konteks. 1 = sangat cocok.
     * Komponen: genre (35%), mood (35%), bahasa (10%), kata pembeda (20%). Komponen yang tidak diminta konteks
     * diabaikan dan bobotnya dibagi ulang, jadi "DJ Sad" tidak dihukum karena tidak menyebut bahasa.
     * Mood yang bertentangan menurunkan skor tajam.
     */
    fun relevance(ctx: MusicContext, track: Track): Double {
        val hay = norm(track.title + " " + track.artist)
        var weight = 0.0
        var score = 0.0
        if (ctx.genres.isNotEmpty()) {
            weight += 0.35
            val matched = ctx.genres.count { g -> GENRES.getValue(g).any { containsPhrase(hay, it) } }
            score += 0.35 * matched / ctx.genres.size
        }
        if (ctx.moods.isNotEmpty()) {
            weight += 0.35
            val matched = ctx.moods.count { m -> MOODS.getValue(m).any { containsPhrase(hay, it) } }
            score += 0.35 * matched / ctx.moods.size
        }
        if (ctx.language != null) {
            weight += 0.10
            if (LANGUAGES.getValue(ctx.language).any { containsPhrase(hay, it) }) score += 0.10
        }
        if (ctx.keywords.isNotEmpty()) {
            weight += 0.20
            val matched = ctx.keywords.count { containsPhrase(hay, it) || hay.contains(it) }
            score += 0.20 * matched / ctx.keywords.size
        }
        var rel = if (weight > 0.0) score / weight else 0.5
        // Pertentangan mood: lagu jelas bermood lawan dari yang diminta dan tidak memuat mood yang diminta.
        for (m in ctx.moods) {
            val ownHit = MOODS.getValue(m).any { containsPhrase(hay, it) }
            if (!ownHit && CONFLICTS[m].orEmpty().any { b -> MOODS.getValue(b).any { containsPhrase(hay, it) } }) {
                rel *= 0.3
            }
        }
        return rel.coerceIn(0.0, 1.0)
    }

    /** Jumlah dimensi yang diminta konteks (genre, mood, bahasa, kata pembeda). */
    private fun dimensions(ctx: MusicContext): Int =
        (if (ctx.genres.isNotEmpty()) 1 else 0) + (if (ctx.moods.isNotEmpty()) 1 else 0) +
            (if (ctx.language != null) 1 else 0) + (if (ctx.keywords.isNotEmpty()) 1 else 0)

    /**
     * Apakah lagu layak masuk antrean autoplay untuk konteks ini?
     * Konteks non deskriptif (playlist, album, pencarian judul biasa) tidak menyaring apa pun.
     * Tingkat ketat: konteks dengan 2 dimensi atau lebih (mis. DJ + sedih) minta kecocokan di lebih dari satu dimensi.
     * Tingkat longgar (relaxed): cukup cocok sebagian dan tidak bertentangan; dipakai hanya kalau kandidat ketat terlalu sedikit.
     * Lagu dari artis jangkar lolos dengan ambang lebih rendah.
     */
    fun acceptableForAutoplay(ctx: MusicContext?, track: Track, relaxed: Boolean = false): Boolean {
        if (ctx == null || !ctx.isDescriptive) return true
        val rel = relevance(ctx, track)
        val sameArtist = ctx.anchorArtist != null && norm(track.artist) == norm(ctx.anchorArtist)
        val threshold = if (relaxed) 0.40 else if (dimensions(ctx) >= 2) 0.55 else 0.45
        return rel >= threshold || (sameArtist && rel >= 0.25)
    }

    /** Saring kandidat: pakai tingkat ketat dulu, tambahkan tingkat longgar hanya jika hasil ketat kurang dari [minStrict]. */
    fun filterForAutoplay(ctx: MusicContext?, tracks: List<Track>, minStrict: Int = 3): List<Track> {
        if (ctx == null || !ctx.isDescriptive) return tracks
        val strict = tracks.filter { acceptableForAutoplay(ctx, it, relaxed = false) }
        if (strict.size >= minStrict) return strict
        return tracks.filter { acceptableForAutoplay(ctx, it, relaxed = true) }
    }

    /** Urutkan kandidat dari paling relevan. Stabil: urutan asal dipertahankan untuk skor sama. */
    fun sortByRelevance(ctx: MusicContext?, tracks: List<Track>): List<Track> {
        if (ctx == null || !ctx.isDescriptive) return tracks
        return tracks.withIndex()
            .sortedWith(compareByDescending<IndexedValue<Track>> { relevance(ctx, it.value) }.thenBy { it.index })
            .map { it.value }
    }
}
