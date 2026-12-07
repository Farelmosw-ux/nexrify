package id.nexrify.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.data.chat.ChatManager
import id.nexrify.music.data.chat.DmManager
import id.nexrify.music.data.mailbox.MailboxManager
import id.nexrify.music.data.notif.NotifCenter
import id.nexrify.music.i18n.S
import id.nexrify.music.ui.components.GlassLevel
import id.nexrify.music.ui.components.LocalContentBottomInset
import id.nexrify.music.ui.components.LoginWebViewDialog
import id.nexrify.music.ui.components.ProfileMenuSheet
import id.nexrify.music.ui.components.SettingsDialog
import id.nexrify.music.ui.components.StreakChip
import id.nexrify.music.ui.components.StreakDialog
import id.nexrify.music.ui.components.nexGlass
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import id.nexrify.music.viewmodel.MusicViewModel

/**
 * Tab "Kamu": semua yang dulu ada di bar atas Beranda (profil, streak, chat, notifikasi, pesan,
 * kotak surat) pindah ke sini, di samping akun, statistik, riwayat, dan pengaturan.
 */
@Composable
fun ProfileScreen(
    viewModel: MusicViewModel,
    onOpenChat: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenMailbox: () -> Unit,
    onOpenDm: () -> Unit,
    onOpenDonate: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenStickers: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NexrifyAppTheme.colors
    val account by viewModel.authState.collectAsState()
    val streak by viewModel.streakManager.info.collectAsState()
    val chatUnread by ChatManager.getInstance().mentionUnread.collectAsState()
    val notifUnread by NotifCenter.getInstance().unread.collectAsState()
    val dmUnread by DmManager.getInstance().unread.collectAsState()
    val mailUnread by MailboxManager.getInstance().unreadCount.collectAsState()

    var showStreak by remember { mutableStateOf(false) }
    var showLoginWebView by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.streakManager.refresh() }
    if (showStreak) StreakDialog(streak) { showStreak = false }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                S.navProfile,
                style = Typography.headlineLarge.copy(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            StreakChip(streak, onClick = { showStreak = true })
        }
        Spacer(Modifier.height(18.dp))

        // Akun, statistik, riwayat, pengaturan (isi yang sama dengan sheet profil lama).
        ProfileMenuSheet(
            account = account,
            viewModel = viewModel,
            onLoginClick = { showLoginWebView = true },
            onLogoutClick = { viewModel.logout() },
            onOpenSettingsClick = { showSettingsDialog = true },
            onDismiss = {},
            asSheet = false
        )

        Spacer(Modifier.height(22.dp))
        SectionLabel(S.profileSocialSection)
        Column(
            Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(20.dp), GlassLevel.Thin)
        ) {
            LinkRow(NexIcons.Headphones, S.menuListenTogether, S.profileSocialListenSub, chatUnread, onOpenChat)
            LinkRow(NexIcons.Bell, S.notifCenterTitle, S.profileSocialNotifSub, notifUnread, onOpenNotifications)
            LinkRow(NexIcons.Send, S.dmTitle, S.dmMenuSub, dmUnread, onOpenDm)
            LinkRow(NexIcons.Mail, S.mailboxTitle, S.profileSocialMailSub, mailUnread, onOpenMailbox)
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel(S.profileMoreSection)
        Column(
            Modifier.fillMaxWidth().nexGlass(RoundedCornerShape(20.dp), GlassLevel.Thin)
        ) {
            LinkRow(NexIcons.Crown, S.donateTitle, S.donateEntrySub, 0, onOpenDonate)
            LinkRow(NexIcons.ImageFrame, "Sticker Studio", if (S.english) "Create, save and share stickers" else "Buat, simpan, dan bagikan sticker", 0, onOpenStickers)
            LinkRow(NexIcons.Lightbulb, S.feedbackEntry, S.feedbackEntrySub, 0, onOpenFeedback)
        }

        // Ruang untuk navbar kaca dan mini player yang melayang di atas konten.
        Spacer(Modifier.height(120.dp + LocalContentBottomInset.current))
    }

    if (showLoginWebView) {
        LoginWebViewDialog(
            onDismiss = { showLoginWebView = false },
            onLoginSuccess = {}
        )
    }
    if (showSettingsDialog) SettingsDialog(onDismiss = { showSettingsDialog = false })
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = Typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = NexrifyAppTheme.colors.textMuted,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, badge: Int, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(colors.card),
            contentAlignment = Alignment.Center
        ) { Icon(icon, title, tint = colors.textPrimary, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = Typography.bodySmall, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge > 0) {
            Box(
                Modifier.clip(CircleShape).background(colors.accent).padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (badge > 9) "9+" else badge.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.background)
            }
        }
    }
}
