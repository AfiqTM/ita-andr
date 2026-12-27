package com.afiq.italeem

// MARK: - Simplified Alert Copy (exact 1:1 port of iOS AlertCopy.swift)

data class AlertCopyData(
    val title: String,
    val message: String,
    val isFormatted: Boolean = true
)

object AlertCopy {
    private val coursePrefix = Regex("""^([A-Z]{2,6}\s*\d{3,4})(?:[_\s]+\d{1,3})?[_\s]+SEM\s*\d+\s*:""")
    private val postedInCourse = Regex("""(?i)(\bposted in\s+)[A-Z]{2,6}\s*\d{3,4}(?:[_\s]+\d{1,3})?[_\s]+SEM\s*\d+\s*:\s*""")
    private val announcementRe = Regex("""(?i)\bposted in\s+(?:Announcements|News forum)\s*:""")
    private val postedInSplit = Regex("""(?i)\s+posted in\s+""")
    private val trailingId = Regex("""\s+\d+\s*$""")

    fun format(n: Notif): AlertCopyData {
        val subject = (n.subject ?: "").plainText.trim()
        val original = (n.smallmessage ?: n.text ?: n.fullmessage ?: "").trim()
        val lower = subject.lowercase()

        return when {
            lower.startsWith("assignment submission confirmation") -> {
                val rest = subject.drop("Assignment submission confirmation".length)
                AlertCopyData(
                    title = "Submission confirmation$rest",
                    message = "You recently submitted a work"
                )
            }
            lower.startsWith("new sign in to your ") || lower.startsWith("new sign-in to your ") -> {
                AlertCopyData(
                    title = "New sign in to your iTa\u2019leem account",
                    message = "Your account was just signed in to from a new device."
                )
            }
            lower.startsWith("you have upcoming activities due") || lower.startsWith("you have an upcoming activity due") -> {
                val lines = parseUpcomingLines(n)
                val title = if (lines.size == 1) "You have an upcoming activity due" else "You have upcoming activities due"
                val msg = if (lines.isNotEmpty()) lines.joinToString("\n") else original.plainText
                AlertCopyData(title = title, message = msg)
            }
            n.component == "mod_forum" || coursePrefix.containsMatchIn(subject) -> {
                val headline = coursePrefix.replace(subject) { "${it.groupValues[1]}:" }
                val detail = postedInCourse.replace(original) { it.groupValues[1] }
                val isAnnouncement = announcementRe.containsMatchIn(detail.plainText)
                val title = when {
                    headline.isEmpty() -> "Alert"
                    isAnnouncement -> "New Announcement $headline"
                    else -> headline
                }
                AlertCopyData(title = title, message = cleanAuthor(detail))
            }
            else -> {
                AlertCopyData(
                    title = subject.ifEmpty { "Alert" },
                    message = original,
                    isFormatted = false
                )
            }
        }
    }

    private fun cleanAuthor(message: String): String {
        val m = postedInSplit.find(message) ?: return message
        val authorRaw = message.substring(0, m.range.first).plainText
        val author = trailingId.replace(authorRaw, "").trim()
        if (author.isEmpty()) return message
        val displayName = if (author == author.uppercase()) {
            author.split(Regex("\\s+")).joinToString(" ") { w ->
                w.lowercase().replaceFirstChar { it.uppercase() }
            }
        } else author
        return displayName + message.substring(m.range.first)
    }

    private fun parseUpcomingLines(n: Notif): List<String> {
        for (src in listOf(n.fullmessagehtml, n.fullmessage, n.smallmessage)) {
            if (src.isNullOrBlank()) continue
            val isHtml = Regex("""<[a-z][^>]*>""", RegexOption.IGNORE_CASE).containsMatchIn(src)
            val normalized = if (isHtml) {
                src.replace(Regex("""(?is)<(?:head|style)\b[^>]*>.*?</(?:head|style)\s*>"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .replace(Regex("""(?i)<br\s*/?>|</(?:tr|p|div|li|h[1-6])\s*>"""), "\n")
            } else src
            val names = mutableListOf<String>()
            val courses = mutableListOf<String?>()
            for (row in normalized.lines()) {
                val text = row.plainText.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
                if (text.lowercase().endsWith(" is due")) {
                    val name = text.dropLast(" is due".length).trim()
                    if (name.isNotEmpty()) {
                        names.add(name)
                        courses.add(null)
                    }
                } else if (names.isNotEmpty() && text.lowercase().startsWith("course:")) {
                    val course = text.drop("course:".length).trim()
                    if (course.isNotEmpty()) {
                        courses[courses.lastIndex] = cleanSubject(course.replace("_", " "))
                    }
                }
            }
            if (names.isNotEmpty()) {
                return names.indices.map { i ->
                    val subj = courses[i]
                    if (!subj.isNullOrEmpty()) "$subj - ${names[i]} is due" else "${names[i]} is due"
                }
            }
        }
        return emptyList()
    }
}
