package id.nexrify.music.ui.components

import kotlinx.coroutines.flow.MutableStateFlow

/** Penanda dari layar dalam (mis. editor poster di Koleksi) agar mini player melayang disembunyikan. */
object PlayerChrome {
    val hideMiniPlayer = MutableStateFlow(false)
}
