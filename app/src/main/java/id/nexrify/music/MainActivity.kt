package id.nexrify.music

import id.nexrify.music.ui.components.CrashReportDialog

import id.nexrify.music.util.CrashReporter

import id.nexrify.music.ui.screens.AuthScreen

import id.nexrify.music.data.account.AccountSync

import id.nexrify.music.data.account.AccountManager

import id.nexrify.music.ui.screens.MailboxScreen
import id.nexrify.music.ui.screens.StickerStudioScreen
import id.nexrify.music.ui.screens.DengarBersamaScreen
import id.nexrify.music.ui.components.LAUNCH_MIN_MS
import id.nexrify.music.ui.screens.NotificationScreen
import id.nexrify.music.data.chat.ChatNav

import id.nexrify.music.ui.components.UpdateDialog

import id.nexrify.music.data.mailbox.MailboxManager
import id.nexrify.music.data.playlist.PlaylistShareNav

import id.nexrify.music.data.update.UpdateManager

import android.net.Uri

import android.content.Intent

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset

import androidx.compose.foundation.layout.Row

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.runtime.CompositionLocalProvider
import id.nexrify.music.capsule.AppVisibility
import id.nexrify.music.i18n.LocalStrings
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.Strings
import id.nexrify.music.ui.components.NexLoading
import id.nexrify.music.ui.components.rememberEstimatedProgress
import id.nexrify.music.ui.screens.SearchPageScreen
import id.nexrify.music.ui.theme.FredokaFontFamily
import id.nexrify.music.data.model.Track
import id.nexrify.music.ui.components.FullPlayerSheet
import id.nexrify.music.ui.components.MiniPlayer
import id.nexrify.music.ui.components.NavTabItem
import id.nexrify.music.ui.components.NexAmbientBackdrop
import id.nexrify.music.ui.components.glassBlurSource
import id.nexrify.music.ui.screens.ProfileScreen
import id.nexrify.music.ui.components.nexAmbientBackdrop
import id.nexrify.music.ui.components.NexFloatingNavBar
import id.nexrify.music.ui.navigation.Screen
import id.nexrify.music.ui.screens.HomeScreen
import id.nexrify.music.ui.screens.LibraryScreen
import id.nexrify.music.ui.screens.SearchScreen
import id.nexrify.music.ui.theme.DarkBorder
import id.nexrify.music.ui.theme.DarkCard
import id.nexrify.music.ui.theme.NexrifyTheme
import id.nexrify.music.ui.theme.MutedText
import id.nexrify.music.ui.theme.PureBlack
import id.nexrify.music.ui.theme.PureWhite
import id.nexrify.music.ui.screens.ChatScreen
import id.nexrify.music.ui.screens.DmInboxScreen
import id.nexrify.music.ui.screens.DmThreadScreen
import id.nexrify.music.ui.screens.DonateScreen
import id.nexrify.music.ui.screens.FeedbackScreen
import id.nexrify.music.viewmodel.MusicViewModel

/** Aksi broadcast untuk tombol akhiri panggilan di jendela mini (PiP). */
private const val ACTION_PIP_HANGUP = "id.nexrify.music.action.PIP_HANGUP"

class MainActivity : ComponentActivity() {

    private val viewModel: MusicViewModel by lazy {
        androidx.lifecycle.ViewModelProvider(
            application as androidx.lifecycle.ViewModelStoreOwner,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[MusicViewModel::class.java]
    }

    private fun callWantsPip(): Boolean {
        val ph = id.nexrify.music.data.call.CallManager.getInstance().phase.value
        return ph == id.nexrify.music.data.call.CallPhase.ACTIVE ||
            ph == id.nexrify.music.data.call.CallPhase.OUTGOING ||
            ph == id.nexrify.music.data.call.CallPhase.CONNECTING
    }

    /** Tombol "akhiri panggilan" di jendela mini; menggantikan kontrol musik (sebelumnya / putar / berikutnya) yang muncul otomatis. */
    private val pipActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            if (intent?.action == ACTION_PIP_HANGUP) {
                runCatching { id.nexrify.music.data.call.CallManager.getInstance().hangup() }
            }
        }
    }

    private fun pipParams(): android.app.PictureInPictureParams {
        // Gaya WhatsApp: jendela mini berdiri (potret) ~9:20, lebih besar dan lebih tinggi dari 1:1.
        // Ukuran bisa diubah pengguna dengan mencubit dua jari.
        val b = android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(9, 20))
        // Tanpa aksi sendiri, sistem menampilkan kontrol sesi musik (prev / play / next) di jendela telepon.
        // Dengan satu aksi sendiri, kontrol musik tidak muncul.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val pi = android.app.PendingIntent.getBroadcast(
                    this, 7,
                    android.content.Intent(ACTION_PIP_HANGUP).setPackage(packageName),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                val label = id.nexrify.music.i18n.currentStrings().callHangup
                val action = android.app.RemoteAction(
                    android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pip_hangup), label, label, pi
                )
                b.setActions(listOf(action))
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setAutoEnterEnabled(callWantsPip())
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    /** Tekan Home atau geser keluar saat telepon berjalan: layar panggilan jadi jendela kecil (PiP). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && callWantsPip() && id.nexrify.music.data.call.CallPip.allowed(this)) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    /**
     * Panggilan berakhir saat jendela mini (PiP) masih tampil: tutup jendelanya. Kalau dibiarkan, jendela mini
     * berubah jadi tampilan obrolan aplikasi (bug sebelumnya).
     */
    private fun closePipIfCallEnded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!(isInPictureInPictureMode || id.nexrify.music.data.call.CallPip.inPip.value)) return
        // Beberapa ROM (MIUI/HyperOS) tidak menutup PiP lewat moveTaskToBack, jadi pastikan lewat beberapa tahap.
        runCatching { moveTaskToBack(true) }
        val check = Runnable {
            val stillPip = isInPictureInPictureMode || id.nexrify.music.data.call.CallPip.inPip.value
            val callActive = id.nexrify.music.data.call.CallManager.getInstance().phase.value != id.nexrify.music.data.call.CallPhase.IDLE
            if (!isFinishing && stillPip && !callActive) runCatching { finishAndRemoveTask() }
        }
        window.decorView.postDelayed(check, 250L)
        window.decorView.postDelayed(check, 900L)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        id.nexrify.music.data.call.CallPip.inPip.value = isInPictureInPictureMode
        // Jendela mini muncul padahal tidak ada panggilan (mis. panggilan berakhir saat transisi): tutup.
        if (isInPictureInPictureMode && !callWantsPip() &&
            id.nexrify.music.data.call.CallManager.getInstance().phase.value == id.nexrify.music.data.call.CallPhase.IDLE
        ) closePipIfCallEnded()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.set(true)
        runCatching { id.nexrify.music.data.chat.ChatManager.getInstance().appForeground(true) }
        runCatching { id.nexrify.music.data.chat.ChatManager.getInstance().pollNow() }
        runCatching { id.nexrify.music.data.mubar.MubarManager.getInstance().setForeground(true) }
        runCatching { id.nexrify.music.data.call.CallManager.getInstance().setForeground(true) }
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false)
            setTurnScreenOn(false)
        }
        AppVisibility.set(false)
        // Simpan antrean dan posisi lagu supaya bisa dilanjutkan walau proses dimatikan sistem saat di latar belakang.
        runCatching { viewModel.persistPlaybackNow() }
        runCatching { id.nexrify.music.data.chat.ChatManager.getInstance().appForeground(false) }
        runCatching { id.nexrify.music.data.mubar.MubarManager.getInstance().setForeground(false) }
        runCatching { id.nexrify.music.data.call.CallManager.getInstance().setForeground(false) }
        super.onStop()
    }

    /** Notifikasi panggilan masuk: tampil di atas layar kunci dan, kalau tombol Jawab yang ditekan, minta layar panggilan menjawab. */
    private fun handleCallIntent(intent: android.content.Intent?) {
        val kind = intent?.getStringExtra(id.nexrify.music.push.CallNotifier.EXTRA_CALL) ?: return
        intent.removeExtra(id.nexrify.music.push.CallNotifier.EXTRA_CALL)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (kind == id.nexrify.music.push.CallNotifier.CALL_ANSWER) id.nexrify.music.data.call.CallNav.answerRequested.value = true
        runCatching { id.nexrify.music.data.call.CallManager.getInstance().checkIncomingNow() }
    }

    private fun handleChatIntent(intent: android.content.Intent?) {
        handleCallIntent(intent)
        // Notifikasi push yang ditampilkan sistem saat aplikasi tertutup membawa datanya sebagai extra
        id.nexrify.music.push.PushHandler.route(intent)
        if (intent?.getBooleanExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_CHAT, false) == true) {
            id.nexrify.music.data.chat.ChatNav.request.value = intent.getLongExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_SEQ, 0L)
            intent.removeExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_CHAT)
        }
        intent?.getStringExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_PROFILE)?.takeIf { it.isNotBlank() }?.let {
            id.nexrify.music.data.chat.ChatNav.profileRequest.value = it
            intent?.removeExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_PROFILE)
        }
        if (intent?.getBooleanExtra("nexrify.open_mailbox", false) == true) {
            id.nexrify.music.data.chat.ChatNav.mailboxRequest.value = true
            intent.removeExtra("nexrify.open_mailbox")
        }
        if (intent?.getBooleanExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_NOTIFS, false) == true) {
            id.nexrify.music.data.chat.ChatNav.notifCenterRequest.value = true
            intent.removeExtra(id.nexrify.music.data.chat.ChatNotifier.EXTRA_OPEN_NOTIFS)
        }
    }

    /** Tautan playlist (https://nexrify.biz.id/playlist/<username>/<id>) yang dibuka dari browser, chat, dll. */
    private fun handleLinkIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_VIEW) return
        val playlistId = PlaylistShareNav.parseId(intent.data) ?: return
        PlaylistShareNav.request.value = playlistId
        intent.data = null // jangan diproses ulang saat Activity dibuat ulang
    }

    /** Tautan undangan ruang Dengar Bersama: https://nexrify.biz.id/mubar/KODE. Kodenya divalidasi lagi sebelum dipakai. */
    private fun handleMubarLink(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_VIEW) return
        val u = intent.data ?: return
        val segs = u.pathSegments
        if (segs.size < 2 || segs[0] != "mubar") return
        id.nexrify.music.data.chat.ChatNav.mubarRequest.value = "link:" + segs[1]
        intent.data = null
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleChatIntent(intent)
        handleLinkIntent(intent)
        handleMubarLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this, pipActionReceiver, android.content.IntentFilter(ACTION_PIP_HANGUP),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        handleChatIntent(intent)
        if (savedInstanceState == null) { handleLinkIntent(intent); handleMubarLink(intent) }

        lifecycleScope.launch {
            id.nexrify.music.data.call.CallManager.getInstance().phase.collect { ph ->
                if (ph == id.nexrify.music.data.call.CallPhase.IDLE) closePipIfCallEnded()
            }
        }

        // Biar Android 12 ke atas bisa masuk PiP otomatis begitu telepon berjalan.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            lifecycleScope.launch {
                id.nexrify.music.data.call.CallManager.getInstance().phase.collect {
                    runCatching { setPictureInPictureParams(pipParams()) }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val themeStyle by viewModel.themeStyle.collectAsState()
            val hazeState = remember { dev.chrisbanes.haze.HazeState() }
            val language by viewModel.settingsManager.language.collectAsState()
            // configChanges menahan "locale", jadi activity tidak dibuat ulang saat bahasa sistem berganti.
            // Ambil locale dari konfigurasi yang diamati supaya teks ikut berubah langsung.
            val systemLocaleTag = androidx.compose.ui.platform.LocalConfiguration.current.let {
                androidx.core.os.ConfigurationCompat.getLocales(it).get(0)?.language.orEmpty()
            }
            val strings = remember(language, systemLocaleTag) { Strings(viewModel.settingsManager.isEnglish()) }
            val initialLoadDone by viewModel.initialLoadDone.collectAsState()

            // Panggilan suara tanpa musik: begitu panggilan dimulai, jeda pemutar kalau sedang memutar.
            val callPhase by id.nexrify.music.data.call.CallManager.getInstance().phase.collectAsState()
            LaunchedEffect(callPhase) {
                if (callPhase != id.nexrify.music.data.call.CallPhase.IDLE && viewModel.isPlaying.value) viewModel.togglePlayPause()
            }

            // "Lagi dengar apa": hanya kalau pengguna menyalakannya di Pengaturan pesan. Server menyimpan 5,5 menit, jadi diumumkan ulang tiap 4 menit.
            val npTrack by viewModel.currentTrack.collectAsState()
            val npPlaying by viewModel.isPlaying.collectAsState()
            val dmLocalVer by id.nexrify.music.data.chat.DmManager.getInstance().localVersion.collectAsState()
            LaunchedEffect(npTrack?.id, npPlaying, dmLocalVer) {
                val dm = id.nexrify.music.data.chat.DmManager.getInstance()
                val t = npTrack
                if (!dm.shareNowPlaying() || !npPlaying || t == null || !id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) {
                    dm.publishNowPlaying(null)
                } else {
                    while (true) {
                        dm.publishNowPlaying(t)
                        kotlinx.coroutines.delay(240_000L)
                    }
                }
            }

            val appContext = androidx.compose.ui.platform.LocalContext.current
            val updateManager = remember { UpdateManager.getInstance() }
            val availableUpdate by updateManager.available.collectAsState()
            // Naik setiap aplikasi kembali ke depan, supaya rilis baru (terutama yang wajib) terdeteksi lagi.
            var resumeTick by remember { mutableStateOf(0) }
            androidx.compose.runtime.DisposableEffect(appContext) {
                val owner = appContext as? androidx.lifecycle.LifecycleOwner
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
                }
                owner?.lifecycle?.addObserver(observer)
                onDispose { owner?.lifecycle?.removeObserver(observer) }
            }
            LaunchedEffect(resumeTick) {
                // Deteksi rilis baru dan ambil kotak surat lewat website Nexrify.
                updateManager.checkOnLaunch()
                MailboxManager.getInstance().refresh()
            }

            var crashReport by remember { mutableStateOf(CrashReporter.pending(appContext)) }

            var showLaunch by remember { mutableStateOf(true) }
            val loadProgress = rememberEstimatedProgress(active = !initialLoadDone)
            val launchStart = remember { System.currentTimeMillis() }
            LaunchedEffect(initialLoadDone) {
                if (initialLoadDone) {
                    // Biarkan animasi pembuka selesai (teks diketik pelan, jeda, garis loading terisi) sebelum layar hilang.
                    val elapsed = System.currentTimeMillis() - launchStart
                    delay(maxOf(1300L, LAUNCH_MIN_MS - elapsed))
                    showLaunch = false
                }
            }
            LaunchedEffect(Unit) {
                delay(15_000) // jaring pengaman kalau jaringan macet
                showLaunch = false
            }

            // Sesuaikan dengan ukuran layar, dpi, dan skala font perangkat: layar sempit (dpi tinggi / "ukuran tampilan" besar)
            // diperkecil proporsional ke lebar acuan 360dp, dan skala font dibatasi supaya tata letak tidak pecah.
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            val adaptiveDensity = remember(cfg.screenWidthDp, cfg.densityDpi, cfg.fontScale, baseDensity.density) {
                val minSide = minOf(cfg.screenWidthDp, cfg.screenHeightDp).coerceAtLeast(1)
                val shrink = if (minSide < 360) (minSide / 360f).coerceIn(0.78f, 1f) else 1f
                androidx.compose.ui.unit.Density(
                    density = baseDensity.density * shrink,
                    fontScale = baseDensity.fontScale.coerceIn(0.85f, 1.15f)
                )
            }
            CompositionLocalProvider(
                LocalStrings provides strings,
                id.nexrify.music.ui.components.LocalHazeState provides hazeState,
                androidx.compose.ui.platform.LocalDensity provides adaptiveDensity
            ) {
                NexrifyTheme(themeMode = themeMode, themeStyle = themeStyle) {
                    Box(Modifier.fillMaxSize()) {
                        crashReport?.let { report ->
                            CrashReportDialog(report = report, onClose = { CrashReporter.clear(appContext); crashReport = null })
                        }
                        val nexUser by AccountManager.getInstance().user.collectAsState()
                        var sawLogout by remember { mutableStateOf(false) }
                        LaunchedEffect(nexUser?.id) {
                            if (nexUser == null) {
                                sawLogout = true
                            } else {
                                // Segarkan profil dan tarik data akun (tidak mengganggu kalau offline).
                                AccountManager.getInstance().refresh()
                                AccountSync.getInstance().initialSync(preferLocal = false)
                                MailboxManager.getInstance().refresh()
                                // Akun baru masuk setelah keluar: beranda dimuat ulang dari selera akun ini.
                                if (sawLogout) { sawLogout = false; viewModel.refreshAfterLogin() }
                            }
                        }
                        if (nexUser == null) AuthScreen() else MainAppScreen(viewModel = viewModel)
                        // Musik Bareng: sinkron lagu, undangan masuk, dan lembar ruangan.
                        if (nexUser != null) id.nexrify.music.ui.components.MubarHost(viewModel)
                        if (nexUser != null) availableUpdate?.let { release ->
                            val updateProgress by id.nexrify.music.data.update.AppUpdater.state.collectAsState()
                            // Kembali dari pengaturan izin pasang: lanjutkan ke tombol Pasang.
                            LaunchedEffect(resumeTick) {
                                id.nexrify.music.data.update.AppUpdater.refreshPermission(appContext, release.version)
                            }
                            UpdateDialog(
                                release = release,
                                progress = updateProgress,
                                onLater = {
                                    id.nexrify.music.data.update.AppUpdater.reset()
                                    updateManager.later(release)
                                },
                                onUpdate = { id.nexrify.music.data.update.AppUpdater.start(appContext, release) },
                                onInstall = { id.nexrify.music.data.update.AppUpdater.install(appContext) },
                                onBrowser = {
                                    runCatching {
                                        appContext.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                    if (!release.mandatory) updateManager.dismissWithoutSnooze()
                                }
                            )
                        }
                        if (nexUser != null && !showLaunch) {
                            // Wajib izin lokasi untuk Maghrib, lalu pantau waktu Maghrib secara real-time.
                            id.nexrify.music.ui.components.LocationPermissionPrompt()
                            id.nexrify.music.ui.components.MaghribReminderHost(viewModel)
                        }
                        // Popup pemberitahuan bergaya untuk semua fitur.
                        id.nexrify.music.ui.components.NexNotificationHost()
                        AnimatedVisibility(
                            visible = showLaunch,
                            enter = fadeIn(tween(120)),
                            exit = fadeOut(tween(300))
                        ) {
                            val colors = id.nexrify.music.ui.theme.NexrifyAppTheme.colors
                            // Satu-satunya layar loading: animasi ketik "Nexrify" + garis progres dengan persen.
                            id.nexrify.music.ui.components.NexLaunchLoading(
                                progress = loadProgress,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colors.background)
                                    .padding(horizontal = 44.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MainAppScreen(viewModel: MusicViewModel) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // Dibuka dari notifikasi Global Chat: pindah ke layar chat dan sorot pesannya.
    val chatRequest by id.nexrify.music.data.chat.ChatNav.request.collectAsState()
    LaunchedEffect(chatRequest) {
        val seq = chatRequest ?: return@LaunchedEffect
        id.nexrify.music.data.chat.ChatNav.request.value = null
        if (id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) navController.navigate("chat?seq=$seq") { launchSingleTop = true }
    }

    // Notifikasi pengikut baru: buka Global Chat lalu profil orangnya. Notifikasi gabungan: buka pusat notifikasi.
    val profileRequest by id.nexrify.music.data.chat.ChatNav.profileRequest.collectAsState()
    LaunchedEffect(profileRequest) {
        if (profileRequest == null) return@LaunchedEffect
        if (id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) navController.navigate("chat?seq=0") { launchSingleTop = true }
        else id.nexrify.music.data.chat.ChatNav.profileRequest.value = null
    }
    // Chat pribadi: dari notifikasi atau tombol "Kirim pesan" di profil. Kosong = daftar pesan, selain itu username lawan bicara.
    val dmRequest by id.nexrify.music.data.chat.ChatNav.dmRequest.collectAsState()
    LaunchedEffect(dmRequest) {
        val u = dmRequest ?: return@LaunchedEffect
        id.nexrify.music.data.chat.ChatNav.dmRequest.value = null
        if (!id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) return@LaunchedEffect
        if (u.isBlank()) navController.navigate("dm") { launchSingleTop = true }
        else navController.navigate("dmchat/" + android.net.Uri.encode(u)) { launchSingleTop = true }
    }
    val notifRequest by id.nexrify.music.data.chat.ChatNav.notifCenterRequest.collectAsState()
    LaunchedEffect(notifRequest) {
        if (!notifRequest) return@LaunchedEffect
        id.nexrify.music.data.chat.ChatNav.notifCenterRequest.value = false
        navController.navigate("notifications") { launchSingleTop = true }
    }

    val mailRequest by id.nexrify.music.data.chat.ChatNav.mailboxRequest.collectAsState()
    LaunchedEffect(mailRequest) {
        if (!mailRequest) return@LaunchedEffect
        id.nexrify.music.data.chat.ChatNav.mailboxRequest.value = false
        navController.navigate("mailbox") { launchSingleTop = true }
    }

    // Tautan undangan ruang (https://nexrify.biz.id/mubar/KODE) atau ketukan notifikasi Dengar Bersama: gabung (kalau ada kode) lalu buka layarnya.
    val mubarRequest by id.nexrify.music.data.chat.ChatNav.mubarRequest.collectAsState()
    LaunchedEffect(mubarRequest) {
        val req = mubarRequest ?: return@LaunchedEffect
        id.nexrify.music.data.chat.ChatNav.mubarRequest.value = null
        if (!id.nexrify.music.data.account.AccountManager.getInstance().isLoggedIn()) return@LaunchedEffect
        val mb = id.nexrify.music.data.mubar.MubarManager.getInstance()
        val code = id.nexrify.music.ui.screens.parseJoinInput(req.removePrefix("link:"))
        if (code != null && mb.room.value == null) {
            try { mb.join(code) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) {
                id.nexrify.music.ui.components.NexNotifier.error(id.nexrify.music.i18n.currentStrings().mubarJoinFail, id.nexrify.music.i18n.currentStrings().mubarTitle)
            }
        }
        navController.navigate("mubar") { launchSingleTop = true }
    }
    // Permintaan membuka layar Dengar Bersama (pemutar penuh, pil "Kembali ke ruang", dll.).
    LaunchedEffect(Unit) {
        id.nexrify.music.data.mubar.MubarManager.getInstance().openRequest.collect {
            navController.navigate("mubar") { launchSingleTop = true }
        }
    }

    val currentTrack by viewModel.currentTrack.collectAsState()
    // Mini player yang ditutup pengguna: disembunyikan untuk lagu ini, muncul lagi saat lagu berganti.
    var dismissedTrackId by remember { mutableStateOf<String?>(null) }
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isLoadingTrack by viewModel.isLoadingTrack.collectAsState()
    val isExpanded by viewModel.isPlayerExpanded.collectAsState()
    val isShuffle by viewModel.isShuffle.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()

    BackHandler(enabled = isExpanded) {
        viewModel.expandPlayer(false)
    }

    val colors = id.nexrify.music.ui.theme.NexrifyAppTheme.colors

    // Selama di dalam ruang Dengar Bersama, pemutar lokal disembunyikan: lagu hanya dari ruang.
    val inMubarRoom by id.nexrify.music.data.mubar.MubarManager.getInstance().room.collectAsState()
    val showNav = currentRoute?.startsWith(Screen.SearchPage.BASE) != true && currentRoute != "mailbox" && currentRoute != "donate" && currentRoute != "feedback" && currentRoute != "stickers" && currentRoute != "notifications" && currentRoute != "mubar" && currentRoute?.startsWith("chat") != true && currentRoute?.startsWith("dm") != true

    // Layar dalam (bukan tab utama): mini player dan tombol pemulihnya disembunyikan supaya tidak menutupi isi layar.
    val libraryHidesMini by id.nexrify.music.ui.components.PlayerChrome.hideMiniPlayer.collectAsState()
    val hideMini = libraryHidesMini || currentRoute?.startsWith("chat") == true || currentRoute?.startsWith("dm") == true ||
        currentRoute in setOf("mubar", "notifications", "mailbox", "donate", "feedback", "stickers")

    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        NexAmbientBackdrop()
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (showNav && !id.nexrify.music.ui.theme.NexrifyAppTheme.isGlass) {
                    // Gaya NORMAL: bar navigasi Material datar menempel di bawah (tata letak asli ori).
                    NavigationBar(containerColor = colors.background, tonalElevation = 0.dp) {
                        Screen.bottomNavItems.forEach { screen ->
                            NavigationBarItem(
                                selected = currentRoute == screen.route,
                                onClick = {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(imageVector = screen.icon, contentDescription = screen.title(S)) },
                                label = { Text(screen.title(S)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.textPrimary,
                                    selectedTextColor = colors.textPrimary,
                                    unselectedIconColor = colors.textMuted,
                                    unselectedTextColor = colors.textMuted,
                                    indicatorColor = colors.card
                                )
                            )
                        }
                    }
                } else if (showNav) {
                    val navChatUnread by id.nexrify.music.data.chat.ChatManager.getInstance().mentionUnread.collectAsState()
                    val navNotifUnread by id.nexrify.music.data.notif.NotifCenter.getInstance().unread.collectAsState()
                    val navDmUnread by id.nexrify.music.data.chat.DmManager.getInstance().unread.collectAsState()
                    val navMailUnread by id.nexrify.music.data.mailbox.MailboxManager.getInstance().unreadCount.collectAsState()
                    val profileBadge = navChatUnread + navNotifUnread + navDmUnread + navMailUnread > 0
                    val navItems = Screen.bottomNavItems.map {
                        NavTabItem(it.route, it.title(S), it.icon, it.icon, badge = it == Screen.Profile && profileBadge)
                    }
                    val navigateTo: (String) -> Unit = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    NexFloatingNavBar(
                        items = navItems,
                        currentRoute = currentRoute ?: "",
                        onNavigate = navigateTo,
                        onSwipe = { direction ->
                            val index = Screen.bottomNavItems.indexOfFirst { currentRoute == it.route }.coerceAtLeast(0)
                            Screen.bottomNavItems.getOrNull((index + direction).coerceIn(0, Screen.bottomNavItems.lastIndex))
                                ?.let { navigateTo(it.route) }
                        }
                    )
                }
            }
        ) { innerPadding ->
            val glassHaze = id.nexrify.music.ui.components.LocalHazeState.current
            val isGlassNow = id.nexrify.music.ui.theme.NexrifyAppTheme.isGlass
            // Gaya Glass: konten digambar sampai dasar layar supaya navbar dan mini player benar-benar
            // mengaburkan apa yang ada di belakangnya (seperti kaca). Gaya Normal tetap berhenti di atas navbar.
            val navBarHeight = if (isGlassNow) innerPadding.calculateBottomPadding() else 0.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        bottom = if (isGlassNow) 0.dp else innerPadding.calculateBottomPadding()
                    )
            ) {
              androidx.compose.runtime.CompositionLocalProvider(
                id.nexrify.music.ui.components.LocalContentBottomInset provides navBarHeight
              ) {
                // Konten layar + latar ambient = sumber blur. Navbar dan mini player (digambar di atasnya) mengaburkannya.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (glassHaze != null && isGlassNow) Modifier
                                .glassBlurSource(glassHaze, enabled = true)
                                .nexAmbientBackdrop()
                            else Modifier
                        )
                ) {
                    val online by viewModel.isOnline.collectAsState()
                    if (!online) {
                        val bannerColors = id.nexrify.music.ui.theme.NexrifyAppTheme.colors
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(bannerColors.card)
                                .clickable {
                                    viewModel.requestOfflineTab()
                                    navController.navigate(Screen.Library.route) {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = S.offlineBanner,
                                color = bannerColors.textSecondary,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = S.offlineBannerAction,
                                color = bannerColors.textPrimary,
                                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                id.nexrify.music.ui.components.CallOverlay()
                NavHost(
                    navController = navController,
                    startDestination = Screen.Home.route,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(
                        bottom = 0.dp
                    ),
                    // Transisi halus ala iOS: pindah tab bergeser searah tab tujuan (indeks lebih besar = masuk dari kanan,
                    // indeks lebih kecil = masuk dari kiri); halaman detail masuk dari kanan dan kembali ke kanan.
                    enterTransition = {
                        val from = Screen.bottomNavItems.indexOfFirst { it.route == initialState.destination.route }
                        val to = Screen.bottomNavItems.indexOfFirst { it.route == targetState.destination.route }
                        val dir = if (from >= 0 && to >= 0) (if (to > from) 1 else -1) else 1
                        val dist = if (from >= 0 && to >= 0) 6 else 8
                        androidx.compose.animation.slideInHorizontally(
                            androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
                        ) { w -> dir * w / dist } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260))
                    },
                    exitTransition = {
                        val from = Screen.bottomNavItems.indexOfFirst { it.route == initialState.destination.route }
                        val to = Screen.bottomNavItems.indexOfFirst { it.route == targetState.destination.route }
                        val dir = if (from >= 0 && to >= 0) (if (to > from) 1 else -1) else 1
                        androidx.compose.animation.slideOutHorizontally(
                            androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
                        ) { w -> -dir * w / 10 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180))
                    },
                    popEnterTransition = {
                        androidx.compose.animation.slideInHorizontally(
                            androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
                        ) { w -> -w / 8 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260))
                    },
                    popExitTransition = {
                        androidx.compose.animation.slideOutHorizontally(
                            androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))
                        ) { w -> w / 8 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180))
                    }
                ) {
                    composable(Screen.Home.route) {
                        HomeScreen(
                            viewModel = viewModel,
                        )
                    }
                    composable("donate") {
                        DonateScreen(onBack = { navController.popBackStack() })
                    }
                    composable("notifications") {
                        NotificationScreen(
                            onBack = { navController.popBackStack() },
                            onOpenProfile = { name -> ChatNav.profileRequest.value = name },
                            onOpenChat = { seq -> navController.navigate("chat?seq=$seq") }
                        )
                    }
                    composable("mailbox") {
                        MailboxScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = "chat?seq={seq}",
                        arguments = listOf(navArgument("seq") { type = NavType.LongType; defaultValue = 0L })
                    ) { entry ->
                        ChatScreen(
                            viewModel = viewModel,
                            highlightSeq = entry.arguments?.getLong("seq") ?: 0L,
                            onBack = { navController.popBackStack() },
                            onOpenFeedback = { navController.navigate("feedback") }
                        )
                    }
                    composable("dm") {
                        DmInboxScreen(
                            onBack = { navController.popBackStack() },
                            onOpenChat = { name -> navController.navigate("dmchat/" + android.net.Uri.encode(name)) }
                        )
                    }
                    composable(
                        route = "dmchat/{name}",
                        arguments = listOf(navArgument("name") { type = NavType.StringType })
                    ) { entry ->
                        DmThreadScreen(
                            viewModel = viewModel,
                            username = entry.arguments?.getString("name").orEmpty(),
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("feedback") {
                        FeedbackScreen(onBack = { navController.popBackStack() })
                    }
                    composable("mubar") {
                        DengarBersamaScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
                    }
                    composable("stickers") {
                        StickerStudioScreen(onBack = { navController.popBackStack() })
                    }
                    composable(Screen.Search.route) {
                        SearchScreen(onOpenSearchPage = { q ->
                            // Tautan playlist yang ditempel di kolom cari langsung dibuka sebagai playlist.
                            val shared = PlaylistShareNav.parseText(q)
                            if (shared != null) PlaylistShareNav.request.value = shared
                            else navController.navigate(Screen.SearchPage.route(q))
                        })
                    }
                    composable(
                        route = Screen.SearchPage.ROUTE,
                        arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })
                    ) { entry ->
                        SearchPageScreen(
                            viewModel = viewModel,
                            initialQuery = entry.arguments?.getString("q").orEmpty(),
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Screen.Library.route) {
                        LibraryScreen(viewModel = viewModel)
                    }
                    composable(Screen.Profile.route) {
                        ProfileScreen(
                            viewModel = viewModel,
                            onOpenChat = { navController.navigate("mubar") { launchSingleTop = true } },
                            onOpenNotifications = { navController.navigate("notifications") },
                            onOpenMailbox = { navController.navigate("mailbox") },
                            onOpenDm = { navController.navigate("dm") },
                            onOpenDonate = { navController.navigate("donate") },
                            onOpenFeedback = { navController.navigate("feedback") },
                            onOpenStickers = { navController.navigate("stickers") }
                        )
                    }
                }
                }
              }

                // Tombol kecil untuk memunculkan lagi mini player yang tadi ditutup.
                if (!hideMini && inMubarRoom == null && currentTrack != null && !isExpanded && currentTrack!!.id == dismissedTrackId) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp + navBarHeight)
                            .size(52.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.border, androidx.compose.foundation.shape.CircleShape)
                            .clickable { dismissedTrackId = null },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = id.nexrify.music.ui.icons.NexIcons.KeyboardArrowUp,
                            contentDescription = S.cd("Show player"),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        if (isPlaying) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(9.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(colors.accent)
                            )
                        }
                    }
                }

                // Floating MiniPlayer above bottom nav bar (disembunyikan di Global Chat supaya tidak menutupi kolom kirim)
                if (!hideMini && inMubarRoom == null && currentTrack != null && !isExpanded && currentTrack!!.id != dismissedTrackId) {
                    MiniPlayerContainer(
                        viewModel = viewModel,
                        track = currentTrack!!,
                        isPlaying = isPlaying,
                        isLoading = isLoadingTrack,
                        onDismiss = { dismissedTrackId = currentTrack?.id },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp + navBarHeight)
                    )
                }

                // Pengingat Musik Bareng: tampil di atas mini player selama masih di ruangan.
                if (!hideMini && !isExpanded) {
                    id.nexrify.music.ui.components.MubarReturnPill(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = (if (inMubarRoom == null && currentTrack != null && currentTrack!!.id != dismissedTrackId) 164.dp else 96.dp) + navBarHeight)
                    )
                }
            }
        }

        // Tautan playlist yang dibagikan orang lain: tampil sebagai dialog di atas layar mana pun, tanpa berpindah halaman.
        id.nexrify.music.ui.components.SharedPlaylistHost(
            viewModel = viewModel,
            onOpenLibrary = {
                navController.navigate(Screen.Library.route) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )

        // Full-Screen Player overlay
        AnimatedVisibility(
            visible = isExpanded && currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            currentTrack?.let { track ->
                FullPlayerSheet(
                    // Serap semua sentuhan supaya ketukan di area kosong player tidak tembus ke layar di bawahnya
                    // (misalnya tombol Home / tombol kembali di belakang player).
                    modifier = Modifier.pointerInput(Unit) { detectTapGestures { } },
                    track = track,
                    viewModel = viewModel,
                    isPlaying = isPlaying,
                    isLoading = isLoadingTrack,
                    isShuffle = isShuffle,
                    repeatMode = repeatMode,
                    onPlayPauseClick = { viewModel.togglePlayPause() },
                    onSkipNextClick = { viewModel.skipNext() },
                    onSkipPreviousClick = { viewModel.skipPrevious() },
                    onShuffleClick = { viewModel.toggleShuffle() },
                    onRepeatClick = { viewModel.toggleRepeat() },
                    onFavoriteClick = { viewModel.toggleFavorite(track) },
                    onDismiss = { viewModel.expandPlayer(false) },
                    onOpenArtist = { name ->
                        val q = name.trim()
                        if (q.isNotEmpty()) {
                            viewModel.expandPlayer(false)
                            navController.navigate(Screen.SearchPage.route(q))
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun MiniPlayerContainer(
    viewModel: MusicViewModel,
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val currentPosMs by viewModel.playbackPosition.collectAsState()
    val durMs by viewModel.duration.collectAsState()
    val effDur = if (durMs > 0) durMs else (track.durationSeconds * 1000L).coerceAtLeast(1L)
    val progressFloat = (currentPosMs.toFloat() / effDur.toFloat()).coerceIn(0f, 1f)

    MiniPlayer(
        track = track,
        isPlaying = isPlaying,
        isLoading = isLoading,
        progress = progressFloat,
        onPlayPauseClick = { viewModel.togglePlayPause() },
        onSkipNextClick = { viewModel.skipNext() },
        onClick = { viewModel.expandPlayer(true) },
        onDismiss = onDismiss,
        modifier = modifier
    )
}
