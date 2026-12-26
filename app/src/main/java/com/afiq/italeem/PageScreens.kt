@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.afiq.italeem

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

// Pages (and so most announcements) are shown with the app's own screens, the same as the iOS app,
// instead of the website in a web view.

@Serializable private data class PagesResp(val pages: List<PageInfo> = emptyList())
@Serializable private data class PageInfo(val coursemodule: Int? = null, val content: String? = null)

private sealed interface PageBlock {
    class Txt(val text: AnnotatedString) : PageBlock
    class Img(val url: String) : PageBlock
}

private val tokenRe = Regex("<[^>]+>|[^<]+")
private val wsRe = Regex("\\s+")

private fun attr(tag: String, name: String): String? =
    Regex("$name\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

/** Turns Moodle HTML into styled text (bold, italics, bullets, tappable links) and images. */
private fun parsePage(html: String, accent: Color, onLink: (String) -> Unit): List<PageBlock> {
    val blocks = mutableListOf<PageBlock>()
    var b = AnnotatedString.Builder()
    var bold = 0
    var italic = 0
    var link: String? = null
    var newlines = 2            // pretend we start after a blank line so nothing leads with spaces
    var pendingSpace = false
    var skip = 0                // inside <script> / <style>

    fun flush() {
        val a = b.toAnnotatedString()
        var end = a.length
        while (end > 0 && (a.text[end - 1] == '\n' || a.text[end - 1] == ' ')) end--
        if (end > 0) blocks.add(PageBlock.Txt(a.subSequence(0, end)))
        b = AnnotatedString.Builder()
        newlines = 2
        pendingSpace = false
    }
    // site files need the user's token; other addresses are used as they are (the token must not leave the site)
    fun resolve(raw: String?): String? {
        val r = raw?.decodedEntities?.trim() ?: return null
        if (r.isEmpty()) return null
        return if (r.contains("pluginfile.php")) MoodleAPI.fileURL(r) else r
    }
    fun newline(n: Int) {
        if (newlines >= n) return
        b.append("\n".repeat(n - newlines))
        newlines = n
        pendingSpace = false
    }
    fun add(s: String) {
        val style = SpanStyle(
            fontWeight = if (bold > 0) FontWeight.SemiBold else null,
            fontStyle = if (italic > 0) FontStyle.Italic else null
        )
        val l = link
        if (l != null) {
            val linkStyle = style.merge(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
            b.pushLink(LinkAnnotation.Clickable(l, TextLinkStyles(linkStyle)) { onLink(l) })
            b.append(s)
            b.pop()
        } else {
            b.pushStyle(style)
            b.append(s)
            b.pop()
        }
        newlines = 0
    }

    for (m in tokenRe.findAll(html)) {
        val tok = m.value
        if (tok.startsWith("<")) {
            val t = tok.lowercase()
            val closing = t.startsWith("</")
            val name = t.dropWhile { it == '<' || it == '/' }.takeWhile { it.isLetterOrDigit() }
            if (name == "script" || name == "style") { skip = if (closing) maxOf(skip - 1, 0) else skip + 1; continue }
            if (skip > 0) continue
            when (name) {
                "br" -> newline(1)
                "p", "div", "ul", "ol", "blockquote", "table" -> if (closing) newline(2) else newline(1)
                "li" -> if (closing) newline(1) else { newline(1); add("\u2022  ") }
                "h1", "h2", "h3", "h4", "h5", "h6" ->
                    if (closing) { bold = maxOf(bold - 1, 0); newline(2) } else { newline(2); bold++ }
                "strong", "b" -> bold = if (closing) maxOf(bold - 1, 0) else bold + 1
                "em", "i" -> italic = if (closing) maxOf(italic - 1, 0) else italic + 1
                "a" -> link = if (closing) null else resolve(attr(tok, "href"))
                "img" -> resolve(attr(tok, "src"))?.let { flush(); blocks.add(PageBlock.Img(it)) }
                "iframe" -> if (!closing) resolve(attr(tok, "src"))?.let { u ->
                    val saved = link
                    newline(1); link = u; add("\u25B6  Open embedded content"); link = saved; newline(1)
                }
                "tr" -> if (closing) newline(1)
                "td", "th" -> if (closing) pendingSpace = true
            }
        } else {
            if (skip > 0) continue
            // HTML collapses whitespace; keep a single space between words
            var s = tok.decodedEntities.replace(wsRe, " ")
            if (newlines > 0) s = s.dropWhile { it == ' ' }
            if (s.isEmpty()) continue
            if (pendingSpace && newlines == 0) s = " $s"
            pendingSpace = false
            add(s)
        }
    }
    flush()
    return blocks
}

@Composable
fun PageScreen(courseId: Int, cmid: Int, name: String, onBack: () -> Unit, go: Go) {
    val ctx = LocalContext.current
    val accent = Theme.accent
    var blocks by remember { mutableStateOf<List<PageBlock>?>(null) }
    var html by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<ModContent>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    // links to files on the site open in the app's file screen; other links go to the browser
    val onLink: (String) -> Unit = { u ->
        if (u.contains("pluginfile.php")) {
            val n = Uri.parse(u).lastPathSegment?.let { Uri.decode(it) } ?: "File"
            go(FileRoute(u, n))
        } else {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { }
        }
    }

    SavedFirstEffect(cmid) {
        try {
            val r: PagesResp = MoodleAPI.call("mod_page_get_pages_by_courses", mapOf("courseids" to listOf(courseId)))
            r.pages.firstOrNull { it.coursemodule == cmid }?.content?.let {
                html = it
                blocks = parsePage(it, accent, onLink)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { }
        try {
            val secs: List<CourseSection> = MoodleAPI.call(
                "core_course_get_contents",
                mapOf("courseid" to courseId, "options" to listOf(mapOf("name" to "cmid", "value" to cmid)))
            )
            files = secs.flatMap { it.modules }.firstOrNull { it.id == cmid }?.contents ?: emptyList()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { }
        loading = false
    }

    // Files attached to the page that aren't already shown or linked inside the text
    val attachments = files.filter { c ->
        val n = c.filename
        n != null && c.fileurl != null && !n.equals("index.html", ignoreCase = true) &&
            !html.contains(n) && !html.contains(n.replace(" ", "%20"))
    }

    DetailScaffold(name, onBack) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().glowCard(12.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                T(name, Theme.txt, 15, FontWeight.SemiBold)
                Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.line))
                val bl = blocks
                when {
                    bl != null -> bl.forEach { blk ->
                        when (blk) {
                            is PageBlock.Txt -> T("", Theme.txt, 15, rich = blk.text, modifier = Modifier.fillMaxWidth())
                            is PageBlock.Img -> AsyncImage(
                                blk.url, null,
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onLink(blk.url) },
                                contentScale = ContentScale.FillWidth
                            )
                        }
                    }
                    loading -> Spinner()
                    else -> T("Couldn't load this page.", Theme.muted, 13)
                }
            }

            if (attachments.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().glowCard(12.dp)) {
                    T("Attachments", Theme.muted, 12, FontWeight.Medium, Modifier.padding(14.dp))
                    attachments.forEachIndexed { idx, c ->
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            Row(
                                Modifier.fillMaxWidth().combinedClickable(
                                    onLongClick = { menu = true },
                                    onClick = { go(FileRoute(MoodleAPI.fileURL(c.fileurl!!), c.filename ?: "File")) }
                                ).then(if (idx < attachments.lastIndex) Modifier.bottomLine() else Modifier).padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Filled.AttachFile, null, tint = Theme.accent)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    T(c.filename ?: "File", Theme.txt)
                                    c.filesize?.takeIf { it > 0 }?.let { T(formatSize(it), Theme.muted, 12) }
                                }
                                FileStateIcon(c)
                                Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted, modifier = Modifier.size(16.dp))
                            }
                            FileDownloadMenu(c, menu) { menu = false }
                        }
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format("%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> String.format("%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
