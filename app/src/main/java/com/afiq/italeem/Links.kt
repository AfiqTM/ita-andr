package com.afiq.italeem

import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable private data class CmResp(val cm: CmInfo? = null)
@Serializable private data class CmInfo(
    val id: Int = 0, val course: Int = 0, val instance: Int = 0, val modname: String? = null, val name: String? = null
)

/**
 * Turns a Moodle link (an alert's address, or a link typed into an announcement) into a screen of the app itself:
 * discussions, courses, assignments, quizzes, forums, folders, profiles and chats open natively; any other page
 * of the site opens in the app's themed web screen. Nothing leaves the app except mailto:/tel: style links.
 */
object LinkRouter {
    private val modViews = Regex(""".*/mod/(assign|quiz|forum|folder|page|choicegroup|groupselect)/view\.php$""")

    /** A route for [go], or null when the link should be handed to Android (mailto:, tel:, ...). */
    suspend fun route(url: String, title: String): Any? {
        val full = if (url.startsWith("/")) Site.URL + url else url.trim()
        val u = Uri.parse(if (full.startsWith("www.", true)) "https://$full" else full)
        val scheme = u.scheme?.lowercase()
        if (scheme != null && scheme != "http" && scheme != "https") return null
        val page = if (full.startsWith("www.", true)) "https://$full" else full

        // other websites: show them inside the app too (no login hand-over, see WebActivityScreen)
        if (!u.host.equals(Site.HOST, ignoreCase = true)) return WebRoute(page, title.ifEmpty { u.host ?: "Link" })

        val path = (u.path ?: "").trimEnd('/')
        fun q(k: String) = u.getQueryParameter(k)?.toIntOrNull()
        val name = title.ifEmpty { "Link" }

        val native: Any? = when {
            path.endsWith("/mod/forum/discuss.php") -> q("d")?.let { PostsRoute(it, title.ifEmpty { "Discussion" }) }
            path.endsWith("/mod/forum/view.php") && q("f") != null -> q("f")?.let { ForumRoute(it, name) }
            path.endsWith("/course/view.php") -> q("id")?.let { CourseRoute(it, name) }
            path.endsWith("/user/view.php") || path.endsWith("/user/profile.php") ->
                q("id")?.let { UserProfileRoute(it, q("course") ?: 0, name) }
            path.endsWith("/message/index.php") -> q("id")?.let { ChatOpenRoute(it, name) }
            modViews.matches(path) -> q("id")?.let { cmid -> moduleRoute(cmid, path, name, page) }
            else -> null
        }
        return native ?: WebRoute(page, name)
    }

    /** /mod/<x>/view.php?id=<cmid>: ask Moodle which course / instance the module belongs to */
    private suspend fun moduleRoute(cmid: Int, path: String, title: String, url: String): Any? {
        val cm = tryOrNull { MoodleAPI.call<CmResp>("core_course_get_course_module", mapOf("cmid" to cmid)) }?.cm ?: return null
        val n = cm.name?.takeIf { it.isNotEmpty() }?.decodedEntities ?: title
        return when {
            path.contains("/mod/assign/") -> AssignmentRoute(cm.course, cmid, n, url)
            path.contains("/mod/quiz/") -> QuizRoute(cm.course, cmid, n, url)
            path.contains("/mod/forum/") -> ForumRoute(cm.instance, n)
            path.contains("/mod/folder/") -> FolderRoute(cm.course, cmid, n)
            path.contains("/mod/choicegroup/") || path.contains("/mod/groupselect/") -> GroupRoute(cm.course, cmid, n)   // Group Selection: in-app, like the Groups tab
            path.contains("/mod/page/") -> PageRoute(cm.course, cmid, n)     // pages / announcements posted as a Page
            else -> null
        }
    }
}

/**
 * Where an alert goes when tapped. Announcements and forum posts ALWAYS open inside the app:
 *  1. the discussion id is read from every place Moodle puts it (the link, or the alert's own data) -> native posts screen;
 *  2. otherwise the link is routed as usual (course, assignment, quiz, forum, ...);
 *  3. a forum / announcement alert that would still end up on the website shows the alert's own text in the app,
 *     with an "Open on the website" button.
 * Before, only the link was checked, so any announcement whose link was not a plain discussion link fell through to the
 * website: that is why it opened in the app sometimes and on the web other times.
 */
object AlertRouter {
    private val discussionParam = Regex("""[?&]d=(\d+)""")
    // a discussion link anywhere in the alert's text (plain or HTML-escaped as &amp;d=...)
    private val discussionInText = Regex("""discuss\.php\?[^\s"'<>]*?\bd=(\d+)""")
    // a single post: #p123, ?p=123 or &parent=123
    private val postRef = Regex("""(?:[?&;]p|[?&;]parent)=(\d+)|#p(\d+)""")
    private val onlyLinks = Regex("""^(?:(?:https?://|www\.)\S+\s*)+$""", RegexOption.IGNORE_CASE)

    private fun texts(n: Notif) = listOfNotNull(n.contexturl, n.fullmessagehtml, n.fullmessage, n.smallmessage, n.text)

    private fun discussionId(n: Notif): Int? {
        val url = n.contexturl.orEmpty()
        if (url.contains("/mod/forum/discuss.php")) discussionParam.find(url)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        val cd = n.customdata
        val obj: JsonObject? = when (cd) {
            is JsonObject -> cd
            is JsonPrimitive -> if (cd.isString) try { AppJson.parseToJsonElement(cd.content) as? JsonObject } catch (e: Exception) { null } else null
            else -> null
        }
        if (obj != null) for (k in listOf("discussionid", "discussion", "discussion_id", "d")) {
            (obj[k] as? JsonPrimitive)?.content?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        // the link may only be inside the message text
        for (t in texts(n)) discussionInText.find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return null
    }

    /** The post an alert points at, when the alert only names a post and not its discussion. */
    private suspend fun discussionOfPost(n: Notif): Int? {
        var pid: Int? = null
        for (t in texts(n)) {
            val m = postRef.find(t) ?: continue
            pid = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
            if (pid != null) break
        }
        val id = pid ?: return null
        val raw = tryOrNull { MoodleAPI.raw("mod_forum_get_discussion_post", mapOf("postid" to id)) } ?: return null
        val post = (tryOrNull { AppJson.parseToJsonElement(raw) as? JsonObject })?.get("post") as? JsonObject ?: return null
        return (post["discussionid"] as? JsonPrimitive)?.content?.toIntOrNull()
    }

    private fun looksLikeAnnouncement(n: Notif): Boolean {
        val t = ((n.subject ?: "") + " " + (n.smallmessage ?: "") + " " + (n.eventtype ?: "")).lowercase()
        return n.component?.startsWith("mod_forum") == true || (n.contexturl ?: "").contains("/mod/forum/") ||
            t.contains("announcement") || t.contains("new post in forum")
    }

    /** The text of an alert that is real wording, not just a web address (Moodle often sends only "go to <link>"). */
    fun readableText(vararg candidates: String?): String =
        candidates.firstOrNull { c -> val p = c?.plainText.orEmpty(); p.isNotEmpty() && !onlyLinks.matches(p.trim()) }.orEmpty()

    /** null = nothing to open (no link and no text) */
    suspend fun route(n: Notif): Any? {
        val title = (n.subject ?: "Notification").plainText.ifEmpty { "Notification" }
        val url = n.contexturl.orEmpty().trim()
        // the real announcement: its discussion, read through the API and shown natively
        discussionId(n)?.let { return PostsRoute(it, title) }
        if (looksLikeAnnouncement(n)) discussionOfPost(n)?.let { return PostsRoute(it, title) }

        val routed: Any? = if (url.isNotEmpty()) LinkRouter.route(url, title) else null
        val announcement = looksLikeAnnouncement(n)
        if (routed != null && !(routed is WebRoute && announcement)) return routed

        val body = readableText(n.fullmessagehtml, n.fullmessage, n.text, n.smallmessage).take(8000)
        if (announcement && (body.isNotEmpty() || url.isNotEmpty())) return AlertRoute(title, body, n.timecreated ?: 0L, url)
        return routed ?: if (url.isNotEmpty()) WebRoute(url, title) else null
    }
}