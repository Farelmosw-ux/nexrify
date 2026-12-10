package id.nexrify.music.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Memanggil [onChange] setiap kali volume sistem berubah (tombol volume HP, panel volume, Bluetooth), tanpa polling.
 * Dulu slider volume membaca AudioManager tiap 300–400 ms terus-menerus, termasuk saat layar mati, sehingga boros baterai.
 * Dua sumber dipasang sekaligus karena beberapa ROM hanya mengirim salah satunya.
 */
@Composable
fun ObserveMusicVolume(onChange: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val latest by rememberUpdatedState(onChange)
    DisposableEffect(context) {
        val main = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) { latest() }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) { latest() }
        }
        runCatching { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer) }
        runCatching {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED
            )
        }
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}
