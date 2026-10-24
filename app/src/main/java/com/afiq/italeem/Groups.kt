package com.afiq.italeem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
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
                modules.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { go(GroupRoute(courseId, m.id, m.name)) }.bottomLine().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.Groups, null, tint = Theme.accent, modifier = Modifier.width(24.dp))
                        T(m.name, Theme.txt, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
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
    Column(Modifier.fillMaxWidth().clickable { go(UserProfileRoute(p.id, courseId, p.fullname, p.profileimageurlsmall)) }) {
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(1.dp).background(Theme.line))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GroupAvatar(p)
            T(p.fullname + if (isMe) "  (You)" else "", Theme.txt, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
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
                if (joining) open = open + e.id
                message = if (joining) "You joined ${e.name}." else "You left ${e.name}."
                load()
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
        Column(Modifier.fillMaxWidth().glowCard().then(if (mineNow) Modifier.border(1.5.dp, Theme.accent, shape) else Modifier)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f).clickable { open = if (e.id in open) open - e.id else open + e.id },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        T(e.name, Theme.txt, 15, FontWeight.SemiBold)
                        T(if (limit > 0) "$count/$limit members" else "$count member${if (count == 1) "" else "s"}", if (full) Theme.accent else Theme.muted, 13)
                    }
                    Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
                }
                if (busy == e.id) Spinner(Modifier.size(22.dp))
                else if (mineNow) {
                    Text("Leave", color = Theme.txt, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).border(1.dp, Theme.line, CircleShape).clickable { leaving = e }.padding(horizontal = 14.dp, vertical = 6.dp))
                } else if (e.option != null) {
                    val can = !(full || busy != null || e.option.disabled)
                    Text(if (full) "Full" else if (chosen == null || isGroupSelect) "Join" else "Switch",
                        color = if (full) Theme.muted else Theme.onAccent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (full) Theme.surface2 else Theme.accent)
                            .clickable(enabled = can) { scope.launch { join(e) } }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
            if (expanded) {
                if (e.about.isNotEmpty()) T(e.about, Theme.muted, 13, modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
                if (members.isEmpty()) T("No members yet", Theme.muted, 13, modifier = Modifier.fillMaxWidth().padding(12.dp))
                members.forEach { MemberRow(it, courseId, it.id == myId, go) }
                Spacer(Modifier.height(8.dp))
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

/** Loads the plugin's select / unselect page (logged in), presses its confirm button with a form post and reports back.
 *  Hands over to the visible web page when the page needs something it cannot do (a group password, a full group,
 *  a signed-out session). No browser opens. */
object GroupSelectAction {
    private class Page(val url: String, val text: String)

    private suspend fun get(url: String): Page? = withContext(Dispatchers.IO) {
        MoodleAPI.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.request.url.encodedPath.contains("/login/")) null else Page(r.request.url.toString(), r.body?.string() ?: "")
        }
    }
    private fun decode(s: String) = s.replace("&amp;", "&").replace(Regex("&#0*38;"), "&").replace("&quot;", "\"").replace(Regex("&#0*39;"), "'")

    suspend fun run(target: String, uid: Int): GroupActionResult {
        try {
            var page = get(target)
            if (page == null) {
                val al = MoodleAPI.autologin(target, uid)
                if (al != target) page = get(al)
            }
            if (page == null) return GroupActionResult.Manual("You're signed out. Sign in on the Website tab, then try again.")
            val form = Regex("<form\\b[^>]*action=\"([^\"]*groupselect[^\"]*)\"[^>]*>([\\s\\S]*?)</form>", RegexOption.IGNORE_CASE).findAll(page.text)
                .firstOrNull { it.groupValues[2].contains("name=\"sesskey\"") && !Regex("type=\"password\"|name=\"grouppassword\"", RegexOption.IGNORE_CASE).containsMatchIn(it.groupValues[2]) }
                ?: return GroupActionResult.Manual("This group needs one more step. Finish it on this page.")
            val action = java.net.URL(java.net.URL(page.url), decode(form.groupValues[1])).toString()
            val body = FormBody.Builder()
            var any = false
            for (m in Regex("<input\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(form.groupValues[2])) {
                fun attr(n: String) = Regex("\\b$n=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(m.value)?.groupValues?.get(1)
                val type = (attr("type") ?: "text").lowercase(); val name = attr("name") ?: continue
                if (type == "hidden" || type == "submit") { body.add(name, decode(attr("value") ?: "")); any = true }
            }
            if (!any) return GroupActionResult.Manual("This group needs one more step. Finish it on this page.")
            val ok = withContext(Dispatchers.IO) {
                MoodleAPI.client.newCall(Request.Builder().url(action).post(body.build()).build()).execute().use {
                    it.code < 400 && !it.request.url.encodedPath.contains("/login/")
                }
            }
            return if (ok) GroupActionResult.Done else GroupActionResult.Manual("The site refused it. Finish it on this page.")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { return GroupActionResult.Manual("Couldn't reach the site (${e.message}).") }
    }
}
