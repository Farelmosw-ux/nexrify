package id.nexrify.music.ui.components

import id.nexrify.music.data.remote.NexrifyLinks
import id.nexrify.music.data.update.UpdateManager

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import id.nexrify.music.data.prayer.MaghribManager

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import id.nexrify.music.capsule.MusicCapsuleController
import id.nexrify.music.R
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.currentStrings
import id.nexrify.music.ui.components.NexFooter

import id.nexrify.music.ui.icons.NexIcons

import android.widget.Toast
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.nexrify.music.data.settings.AudioQuality
import id.nexrify.music.data.settings.AudioSubQuality
import id.nexrify.music.data.settings.AppLanguage
import id.nexrify.music.data.settings.SettingsManager
import id.nexrify.music.data.settings.ThemeMode
import id.nexrify.music.data.settings.ThemeStyle
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.donate.DonateManager
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private fun compareVersions(current: String, latest: String): Int {
    val a = current.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    val b = latest.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val left = a.getOrElse(i) { 0 }
        val right = b.getOrElse(i) { 0 }
        if (left != right) return left.compareTo(right)
    }
    return 0
}

private sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    object NoRelease : UpdateState()
    object Failed : UpdateState()
    data class Latest(val current: String) : UpdateState()
    data class Available(val current: String, val latest: String) : UpdateState()
}

@Composable
fun SettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    val settingsManager = remember { SettingsManager.getInstance() }
    val currentTheme by settingsManager.themeMode.collectAsState()
    val currentThemeStyle by settingsManager.themeStyle.collectAsState()
    var showThemeStylePicker by remember { mutableStateOf(false) }
    val currentQuality by settingsManager.audioQuality.collectAsState()
    val currentSub by settingsManager.audioSubQuality.collectAsState()
    val downloadSub by settingsManager.downloadSubQuality.collectAsState()
    var showThemeModePicker by remember { mutableStateOf(false) }
    var showAudioPicker by remember { mutableStateOf(false) }
    var showDownloadPicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showTransitionPicker by remember { mutableStateOf(false) }
    var showFadePicker by remember { mutableStateOf(false) }
    val autoTranslate by settingsManager.autoTranslate.collectAsState()
    val currentLanguage by settingsManager.language.collectAsState()

    var cacheSize by remember { mutableStateOf<String?>(null) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var latestReleaseUrl by remember { mutableStateOf(NexrifyLinks.SITE) }
    var updateBusy by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val maghribManager = remember { MaghribManager.getInstance() }
    val maghribStatus by maghribManager.status.collectAsState()
    val maghribPlace by maghribManager.place.collectAsState()
    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        maghribManager.refresh()
        if (granted) NexNotifier.success(currentStrings().locGranted, currentStrings().noteLocationTitle)
    }
    LaunchedEffect(Unit) { maghribManager.refresh() }
    val capsuleEnabled by settingsManager.capsuleEnabled.collectAsState()
    var overlayGranted by remember { mutableStateOf(MusicCapsuleController.canDrawOverlays(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = MusicCapsuleController.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        cacheSize = settingsManager.getFormattedCacheSizeAsync()
    }

    if (showAudioPicker) AudioQualityDialog(
        current = currentSub,
        onSelect = { settingsManager.setAudioSubQuality(it) },
        onDismiss = { showAudioPicker = false }
    )
    if (showDownloadPicker) SelectDialog(
        title = S.downloadQualityDefaultTitle,
        options = AudioSubQuality.values().map { it to it.badge },
        descriptions = AudioSubQuality.values().associateWith { S.subQualityDesc(it) },
        selected = downloadSub,
        onSelect = { settingsManager.setDownloadSubQuality(it) },
        onDismiss = { showDownloadPicker = false },
        closeOnSelect = false
    )
    if (showThemeStylePicker) SelectDialog(
        title = S.chooseThemeStyle,
        options = listOf(ThemeStyle.NORMAL to S.themeStyleNormal, ThemeStyle.LIQUID_GLASS to S.themeStyleGlass),
        descriptions = mapOf(ThemeStyle.NORMAL to S.themeStyleNormalDesc, ThemeStyle.LIQUID_GLASS to S.themeStyleGlassDesc),
        selected = currentThemeStyle,
        onSelect = { settingsManager.setThemeStyle(it); showThemeStylePicker = false },
        onDismiss = { showThemeStylePicker = false }
    )

    if (showThemeModePicker) SelectDialog(
        title = S.chooseThemeMode,
        options = listOf(ThemeMode.SYSTEM to S.themeSystem, ThemeMode.DARK to S.themeDark, ThemeMode.LIGHT to S.themeLight),
        descriptions = mapOf(ThemeMode.SYSTEM to S.themeSystemDesc, ThemeMode.DARK to S.themeDarkDesc, ThemeMode.LIGHT to S.themeLightDesc),
        selected = currentTheme,
        onSelect = { settingsManager.setThemeMode(it); showThemeModePicker = false },
        onDismiss = { showThemeModePicker = false }
    )
    if (showLanguagePicker) SelectDialog(
        title = S.chooseLanguage,
        options = listOf(AppLanguage.SYSTEM to S.langSystem, AppLanguage.INDONESIAN to S.langId, AppLanguage.ENGLISH to S.langEn),
        descriptions = emptyMap(),
        selected = currentLanguage,
        onSelect = { settingsManager.setLanguage(it); showLanguagePicker = false },
        onDismiss = { showLanguagePicker = false }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .nexGlass(RoundedCornerShape(32.dp), GlassLevel.Thick, floating = true)
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppFavicon(34.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = S.settings,
                                style = Typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(S.appTagline, style = Typography.bodySmall, color = colors.textMuted)
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .nexGlass(CircleShape, GlassLevel.Regular)
                    ) {
                        Icon(
                            imageVector = NexIcons.Close,
                            contentDescription = S.close,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // ---- Gaya Kuro: baris pilihan (select), bukan kartu panjang ----
                SettingsSectionHeader(S.settingsSectionAudio)
                SettingsGroupCard {
                    SettingsSelectRow(NexIcons.GraphicEq, S.streamQualityTitle, "${S.qualityTitle(currentQuality)} • ${currentSub.badge}") { showAudioPicker = true }
                    SettingsRowDivider()
                    SettingsSelectRow(NexIcons.Download, S.downloadQualityDefaultTitle, downloadSub.badge) { showDownloadPicker = true }
                }

                SettingsSectionHeader(S.settingsSectionLang)
                SettingsGroupCard {
                    SettingsSelectRow(
                        NexIcons.Palette, S.themeTitle,
                        when (currentTheme) { ThemeMode.SYSTEM -> S.themeSystem; ThemeMode.DARK -> S.themeDark; ThemeMode.LIGHT -> S.themeLight }
                    ) { showThemeModePicker = true }
                    SettingsRowDivider()
                    SettingsSelectRow(
                        NexIcons.Palette, S.themeStyleTitle,
                        if (currentThemeStyle == ThemeStyle.NORMAL) S.themeStyleNormal else S.themeStyleGlass
                    ) { showThemeStylePicker = true }
                    SettingsRowDivider()
                    SettingsSelectRow(
                        NexIcons.Translate, S.languageTitle,
                        when (currentLanguage) {
                            AppLanguage.SYSTEM -> S.langSystem
                            AppLanguage.INDONESIAN -> S.langId
                            AppLanguage.ENGLISH -> S.langEn
                        }
                    ) { showLanguagePicker = true }
                }

                SettingsSectionHeader(S.settingsSectionLyrics)
                SettingsGroupCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(NexIcons.Translate)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(S.lyricsTranslateTitle, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text(S.lyricsTranslateDesc, style = Typography.bodySmall, color = colors.textMuted)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = autoTranslate,
                            onCheckedChange = { settingsManager.setAutoTranslate(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.background,
                                checkedTrackColor = colors.accent,
                                uncheckedThumbColor = colors.textSecondary,
                                uncheckedTrackColor = colors.card
                            )
                        )
                    }
                }

                SettingsSectionHeader(S.settingsSectionPlayback)
                SettingsGroupCard {
                    val transition by settingsManager.trackTransition.collectAsState()
                    val fadeSec by settingsManager.fadeSeconds.collectAsState()
                    val transitionName = when (transition) {
                        SettingsManager.TRANSITION_GAPLESS -> S.transitionGapless
                        SettingsManager.TRANSITION_FADE -> S.transitionFade
                        else -> S.transitionOff
                    }
                    val resumeOnLaunch by settingsManager.resumeOnLaunch.collectAsState()
                    SettingsSwitchRow(NexIcons.PlayArrow, S.resumeOnLaunchTitle, S.resumeOnLaunchDesc, resumeOnLaunch) { settingsManager.setResumeOnLaunch(it) }
                    SettingsRowDivider()
                    SettingsSelectRow(NexIcons.GraphicEq, S.transitionTitle, transitionName) { showTransitionPicker = true }
                    if (transition == SettingsManager.TRANSITION_FADE) {
                        SettingsRowDivider()
                        SettingsSelectRow(NexIcons.GraphicEq, S.fadeDurationTitle, S.secondsLabel(fadeSec)) { showFadePicker = true }
                    }
                    if (showTransitionPicker) {
                        SelectDialog(
                            title = S.transitionTitle,
                            options = listOf(
                                SettingsManager.TRANSITION_OFF to S.transitionOff,
                                SettingsManager.TRANSITION_GAPLESS to S.transitionGapless,
                                SettingsManager.TRANSITION_FADE to S.transitionFade
                            ),
                            descriptions = mapOf(
                                SettingsManager.TRANSITION_OFF to S.transitionOffDesc,
                                SettingsManager.TRANSITION_GAPLESS to S.transitionGaplessDesc,
                                SettingsManager.TRANSITION_FADE to S.transitionFadeDesc
                            ),
                            selected = transition,
                            onSelect = { settingsManager.setTrackTransition(it) },
                            onDismiss = { showTransitionPicker = false }
                        )
                    }
                    if (showFadePicker) {
                        SelectDialog(
                            title = S.fadeDurationTitle,
                            options = listOf(2, 3, 4, 6, 8, 10).map { it to S.secondsLabel(it) },
                            descriptions = emptyMap(),
                            selected = fadeSec,
                            onSelect = { settingsManager.setFadeSeconds(it) },
                            onDismiss = { showFadePicker = false }
                        )
                    }
                }

                val ytmLoggedIn by id.nexrify.music.data.auth.AuthManager.getInstance().authState.collectAsState()
                if (ytmLoggedIn != null) {
                    SettingsSectionHeader(S.settingsSectionYtm)
                    SettingsGroupCard {
                        val ytm = remember { id.nexrify.music.data.ytmusic.YtMusicSync.get(context) }
                        val ytmAuto by ytm.autoSync.collectAsState()
                        val ytmAutoDl by ytm.autoDownload.collectAsState()
                        val ytmState by ytm.state.collectAsState()
                        val ytmLastAt by ytm.lastSyncAt.collectAsState()
                        val ytmLastCount by ytm.lastCount.collectAsState()
                        SettingsSwitchRow(NexIcons.Sync, S.ytmAutoSyncTitle, S.ytmAutoSyncDesc, ytmAuto) { ytm.setAutoSync(it) }
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            NexIcons.Download, S.ytmAutoDownloadTitle,
                            S.ytmAutoDownloadDesc(id.nexrify.music.data.ytmusic.YtMusicSync.AUTO_DOWNLOAD_CAP), ytmAutoDl
                        ) { ytm.setAutoDownload(it) }
                        SettingsRowDivider()
                        val statusText = when (val st = ytmState) {
                            is id.nexrify.music.data.ytmusic.YtmSyncState.Syncing -> S.ytmSyncing
                            is id.nexrify.music.data.ytmusic.YtmSyncState.Done -> S.ytmDone(st.total, st.added, st.queuedDownloads)
                            is id.nexrify.music.data.ytmusic.YtmSyncState.Failed -> when (st.error) {
                                id.nexrify.music.data.ytmusic.LibraryError.SESSION_EXPIRED -> S.ytmErrSession
                                id.nexrify.music.data.ytmusic.LibraryError.NOT_LOGGED_IN -> S.ytmErrNotLoggedIn
                                id.nexrify.music.data.ytmusic.LibraryError.NETWORK -> S.ytmErrNetwork
                            }
                            else -> if (ytmLastAt > 0L) {
                                S.ytmLastSync(ytmLastCount, S.ytmAgo((System.currentTimeMillis() - ytmLastAt) / 60_000L))
                            } else S.ytmNeverSynced
                        }
                        SettingsSelectRow(NexIcons.Refresh, S.ytmSyncNow, statusText) {
                            if (ytmState !is id.nexrify.music.data.ytmusic.YtmSyncState.Syncing) {
                                scope.launch { ytm.sync() }
                            }
                        }
                        Text(
                            S.ytmNote,
                            style = Typography.bodySmall,
                            color = colors.textMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                SettingsSectionHeader(S.settingsSectionPrivacy)
                SettingsGroupCard {
                    var autoReports by remember { mutableStateOf(id.nexrify.music.util.CrashReporter.autoReportsEnabled(context)) }
                    SettingsSwitchRow(NexIcons.Info, S.autoReportsTitle, S.autoReportsDesc, autoReports) {
                        autoReports = it
                        id.nexrify.music.util.CrashReporter.setAutoReports(context, it)
                    }
                }

                SettingsSectionHeader(S.settingsSectionAbout)
                SettingsGroupCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppFavicon(40.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(S.appUpdateTitle, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text(
                                text = when (val st = updateState) {
                                    UpdateState.Idle -> S.updateNotChecked
                                    UpdateState.Checking -> S.updateChecking
                                    UpdateState.NoRelease -> S.updateNoRelease
                                    UpdateState.Failed -> S.updateFailed
                                    is UpdateState.Latest -> S.updateLatest(st.current)
                                    is UpdateState.Available -> S.updateAvailable(st.current, st.latest)
                                },
                                style = Typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (updateBusy) "…" else S.checkUpdate,
                            modifier = Modifier
                                .nexGlass(RoundedCornerShape(10.dp), GlassLevel.Thin)
                                .clickable(enabled = !updateBusy) {
                                    scope.launch {
                                        updateBusy = true
                                        updateState = UpdateState.Checking
                                        // presentLatest() juga memunculkan dialog update (dengan unduh dalam aplikasi) kalau ada versi baru.
                                        val result = UpdateManager.getInstance().presentLatest().map { release ->
                                            (release?.version.orEmpty()) to (release?.downloadUrl ?: NexrifyLinks.DOWNLOAD)
                                        }
                                        updateBusy = false
                                        result.onSuccess { (latest, url) ->
                                            latestReleaseUrl = url
                                            val current = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0" }.getOrDefault("0.0.0")
                                            updateState = if (latest.isBlank()) UpdateState.NoRelease else if (compareVersions(current, latest) >= 0) UpdateState.Latest(current) else UpdateState.Available(current, latest)
                                        }.onFailure { updateState = UpdateState.Failed }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    SettingsRowDivider()
                    SettingsSelectRow(NexIcons.Info, S.openReleases, NexrifyLinks.SITE.removePrefix("https://")) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(latestReleaseUrl.ifBlank { NexrifyLinks.SITE }))) }
                            .onFailure { NexNotifier.error(currentStrings().cannotOpenUpdate, currentStrings().noteUpdateTitle) }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))

                // Panel musik kapsul
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = NexIcons.GraphicEq,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = S.capsuleTitle,
                                style = Typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = S.capsuleDesc,
                                style = Typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                                                checked = capsuleEnabled,
                        onCheckedChange = { settingsManager.setCapsuleEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.background,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.card
                        )
                    )
                }
                if (capsuleEnabled && !overlayGranted) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
                            .padding(14.dp)
                    ) {
                        Text(S.capsulePermission, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(S.capsulePermissionHint, style = Typography.bodySmall, color = colors.textMuted)
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }.onFailure {
                                    NexNotifier.warning(currentStrings().capsuleNeedPermissionToast, currentStrings().noteCapsuleTitle)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.background)
                        ) {
                            Text(S.capsuleGrant)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                HorizontalDivider(color = colors.border, thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                // Sapaan Maghrib berdasarkan lokasi
                Text(
                    text = S.maghribTitle,
                    style = Typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(S.maghribDesc, style = Typography.bodySmall, color = colors.textMuted)
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
                        .padding(14.dp)
                ) {
                    val todayMaghrib = remember(maghribStatus, maghribPlace) {
                        maghribManager.maghribFor(java.time.LocalDate.now(), java.time.ZoneId.systemDefault())
                    }
                    Text(
                        text = when (maghribStatus) {
                            MaghribManager.Status.NO_PERMISSION -> S.maghribNoPermission
                            MaghribManager.Status.LOCATING -> S.maghribLocating
                            MaghribManager.Status.UNAVAILABLE -> S.maghribUnavailable
                            MaghribManager.Status.READY -> todayMaghrib?.let {
                                S.maghribReady(it.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))
                            } ?: S.maghribUnavailable
                        },
                        style = Typography.bodyMedium,
                        color = colors.textPrimary
                    )
                    if (maghribStatus == MaghribManager.Status.READY) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(S.maghribNote, style = Typography.bodySmall, color = colors.textMuted)
                    }
                    if (maghribStatus == MaghribManager.Status.NO_PERMISSION || maghribStatus == MaghribManager.Status.UNAVAILABLE) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (maghribStatus == MaghribManager.Status.NO_PERMISSION) {
                                    locationPermissionLauncher.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                                } else {
                                    maghribManager.refresh()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.background)
                        ) {
                            Text(if (maghribStatus == MaghribManager.Status.NO_PERMISSION) S.maghribGrant else S.maghribRetry)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                val prayerReminder = remember { id.nexrify.music.data.prayer.MaghribReminder.getInstance() }
                val reminderEnabled by prayerReminder.enabled.collectAsState()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(S.reminderSettingTitle, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text(S.reminderSettingDesc, style = Typography.bodySmall, color = colors.textMuted)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                                                checked = reminderEnabled,
                        onCheckedChange = { prayerReminder.setEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.background,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.card
                        )
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                HorizontalDivider(color = colors.border, thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                // 4. Storage & Cache
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = NexIcons.DeleteOutline,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = S.storageTitle,
                                style = Typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = S.cacheSize(cacheSize ?: S.calculating),
                                style = Typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .nexGlass(RoundedCornerShape(12.dp), GlassLevel.Thin)
                            .clickable {
                                scope.launch {
                                    val success = settingsManager.clearCacheAsync()
                                    if (success) {
                                        cacheSize = settingsManager.getFormattedCacheSizeAsync()
                                        NexNotifier.success(currentStrings().cacheCleared, currentStrings().noteCacheTitle)
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = S.clear,
                            style = Typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 5. Footer
                HorizontalDivider(color = colors.border, thickness = 1.dp)
                NexFooter(showPrivateNote = false)

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}


// ---------------------------------------------------------------- komponen gaya Kuro

@Composable
private fun SettingsSectionHeader(text: String) {
    val colors = NexrifyAppTheme.colors
    Text(
        text = text,
        style = Typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = colors.textMuted,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = NexrifyAppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .nexGlass(RoundedCornerShape(22.dp), GlassLevel.Thin),
        content = content
    )
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(color = NexrifyAppTheme.colors.border, thickness = 1.dp, modifier = Modifier.padding(start = 62.dp))
}

@Composable
private fun SettingsIconBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(colors.surface),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = colors.textPrimary, modifier = Modifier.size(18.dp)) }
}

/** Baris pengaturan dengan saklar: ikon, judul, deskripsi, dan Switch. */
@Composable
private fun SettingsSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    val colors = NexrifyAppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(desc, style = Typography.bodySmall, color = colors.textMuted)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.background,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.card
            )
        )
    }
}

/** Baris pengaturan: ikon, judul, nilai yang dipilih sekarang di bawahnya, dan panah. */
@Composable
private fun SettingsSelectRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBadge(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(value, style = Typography.bodySmall, color = colors.textMuted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(NexIcons.ChevronRight, null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
    }
}

/** Ikon aplikasi (favicon). Ikon adaptif tidak didukung painterResource, jadi dipasang lewat ImageView. */
@Composable
fun AppFavicon(size: androidx.compose.ui.unit.Dp) {
    val colors = NexrifyAppTheme.colors
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            android.widget.ImageView(ctx).apply {
                setImageResource(R.mipmap.ic_launcher)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            }
        },
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).border(1.dp, colors.border, RoundedCornerShape(size * 0.28f))
    )
}

@Composable
private fun CheckDot() {
    val colors = NexrifyAppTheme.colors
    Box(Modifier.size(22.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
        Icon(NexIcons.Check, null, tint = colors.background, modifier = Modifier.size(14.dp))
    }
}

/** Dialog pilih satu opsi (select), dengan judul, deskripsi tiap opsi, centang, dan tombol Tutup seperti di Kuro. */
@Composable
private fun <T> SelectDialog(
    title: String,
    options: List<Pair<T, String>>,
    descriptions: Map<T, String>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    disabled: Set<T> = emptySet(),
    closeOnSelect: Boolean = true
) {
    val colors = NexrifyAppTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 640.dp)
                .nexGlass(RoundedCornerShape(30.dp), GlassLevel.Thick, floating = true)
                .padding(20.dp)
        ) {
            Text(title, style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Spacer(modifier = Modifier.height(12.dp))
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val locked = value in disabled
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(if (isSelected) 1.2.dp else 0.dp, if (isSelected) colors.accent else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable(enabled = !locked) { onSelect(value); if (closeOnSelect) onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = Typography.bodyMedium, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold, color = if (locked) colors.textMuted else colors.textPrimary)
                            descriptions[value]?.let { Text(it, style = Typography.bodySmall, color = colors.textMuted) }
                        }
                        if (isSelected) CheckDot()
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                S.close,
                modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(10.dp)).clickable(onClick = onDismiss).padding(horizontal = 14.dp, vertical = 8.dp),
                color = colors.textPrimary, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Kualitas streaming: tiga tingkat; tingkat yang dipilih membuka pilihan format dan bitrate di dalamnya. */
@Composable
private fun AudioQualityDialog(current: AudioSubQuality, onSelect: (AudioSubQuality) -> Unit, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(26.dp))
                .padding(20.dp)
        ) {
            Text(S.streamQualityTitle, style = Typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Spacer(modifier = Modifier.height(12.dp))
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                AudioQuality.values().forEach { q ->
                    val parentSelected = current.parent == q
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(if (parentSelected) 1.5.dp else 1.dp, if (parentSelected) colors.textPrimary else Color.Transparent, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !parentSelected) { onSelect(AudioSubQuality.defaultFor(q)) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(S.qualityTitle(q), style = Typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(S.qualityDesc(q), style = Typography.bodySmall, color = colors.textMuted)
                            }
                            if (parentSelected) CheckDot()
                        }
                        if (parentSelected) {
                            AudioSubQuality.optionsFor(q).forEach { sub ->
                                val subSelected = sub == current
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.card)
                                        .border(1.dp, if (subSelected) colors.textPrimary else colors.border, RoundedCornerShape(12.dp))
                                        .clickable { onSelect(sub) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sub.badge, style = Typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                                        Text(S.subQualityDesc(sub), style = Typography.bodySmall, color = colors.textMuted)
                                    }
                                    if (subSelected) CheckDot()
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                S.close,
                modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(10.dp)).clickable(onClick = onDismiss).padding(horizontal = 14.dp, vertical = 8.dp),
                color = colors.textPrimary, fontWeight = FontWeight.Bold
            )
        }
    }
}
