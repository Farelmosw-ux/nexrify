package id.nexrify.music

import kotlinx.coroutines.launch

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import id.nexrify.music.data.auth.AuthManager
import id.nexrify.music.data.remote.NexrifyDownloader
import org.schabi.newpipe.extractor.NewPipe

class NexrifyApplication : Application(), ImageLoaderFactory, androidx.lifecycle.ViewModelStoreOwner {

    /** ViewModel musik dipegang di level aplikasi: tetap hidup selama pemutaran jalan, walau Activity ditutup. */
    override val viewModelStore: androidx.lifecycle.ViewModelStore = androidx.lifecycle.ViewModelStore()

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        // Paling awal, sebelum ContentProvider dibuat, supaya crash saat startup pun tercatat dan terkirim.
        id.nexrify.music.util.CrashReporter.install(base)
        // SettingsManager juga paling awal: ContentProvider (FileProvider, dll) dan semua kode lain boleh
        // membaca bahasa/tema sejak titik ini. Dibungkus supaya kegagalan di sini tidak mematikan aplikasi.
        runCatching { id.nexrify.music.data.settings.SettingsManager.init(base) }
            .onFailure { id.nexrify.music.util.CrashReporter.logNonFatal(it) }
    }

    /** Satu manajer gagal init tidak boleh membuat aplikasi force close saat dibuka; kegagalan dicatat. */
    private inline fun guard(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            id.nexrify.music.util.CrashReporter.logNonFatal(RuntimeException("Init gagal: $name", e))
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Harus pertama: CallManager.init (saluran notifikasi) dan beberapa manajer lain memanggil currentStrings()
        // yang membaca SettingsManager. Dulu init-nya di baris paling bawah, sehingga aplikasi force close saat dibuka.
        guard("SettingsManager") { id.nexrify.music.data.settings.SettingsManager.init(this) }
        guard("AuthManager") { AuthManager.init(this) }
        guard("AccountManager") { id.nexrify.music.data.account.AccountManager.init(this) }
        guard("AccountSync") { id.nexrify.music.data.account.AccountSync.init(this).startWatching() }
        guard("StreakOwner") { id.nexrify.music.data.streak.StreakManager.adoptLegacy(this) }
        guard("MaghribManager") { id.nexrify.music.data.prayer.MaghribManager.init(this) }
        guard("MaghribReminder") { id.nexrify.music.data.prayer.MaghribReminder.init(this) }
        guard("NetworkMonitor") { id.nexrify.music.data.network.NetworkMonitor.init(this) }
        guard("OfflineManager") { id.nexrify.music.data.download.OfflineManager.init(this) }
        guard("UpdateManager") { id.nexrify.music.data.update.UpdateManager.init(this) }
        guard("MailboxManager") { id.nexrify.music.data.mailbox.MailboxManager.init(this) }
        guard("ChatManager") { id.nexrify.music.data.chat.ChatManager.init(this) }
        guard("DmManager") { id.nexrify.music.data.chat.DmManager.init(this) }
        guard("CallManager") { id.nexrify.music.data.call.CallManager.init(this) }
        guard("NotifCenter") { id.nexrify.music.data.notif.NotifCenter.init(this) }
        guard("YtMusicSync") { id.nexrify.music.data.ytmusic.YtMusicSync.init(this) }

        // Cek kotak surat tiap 10 menit selama proses hidup (musik diputar atau aplikasi dibuka) dan beri notifikasi surat baru.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO + id.nexrify.music.util.CrashReporter.handler).launch {
            while (true) {
                try {
                    if (id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) {
                        val box = id.nexrify.music.data.mailbox.MailboxManager.getInstance()
                        box.refresh()
                        box.notifyNew(this@NexrifyApplication)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    id.nexrify.music.util.CrashReporter.logNonFatal(e)
                }
                kotlinx.coroutines.delay(if (id.nexrify.music.capsule.AppVisibility.inForeground) 60_000L else 10 * 60_000L)
            }
        }

        // Cek mention, balasan, reaksi, dan pengumuman Global Chat tiap 2 menit selama proses hidup (aplikasi dibuka atau musik diputar).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO + id.nexrify.music.util.CrashReporter.handler).launch {
            while (true) {
                try {
                    if (id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) {
                        id.nexrify.music.data.chat.ChatManager.getInstance().checkNotifications()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    id.nexrify.music.util.CrashReporter.logNonFatal(e)
                }
                id.nexrify.music.data.chat.ChatManager.getInstance().awaitNextNotifCheck()
            }
        }
        guard("NewPipe") {
            val downloader = NexrifyDownloader.init(this)
            NewPipe.init(downloader)
        }
        // Segarkan nama dan foto akun Google/YouTube tiap aplikasi dibuka
        guard("refreshProfile") { AuthManager.getInstance().refreshProfile() }
        // Push FCM: buat semua saluran notifikasi, daftarkan token perangkat ke akun yang masuk
        guard("PushManager") { id.nexrify.music.push.PushManager.init(this) }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(50L * 1024 * 1024)
                    .build()
            }
            .networkCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}
