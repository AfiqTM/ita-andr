package com.afiq.italeem

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume
import okhttp3.FormBody
import okhttp3.Request

// MARK: - Groups (course page tab + the "Group Selection" activity), port of Groups.swift
//
// Groups and their members come from core_enrol_get_enrolled_users, which already lists the groups of every
// participant. Joining / leaving uses the group-selection activity's own web-service functions (mod_choicegroup_*).
// The "Group self-selection" plugin (mod_groupselect) has none, so its own select / unselect page is confirmed
// quietly with a form post (no browser opens); if that cannot be done the website page is shown.

class ChoiceOption(val id: Int, val text: String?, val limit: Int = 0, val count: Int? = null, val checked: Boolean = false, val disabled: Boolean = false)

class CourseGroupInfo(val id: Int, val name: String, val about: String, val members: List<Person>)

/** "Group 2" before "Group 10" */
fun naturalCompare(a: String, b: String): Int {
    val ra = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
    val rb = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(ra.size, rb.size)) {
        val x = ra[i]; val y = rb[i]
        val c = if (x[0].isDigit() && y[0].isDigit()) x.toBigInteger().compareTo(y.toBigInteger()) else x.compareTo(y)
        if (c != 0) return c
    }
    return ra.size - rb.size
}

object GroupBuilder {
    fun build(people: List<Person>, myId: Int): List<CourseGroupInfo> {
        val names = linkedMapOf<Int, Pair<String, String>>()
        val members = linkedMapOf<Int, MutableList<Person>>()
        for (p in people) for (g in p.groups ?: emptyList()) {
            val gid = g.id ?: continue
            names.getOrPut(gid) { (g.name ?: "Group $gid").decodedEntities to (g.description ?: "").plainText }
            members.getOrPut(gid) { mutableListOf() }.add(p)
        }
        return members.map { (gid, list) -> CourseGroupInfo(gid, names[gid]!!.first, names[gid]!!.second, list) }
            .sortedWith(Comparator { a, b ->
                val ma = a.members.any { it.id == myId }; val mb = b.members.any { it.id == myId }
                if (ma != mb) (if (ma) -1 else 1) else naturalCompare(a.name, b.name)
            })
    }
}

// MARK: Course page integration

object CourseGroups {
    /** Whether this course had a Group Selection activity the last time its contents were read (so the Groups tab is in
     *  place from the first frame; the tab row changing later is what made opening a course lag) */
    fun remembered(courseId: Int): Boolean = tryOrNull { Prefs.plain.getBoolean("groupTab.$courseId", false) } ?: false
    fun remember(courseId: Int, on: Boolean) {
        tryOrNull { if (on != remembered(courseId)) Prefs.plain.edit().putBoolean("groupTab.$courseId", on).apply() }
    }

    /** A "Group Selection" activity (choicegroup, or the groupselect plugin): its presence means the course wants a group chosen */
    fun isSelection(m: Module): Boolean =
        m.modname == "choicegroup" || m.modname == "groupselect" || (m.url ?: "").contains("groupselect")
}

/** The course's Group Selection activities and whether the Groups tab shows */
class CourseGroupsState(initial: Boolean) {
    var show by mutableStateOf(initial)
    var modules by mutableStateOf<List<Module>>(emptyList())
}

/** Reads the course contents and keeps the answer in [CourseGroupsState]. The tab starts as remembered from the last visit. */
@Composable
fun rememberCourseGroups(courseId: Int): CourseGroupsState {
    val st = remember(courseId) { CourseGroupsState(CourseGroups.remembered(courseId)) }
    SavedFirstEffect(courseId) {
        val secs = try { MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to courseId)) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (secs != null) {
            val found = secs.flatMap { it.modules }.filter { CourseGroups.isSelection(it) && it.uservisible != false }
            if (found.map { it.id } != st.modules.map { it.id }) st.modules = found
            if (st.show != found.isNotEmpty()) st.show = found.isNotEmpty()
            CourseGroups.remember(courseId, found.isNotEmpty())
        }
    }
    return st
}

/** The Groups tab: the group list of the course's Group Selection activity (join / switch / leave, members).
 *  With more than one such activity, each gets a row that opens its own screen. */
@Composable
fun CourseGroupsTab(courseId: Int, modules: List<Module>, go: Go) {
    if (modules.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
    } else if (modules.size == 1) {
        GroupChoice(courseId, modules[0], go)
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Column(Modifier.fillMaxWidth().glowCard()) {
                modules.forEachIndexed { idx, m ->
                    Row(Modifier.fillMaxWidth().clickable { go(GroupRoute(courseId, m.id, m.name)) }
                        .then(if (idx < modules.lastIndex) Modifier.bottomLine() else Modifier).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Ionicons.Filled.Groups, null, tint = Theme.accent, modifier = Modifier.width(24.dp))
                        T(m.name, Theme.txt, modifier = Modifier.weight(1f))
                        Icon(Ionicons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

/** One Group Selection activity opened from the Groups tab list (GroupRoute.groupId is the activity's course-module id) */
@Composable
fun GroupScreen(courseId: Int, groupId: Int, name: String, back: () -> Unit, go: Go) {
    var module by remember { mutableStateOf<Module?>(null) }
    var failed by remember { mutableStateOf(false) }
    SavedFirstEffect(groupId) {
        try {
            val secs = MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to courseId))
            module = secs.flatMap { it.modules }.firstOrNull { it.id == groupId }
            failed = module == null
        } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    DetailScaffold(name, back) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val m = module
            if (m != null) GroupChoice(courseId, m, go)
            else if (failed) T("Couldn't load this activity.", Theme.muted, modifier = Modifier.padding(16.dp))
            else Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
        }
    }
}

// MARK: Shared pieces

@Composable
fun GroupAvatar(p: Person, size: Dp = 30.dp) {
    val initials = p.fullname.split(" ").filter { it.isNotEmpty() }.take(2).map { it.first() }.joinToString("").uppercase()
    val px = with(LocalDensity.current) { size.roundToPx() }
    Box(Modifier.size(size).clip(CircleShape).background(Theme.surface2), Alignment.Center) {
        T(initials, Theme.accent, (size.value * 0.36f).toInt(), FontWeight.SemiBold)
        // tries the sharper sizes and the other address forms; the initials stay when no picture loads
        RemoteImage(PhotoURL.candidates(listOf(p.profileimageurlsmall, p.profileimageurl), "f1"), Modifier.fillMaxSize(), minPixels = px)
    }
}

@Composable
private fun MemberRow(p: Person, courseId: Int, isMe: Boolean, go: Go) {
    val label = buildAnnotatedString {
        append(p.fullname)
        if (isMe) {
            withStyle(SpanStyle(color = Theme.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)) {
                append("  (You)")
            }
        }
    }
    Column(Modifier.fillMaxWidth().clickable { go(UserProfileRoute(p.id, courseId, p.fullname, p.profileimageurlsmall)) }) {
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(1.dp).background(Theme.line))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GroupAvatar(p, 32.dp)
            T("", Theme.txt, 14, modifier = Modifier.weight(1f), rich = label)
            Icon(Ionicons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
        }
    }
}

private class GroupEntry(val id: Int, val name: String, val about: String, val members: List<Person>, val option: ChoiceOption?)

private fun parseOptions(raw: String): List<ChoiceOption> {
    fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() ?: it.booleanOrNull?.let { b -> if (b) 1 else 0 } }
    val arr = (Json.parseToJsonElement(raw) as? JsonObject)?.get("options") as? JsonArray ?: return emptyList()
    return arr.mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        ChoiceOption(o["id"].int() ?: return@mapNotNull null, (o["text"] as? JsonPrimitive)?.contentOrNull,
            o["maxanswers"].int() ?: 0, o["countanswers"].int(), (o["checked"].int() ?: 0) == 1, (o["disabled"].int() ?: 0) == 1)
    }
}

/** Group Selection activity: all groups + join / switch / leave. Used as the course's Groups tab and as its own screen. */
@Composable
fun GroupChoice(courseId: Int, module: Module, go: Go) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val myId = app.site?.userid ?: 0
    val instance = module.instance ?: 0
    val isGroupSelect = module.modname == "groupselect" || (module.url ?: "").contains("groupselect")
    var groups by remember { mutableStateOf<List<CourseGroupInfo>>(emptyList()) }
    var options by remember { mutableStateOf<List<ChoiceOption>>(emptyList()) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var overridden by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var unsupported by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf<GroupEntry?>(null) }
    var open by remember { mutableStateOf(setOf<Int>()) }
    var query by remember { mutableStateOf("") }

    suspend fun loadPeople() {
        try {
            val people: List<Person> = MoodleAPI.call("core_enrol_get_enrolled_users", mapOf("courseid" to courseId))
            groups = GroupBuilder.build(people, myId)
            error = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = "Groups aren't available for this course (${e.message})" }
    }
    suspend fun load() {
        loadPeople()
        if (isGroupSelect) {
            options = groups.map { ChoiceOption(it.id, it.name) }
            chosen = groups.firstOrNull { g -> g.members.any { it.id == myId } }?.id
            unsupported = false; loading = false; return
        }
        try {
            val opts = parseOptions(MoodleAPI.raw("mod_choicegroup_get_choicegroup_options", mapOf("choicegroupid" to instance)))
            options = opts
            if (!overridden) chosen = opts.firstOrNull { it.checked }?.id
                ?: groups.firstOrNull { g -> g.members.any { it.id == myId } && opts.any { it.id == g.id } }?.id
            unsupported = false
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // no web-service access to the activity: still show the course's groups from the participant list
            if (options.isEmpty()) options = groups.map { ChoiceOption(it.id, it.name) }
            if (!overridden) chosen = groups.firstOrNull { g -> g.members.any { it.id == myId } }?.id
            unsupported = true
        }
        loading = false
    }
    SavedFirstEffect(module.id) { load() }

    fun isMine(e: GroupEntry) = if (e.option != null) chosen == e.id else e.members.any { it.id == myId }
    val entries = run {
        val out = options.map { o ->
            val g = groups.firstOrNull { it.id == o.id }
            GroupEntry(o.id, (o.text ?: g?.name ?: "Group ${o.id}").plainText, g?.about ?: "", g?.members ?: emptyList(), o)
        }.toMutableList()
        val known = out.map { it.id }.toSet()
        out += groups.filter { it.id !in known }.map { GroupEntry(it.id, it.name, it.about, it.members, null) }
        out.sortedWith(Comparator { a, b ->
            val ma = isMine(a); val mb = isMine(b)
            if (ma != mb) (if (ma) -1 else 1) else naturalCompare(a.name, b.name)
        })
    }
    val mine = entries.filter { isMine(it) }
    val others = entries.filter { !isMine(it) }.let { rest ->
        if (query.isEmpty()) rest else rest.filter { e -> e.name.contains(query, true) || e.members.any { it.fullname.contains(query, true) } }
    }

    fun webURL() = module.url ?: Site.URL
    fun actionURL(key: String, groupId: Int): String {
        val u = android.net.Uri.parse(webURL())
        val b = u.buildUpon().clearQuery()
        var hasId = false
        for (n in u.queryParameterNames) if (n != "select" && n != "unselect") {
            if (n == "id") hasId = true
            u.getQueryParameters(n).forEach { b.appendQueryParameter(n, it) }
        }
        if (!hasId) b.appendQueryParameter("id", module.id.toString())
        return b.appendQueryParameter(key, groupId.toString()).build().toString()
    }
    suspend fun runQuietly(key: String, e: GroupEntry, joining: Boolean) {
        busy = e.id; message = null
        val target = actionURL(key, e.id)
        val r = GroupSelectAction.run(target, myId)
        busy = null
        when (r) {
            is GroupActionResult.Done -> {
                overridden = false
                load()
                // trust the site's own member list, not just the page that came back
                val inNow = groups.firstOrNull { it.id == e.id }?.members?.any { it.id == myId } == true
                if (inNow == joining) {
                    if (joining) open = open + e.id
                    message = if (joining) "You joined ${e.name}." else "You left ${e.name}."
                } else {
                    message = "The site didn't confirm the change yet. Pull down to refresh, or use the website."
                }
            }
            is GroupActionResult.Manual -> { message = r.why; go(WebRoute(target, module.name)) }
        }
    }
    suspend fun join(e: GroupEntry) {
        if (isGroupSelect) { runQuietly("select", e, true); return }
        busy = e.id; message = null
        try {
            MoodleAPI.raw("mod_choicegroup_submit_choicegroup_response", mapOf("choicegroupid" to instance, "responses" to listOf(e.id)))
            overridden = true; chosen = e.id; open = open + e.id
            message = "You joined ${e.name}."
            loadPeople()
        } catch (x: CancellationException) { throw x }
        catch (x: Exception) { message = "Couldn't join: ${x.message}"; unsupported = true }
        busy = null
    }
    suspend fun leave(e: GroupEntry) {
        if (isGroupSelect) { runQuietly("unselect", e, false); return }
        busy = e.id; message = null
        try {
            MoodleAPI.raw("mod_choicegroup_delete_choicegroup_responses", mapOf("choicegroupid" to instance, "responses" to listOf(e.id)))
            overridden = true; chosen = null
            message = "You left ${e.name}."
            loadPeople()
        } catch (x: CancellationException) { throw x }
        catch (x: Exception) { message = "Couldn't leave: ${x.message}"; unsupported = true }
        busy = null
    }

    @Composable fun sectionTitle(t: String) = T(t, Theme.muted, 13, FontWeight.SemiBold, Modifier.fillMaxWidth().padding(top = 4.dp))

    @Composable fun groupCard(e: GroupEntry, forceOpen: Boolean) {
        val mineNow = isMine(e)
        val extra = if (mineNow && e.members.none { it.id == myId } && overridden) 1 else 0
        val count = maxOf(e.members.size, (e.option?.count ?: 0) + extra)
        val limit = e.option?.limit ?: 0
        val full = limit > 0 && count >= limit && !mineNow
        val expanded = e.id in open || forceOpen
        val members = e.members.sortedBy { it.fullname }
        val shape = RoundedCornerShape(14.dp)
        val headerBg = if (mineNow) {
            Modifier.background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Theme.accent,
                    0.72f to Theme.accent,
                    1f to Theme.surface
                )
            )
        } else Modifier
        val titleColor = if (mineNow) Theme.onAccent else Theme.txt
        val countColor = if (mineNow) Theme.onAccent.copy(alpha = 0.72f) else if (full) Theme.accent else Theme.muted
        val chevColor = if (mineNow) Theme.onAccent.copy(alpha = 0.75f) else Theme.muted
        Column(Modifier.fillMaxWidth().glowCard().then(if (mineNow) Modifier.border(1.5.dp, Theme.accent, shape) else Modifier)) {
            Row(Modifier.fillMaxWidth().then(headerBg).padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f).clickable { open = if (e.id in open) open - e.id else open + e.id },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        T(e.name, titleColor, 16, FontWeight.SemiBold)
                        T(if (limit > 0) "$count/$limit members" else "$count member${if (count == 1) "" else "s"}", countColor, 13)
                    }
                    Icon(if (expanded) Ionicons.Filled.KeyboardArrowUp else Ionicons.Filled.KeyboardArrowDown, null, tint = chevColor, modifier = Modifier.size(18.dp))
                }
                if (busy == e.id) Spinner(Modifier.size(22.dp))
                else if (mineNow) {
                    val btnShape = RoundedCornerShape(8.dp)
                    T("Leave", Theme.onAccent, 15, FontWeight.SemiBold,
                        modifier = Modifier.clip(btnShape).background(Theme.onAccent.copy(alpha = 0.06f)).border(1.dp, Theme.onAccent.copy(alpha = 0.45f), btnShape).clickable { leaving = e }.padding(horizontal = 16.dp, vertical = 8.dp))
                } else if (e.option != null) {
                    val can = !(full || busy != null || e.option.disabled)
                    val btnShape = RoundedCornerShape(8.dp)
                    T(if (full) "Full" else if (chosen == null || isGroupSelect) "Join" else "Switch",
                        if (full) Theme.muted else Theme.onAccent, 15, FontWeight.SemiBold,
                        modifier = Modifier.clip(btnShape).background(if (full) Theme.surface2 else Theme.accent)
                            .clickable(enabled = can) { scope.launch { join(e) } }.padding(horizontal = 18.dp, vertical = 8.dp))
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = expanded,
                enter = androidx.compose.animation.expandVertically(
                    animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f)
                ) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically(
                    animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f)
                ) + androidx.compose.animation.fadeOut()
            ) {
                Column(Modifier.fillMaxWidth()) {
                    if (e.about.isNotEmpty()) T(e.about, Theme.muted, 13, modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
                    if (members.isEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.line))
                        T("No members yet", Theme.muted, 13, modifier = Modifier.fillMaxWidth().padding(12.dp))
                    }
                    members.forEach { MemberRow(it, courseId, it.id == myId, go) }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    Refreshable(onRefresh = { overridden = false; load() }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            module.description?.plainText?.takeIf { it.isNotEmpty() }?.let { T(it, Theme.muted, 14, modifier = Modifier.fillMaxWidth()) }
            message?.let { T(it, Theme.txt, 13, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Theme.surface2).padding(12.dp)) }
            error?.let { T(it, Theme.muted, 13) }
            if (unsupported) Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T("This site may not allow joining groups from the app. If joining or leaving fails, use the website.", Theme.muted, 13)
                Text("Open on the website", color = Theme.onAccent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(Theme.accent).clickable { go(WebRoute(webURL(), module.name)) }.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            if (mine.isNotEmpty()) {
                sectionTitle(if (mine.size == 1) "My group" else "My groups")
                mine.forEach { groupCard(it, true) }
            } else if (!loading && error == null) {
                Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T("You're not in a group yet", Theme.txt, 15, FontWeight.SemiBold)
                    T("Tap Join on a group below.", Theme.muted, 13)
                }
            }
            if (entries.isNotEmpty()) {
                sectionTitle("All groups")
                SearchField(value = query, onChange = { query = it }, placeholder = "Search groups or members", modifier = Modifier.fillMaxWidth())
                others.forEach { groupCard(it, query.isNotEmpty()) }
                if (others.isEmpty() && query.isNotEmpty()) T("No group or member matches \"$query\".", Theme.muted, 13, modifier = Modifier.padding(top = 8.dp))
            }
            if (!loading && error == null && entries.isEmpty()) T("This course has no groups you can see.", Theme.muted, 13, modifier = Modifier.padding(top = 8.dp))
            if (loading) Box(Modifier.fillMaxWidth(), Alignment.Center) { Spinner() }
            Spacer(Modifier.height(24.dp))
        }
    }

    leaving?.let { e ->
        AlertDialog(onDismissRequest = { leaving = null },
            title = { T("Leave this group?", Theme.txt, 17, FontWeight.SemiBold) },
            text = { T("You will no longer be in ${e.name}.", Theme.muted) },
            confirmButton = { TextButton(onClick = { leaving = null; scope.launch { leave(e) } }) { T("Leave", Tone.red, 15, FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { leaving = null }) { T("Cancel", Theme.accent, 15) } },
            containerColor = Theme.surface)
    }
}

// MARK: Quiet join / leave (group select plugin)

sealed class GroupActionResult {
    object Done : GroupActionResult()
    class Manual(val why: String) : GroupActionResult()
}

/** Joins / leaves through the website's own select / unselect page, driven by a hidden WebView (nothing is shown, no
 *  browser opens; same idea as the iOS app). It shares the site's cookie session, loads the page, presses the page's
 *  own confirm button, then reads the page that comes back. Hands over to the visible web page when the page needs
 *  something it cannot do (a group password, a full group, a signed-out session) or nothing answers in time. */
object GroupSelectAction {
    private const val TIMEOUT_MS = 45_000L

    // Step 1, on the confirm page: press the form that posts to the plugin and carries the session key.
    private const val CONFIRM_JS = """(function(){
        var forms = Array.prototype.slice.call(document.querySelectorAll('form'));
        var form = forms.filter(function(f){
            return /groupselect/i.test(f.getAttribute('action') || '') && f.querySelector('input[name="sesskey"]');
        })[0];
        if (!form) return JSON.stringify({s: 'noform'});
        if (form.querySelector('input[type="password"],input[name="grouppassword"]')) return JSON.stringify({s: 'password'});
        var btn = form.querySelector('button[type="submit"],input[type="submit"]');
        if (btn) btn.click(); else form.submit();
        return JSON.stringify({s: 'clicked'});
    })()"""

    // Step 2, on the page that comes back: did the site complain, or is the confirm page still there?
    private const val RESULT_JS = """(function(){
        var e = document.querySelector('.alert-danger, .alert-error, .errorbox, .notifyproblem, [data-rel="fatalerror"]');
        var still = !!document.querySelector('form[action*="groupselect"] input[name="sesskey"]') && /[?&](un)?select=/.test(location.search);
        return JSON.stringify({err: e ? (e.innerText || '').trim().slice(0, 200) : '', still: still});
    })()"""

    private fun hasSession(): Boolean = CookieManager.getInstance().getCookie(Site.URL)?.contains("MoodleSession") == true

    private fun parse(raw: String?): JSONObject? {
        if (raw == null) return null
        return try { (JSONTokener(raw).nextValue() as? String)?.let { JSONObject(it) } } catch (e: Exception) { null }
    }

    suspend fun run(target: String, uid: Int): GroupActionResult {
        return try {
            // a live cookie session is used as is; otherwise one auto-login key (Moodle limits these, see MoodleAPI.autologin)
            val first = if (hasSession()) target else MoodleAPI.autologin(target, uid)
            withTimeoutOrNull(TIMEOUT_MS) { drive(first, target, uid) }
                ?: GroupActionResult.Manual("The site took too long to answer. Finish it on this page.")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { GroupActionResult.Manual("Couldn't reach the site (${e.message}).") }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun drive(first: String, target: String, uid: Int): GroupActionResult = withContext(Dispatchers.Main) {
        val wv = WebView(Prefs.appContext)
        try {
            suspendCancellableCoroutine<GroupActionResult> { cont ->
                // stage: 0 = waiting for the confirm page, -1 = reading it, 1 = confirm pressed (waiting for the answer)
                var stage = 0
                var done = false
                var retriedLogin = false
                var reloadedTarget = false
                val targetPath = Uri.parse(target).path ?: ""
                fun finish(r: GroupActionResult) { if (!done) { done = true; if (cont.isActive) cont.resume(r) } }

                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) }
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        if (done || url == null || url == "about:blank") return
                        val path = Uri.parse(url).path ?: ""
                        if (path.contains("/login/")) {
                            // the session was not accepted: one more auto-login key, then give up to the visible page
                            if (retriedLogin || stage != 0 || MoodleAPI.privateToken == null || MoodleAPI.autologinWait > 0) {
                                finish(GroupActionResult.Manual("You're signed out. Sign in on the Website tab, then try again.")); return
                            }
                            retriedLogin = true
                            launch {
                                val u = MoodleAPI.autologin(target, uid, force = true)
                                if (u == target) finish(GroupActionResult.Manual("You're signed out. Sign in on the Website tab, then try again."))
                                else view.loadUrl(u)
                            }
                            return
                        }
                        when (stage) {
                            0 -> {
                                if (path != targetPath) {   // e.g. the landing page after auto-login: go to the select page itself
                                    if (!reloadedTarget) { reloadedTarget = true; view.loadUrl(target) }
                                    else finish(GroupActionResult.Manual("This group needs one more step. Finish it on this page."))
                                    return
                                }
                                stage = -1
                                view.evaluateJavascript(CONFIRM_JS) { raw ->
                                    when (parse(raw)?.optString("s")) {
                                        "clicked" -> stage = 1
                                        "password" -> finish(GroupActionResult.Manual("This group needs a password. Finish it on this page."))
                                        else -> finish(GroupActionResult.Manual("This group needs one more step. Finish it on this page."))
                                    }
                                }
                            }
                            1 -> view.evaluateJavascript(RESULT_JS) { raw ->
                                val o = parse(raw)
                                val err = o?.optString("err").orEmpty()
                                when {
                                    err.isNotEmpty() -> finish(GroupActionResult.Manual(err))
                                    o?.optBoolean("still") == true -> finish(GroupActionResult.Manual("The site didn't accept it. Finish it on this page."))
                                    else -> finish(GroupActionResult.Done)
                                }
                            }
                        }
                    }
                }
                wv.loadUrl(first)
            }
        } finally {
            wv.stopLoading()
            wv.destroy()
        }
    }
}