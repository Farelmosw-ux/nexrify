package id.nexrify.music.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.nexrify.music.data.account.AccountManager
import id.nexrify.music.data.chat.ChatProfile
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.remote.SONG_COMMENT_REACTIONS
import id.nexrify.music.data.remote.SongComment
import id.nexrify.music.data.remote.SongCommentNotif
import id.nexrify.music.data.remote.SongCommentsApi
import id.nexrify.music.i18n.S
import id.nexrify.music.i18n.Strings
import id.nexrify.music.ui.icons.NexIcons
import id.nexrify.music.ui.theme.NexrifyAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HEART = SONG_COMMENT_REACTIONS.first()
private const val EDIT_WINDOW_MS = 3_600_000L

/** Salinan komentar setelah saya menekan [emoji]: ganti / batalkan reaksi, hitungan ikut berubah (optimistis). */
private fun SongComment.withReaction(emoji: String): SongComment {
    val m = LinkedHashMap(reactions)
    if (mine.isNotEmpty()) {
        val n = (m[mine] ?: 1) - 1
        if (n <= 0) m.remove(mine) else m[mine] = n
    }
    val newMine = if (mine == emoji) "" else emoji
    if (newMine.isNotEmpty()) m[newMine] = (m[newMine] ?: 0) + 1
    val sorted = m.entries.sortedByDescending { it.value }.associate { it.key to it.value }
    return copy(reactions = sorted, mine = newMine, liked = newMine == HEART, likes = sorted.values.sum())
}

private fun relativeTime(ts: Long, str: Strings): String {
    val diff = (System.currentTimeMillis() - ts).coerceAtLeast(0L)
    val min = diff / 60_000L
    val hour = min / 60L
    val day = hour / 24L
    return when {
        min < 1L -> str.commentNow
        min < 60L -> "${min}m"
        hour < 24L -> if (str.english) "${hour}h" else "${hour}j"
        day < 7L -> if (str.english) "${day}d" else "${day}h"
        else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(ts))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongCommentsSheet(track: Track, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val str = S // S adalah getter @Composable: dipegang sekali supaya aman dipakai di dalam lambda
    val myId = remember { AccountManager.getInstance().userId() }

    var comments by remember(track.id) { mutableStateOf<List<SongComment>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<SongComment?>(null) }
    var editing by remember { mutableStateOf<SongComment?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var activity by remember { mutableStateOf<List<SongCommentNotif>>(emptyList()) }
    var showActivity by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val expandedThreads = remember { mutableStateMapOf<String, Boolean>() }
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val profiles by rememberChatProfiles(comments.map { it.username })

    suspend fun refresh(showLoading: Boolean = false) {
        if (showLoading) loading = true
        try { comments = SongCommentsApi.list(track.id); error = "" } catch (e: Exception) { if (showLoading || comments.isEmpty()) error = e.message ?: str.commentLoadFail }
        loading = false
    }
    LaunchedEffect(track.id) {
        refresh(showLoading = true)
        runCatching { activity = SongCommentsApi.notifications().second }
    }
    // Obrolan terasa hidup: segarkan pelan selama layar terbuka dan tidak sedang menulis / mengirim.
    LaunchedEffect(track.id) {
        while (true) {
            delay(20_000L)
            if (!showActivity && !sending && text.isBlank()) runCatching { comments = SongCommentsApi.list(track.id) }
        }
    }
    LaunchedEffect(reply, editing) {
        if (reply != null || editing != null) runCatching { focus.requestFocus() }
    }

    // Komentar induk lalu balasannya (urut lama ke baru); balasan bersarang digabung ke komentar induk teratasnya.
    val threads = remember(comments) {
        val byId = comments.associateBy { it.id }
        fun rootOf(c: SongComment): SongComment {
            var cur = c
            var guard = 0
            while (cur.parentId.isNotBlank() && guard++ < 20) { cur = byId[cur.parentId] ?: break }
            return cur
        }
        val grouped = comments.filter { it.parentId.isNotBlank() && byId.containsKey(it.parentId) }.groupBy { rootOf(it).id }
        comments.filter { it.parentId.isBlank() || !byId.containsKey(it.parentId) }
            .sortedByDescending { it.ts }
            .map { r -> r to grouped[r.id].orEmpty().sortedBy { it.ts } }
    }
    fun rootIdOf(c: SongComment): String {
        val byId = comments.associateBy { it.id }
        var cur = c
        var guard = 0
        while (cur.parentId.isNotBlank() && guard++ < 20) { cur = byId[cur.parentId] ?: break }
        return cur.id
    }

    fun react(c: SongComment, emoji: String) {
        val before = c
        comments = comments.map { if (it.id == c.id) it.withReaction(emoji) else it }
        scope.launch {
            try {
                val (map, mine, likes) = SongCommentsApi.react(track.id, c.id, emoji)
                comments = comments.map { if (it.id == c.id) it.copy(reactions = map, mine = mine, liked = mine == HEART, likes = likes) else it }
            } catch (e: Exception) {
                comments = comments.map { if (it.id == c.id) before else it }
                error = e.message ?: str.commentLoadFail
            }
        }
    }

    fun submit() {
        val body = text.trim()
        if (body.isEmpty() || sending) return
        sending = true
        val editTarget = editing
        val replyTarget = reply
        scope.launch {
            try {
                if (editTarget != null) {
                    val saved = SongCommentsApi.edit(track.id, editTarget.id, body)
                    comments = comments.map { if (it.id == saved.id) it.copy(text = saved.text, edited = true) else it }
                } else {
                    val sent = SongCommentsApi.send(track.id, body, replyTarget?.id.orEmpty())
                    comments = comments.filterNot { it.id == sent.id } + sent
                    if (replyTarget != null) expandedThreads[rootIdOf(replyTarget)] = true
                }
                text = ""
                reply = null
                editing = null
                error = ""
                if (editTarget == null && replyTarget == null) runCatching { listState.animateScrollToItem(0) }
                refresh()
            } catch (e: Exception) {
                error = e.message ?: str.commentSendFail
            } finally {
                sending = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.background,
            contentColor = colors.textPrimary,
            shape = RoundedCornerShape(0.dp)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Bar atas
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(NexIcons.ArrowBack, contentDescription = str.cancel, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(str.songComments, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            if (comments.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Text(str.commentCount(comments.size), fontSize = 12.sp, color = colors.textMuted)
                            }
                        }
                        Text("${track.title} · ${track.artist}", fontSize = 12.sp, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                // Tab segmen
                Row(
                    modifier = Modifier
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.card)
                        .padding(4.dp)
                ) {
                    SegTab(str.commentsTab, !showActivity, Modifier.weight(1f)) { showActivity = false }
                    SegTab(str.activityTab, showActivity, Modifier.weight(1f)) { showActivity = true }
                }

                when {
                    showActivity && activity.isEmpty() -> EmptyState(NexIcons.ChatBubbleOutline, str.noCommentActivity, str.commentNoActivityHint, Modifier.weight(1f))
                    showActivity -> LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(activity.sortedByDescending { it.ts }, key = { "${it.ts}-${it.commentId}-${it.type}-${it.from}" }) { n ->
                            ActivityItem(n, str)
                        }
                    }
                    loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.textPrimary, modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
                    }
                    comments.isEmpty() -> EmptyState(NexIcons.ChatBubbleOutline, error.ifBlank { str.commentBeFirst }, if (error.isBlank()) str.noComments else "", Modifier.weight(1f))
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(threads, key = { it.first.id }) { (root, replies) ->
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val open = expandedThreads[root.id] == true
                                CommentItem(
                                    c = root, isReply = false, profile = profiles[root.username.lowercase()], str = str,
                                    isMine = root.uid == myId,
                                    onReply = { reply = root; editing = null },
                                    onReact = { react(root, it) },
                                    onCopy = { copyText(context, root.text); error = "" },
                                    onEdit = { editing = root; reply = null; text = root.text },
                                    onDelete = { scope.launch { runCatching { SongCommentsApi.delete(track.id, root.id); refresh() }.onFailure { error = it.message ?: str.commentDeleteFail } } }
                                )
                                if (replies.isNotEmpty()) {
                                    Text(
                                        text = if (open) str.commentHideReplies else str.commentViewReplies(replies.size),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary,
                                        modifier = Modifier
                                            .padding(start = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { expandedThreads[root.id] = !open }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                                if (open) replies.forEach { r ->
                                    Box(Modifier.padding(start = 40.dp)) {
                                        CommentItem(
                                            c = r, isReply = true, profile = profiles[r.username.lowercase()], str = str,
                                            isMine = r.uid == myId,
                                            onReply = {
                                                reply = r; editing = null
                                                val tag = "@${r.username} "
                                                if (!text.startsWith(tag)) text = tag + text
                                            },
                                            onReact = { react(r, it) },
                                            onCopy = { copyText(context, r.text); error = "" },
                                            onEdit = { editing = r; reply = null; text = r.text },
                                            onDelete = { scope.launch { runCatching { SongCommentsApi.delete(track.id, r.id); refresh() }.onFailure { error = it.message ?: str.commentDeleteFail } } }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (error.isNotBlank() && !loading && comments.isNotEmpty()) {
                    Text(
                        error, color = MaterialColorError, fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp).clickable { error = "" }
                    )
                }

                // Komposer
                if (!showActivity) {
                    val banner = when {
                        editing != null -> str.commentEditing to editing!!.text
                        reply != null -> str.replyingTo(reply!!.username) to reply!!.text
                        else -> null
                    }
                    if (banner != null) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 18.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.card)
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(colors.textPrimary.copy(alpha = 0.6f)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(banner.first, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(banner.second, fontSize = 12.sp, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).clickable {
                                    if (editing != null) text = ""
                                    reply = null; editing = null
                                },
                                contentAlignment = Alignment.Center
                            ) { Icon(NexIcons.Close, contentDescription = str.cancel, tint = colors.textMuted, modifier = Modifier.size(18.dp)) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = if (banner == null) 8.dp else 0.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(24.dp))
                                .background(colors.card)
                                .border(1.dp, colors.textPrimary.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            if (text.isEmpty()) Text(str.writeComment, fontSize = 15.sp, color = colors.textMuted)
                            BasicTextField(
                                value = text,
                                onValueChange = { text = it.take(500) },
                                textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                                cursorBrush = SolidColor(colors.textPrimary),
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth().focusRequester(focus)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        val canSend = text.isNotBlank() && !sending
                        val sendBg by animateColorAsState(if (canSend) colors.textPrimary else colors.card, label = "sendBg")
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(sendBg)
                                .clickable(enabled = canSend) { submit() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (sending) CircularProgressIndicator(color = colors.textMuted, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            else Icon(
                                if (editing != null) NexIcons.Check else NexIcons.Send,
                                contentDescription = if (editing != null) str.commentSave else str.sendLabel,
                                tint = if (canSend) colors.background else colors.textMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    if (text.length > 400) {
                        Text(
                            "${text.length}/500", fontSize = 11.sp, color = colors.textMuted,
                            modifier = Modifier.padding(start = 26.dp, bottom = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

private val MaterialColorError = Color(0xFFFF6B6B)

private fun copyText(context: Context, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("comment", text))
    }
}

@Composable
private fun SegTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val bg by animateColorAsState(if (selected) colors.textPrimary else Color.Transparent, label = "segBg")
    val fg by animateColorAsState(if (selected) colors.background else colors.textSecondary, label = "segFg")
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, modifier: Modifier) {
    val colors = NexrifyAppTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(colors.card), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 12.sp, color = colors.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun ActivityItem(n: SongCommentNotif, str: Strings) {
    val colors = NexrifyAppTheme.colors
    val badge = when (n.type) {
        "like" -> HEART
        "react" -> n.text.substringBefore(' ').takeIf { it.length <= 4 && it.isNotBlank() } ?: HEART
        "reply" -> "\u21A9"
        "mention" -> "@"
        else -> "\u2022"
    }
    val body = if (n.type == "react") n.text.substringAfter(' ', n.text) else n.text
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.card).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(colors.textPrimary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Text(badge, fontSize = 18.sp, color = colors.textPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(str.commentActivity(n.type, n.from), color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (body.isNotBlank()) Text(body, color = colors.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(relativeTime(n.ts, str), color = colors.textMuted, fontSize = 11.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentItem(
    c: SongComment,
    isReply: Boolean,
    profile: ChatProfile?,
    str: Strings,
    isMine: Boolean,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = NexrifyAppTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    val shownName = c.display.ifBlank { c.username }
    val canEdit = isMine && System.currentTimeMillis() - c.ts <= EDIT_WINDOW_MS

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        ChatAvatar(c.uid, profile?.av.orEmpty(), shownName, if (isReply) 30.dp else 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(shownName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text("  @${c.username}", fontSize = 11.sp, color = colors.textMuted, maxLines = 1)
            }
            if (profile != null) PersonTags(profile, Modifier.padding(top = 2.dp, bottom = 2.dp))

            // Gelembung teks: ketuk dua kali = hati, tahan lama = menu aksi.
            Box {
                Text(
                    text = c.text,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textPrimary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(
                            onClick = { },
                            onDoubleClick = { if (c.mine != HEART) onReact(HEART) },
                            onLongClick = { menuOpen = true }
                        )
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(str.replyAction) },
                        leadingIcon = { Icon(NexIcons.Reply, null, Modifier.size(18.dp)) },
                        onClick = { menuOpen = false; onReply() }
                    )
                    DropdownMenuItem(
                        text = { Text(str.commentCopy) },
                        leadingIcon = { Icon(NexIcons.Copy, null, Modifier.size(18.dp)) },
                        onClick = { menuOpen = false; onCopy() }
                    )
                    if (canEdit) DropdownMenuItem(
                        text = { Text(str.commentEdit) },
                        leadingIcon = { Icon(NexIcons.Edit, null, Modifier.size(18.dp)) },
                        onClick = { menuOpen = false; onEdit() }
                    )
                    if (isMine) DropdownMenuItem(
                        text = { Text(str.deleteComment, color = MaterialColorError) },
                        leadingIcon = { Icon(NexIcons.Trash, null, Modifier.size(18.dp), tint = MaterialColorError) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }

            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(relativeTime(c.ts, str) + if (c.edited) " · ${str.commentEditedTag}" else "", fontSize = 11.sp, color = colors.textMuted)
                Text(
                    str.replyAction, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onReply).padding(horizontal = 2.dp, vertical = 2.dp)
                )
            }

            // Reaksi: chip per emoji + tombol tambah
            Row(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium))
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                c.reactions.forEach { (emoji, count) ->
                    ReactionChip(emoji, count, selected = c.mine == emoji) { onReact(emoji) }
                }
                Box {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.textPrimary.copy(alpha = 0.07f))
                            .clickable { pickerOpen = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (c.reactions.isEmpty()) "\uD83D\uDE42 +" else "+", fontSize = 12.sp, color = colors.textSecondary, fontWeight = FontWeight.SemiBold)
                    }
                    DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }) {
                        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            SONG_COMMENT_REACTIONS.forEach { e ->
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (c.mine == e) colors.textPrimary.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable { pickerOpen = false; onReact(e) },
                                    contentAlignment = Alignment.Center
                                ) { Text(e, fontSize = 22.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReactionChip(emoji: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(if (selected) colors.textPrimary.copy(alpha = 0.16f) else colors.textPrimary.copy(alpha = 0.07f), label = "chipBg")
    val border by animateColorAsState(if (selected) colors.textPrimary.copy(alpha = 0.55f) else Color.Transparent, label = "chipBorder")
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji, fontSize = 13.sp)
        Spacer(Modifier.width(5.dp))
        Text(count.toString(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) colors.textPrimary else colors.textSecondary)
    }
}
