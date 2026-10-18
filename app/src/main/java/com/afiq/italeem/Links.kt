package com.afiq.italeem

import android.net.Uri
import kotlinx.serialization.Serializable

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
    private val modViews = Regex(""".*/mod/(assign|quiz|forum|folder)/view\.php$""")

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
            else -> null
        }
    }
}
