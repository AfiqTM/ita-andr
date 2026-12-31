@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.afiq.italeem

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Moodle messaging: chat button (with unread badge) -> conversation list -> thread with reply.
// Uses only the web-service token (core_message_* functions), so it never touches the auto-login key.

// MARK: - Time helpers

private object ChatTime {
    private val hm get() = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dm get() = SimpleDateFormat("d MMM", Locale.getDefault())
    private val day get() = SimpleDateFormat("EEEE, d MMM yyyy", Locale.getDefault())

    private fun date(ts: Long?): Date? = if (ts == null || ts <= 0) null else Date(ts * 1000)
    private fun cal(d: Date) = Calendar.getInstance().apply { time = d }
    private fun same(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    private fun isToday(d: Date) = same(cal(d), Calendar.getInstance())
    private fun isYesterday(d: Date) = same(cal(d), Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) })

    fun listStamp(ts: Long?): String {
        val d = date(ts) ?: return ""
        return if (isToday(d)) hm.format(d) else if (isYesterday(d)) "Yesterday" else dm.format(d)
    }
    fun timeOnly(ts: Long?): String = date(ts)?.let { hm.format(it) } ?: ""
    fun dayLabel(ts: Long?): String {
        val d = date(ts) ?: return ""
        return if (isToday(d)) "Today" else if (isYesterday(d)) "Yesterday" else day.format(d)
    }
    fun sameDay(a: Long?, b: Long?): Boolean {
        val x = date(a) ?: return false
        val y = date(b) ?: return false
        return same(cal(x), cal(y))
    }
}

// MARK: - Shared store (drives the badge)

object ChatStore {
    var unread by mutableIntStateOf(0)

    /** Number of conversations that have unread messages. */
    suspend fun refreshBadge(userid: Int) {
        if (userid <= 0) return
        try {
            val raw = MoodleAPI.raw("core_message_get_unread_conversation_counts", mapOf("userid" to userid))
            val o = try { JSONObject(raw) } catch (e: Exception) { return }
            var n = 0
            val t = o.opt("types")
            if (t is JSONObject) {
                val keys = t.keys()
                while (keys.hasNext()) { val k = keys.next(); if (k != "3") n += t.optInt(k, 0) }   // 3 = notes to self
            } else if (t is JSONArray) {
                for (i in 0 until t.length()) n += t.optInt(i, 0)
            }
            unread = n
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { /* messaging disabled / offline: leave the badge as it was */ }
    }
}

// MARK: - Toolbar button with badge

@Composable
fun MessagesButton(onClick: () -> Unit) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    LaunchedEffect(uid) {
        while (isActive) {
            ChatStore.refreshBadge(uid)
            delay(60_000)
        }
    }
    Box(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp)) {
        Icon(Icons.Filled.ChatBubbleOutline, if (ChatStore.unread > 0) "Messages, ${ChatStore.unread} unread" else "Messages",
            tint = Theme.txt, modifier = Modifier.size(24.dp))
        if (ChatStore.unread > 0) {
            Text(
                if (ChatStore.unread > 99) "99+" else "${ChatStore.unread}",
                color = Theme.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)
                    .clip(CircleShape).background(Theme.accent).border(1.5.dp, Theme.bg, CircleShape)
                    .widthIn(min = 17.dp).padding(horizontal = 5.dp), textAlign = TextAlign.Center
            )
        }
    }
}

// MARK: - Avatar

@Composable
fun ChatAvatar(name: String, url: String?, size: Dp = 46.dp) {
    val initials = name.split(" ").filter { it.isNotEmpty() }.take(2).map { it.first() }.joinToString("").uppercase()
    Box(Modifier.size(size).clip(CircleShape).background(Theme.surface2), contentAlignment = Alignment.Center) {
        T(initials, Theme.accent, (size.value * 0.36f).toInt(), FontWeight.SemiBold)
        if (!url.isNullOrEmpty()) AsyncImage(MoodleAPI.fileURL(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

// MARK: - Conversation list

@Composable
fun ChatListScreen(onBack: () -> Unit, go: Go) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    var convs by remember { mutableStateOf<List<ChatConv>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var onlyUnread by remember { mutableStateOf(false) }
    val shown = if (onlyUnread) convs.filter { it.unread > 0 } else convs

    suspend fun load() {
        if (uid <= 0) { loading = false; return }
        try {
            convs = MoodleAPI.call<ChatConvResp>("core_message_get_conversations",
                mapOf("userid" to uid, "limitfrom" to 0, "limitnum" to 50)).conversations
            error = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Couldn't load messages: " + e.message }
        loading = false
        ChatStore.refreshBadge(uid)
    }
    LaunchedEffect(uid) { load() }
    // Refresh when coming back from a thread
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) scope.launch { load() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    DetailScaffold("Messages", onBack) { pad ->
        Refreshable(onRefresh = { load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        TextTabs(listOf(false, true), onlyUnread, { if (it) "Unread" else "All" }, { onlyUnread = it })
                    }
                }
                error?.let { e -> item { T(e, Theme.muted, 13, modifier = Modifier.padding(16.dp)) } }
                if (loading && convs.isEmpty()) item { Spinner(Modifier.padding(top = 40.dp)) }
                else if (shown.isEmpty() && error == null) item {
                    T(if (onlyUnread) "No unread messages." else "No messages yet.", Theme.muted, modifier = Modifier.padding(top = 40.dp, start = 16.dp))
                }
                itemsIndexed(shown, key = { _, c -> c.id }) { idx, c ->
                    val last = c.messages?.lastOrNull()
                    val preview = (last?.text ?: "").plainText.replace("\n", " ")
                    val mine = last?.useridfrom == uid
                    Row(
                        Modifier.fillMaxWidth().clickable { go(ChatThreadRoute(c.id, 0, c.title, c.type ?: 1)) }
                            .then(if (idx < shown.lastIndex) Modifier.bottomLine() else Modifier)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChatAvatar(c.title, c.avatarURL)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(c.title, Theme.txt, 15, if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                                    Modifier.weight(1f), maxLines = 1)
                                T(ChatTime.listStamp(last?.timecreated), if (c.unread > 0) Theme.accent else Theme.muted, 12)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T((if (mine && preview.isNotEmpty()) "You: " else "") + preview,
                                    if (c.unread > 0) Theme.txt else Theme.muted, 14, modifier = Modifier.weight(1f), maxLines = 2)
                                if (c.unread > 0) CountBadge(c.unread)
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Thread (read + reply + select + delete for me)

private sealed interface ChatRow {
    data class Day(val label: String, val key: String) : ChatRow
    data class Msg(val m: ChatMsg, val prev: ChatMsg?, val next: ChatMsg?) : ChatRow
}

@Composable
fun ChatThreadScreen(convIdInitial: Int, toUser: Int?, title: String, type: Int, onBack: () -> Unit) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var convId by remember { mutableIntStateOf(convIdInitial) }
    var msgs by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }
    val names = remember { mutableStateMapOf<Int, String>() }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableIntStateOf(50) }
    var hasMore by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Int>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()

    fun merge(new: List<ChatMsg>) {
        val byId = LinkedHashMap<Int, ChatMsg>()
        msgs.forEach { byId[it.id] = it }
        new.forEach { byId[it.id] = it }
        msgs = byId.values.sortedWith(compareBy({ it.timecreated ?: 0L }, { it.id }))
    }

    suspend fun load(silent: Boolean = false) {
        if (uid <= 0 || convId <= 0) { loading = false; return }
        try {
            val r = MoodleAPI.call<ChatThreadResp>("core_message_get_conversation_messages",
                mapOf("currentuserid" to uid, "convid" to convId, "limitfrom" to 0, "limitnum" to limit, "newest" to 1))
            r.members?.forEach { mem -> mem.fullname?.let { names[mem.id] = it } }
            val got = r.messages ?: emptyList()
            merge(got)
            hasMore = got.size >= limit
            if (!silent) error = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (!silent) error = "Couldn't load messages: " + e.message }
        loading = false
    }

    suspend fun markRead() {
        if (convId <= 0) return
        tryOrNull { MoodleAPI.raw("core_message_mark_all_conversation_messages_as_read",
            mapOf("userid" to uid, "conversationid" to convId)) }
        ChatStore.refreshBadge(uid)
    }

    LaunchedEffect(Unit) {
        load()
        markRead()
        while (isActive) {
            delay(8_000)   // pick up new replies while open
            load(silent = true)
        }
    }

    val rows = remember(msgs) {
        val out = mutableListOf<ChatRow>()
        msgs.forEachIndexed { i, m ->
            val prev = msgs.getOrNull(i - 1); val next = msgs.getOrNull(i + 1)
            if (prev == null || !ChatTime.sameDay(prev.timecreated, m.timecreated)) out.add(ChatRow.Day(ChatTime.dayLabel(m.timecreated), "d${m.id}"))
            out.add(ChatRow.Msg(m, prev, next))
        }
        out
    }
    LaunchedEffect(msgs.lastOrNull()?.id) { if (rows.isNotEmpty()) listState.animateScrollToItem(maxOf(0, listState.layoutInfo.totalItemsCount - 1)) }

    fun endSelecting() { selecting = false; selected.clear() }

    suspend fun deleteSelected() {
        val ids = selected.toList()
        if (ids.isEmpty() || deleting) return
        deleting = true; error = null
        val gone = mutableSetOf<Int>()
        var failure: String? = null
        for (id in ids) {
            try {
                MoodleAPI.raw("core_message_delete_message", mapOf("messageid" to id, "userid" to uid, "read" to 1))
                gone.add(id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure = e.message }
        }
        msgs = msgs.filter { it.id !in gone }
        selected.removeAll(gone)
        if (failure != null) error = "Couldn't delete ${ids.size - gone.size} message(s): $failure" else endSelecting()
        deleting = false
        ChatStore.refreshBadge(uid)
    }

    suspend fun send() {
        val t = draft.trim()
        if (t.isEmpty() || sending) return
        sending = true; error = null
        try {
            if (convId == 0 && toUser != null) {
                // First message of a brand-new chat: sending it also creates the conversation.
                val data = MoodleAPI.raw("core_message_send_instant_messages",
                    mapOf("messages" to listOf(mapOf("touserid" to toUser, "text" to t, "textformat" to 0))))
                val o = (try { JSONArray(data) } catch (e: Exception) { null })?.optJSONObject(0)
                    ?: throw APIError("Unexpected reply from the site")
                val em = o.optString("errormessage", "")
                if (em.isNotEmpty()) throw APIError(em.plainText)
                val cid = o.optInt("conversationid", 0)
                if (cid > 0) convId = cid
                else tryOrNull {
                    MoodleAPI.call<ChatConv>("core_message_get_conversation_between_users", mapOf(
                        "userid" to uid, "otheruserid" to toUser, "includecontactrequests" to 0, "includeprivacyinfo" to 0,
                        "memberlimit" to 0, "memberoffset" to 0, "messagelimit" to 0, "messageoffset" to 0, "newestmessagefirst" to 1))
                }?.let { convId = it.id }
                draft = ""
                merge(listOf(ChatMsg(o.optInt("msgid", 0), uid, t, o.optLong("timecreated", System.currentTimeMillis() / 1000))))
                load(silent = true)
            } else {
                val sent = MoodleAPI.call<List<ChatMsg>>("core_message_send_messages_to_conversation",
                    mapOf("conversationid" to convId, "messages" to listOf(mapOf("text" to t, "textformat" to 0))))
                draft = ""
                merge(sent)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Couldn't send: " + e.message }
        sending = false
    }

    val canSend = !sending && draft.trim().isNotEmpty()

    DetailScaffold(
        title = if (selecting) "${selected.size} selected" else title,
        onBack = { if (selecting) endSelecting() else onBack() },
        actions = {
            if (selecting) {
                IconButton({ confirmDelete = true }, enabled = selected.isNotEmpty() && !deleting) {
                    Icon(Icons.Filled.Delete, "Delete", tint = if (selected.isEmpty()) Theme.muted else Tone.red.copy(alpha = 0.9f))
                }
            } else if (msgs.any { it.id > 0 }) {
                TextButton({ selecting = true; selected.clear() }) { Text("Select", color = Theme.accent) }
            }
        },
        bottomBar = {
            if (!selecting) {
                Row(
                    Modifier.fillMaxWidth().background(Theme.surface).topLine().navigationBarsPadding().imePadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Theme.surface2)
                            .border(1.dp, if (inputFocused) Theme.accent else Theme.line, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                "Message",
                                color = Theme.muted.copy(alpha = 0.7f),
                                fontSize = 15.sp,
                                fontFamily = bodyFamily(ThemeStore.theme)
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { inputFocused = it.isFocused },
                            singleLine = false,
                            maxLines = 5,
                            textStyle = TextStyle(
                                color = Theme.txt,
                                fontSize = 15.sp,
                                fontFamily = bodyFamily(ThemeStore.theme)
                            ),
                            cursorBrush = SolidColor(Theme.accent),
                            keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences)
                        )
                    }
                    val focus = androidx.compose.ui.platform.LocalFocusManager.current
                    if (inputFocused) {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Theme.surface2).clickable { focus.clearFocus() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.KeyboardHide, "Hide keyboard", tint = Theme.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(if (canSend) Theme.accent else Theme.muted.copy(alpha = 0.4f))
                            .clickable(enabled = canSend) { scope.launch { send() } },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.ArrowUpward, "Send", tint = Theme.onAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            if (hasMore) item("more") {
                T("Load earlier messages", Theme.accent, 15, modifier = Modifier.fillMaxWidth()
                    .clickable { limit += 50; scope.launch { load() } }.padding(vertical = 8.dp), align = TextAlign.Center)
            }
            if (loading && msgs.isEmpty()) item("spin") { Spinner(Modifier.padding(top = 40.dp)) }
            itemsIndexed(rows, key = { _, r -> when (r) { is ChatRow.Day -> r.key; is ChatRow.Msg -> "m${r.m.id}" } }) { _, r ->
                when (r) {
                    is ChatRow.Day -> Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
                        T(r.label, Theme.muted, 12, FontWeight.Medium,
                            Modifier.clip(CircleShape).background(Theme.surface2.copy(alpha = 0.7f)).padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                    is ChatRow.Msg -> {
                        val m = r.m; val prev = r.prev; val next = r.next
                        val mine = m.useridfrom == uid
                        val text = (m.text ?: "").plainText
                        val isSel = m.id in selected
                        val sameGroup = prev != null && prev.useridfrom == m.useridfrom && ChatTime.sameDay(prev.timecreated, m.timecreated)
                        val showName = !mine && type == 2 && prev?.useridfrom != m.useridfrom
                        val lastInGroup = next == null || next.useridfrom != m.useridfrom || !ChatTime.sameDay(next.timecreated, m.timecreated)
                        Box {
                            Row(
                                Modifier.fillMaxWidth().padding(top = if (sameGroup) 2.dp else 10.dp)
                                    .background(if (isSel) Theme.accent.copy(alpha = 0.12f) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = { if (selecting) { if (m.id > 0) { if (isSel) selected.remove(m.id) else selected.add(m.id) } } },
                                        onLongClick = { if (!selecting) menuFor = m.id }
                                    ).padding(vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (selecting) Icon(if (isSel) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                                    tint = if (isSel) Theme.accent else Theme.muted)
                                Column(
                                    Modifier.weight(1f).padding(start = if (mine) 48.dp else 0.dp, end = if (mine) 0.dp else 48.dp),
                                    horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (showName) m.useridfrom?.let { id -> names[id]?.let { n ->
                                        T(n, Theme.accent.copy(alpha = 0.85f), 12, FontWeight.Medium, Modifier.padding(horizontal = 4.dp))
                                    } }
                                    val shape = RoundedCornerShape(18.dp)
                                    T(text, if (mine) Theme.onAccent else Theme.txt,
                                        linkColor = if (mine) Theme.onAccent else Theme.accent,
                                        modifier = Modifier.clip(shape)
                                            .background(if (mine) Theme.accent else Theme.surface2)
                                            .then(if (mine) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.08f), shape))
                                            .padding(horizontal = 13.dp, vertical = 9.dp))
                                    if (lastInGroup) T(ChatTime.timeOnly(m.timecreated), Theme.muted, 10, modifier = Modifier.padding(horizontal = 4.dp))
                                }
                            }
                            DropdownMenu(expanded = menuFor == m.id, onDismissRequest = { menuFor = null }) {
                                DropdownMenuItem(text = { T("Copy") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null, tint = Theme.accent) },
                                    onClick = { clipboard.setText(AnnotatedString(text)); menuFor = null })
                                if (m.id > 0) {
                                    DropdownMenuItem(text = { T("Select") }, leadingIcon = { Icon(Icons.Filled.CheckCircle, null, tint = Theme.accent) },
                                        onClick = { menuFor = null; selecting = true; selected.clear(); selected.add(m.id) })
                                    DropdownMenuItem(text = { T("Delete for me", Tone.red) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = Tone.red) },
                                        onClick = { menuFor = null; selected.clear(); selected.add(m.id); confirmDelete = true })
                                }
                            }
                        }
                    }
                }
            }
            error?.let { e -> item("err") { T(e, Tone.red.copy(alpha = 0.85f), 13, modifier = Modifier.padding(top = 6.dp)) } }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = Theme.surface2,
            title = { T("Delete ${selected.size} message${if (selected.size == 1) "" else "s"} for you?", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T("This only removes it from your view. The other person will still see it.", Theme.muted, 14) },
            confirmButton = { TextButton({ confirmDelete = false; scope.launch { deleteSelected() } }) { Text("Delete for me", color = Tone.red) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel", color = Theme.accent) } }
        )
    }
}

// MARK: - Open (or start) a chat with one person - used by the profile's Message button

@Composable
fun ChatOpenScreen(userid: Int, name: String, imageUrl: String?, onBack: () -> Unit) {
    val app = LocalApp.current
    var conv by remember { mutableStateOf<ChatConv?>(null) }
    LaunchedEffect(userid) {
        val uid = app.site?.userid ?: 0
        conv = try {
            val r = MoodleAPI.call<ChatConv>("core_message_get_conversation_between_users", mapOf(
                "userid" to uid, "otheruserid" to userid, "includecontactrequests" to 0, "includeprivacyinfo" to 0,
                "memberlimit" to 0, "memberoffset" to 0, "messagelimit" to 0, "messageoffset" to 0, "newestmessagefirst" to 1))
            ChatConv(r.id, name, r.subname, r.imageurl ?: imageUrl, r.type ?: 1)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // no conversation yet: the thread opens empty and the first message creates it
            ChatConv(0, name, null, imageUrl, 1, 2, 0)
        }
    }
    val c = conv
    if (c != null) ChatThreadScreen(c.id, userid, c.title, c.type ?: 1, onBack)
    else DetailScaffold(name, onBack) { pad -> Box(Modifier.padding(pad).fillMaxSize(), Alignment.Center) { Spinner() } }
}
