@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Profile screen for another student (opened from a course's Participants list).
// Uses only the web-service token. Fields the site hides from students simply don't appear.

private enum class ProfTab(val label: String) { ABOUT("About Me"), COURSES("Courses"), MORE("More Details") }

private fun clean(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }

@Composable
fun UserProfileScreen(userid: Int, courseId: Int, name: String, imageUrl: String?, onBack: () -> Unit, go: Go) {
    val app = LocalApp.current
    val myId = app.site?.userid ?: 0
    var p by remember { mutableStateOf<UserProfileData?>(null) }
    var badges by remember { mutableStateOf<List<UPBadge>>(emptyList()) }
    var tab by remember { mutableStateOf(ProfTab.ABOUT) }
    var loading by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf<String?>(null) }
    val displayName = p?.fullname ?: name
    val df = remember { SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.getDefault()) }
    fun dateText(ts: Long?) = if (ts == null || ts <= 0) "Never" else df.format(Date(ts * 1000))

    suspend fun load() {
        var got: UserProfileData? = null
        if (courseId > 0) {
            got = tryOrNull {
                MoodleAPI.call<List<UserProfileData>>("core_user_get_course_user_profiles",
                    mapOf("userlist" to listOf(mapOf("userid" to userid, "courseid" to courseId)))).firstOrNull()
            }
        }
        if (got == null) {
            got = tryOrNull {
                MoodleAPI.call<List<UserProfileData>>("core_user_get_users_by_field",
                    mapOf("field" to "id", "values" to listOf(userid))).firstOrNull()
            }
        }
        if (got != null) { p = got; note = null }
        else if (p == null) note = "More details aren't available for this person."
        tryOrNull { MoodleAPI.call<UPBadges>("core_badges_get_user_badges", mapOf("userid" to userid)) }?.let { badges = it.badges ?: emptyList() }
        loading = false
    }
    LaunchedEffect(userid) { load() }

    DetailScaffold("Profile", onBack) { pad ->
        Refreshable(onRefresh = { load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                // header
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.clickable { go(PhotoRoute(displayName, p?.profileimageurl, imageUrl)) }) {
                        ProfilePhoto(displayName, listOf(p?.profileimageurl, imageUrl), 84.dp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(displayName, Theme.txt, 20, FontWeight.Bold)
                        p?.lastaccess?.let { T("Last access " + dateText(it), Theme.muted, 12) }
                    }
                }
                if (userid != myId) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Theme.accent)
                            .clickable { go(ChatOpenRoute(userid, displayName, imageUrl ?: p?.profileimageurl)) }.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.ChatBubbleOutline, null, tint = Theme.onAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        T("Message", Theme.onAccent, 15, FontWeight.SemiBold)
                    }
                }
                // stats
                Row(Modifier.fillMaxWidth().glowCard().padding(vertical = 16.dp)) {
                    Stat(p?.enrolledcourses?.size ?: 0, "Courses", Modifier.weight(1f))
                    Stat(p?.groups?.size ?: 0, "Groups", Modifier.weight(1f))
                    Stat(badges.size, "Badges", Modifier.weight(1f))
                }
                // tabs
                Row(Modifier.fillMaxWidth().bottomLine(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    for (t in ProfTab.values()) {
                        Column(Modifier.width(IntrinsicSize.Max).clickable { tab = t }, horizontalAlignment = Alignment.CenterHorizontally) {
                            T(t.label, if (tab == t) Theme.accent else Theme.txt, 15, if (tab == t) FontWeight.SemiBold else FontWeight.Normal)
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.height(2.dp).fillMaxWidth().background(if (tab == t) Theme.accent else Color.Transparent))
                        }
                    }
                }
                when (tab) {
                    ProfTab.ABOUT -> AboutTab(p, loading)
                    ProfTab.COURSES -> CoursesTab(p, loading)
                    ProfTab.MORE -> MoreTab(p, badges, loading, ::dateText)
                }
                note?.let { T(it, Theme.muted, 13) }
                if (loading) Spinner()
            }
        }
    }
}

@Composable
private fun Stat(n: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T("$n", Theme.txt, 28, FontWeight.Bold)
        T(label, Theme.muted, 12)
    }
}

@Composable
private fun FieldView(k: String, v: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        T(k, Theme.txt, 15, FontWeight.SemiBold)
        SelectionContainer { T(v, Theme.muted, 15) }
    }
}

@Composable
private fun AboutTab(p: UserProfileData?, loading: Boolean) {
    if (p == null) { if (!loading) T("Nothing to show here.", Theme.muted); return }
    val desc = clean(p.description?.plainText)
    val short = mutableListOf<Pair<String, String>>()
    fun add(l: MutableList<Pair<String, String>>, k: String, v: String?) { clean(v)?.let { l.add(k to it) } }
    add(short, "First name", p.firstname); add(short, "Last name", p.lastname)
    add(short, "Department", p.department); add(short, "Institution", p.institution); add(short, "City/town", p.city)
    clean(p.country)?.let { c ->
        val n = Locale("", c).displayCountry
        short.add("Country" to (if (n.isEmpty() || n == c) c else n))
    }
    add(short, "Phone", p.phone1); add(short, "Mobile", p.phone2)
    val wide = mutableListOf<Pair<String, String>>()
    add(wide, "Email address", p.email); add(wide, "Address", p.address); add(wide, "Interests", p.interests)
    if (short.isEmpty() && wide.isEmpty() && desc == null) { if (!loading) T("Nothing to show here.", Theme.muted); return }
    Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        desc?.let { FieldView("About", it, Modifier.fillMaxWidth()) }
        wide.forEach { FieldView(it.first, it.second, Modifier.fillMaxWidth()) }
        short.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { FieldView(it.first, it.second, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CoursesTab(p: UserProfileData?, loading: Boolean) {
    val list = p?.enrolledcourses ?: emptyList()
    if (list.isEmpty()) { if (!loading) T("No courses to show.", Theme.muted); return }
    Column(Modifier.fillMaxWidth().glowCard()) {
        list.forEach { c ->
            Column(Modifier.fillMaxWidth().bottomLine().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T(c.fullname ?: c.shortname ?: "Course", Theme.txt)
                if (c.shortname != null && c.shortname != c.fullname) T(c.shortname, Theme.muted, 12)
            }
        }
    }
}

@Composable
private fun MoreTab(p: UserProfileData?, badges: List<UPBadge>, loading: Boolean, dateText: (Long?) -> String) {
    val rows = mutableListOf<Pair<String, String>>()
    if (p != null) {
        val roles = (p.roles ?: emptyList()).mapNotNull { r ->
            (if (!r.name.isNullOrEmpty()) r.name else r.shortname)?.split(" ")?.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        }
        if (roles.isNotEmpty()) rows.add("Roles" to roles.joinToString(", "))
        val groups = (p.groups ?: emptyList()).mapNotNull { clean(it.name) }
        if (groups.isNotEmpty()) rows.add("Groups" to groups.joinToString(", "))
        rows.add("First access to site" to dateText(p.firstaccess))
        rows.add("Last access to site" to dateText(p.lastaccess))
        for (cf in p.customfields ?: emptyList()) {
            val n = clean(cf.name); val v = clean(cf.value?.plainText)
            if (n != null && v != null) rows.add(n to v)
        }
    }
    val b = badges.mapNotNull { clean(it.name) }
    if (b.isNotEmpty()) rows.add("Badges" to b.joinToString(", "))
    if (rows.isEmpty()) { if (!loading) T("Nothing to show here.", Theme.muted); return }
    Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        rows.forEach { FieldView(it.first, it.second, Modifier.fillMaxWidth()) }
    }
}

// MARK: - Profile photos

/** Candidate URLs for a profile picture, best first. Moodle serves each picture in sizes:
 *  f1 = 100px, f2 = 35px, f3 = original. Each address is tried with the web-service token and without it. */
object PhotoURL {
    fun candidates(strings: List<String?>, size: String): List<String> {
        val out = LinkedHashSet<String>()
        for (s in strings) {
            if (s.isNullOrEmpty()) continue
            val resized = s.replace(Regex("/f[123](?=\\?|$)"), "/$size")
            for (v in if (resized == s) listOf(s) else listOf(resized, s)) {
                out.add(MoodleAPI.fileURL(v))
                if (v.startsWith("http")) out.add(v)
            }
        }
        return out.toList()
    }
}

private object PhotoCache { val store = LruCache<String, Bitmap>(40) }

/** Loads the first candidate URL that really returns an image; a small one is kept only as a fallback. */
@Composable
fun RemoteImage(
    candidates: List<String>, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop,
    minPixels: Int = 0, placeholder: @Composable (failed: Boolean) -> Unit = {}
) {
    var bmp by remember(candidates) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(candidates) { mutableStateOf(false) }
    LaunchedEffect(candidates) {
        bmp = null; failed = false
        var best: Bitmap? = null
        for (u in candidates) {
            var img = PhotoCache.store.get(u)
            if (img == null) {
                try {
                    val r = MoodleAPI.http(Request.Builder().url(u).build())
                    if (r.code != 200) continue
                    img = BitmapFactory.decodeByteArray(r.bytes, 0, r.bytes.size)
                    if (img != null) PhotoCache.store.put(u, img)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { /* try the next one */ }
            }
            if (img == null) continue
            if (img.width >= minPixels) { bmp = img; return@LaunchedEffect }
            if (best == null || img.width > best.width) best = img
        }
        if (best != null) bmp = best else failed = true
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = contentScale)
    else Box(modifier, Alignment.Center) { placeholder(failed) }
}

/** Round avatar used in the profile header (falls back to initials). */
@Composable
fun ProfilePhoto(name: String, urls: List<String?>, size: Dp = 84.dp) {
    val initials = name.split(" ").filter { it.isNotEmpty() }.take(2).map { it.first() }.joinToString("").uppercase()
    val px = with(LocalDensity.current) { size.roundToPx() }
    Box(Modifier.size(size).clip(CircleShape).background(Theme.surface2).border(1.dp, Theme.line, CircleShape), Alignment.Center) {
        T(initials, Theme.accent, (size.value * 0.36f).toInt(), FontWeight.SemiBold)
        // f3 (large) first so it stays sharp; f1 / the list thumbnail are fallbacks
        RemoteImage(PhotoURL.candidates(urls, "f3") + PhotoURL.candidates(urls, "f1"), Modifier.fillMaxSize(), minPixels = px)
    }
}

/** Full-size photo (tap the avatar). Pinch to zoom, double-tap to zoom in / out. */
@Composable
fun PhotoViewerScreen(name: String, url1: String?, url2: String?, onBack: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offX by remember { mutableFloatStateOf(0f) }
    var offY by remember { mutableFloatStateOf(0f) }
    DetailScaffold(name, onBack) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(Color.Black).clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    if (scale > 1f) { offX += pan.x; offY += pan.y } else { offX = 0f; offY = 0f }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; offX = 0f; offY = 0f } else scale = 2.5f })
            },
            contentAlignment = Alignment.Center
        ) {
            RemoteImage(PhotoURL.candidates(listOf(url1, url2), "f3"),
                Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offX, translationY = offY),
                contentScale = ContentScale.Fit) { failed ->
                if (failed) T("No photo available", Theme.muted) else Spinner()
            }
        }
    }
}
