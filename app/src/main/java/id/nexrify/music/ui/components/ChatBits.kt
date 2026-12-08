package id.nexrify.music.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.nexrify.music.data.chat.ChatApi
import id.nexrify.music.data.chat.ChatManager
import androidx.compose.runtime.collectAsState
import id.nexrify.music.data.chat.ChatMessage
import id.nexrify.music.data.chat.SendStatus
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.Strings
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import id.nexrify.music.ui.theme.Typography
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* ---------------- format ---------------- */

fun chatTime(ts: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

fun chatDayKey(ts: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun chatDayLabel(dayKey: Long, s: Strings): String {
    val today = chatDayKey(System.currentTimeMillis())
    return when (dayKey) {
        today -> s.chatToday
        today - 86_400_000L -> s.chatYesterday
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(dayKey))
    }
}

fun chatJoinedLabel(ts: Long): String =
    if (ts <= 0) "-" else SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ts))

fun badgeShort(code: String): String = when (code) {
    "developer" -> "DEV"
    "admin" -> "ADMIN"
    "staff" -> "STAF"
    "early" -> "OG"
    "active" -> "AKTIF"
    "loved" -> "♥"
    else -> code.uppercase()
}

fun badgeFull(code: String, s: Strings): String = when (code) {
    "developer" -> s.chatBadgeDeveloper
    "admin" -> s.chatBadgeAdmin
    "staff" -> s.chatBadgeStaff
    "early" -> s.chatBadgeEarly
    "active" -> s.chatBadgeActive
    "loved" -> s.chatBadgeLoved
    else -> code
}

private val MENTION = Regex("(?<![A-Za-z0-9_])@([A-Za-z0-9_]{3,20})")

/** Teks pesan dengan @mention ditebalkan dan diwarnai. Mention untuk pengguna sendiri diberi latar. */
fun chatAnnotated(text: String, me: String, mentionColor: Color, selfBg: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in MENTION.findAll(text)) {
        append(text.substring(last, m.range.first))
        val self = m.groupValues[1].equals(me, ignoreCase = true)
        withStyle(SpanStyle(color = mentionColor, fontWeight = FontWeight.Bold, background = if (self) selfBg else Color.Unspecified)) {
            append(m.value)
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

/* ---------------- avatar dan lencana ---------------- */

@Composable
fun ChatAvatar(uid: String, av: String, name: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.card)
            .border(1.dp, colors.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp
        )
        if (av.isNotEmpty() && uid.isNotEmpty() && uid != "sys") {
            AsyncImage(
                model = ChatApi.avatarUrl(uid, av),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        }
    }
}

@Composable
fun BadgeChip(code: String) {
    // Lencana OG ("early") sudah dihapus dari seluruh tampilan.
    if (code == "early" || code == "active" || code == "loved") return
    if (isGlintRole(code)) {
        RoleBadge(code, compact = true)
        return
    }
    val colors = NexrifyAppTheme.colors
    val filled = code == "staff" || code == "admin"
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (code == "admin") Color(0xFFF5B83D) else if (filled) colors.textPrimary else colors.border)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = badgeShort(code),
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (code == "admin") Color(0xFF111111) else if (filled) colors.background else colors.textSecondary
        )
    }
}

/** Foto grup (atau ikon grup kalau belum ada foto). */
@Composable
fun GroupAvatar(photoV: String, hasPhoto: Boolean, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val colors = NexrifyAppTheme.colors
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(colors.card).border(1.dp, colors.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(NexIcons.Group, null, tint = colors.textPrimary, modifier = Modifier.size(size * 0.5f))
        if (hasPhoto) {
            AsyncImage(
                model = ChatApi.groupPhotoUrl(photoV),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        }
    }
}

/** Tag ONLINE / OFFLINE. */
@Composable
fun PresenceTag(online: Boolean) {
    val colors = NexrifyAppTheme.colors
    val tone = if (online) Color(0xFF3DDC84) else colors.textMuted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tone.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
        Spacer(Modifier.width(4.dp))
        Text(if (online) S.chatOnline else S.chatOffline2, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = tone)
    }
}

/* ---------------- gelembung pesan ---------------- */

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ChatBubble(
    msg: ChatMessage,
    mine: Boolean,
    myId: String,
    myUsername: String,
    showHeader: Boolean,
    highlighted: Boolean,
    onLongPress: () -> Unit,
    onReplyClick: (Long) -> Unit,
    onAvatarClick: () -> Unit,
    onReactionClick: (String) -> Unit,
    onRetry: () -> Unit,
    onSwipeReply: () -> Unit = {},
    replyFullText: String? = null,
    replyDeleted: Boolean = false,
    topRank: Int = 0,
    extras: BubbleExtras = BubbleExtras()
) {
    val colors = NexrifyAppTheme.colors
    val haptic = LocalHapticFeedback.current
    val flash by animateColorAsState(
        targetValue = if (highlighted) colors.textPrimary.copy(alpha = 0.16f) else Color.Transparent,
        label = "flash"
    )

    if (msg.announce) {
        AnnouncementCard(msg, flash, onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() })
        return
    }

    val bubbleBg = when {
        msg.deleted -> Color.Transparent
        mine -> colors.textPrimary
        else -> colors.card
    }
    val textColor = if (mine) colors.background else colors.textPrimary
    val subColor = if (mine) colors.background.copy(alpha = 0.6f) else colors.textMuted
    val shape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
    else RoundedCornerShape(if (showHeader) 6.dp else 22.dp, 22.dp, 22.dp, 22.dp)

    // Tarik pesan sedikit ke kanan untuk membalas (seperti di WhatsApp).
    val canSwipe = !msg.deleted && msg.status == SendStatus.SENT && msg.seq > 0
    val swipe = remember { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPull = with(density) { 56.dp.toPx() }
    val trigger = with(density) { 36.dp.toPx() }
    val progress = (swipe.value / trigger).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(flash)
            .then(
                if (canSwipe) Modifier.pointerInput(msg.seq) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            swipeScope.launch { swipe.snapTo((swipe.value + amount * 0.7f).coerceIn(0f, maxPull)) }
                        },
                        onDragEnd = {
                            if (swipe.value >= trigger) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSwipeReply()
                            }
                            swipeScope.launch { swipe.animateTo(0f) }
                        },
                        onDragCancel = { swipeScope.launch { swipe.animateTo(0f) } }
                    )
                } else Modifier
            )
    ) {
        if (canSwipe && swipe.value > 2f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 14.dp)
                    .size(30.dp)
                    .alpha(progress)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(NexIcons.Reply, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
            }
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(swipe.value.roundToInt(), 0) }
            .padding(horizontal = 12.dp, vertical = if (showHeader) 5.dp else 1.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!mine) {
            if (showHeader) {
                ChatAvatar(msg.uid, msg.av, msg.display, 34.dp, Modifier.clickable(onClick = onAvatarClick))
            } else {
                Spacer(Modifier.width(34.dp))
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (showHeader && !mine) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp).clickable(onClick = onAvatarClick)
                ) {
                    Text(
                        msg.display,
                        style = Typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp)
                    )
                    Text("  @${msg.username}", style = Typography.labelSmall, color = colors.textMuted, maxLines = 1)
                    if (topRank in 1..3) { Spacer(Modifier.width(4.dp)); TopTag(topRank) }
                    msg.badges.forEach { Spacer(Modifier.width(4.dp)); BadgeChip(it) }
                    // Title khusus (kreator, pendengar terlama, top streak) diambil live supaya ikut pindah saat direbut.
                    val titleDir by remember { ChatManager.getInstance().titleDir }.collectAsState()
                    titleDir[msg.username.lowercase()]?.forEach { Spacer(Modifier.width(4.dp)); TitleChip(it) }
                    if (msg.pinned) { Spacer(Modifier.width(5.dp)); Icon(NexIcons.Pin, null, tint = colors.textMuted, modifier = Modifier.size(11.dp)) }
                }
            }
            Column(
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .clip(shape)
                    .background(bubbleBg)
                    .then(if (msg.deleted || !mine) Modifier.border(1.dp, colors.border.copy(alpha = if (msg.deleted) 1f else 0.7f), shape) else Modifier)
                    .combinedClickable(
                        onClick = { if (msg.status == SendStatus.FAILED) onRetry() },
                        onLongClick = {
                            if (msg.status != SendStatus.SENDING) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress()
                            }
                        }
                    )
                    .padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                (if (msg.deleted) null else msg.reply)?.let { r ->
                    // Kutipan memuat isi pesan asli (sampai 4 baris), bukan potongan pendek.
                    val gone = r.deleted || replyDeleted
                    val quoted = if (gone) "" else (replyFullText?.takeIf { it.length > r.text.length } ?: r.text).trim()
                    val accent = if (mine) colors.background.copy(alpha = 0.65f) else colors.textPrimary.copy(alpha = 0.75f)
                    Row(
                        modifier = Modifier
                            .padding(bottom = 7.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (mine) colors.background.copy(alpha = 0.14f) else colors.background.copy(alpha = 0.45f))
                            .clickable { onReplyClick(r.seq) }
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(Modifier.width(3.5.dp).fillMaxHeight().background(accent))
                        Column(Modifier.padding(start = 9.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)) {
                            Text("@${r.username}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(1.dp))
                            Text(
                                quoted.ifEmpty { S.chatDeletedMsg },
                                fontStyle = if (quoted.isEmpty()) FontStyle.Italic else FontStyle.Normal,
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                color = subColor,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (msg.deleted) {
                    Text(S.chatDeletedMsg, fontSize = 13.sp, fontStyle = FontStyle.Italic, color = colors.textMuted)
                } else if (msg.room != null) {
                    RoomShareCard(msg.room, mine)
                } else if (msg.poll != null) {
                    PollCard(msg, extras.myVote, extras.onVote, mine)
                } else if (msg.voice != null) {
                    VoiceBubble(msg.voice, mine)
                } else {
                    Text(
                        text = chatAnnotated(msg.text, myUsername, if (mine) textColor else colors.textPrimary, colors.textPrimary.copy(alpha = 0.18f)),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        color = textColor
                    )
                    extras.translated?.let { TranslationBlock(it, textColor, subColor, extras.onHideTranslation) }
                }
                Row(
                    modifier = Modifier.align(Alignment.End).padding(top = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (msg.edited > 0 && !msg.deleted) {
                        Text(S.chatEdited, fontSize = 10.sp, color = subColor)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(chatTime(msg.ts), fontSize = 10.sp, color = subColor)
                    if (mine && !msg.deleted) {
                        Spacer(Modifier.width(4.dp))
                        when (msg.status) {
                            SendStatus.SENDING -> CircularProgressIndicator(
                                color = subColor, strokeWidth = 1.5.dp, modifier = Modifier.size(10.dp)
                            )
                            SendStatus.SENT -> {
                                val rt = extras.receipt
                                if (rt != null) {
                                    Text(
                                        rt, fontSize = 10.sp,
                                        fontWeight = if (extras.receiptRead) FontWeight.Bold else FontWeight.Normal,
                                        color = if (extras.receiptRead) Color(0xFF2E9E5B) else subColor,
                                        modifier = if (extras.receiptRead && extras.onReceiptClick != null)
                                            Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = extras.onReceiptClick).padding(horizontal = 3.dp, vertical = 2.dp)
                                        else Modifier
                                    )
                                    Spacer(Modifier.width(3.dp))
                                }
                                Icon(NexIcons.Check, null, tint = if (extras.receiptRead) Color(0xFF2E9E5B) else subColor, modifier = Modifier.size(12.dp))
                                if (extras.receiptRead) Icon(NexIcons.Check, null, tint = Color(0xFF2E9E5B), modifier = Modifier.size(12.dp).offset(x = (-7).dp))
                            }
                            SendStatus.FAILED -> Icon(NexIcons.Info, null, tint = Color(0xFFE5484D), modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
            if (msg.status == SendStatus.FAILED) {
                Text(S.chatFailed, fontSize = 11.sp, color = Color(0xFFE5484D), modifier = Modifier.padding(top = 2.dp, end = 4.dp))
            }
            if (extras.threadCount > 0 && !msg.deleted) {
                Row(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.card)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .clickable(onClick = extras.onThread)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(NexIcons.ChatBubbleOutline, null, tint = colors.textSecondary, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(S.chatRepliesCount(extras.threadCount), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
                }
            }
            if (msg.reactions.isNotEmpty() && !msg.deleted) {
                FlowRow(
                    modifier = Modifier.padding(top = 3.dp).widthIn(max = 290.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, if (mine) Alignment.End else Alignment.Start),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    msg.reactions.forEach { (emoji, users) ->
                        val iReacted = users.contains(myId)
                        // Gaya pil ala Telegram: emoji + jumlah. Ketuk sekali = batal (kalau punyamu) atau ikut bereaksi (kalau punya orang lain).
                        val pill = RoundedCornerShape(50)
                        val tint = Color(0xFF5AA9FF)
                        Row(
                            modifier = Modifier
                                .clip(pill)
                                .background(if (iReacted) tint.copy(alpha = 0.30f) else colors.card)
                                .border(1.dp, if (iReacted) tint else colors.border, pill)
                                .combinedClickable(onClick = { onReactionClick(emoji) }, onLongClick = extras.onReactionsLong)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(emoji, fontSize = 15.sp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                users.size.toString(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (iReacted) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnnouncementCard(msg: ChatMessage, flash: Color, onLongPress: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().background(flash).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.textPrimary.copy(alpha = 0.35f), shape)
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(NexIcons.Mail, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(S.chatAnnouncement, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Spacer(Modifier.width(6.dp))
                BadgeChip("staff")
                Spacer(Modifier.weight(1f))
                Text(chatTime(msg.ts), fontSize = 10.sp, color = colors.textMuted)
            }
            Spacer(Modifier.height(8.dp))
            Text(msg.text, fontSize = 14.sp, lineHeight = 20.sp, color = colors.textPrimary)
        }
    }
}

@Composable
fun ChatDateHeader(label: String) {
    val colors = NexrifyAppTheme.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textMuted,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}
