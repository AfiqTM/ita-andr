package com.afiq.italeem

// MARK: - Hybrid Alert Deduplication & Thread Stacking (matches iOS AlertsFilter.swift)

data class AlertGroup(
    val id: String,
    val primary: Notif,
    val extras: List<Notif>
) {
    val totalCount: Int get() = 1 + extras.size
    val allItems: List<Notif> get() = listOf(primary) + extras
}

object AlertsFilter {
    private val courseIdRe = Regex(""""courseid"\s*:\s*"?(\d+)"?""", RegexOption.IGNORE_CASE)
    private val codeRe = Regex("""\b([A-Z]{3,5})\s*(\d{4})\b""")
    private val nonAlnumRe = Regex("[^a-z0-9]")

    private fun norm(raw: String?): String =
        (raw ?: "").plainText.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private class NotifIndex(val courseId: Int?, val hay: String, val hayCompact: String)
    private class CourseIndex(
        val id: Int,
        val subjectName: String,
        val subjLower: String,
        val codeLower: String,
        val codeCompact: String,
        val shortLower: String
    )

    private val notifCache = HashMap<Int, NotifIndex>()
    private val courseCache = HashMap<Int, CourseIndex>()

    private fun indexOf(n: Notif): NotifIndex {
        notifCache[n.id]?.let { return it }
        if (notifCache.size > 500) notifCache.clear()
        val cid = n.customdata?.toString()?.let { s -> courseIdRe.find(s)?.groupValues?.getOrNull(1)?.toIntOrNull() }
        val bodyText = if (!n.fullmessage.isNullOrBlank()) n.fullmessage else n.fullmessagehtml?.plainText
        val hay = listOfNotNull(n.subject, n.smallmessage, bodyText, n.text)
            .joinToString(" ")
            .replace('_', ' ')
            .lowercase()
        val idx = NotifIndex(cid, hay, hay.replace(nonAlnumRe, ""))
        notifCache[n.id] = idx
        return idx
    }

    private fun indexOf(c: Course): CourseIndex {
        courseCache[c.id]?.let { return it }
        if (courseCache.size > 300) courseCache.clear()
        val sn = c.subjectName
        val code = c.courseCode().lowercase().trim()
        val idx = CourseIndex(
            id = c.id,
            subjectName = sn,
            subjLower = sn.lowercase().trim(),
            codeLower = code,
            codeCompact = code.replace(nonAlnumRe, ""),
            shortLower = (c.shortname ?: "").replace('_', ' ').lowercase().trim()
        )
        courseCache[c.id] = idx
        return idx
    }

    private fun matchesIndexed(ni: NotifIndex, ci: CourseIndex): Boolean {
        if (ni.courseId == ci.id) return true
        if (ci.subjLower.length >= 3 && ni.hay.contains(ci.subjLower)) return true
        if (ci.codeLower.length >= 4 && ni.hay.contains(ci.codeLower)) return true
        if (ci.codeCompact.length >= 6 && ni.hayCompact.contains(ci.codeCompact)) return true
        if (ci.shortLower.length >= 4 && ni.hay.contains(ci.shortLower)) return true
        return false
    }

    /** Matches a notification against a Course by courseid, subjectName, courseCode (spaced/compact), or shortname. */
    fun matchesCourse(n: Notif, c: Course): Boolean = matchesIndexed(indexOf(n), indexOf(c))

    /** Matches a notification against a subject label (either a Course.subjectName, a Timetable title, or a fallback code like "BICS 2303"). */
    fun matchesSubject(n: Notif, label: String, courses: List<Course>): Boolean {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return false
        val ni = indexOf(n)
        if (courses.any { val ci = indexOf(it); ci.subjectName.equals(trimmed, ignoreCase = true) && matchesIndexed(ni, ci) }) return true
        val lower = trimmed.lowercase()
        if (ni.hay.contains(lower)) return true
        val compact = lower.replace(nonAlnumRe, "")
        if (compact.length >= 6 && ni.hayCompact.contains(compact)) return true
        val ttMatches = IMaluumStore.defaultSchedule?.timetable?.classes.orEmpty()
            .filter { formatSubjectTitle(it.title).equals(trimmed, ignoreCase = true) }
        for (tt in ttMatches) {
            val code = tt.code.lowercase().trim()
            if (code.length >= 4 && ni.hay.contains(code)) return true
            val codeCompact = code.replace(nonAlnumRe, "")
            if (codeCompact.length >= 6 && ni.hayCompact.contains(codeCompact)) return true
        }
        return false
    }

    /** Returns sorted subject names that appear in [items], resolving unmatched course codes via Timetable when possible. */
    fun availableSubjects(items: List<Notif>, courses: List<Course>): List<String> {
        val seen = linkedMapOf<String, String>()
        val courseIdx = courses.map { indexOf(it) }
        val ttClasses = IMaluumStore.defaultSchedule?.timetable?.classes.orEmpty()
        for (n in items) {
            val ni = indexOf(n)
            var matchedAny = false
            for (ci in courseIdx) {
                if (matchesIndexed(ni, ci)) {
                    matchedAny = true
                    val key = ci.subjectName.lowercase()
                    if (key !in seen) seen[key] = ci.subjectName
                }
            }
            if (matchedAny) continue
            val raw = listOfNotNull(n.subject, n.smallmessage, n.fullmessage).joinToString(" ")
            for (m in codeRe.findAll(raw)) {
                val codeLabel = "${m.groupValues[1]} ${m.groupValues[2]}"
                val codeCompact = codeLabel.lowercase().replace(nonAlnumRe, "")
                val resolvedTitle = ttClasses.firstOrNull {
                    it.code.lowercase().replace(nonAlnumRe, "") == codeCompact && it.title.isNotBlank()
                }?.let { formatSubjectTitle(it.title) }
                val label = resolvedTitle ?: codeLabel
                val key = label.lowercase()
                if (key !in seen) seen[key] = label
            }
        }
        return seen.values
            .sortedBy { it.lowercase() }
            .ifEmpty { courseIdx.map { it.subjectName }.distinct().sortedBy { it.lowercase() } }
    }

    private fun dedupeKey(n: Notif): String {
        val subj = norm(n.subject)
        val body = norm(n.smallmessage ?: n.text ?: n.fullmessage).take(100)
        return "dup|$subj|$body"
    }

    private fun threadKey(n: Notif): String {
        val url = (n.contexturl ?: "").trim().substringBefore("#")
        if (url.isNotEmpty() && (url.contains("d=") || url.contains("id="))) {
            return "url|$url"
        }
        val subj = norm(n.subject)
            .replace(Regex("""^(re|fwd|reminder|updated?)\s*[:\-]\s*"""), "")
            .trim()
        return "subj|$subj"
    }

    /** Groups duplicate alerts and/or same-thread alerts, keeping the newest notification on top. */
    fun group(items: List<Notif>, dedupe: Boolean, stack: Boolean): List<AlertGroup> {
        val sorted = items.sortedByDescending { it.timecreated ?: 0L }
        if (!dedupe && !stack) {
            return sorted.map { AlertGroup(it.id.toString(), it, emptyList()) }
        }
        val buckets = linkedMapOf<String, MutableList<Notif>>()
        for (n in sorted) {
            val key = when {
                stack -> threadKey(n)
                dedupe -> dedupeKey(n)
                else -> n.id.toString()
            }
            buckets.getOrPut(key) { mutableListOf() }.add(n)
        }
        return buckets.entries.map { (k, list) ->
            AlertGroup(id = "$k-${list.first().id}", primary = list.first(), extras = list.drop(1))
        }
    }
}
