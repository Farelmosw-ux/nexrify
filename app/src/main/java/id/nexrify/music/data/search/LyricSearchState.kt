package id.nexrify.music.data.search

/** Keadaan pencarian lirik yang ditampilkan di layar cari. Tidak ada keadaan "sukses palsu": hasil hanya ada di [Success]. */
sealed class LyricSearchState {
    /** Belum ada pencarian lirik (kotak kosong, atau tab yang tidak memakainya). */
    object Idle : LyricSearchState()

    /** Sedang mencari dan memeriksa lirik. */
    data class Loading(val query: String) : LyricSearchState()

    /** Tidak ada internet dan tidak ada lirik tersimpan yang cocok. */
    data class Offline(val query: String) : LyricSearchState()

    /** Pencarian gagal karena kesalahan tak terduga. [message] hanya untuk log, UI memakai teks baku. */
    data class Error(val query: String, val message: String) : LyricSearchState()

    /**
     * Pencarian selesai. Hasil kosong dibedakan oleh UI lewat [LyricSearchOutcome]:
     *  - candidateCount == 0                      : tidak ada lagu ditemukan,
     *  - sourceUnavailable                        : sumber lirik tidak bisa dipakai,
     *  - lagu ada tapi tidak ada lirik yang cocok : lirik tidak cocok.
     * [offline] true kalau hanya memakai lirik tersimpan di perangkat.
     */
    data class Success(val outcome: LyricSearchOutcome, val offline: Boolean = false, val loadingMore: Boolean = false) : LyricSearchState()
}
