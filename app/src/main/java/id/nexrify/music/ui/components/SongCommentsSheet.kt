package id.nexrify.music.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import id.nexrify.music.i18n.S
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.nexrify.music.data.model.Track
import id.nexrify.music.data.remote.SongComment
import id.nexrify.music.data.remote.SongCommentNotif
import id.nexrify.music.data.remote.SongCommentsApi
import id.nexrify.music.ui.theme.NexrifyAppTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongCommentsSheet(track: Track, onDismiss: () -> Unit) {
    val colors = NexrifyAppTheme.colors
    val scope = rememberCoroutineScope()
    val str = S // S adalah getter @Composable: dipegang sekali supaya aman dipakai di dalam lambda
    var comments by remember(track.id) { mutableStateOf<List<SongComment>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<SongComment?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var activity by remember { mutableStateOf<List<SongCommentNotif>>(emptyList()) }
    var showActivity by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<SongComment?>(null) }
    val profiles by rememberChatProfiles(comments.map { it.username })
    suspend fun refresh() { loading = true; try { comments = SongCommentsApi.list(track.id); error = "" } catch (e: Exception) { error = e.message ?: str.commentLoadFail }; loading = false }
    LaunchedEffect(track.id) { refresh(); runCatching { activity = SongCommentsApi.notifications().second } }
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
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 18.dp)) {
            Text(str.songComments, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Text("${track.title} · ${track.artist}", fontSize = 12.sp, color = colors.textSecondary, maxLines = 1)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showActivity, onClick = { showActivity = false }, label = { Text(str.commentsTab) })
                FilterChip(selected = showActivity, onClick = { showActivity = true }, label = { Text(str.activityTab) })
            }
            when {
                showActivity && activity.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(str.noCommentActivity, color = colors.textSecondary) }
                showActivity -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(activity, key = { "${it.ts}-${it.commentId}-${it.type}" }) { n ->
                        Column(Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(12.dp)).padding(12.dp)) {
                            Text(str.commentActivity(n.type, n.from), color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(n.text, color = colors.textSecondary, fontSize = 12.sp)
                            Text(SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(Date(n.ts)), color = colors.textMuted, fontSize = 10.sp)
                        }
                    }
                }
                loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.textPrimary) }
                comments.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(error.ifBlank { str.noComments }, color = colors.textSecondary) }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(comments, key = { it.id }) { c ->
                        val isReply = c.parentId.isNotBlank()
                        Row(Modifier.fillMaxWidth().padding(start = if (isReply) 28.dp else 0.dp), verticalAlignment = Alignment.Top) {
                            val prof = profiles[c.username.lowercase()]
                            val shownName = c.display.ifBlank { c.username }
                            ChatAvatar(c.uid, prof?.av.orEmpty(), shownName, if (isReply) 28.dp else 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(
                                Modifier.weight(1f).combinedClickable(
                                    onClick = { },
                                    onLongClick = { menuFor = c }
                                )
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(shownName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                                    Text("  @${c.username}", fontSize = 11.sp, color = colors.textMuted, maxLines = 1)
                                }
                                if (prof != null) PersonTags(prof, Modifier.padding(top = 2.dp, bottom = 2.dp))
                                Text(c.text, fontSize = 14.sp, color = colors.textPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(Date(c.ts)), fontSize = 10.sp, color = colors.textMuted)
                                    Text(str.replyAction, Modifier.clickable { reply = c }, fontSize = 11.sp, color = colors.textSecondary)
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(if (c.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, null, Modifier.size(20.dp).clickable { scope.launch { runCatching { SongCommentsApi.like(track.id, c.id); refresh() }.onFailure { error = it.message ?: "Gagal menyukai komentar" } } }, tint = if (c.liked) Color(0xFFE45B78) else colors.textMuted)
                                Text(c.likes.toString(), fontSize = 10.sp, color = colors.textMuted)
                            }
                            DropdownMenu(expanded = menuFor?.id == c.id, onDismissRequest = { menuFor = null }) {
                                DropdownMenuItem(text = { Text(str.replyAction) }, onClick = { reply = c; showActivity = false; menuFor = null })
                                if (c.uid == id.nexrify.music.data.account.AccountManager.getInstance().userId()) {
                                    DropdownMenuItem(text = { Text(str.deleteComment) }, onClick = {
                                        menuFor = null
                                        scope.launch {
                                            runCatching { SongCommentsApi.delete(track.id, c.id); refresh() }
                                                .onFailure { error = it.message ?: str.commentDeleteFail }
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
            if (!showActivity && reply != null) Row(Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(10.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(str.replyingTo(reply?.username.orEmpty()), Modifier.weight(1f), fontSize = 12.sp, color = colors.textSecondary)
                Text(str.cancel, Modifier.clickable { reply = null }, fontSize = 12.sp, color = colors.textPrimary)
            }
            if (!showActivity) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, modifier = Modifier.weight(1f), placeholder = { Text(str.writeComment) }, shape = RoundedCornerShape(18.dp), maxLines = 4)
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val body = text.trim()
                        if (body.isNotEmpty() && !sending) {
                            sending = true
                            scope.launch {
                                try {
                                    val sent = SongCommentsApi.send(track.id, body, reply?.id.orEmpty())
                                    comments = (comments.filterNot { it.id == sent.id } + sent)
                                    text = ""
                                    reply = null
                                    refresh()
                                } catch (e: Exception) {
                                    error = e.message ?: str.commentSendFail
                                } finally {
                                    sending = false
                                }
                            }
                        }
                    },
                    enabled = text.isNotBlank() && !sending
                ) { Text(if (sending) str.sendingLabel else str.sendLabel) }
            }
            if (error.isNotBlank() && !loading) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
        }
        }
    }
}
