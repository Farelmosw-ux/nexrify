package id.nexrify.music.service

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Jembatan satu proses antara MusicViewModel dan layanan pemutar (notifikasi dan kapsul).
 * ViewModel mengisi status suka lagu aktif, layanan memakainya untuk ikon hati dan memicu aksi suka.
 */
object PlaybackBridge {
    /** True kalau lagu yang sedang diputar ada di favorit. */
    val isFavorite = MutableStateFlow(false)

    /** Lirik lagu aktif (diisi ViewModel) supaya kapsul bisa menampilkan baris yang sedang dinyanyikan. */
    val lyrics = MutableStateFlow<id.nexrify.music.data.lyrics.LyricsData?>(null)

    /** True saat ViewModel sedang menyiapkan lagu (ganti lagu). Kapsul tidak boleh menghilang di saat ini. */
    val isLoading = MutableStateFlow(false)

    /** Diset widget saat tombol Putar ditekan tetapi pemutar belum hidup. ViewModel melanjutkan lagu terakhir lalu mengembalikannya ke false. */
    val widgetPlay = MutableStateFlow(false)

    /** Diisi ViewModel. Dipanggil dari notifikasi atau kapsul untuk menyuka atau batal suka lagu aktif. */
    @Volatile
    var onToggleFavorite: (() -> Unit)? = null
}
