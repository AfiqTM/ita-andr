package com.afiq.italeem

import kotlinx.serialization.Serializable
import kotlin.math.abs

// MARK: - Study plan tracker: model + PDF reader (port of StudyPlan.swift)
//
// The student uploads the faculty's study-plan PDF (the "General programme structure" page with the credit-hour table,
// the course lists per category, and the "Proposed study plan" semester by semester). The reader works on the text of
// the PDF in the order the PDF stores it (Word writes a table row by row, so a row reads "[code] name credit [prerequisite]")
// and checks what it read against the totals the PDF prints itself: every semester prints its "Total Credits", the front
// page prints the credit-hour table and the last page the graduating total. Anything that does not add up is shown to
// the student as a warning instead of silently wrong numbers.
// (The iOS app has two more readers, one using character positions and one using Vision text recognition; Android
// uses the stored-order reader, which is what iOS tries first.)

@Serializable data class PlanCourse(
    val code: String, val name: String, val credits: Double, val prereq: String, val category: String,
    val audience: String,        // "all", "local" (Malaysian only) or "international" (international only)
    val year: Int, val sem: Int
) { val id: String get() = "$year-$sem-$code-$name" }

@Serializable data class PlanSemester(
    val year: Int, val sem: Int,
    val recommended: Double? = null,        // "Total Credits" printed for Malaysian students
    val recommendedIntl: Double? = null,    // ... for international students (the same number when the PDF prints just one)
    val courses: List<PlanCourse>
) {
    val id: String get() = "$year-$sem"
    val title: String get() = "Year $year, Semester $sem"
}

@Serializable data class PlanRequirement(val category: String, val hours: Double)

/** One course from the "List of field electives" page (grouped by concentration area) */
@Serializable data class FieldElective(
    val code: String, val name: String, val area: String, val core: Boolean,
    val prereq: String,          // "" when none
    val credits: Double
)

@Serializable data class StudyPlan(
    val title: String, val totalRequired: Double, val requirements: List<PlanRequirement>, val semesters: List<PlanSemester>,
    val warnings: List<String>? = null,         // what did not add up when the PDF was read (null when everything matched)
    val electives: List<FieldElective>? = null  // the field-elective list, when the PDF has one
)

enum class StudentType(val label: String) {
    LOCAL("Malaysian"), INTERNATIONAL("International");
    /** subjects marked "(International Only)" / "(Malaysian Only)" in the plan */
    fun includes(audience: String) = audience == "all" || (audience == "local" && this == LOCAL) || (audience == "international" && this == INTERNATIONAL)
}

object StudyPlanReader {
    private class RawRow(val code: String, val name: String, val credit: Double, val pre: String)
    private class PrintedTotal(val label: String, val value: Double)
    private class Parsed {
        var reqs = mutableListOf<PlanRequirement>()
        var total: Double? = null
        var title = ""
        var gradLocal: Double? = null
    }
    private class SemAcc(val year: Int, val sem: Int, var courses: MutableList<PlanCourse>, var expLocal: Double?, var expIntl: Double?, var nTotals: Int)
    private class PlanBlock(val year: Int, val sem: Int, val rows: List<RawRow>, val totals: List<PrintedTotal>)
    private class Candidate(val plan: StudyPlan, val hard: List<String>, var soft: List<String>)

    // ---- small text helpers ----
    private fun has(pattern: String, s: String) = Regex(pattern).containsMatchIn(s)
    private fun sub(s: String, pattern: String, with: String) = Regex(pattern).replace(s, with)
    private fun groups(pattern: String, s: String): List<List<String>> = Regex(pattern).findAll(s).map { it.groupValues }.toList()
    private fun toCredit(s: String) = s.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    private fun num(v: Double) = if (v == Math.rint(v)) v.toInt().toString() else "%.1f".format(v)
    private fun String.capitalizedWords() = split(" ").joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }

    private fun cleanName(n: String): String {
        var s = sub(n, "\\s+", " ").trim().replace("*", "")
        if (s.count { it == '(' } > s.count { it == ')' }) s += ")"
        return s.trim()
    }

    /** "LMBD1132" -> "LMBD 1132"; "CCSS 1020, CCSS 2010, CCSS 3010" -> "CCSS 1020/2010/3010" */
    private fun normCode(c: String): String {
        var s = sub(c, "\\s+", " ").trim()
        s = sub(s, "^([A-Z]{2,5})(\\d{4})", "$1 $2")
        val codes = groups("([A-Z]{2,5})\\s?(\\d{4}[A-Z]?)", s)
        if (codes.size > 1 && codes.map { it[1] }.toSet().size == 1) return codes[0][1] + " " + codes.joinToString("/") { it[2] }
        while (s.endsWith(",")) s = s.dropLast(1)
        return s
    }

    private fun localSum(cs: List<PlanCourse>) = cs.filter { it.audience != "international" }.sumOf { it.credits }
    private fun intlSum(cs: List<PlanCourse>) = cs.filter { it.audience != "local" }.sumOf { it.credits }

    // ---- stored-order reader: [code] name credit [prerequisite], the next row starts with a course code ----
    private const val codeP = "[A-Z]{2,5} \\d{4}[A-Z]?"
    private const val codesP = "$codeP(?:,\\s*$codeP)*"
    private const val startP = "(?:$codesP|[A-Z]{2,5}/[A-Z]{2,5} XXXX)"
    private const val preP = "(?:-|Course Specific|Finish Courses|>=\\s*\\d+ Credits|\\d(?:st|nd|rd|th) Year|$codesP)"
    private val rowRx = Regex("(?:($codesP|[A-Z]{2,5}/[A-Z]{2,5} XXXX)\\s+)?(.+?)\\s+(\\d{1,2}(?:\\.\\d)?)(?:\\s+($preP))?(?:\\s+-)*(?=\\s+(?:$startP|Free Elective|Field Elective)|\\s*$)")
    private val totRx = Regex("Total Credits \\((Local Students|International Students|Local/International)\\)\\s*(\\d{1,3}(?:\\.\\d)?)")
    private val semRx = Regex("(?:-\\s+)?YEAR\\s*(\\d)\\s*SEMESTER\\s*(\\d)")
    private val streamCats = listOf("UNIVERSITY REQUIRED COURSES" to "University Required", "CORE COMPUTING COURSES" to "Core Computing",
        "DISCIPLINE COURSE" to "Discipline Core", "FIELD ELECTIVES" to "Field Elective", "FINAL YEAR PROJECT" to "FYP",
        "INDUSTRIAL ATTACHMENT" to "Industrial Attachment", "FREE ELECTIVES" to "Free Elective")
    private val streamReqs = listOf("University Required Courses" to "University Required", "Core Computing Courses" to "Core Computing",
        "Discipline Core Courses" to "Discipline Core", "Field Electives" to "Field Elective", "Free Electives" to "Free Elective",
        "Final Year Project \\(I ?& ?II\\)" to "FYP", "Industrial Attachment" to "Industrial Attachment")
    private val deptWords = setOf("IRKHS", "CELPAD", "STADD", "SC4SH", "DCS", "DIS", "DCS/DIS", "Dept")

    private fun normStream(s: String): String {
        var t = sub(s.replace('\u00A0', ' '), "\\s+", " ")
        t = sub(t, "\\b([A-Z]{2,5})(\\d{4})\\b", "$1 $2")                 // LMBD1132 -> LMBD 1132
        t = sub(t, "(\\d)\\s+(st|nd|rd|th) Year", "$1$2 Year")             // "3 rd Year" -> "3rd Year"
        return t.trim()
    }

    private fun streamRows(text: String): Pair<List<RawRow>, Int> {
        val t = sub(sub(text, "Course Code\\s+Course Name\\s+Credit\\s+Hours\\s+Pre-?requisite", " "), "\\s+", " ").trim()
        var pos = 0; var junk = 0
        val out = mutableListOf<RawRow>()
        while (pos < t.length) {
            val m = rowRx.matchAt(t, pos)
            if (m != null && m.range.last + 1 > pos) {
                val g = m.groupValues
                out.add(RawRow(g[1], cleanName(g[2]), toCredit(g[3]), if (g[4].isEmpty()) "-" else g[4]))
                pos = m.range.last + 1
                while (pos < t.length && t[pos] == ' ') pos++
            } else {                                          // something that is not a subject: skip one word
                val sp = t.indexOf(' ', pos)
                pos = if (sp < 0) t.length else sp + 1
                junk++
            }
        }
        return out to junk
    }

    private fun interpretStream(raw: String): Candidate? {
        val t = normStream(raw)
        val startIdx = t.indexOf("YEAR 1 SEMESTER 1").takeIf { it >= 0 } ?: t.indexOf("PROPOSED STUDY PLAN").takeIf { it >= 0 } ?: return null
        var front = t.substring(0, startIdx)
        var plan = t.substring(startIdx)
        front.indexOf("LIST OF FIELD ELECTIVES").takeIf { it >= 0 }?.let { front = front.substring(0, it) }

        val parsed = Parsed()
        groups("(BACHELOR[^()]*\\(HONOURS\\))", front).firstOrNull()?.let { parsed.title = it[1].capitalizedWords() }

        // where each course list starts
        val heads = mutableListOf<Triple<Int, Int, String>>()      // (start, end of heading, category)
        for ((h, c) in streamCats) front.indexOf(h).takeIf { it >= 0 }?.let { heads.add(Triple(it, it + h.length, c)) }
        heads.sortBy { it.first }
        val headText = front.substring(0, heads.firstOrNull()?.first ?: front.length)
        for ((rx, c) in streamReqs) {
            groups("$rx\\s+(\\d{1,3})\\b", headText).firstOrNull()?.let { m -> m.last().toDoubleOrNull()?.let { parsed.reqs.add(PlanRequirement(c, it)) } }
        }
        groups("Total Credit Requirements for graduation[^\\d]*(\\d{1,3})", headText).firstOrNull()?.let { parsed.total = it[1].toDoubleOrNull() }

        // which category each subject belongs to: the code that starts a row of a course list
        val catalog = mutableMapOf<String, String>()
        for ((n, h) in heads.withIndex()) {
            val end = if (n + 1 < heads.size) heads[n + 1].first else front.length
            val toks = front.substring(h.second, maxOf(h.second, end)).split(" ").filter { it.isNotEmpty() }
            for (a in toks.indices) {
                if (!has("^[A-Z]{2,5}$", toks[a]) || a + 1 >= toks.size || !has("^\\d{4}[A-Z]?,?$", toks[a + 1])) continue
                val prev = if (a > 0) toks[a - 1] else "Dept"
                val nxt = if (a + 2 < toks.size) toks[a + 2] else ""
                val nxtIsCode = a + 3 < toks.size && has("^[A-Z]{2,5}$", nxt) && has("^\\d{4}[A-Z]?,?$", toks[a + 3])
                val lead = prev in deptWords || (!prev.endsWith(",") && nxt !in deptWords && !nxtIsCode && nxt.isNotEmpty())
                if (lead) catalog[(toks[a] + " " + toks[a + 1].trim(',')).lowercase()] = h.third
            }
        }

        val extra = mutableListOf<String>()
        plan.indexOf("Total Graduating Credits").takeIf { it >= 0 }?.let { g ->
            val tail = plan.substring(g)
            plan = plan.substring(0, g)
            for (m in totRx.findAll(tail)) if (!m.groupValues[1].contains("International")) parsed.gradLocal = m.groupValues[2].toDoubleOrNull()
        }

        // the semesters
        val heads2 = semRx.findAll(plan).toList()
        val plans = mutableListOf<PlanBlock>()
        var junk = 0
        for ((i, m) in heads2.withIndex()) {
            val y = m.groupValues[1].toIntOrNull() ?: continue
            val s = m.groupValues[2].toIntOrNull() ?: continue
            val from = m.range.last + 1
            val to = if (i + 1 < heads2.size) heads2[i + 1].range.first else plan.length
            val body = plan.substring(from, maxOf(from, to))
            val totals = totRx.findAll(body).map { PrintedTotal("total credits (" + it.groupValues[1].lowercase() + ")", it.groupValues[2].toDoubleOrNull() ?: 0.0) }.toList()
            val (rs, j) = streamRows(totRx.replace(body, " "))
            junk += j
            plans.add(PlanBlock(y, s, rs, totals))
        }
        if (plans.isEmpty()) return null
        if (junk > 0) extra.add("Some text in the plan could not be matched to a subject.")
        val c = assemble(parsed, catalog, plans) ?: return null
        c.soft = c.soft + extra
        return c
    }

    /** Subjects + printed totals -> a plan, and the checks against the PDF's own numbers */
    private fun assemble(parsed: Parsed, catalog: Map<String, String>, plans: List<PlanBlock>): Candidate? {
        val accs = sortedMapOf<Int, SemAcc>()
        for (pb in plans) {
            val y = pb.year; val s = pb.sem
            var expLocal: Double? = null; var expIntl: Double? = null
            for (t in pb.totals) {
                val intl = t.label.contains("international"); val loc = t.label.contains("local")
                if (intl && !loc) expIntl = t.value
                else if (loc && !intl) expLocal = t.value
                else { if (expLocal == null) expLocal = t.value; if (expIntl == null) expIntl = t.value }   // one number for both
            }
            val courses = mutableListOf<PlanCourse>()
            for (r in pb.rows) {
                var code = if (r.code.isEmpty()) "" else normCode(r.code)
                var name = r.name
                var audience = "all"
                if (has("(?i)international only", name)) audience = "international"
                if (has("(?i)malaysian only", name)) audience = "local"
                name = Regex("\\s*\\((International|Malaysian) Only\\)", RegexOption.IGNORE_CASE).replace(name, "").trim()
                if (code.isEmpty() || code.contains("XXXX")) code = name
                var cat: String? = catalog[code.lowercase()] ?: catalog[name.lowercase()]
                if (cat == null) groups("([A-Z]{2,5}\\s?\\d{4}[A-Z]?)", code).firstOrNull()?.let { cat = catalog[sub(it[1], "\\s+", " ").lowercase()] }
                if (cat == null) {
                    val l = name.lowercase()
                    cat = if (l.startsWith("field elective")) "Field Elective" else if (l.startsWith("free elective")) "Free Elective" else "Other"
                }
                var pre = r.pre.trim()
                if (pre.isEmpty() || has("^[-\u2013\u2014\\s]+$", pre)) pre = "-"
                courses.add(PlanCourse(code, name, r.credit, pre, cat ?: "Other", audience, y, s))
            }
            val key = y * 10 + s
            val a = accs[key]
            if (a != null) {
                a.courses.addAll(courses)
                if (a.expLocal == null) a.expLocal = expLocal
                if (a.expIntl == null) a.expIntl = expIntl
                a.nTotals += pb.totals.size
            } else accs[key] = SemAcc(y, s, courses, expLocal, expIntl, pb.totals.size)
        }
        val accList = accs.values.toList()
        val allCourses = accList.flatMap { it.courses }
        if (allCourses.size < 3) return null

        val hard = mutableListOf<String>(); val soft = mutableListOf<String>()
        for (a in accList) {
            val label = "Year ${a.year}, Semester ${a.sem}"
            if (a.nTotals > 2) hard.add("$label: more than one semester seems to be merged together.")
            val el = a.expLocal; val ei = a.expIntl
            if (el != null && abs(localSum(a.courses) - el) > 1e-6) hard.add("$label: read ${num(localSum(a.courses))} credits, the PDF says ${num(el)}.")
            else if (ei != null && abs(intlSum(a.courses) - ei) > 1e-6) hard.add("$label (international): read ${num(intlSum(a.courses))} credits, the PDF says ${num(ei)}.")
        }
        parsed.gradLocal?.let { g -> if (abs(localSum(allCourses) - g) > 1e-6) hard.add("All semesters add up to ${num(localSum(allCourses))} credits, the PDF says ${num(g)}.") }
        val reqSum = parsed.reqs.sumOf { it.hours }
        val tot = parsed.total
        if (parsed.reqs.isNotEmpty() && tot != null && abs(reqSum - tot) > 1e-6) {
            hard.add("The credit-hour table on the first page was not read correctly.")
        } else if (parsed.reqs.isNotEmpty()) {
            for (r in parsed.reqs) {
                val got = allCourses.filter { it.category == r.category && it.audience != "international" }.sumOf { it.credits }
                if (abs(got - r.hours) > 1e-6) soft.add("${r.category}: subjects add up to ${num(got)} credits, the PDF says ${num(r.hours)}.")
            }
        }

        var requirements: List<PlanRequirement> = parsed.reqs
        var totalRequired = parsed.total ?: 0.0
        if (requirements.isEmpty()) {         // no credit-hour table found: use what the plan itself adds up to
            val sums = sortedMapOf<String, Double>()
            for (c in allCourses) if (c.audience != "international") sums[c.category] = (sums[c.category] ?: 0.0) + c.credits
            requirements = sums.map { PlanRequirement(it.key, it.value) }
        }
        if (totalRequired <= 0) totalRequired = requirements.sumOf { it.hours }
        val sems = accList.map { PlanSemester(it.year, it.sem, it.expLocal, it.expIntl, it.courses) }
        return Candidate(StudyPlan(parsed.title.ifEmpty { "Study plan" }, totalRequired, requirements, sems, null), hard, soft)
    }

    private fun finish(c: Candidate): StudyPlan {
        val all = c.hard + c.soft
        if (all.isEmpty()) return c.plan.copy(warnings = null)
        val shown = all.take(4).toMutableList()
        if (all.size > 4) shown.add("\u2026and ${all.size - 4} more.")
        return c.plan.copy(warnings = shown)
    }

    // ---- the list of field electives (separate from the plan: it only feeds the picker) ----
    private val elHdrRx = Regex("Course Code Course Name Core / Non-core Pre-? ?requisite Credit Hours")
    private val elTailRx = Regex("\\d\\s+([A-Z][A-Z ]*[A-Z])\\s*$")
    private val elRowRx = Regex("($codeP)\\s+(.+?)\\s+(Non-core|Core)\\s+(None|-|$codesP)\\s+(\\d{1,2}(?:\\.\\d)?)(?=\\s+$codeP|\\s*$)")

    fun parseElectives(raw: String): List<FieldElective> {
        var t = normStream(raw)
        val s = t.indexOf("LIST OF FIELD ELECTIVES")
        if (s < 0) return emptyList()
        t = t.substring(s)
        for (end in listOf("PROPOSED STUDY PLAN", "YEAR 1 SEMESTER 1")) t.indexOf(end).takeIf { it >= 0 }?.let { t = t.substring(0, it) }
        val hs = elHdrRx.findAll(t).toList()
        if (hs.isEmpty()) return emptyList()
        fun chunk(k: Int): String {                       // the text between header k-1 and header k
            val from = if (k == 0) 0 else hs[k - 1].range.last + 1
            val to = if (k < hs.size) hs[k].range.first else t.length
            return t.substring(from, maxOf(from, to))
        }
        // an area's name sits right before its table, i.e. at the end of the previous chunk
        val heads = mutableListOf<String>()
        heads.add(groups("AREAS\\s+([A-Z][A-Z ]*[A-Z])\\s*$", chunk(0)).firstOrNull()?.get(1) ?: "Electives")
        val out = mutableListOf<FieldElective>()
        for (k in 1..hs.size) {
            var body = chunk(k)
            if (k < hs.size) {
                val m = elTailRx.find(body)
                if (m != null) {
                    heads.add(m.groupValues[1])
                    body = body.substring(0, m.groups[1]!!.range.first)
                } else heads.add("Electives")
            }
            val area = heads[k - 1].capitalizedWords()
            for (m in elRowRx.findAll(body)) {
                val g = m.groupValues
                out.add(FieldElective(g[1], cleanName(g[2]), area, g[3] == "Core", if (g[4] == "None" || g[4] == "-") "" else g[4], toCredit(g[5])))
            }
        }
        return out
    }

    /** Page texts of the PDF (in stored order) -> a plan, or null when it does not look like a study plan */
    fun read(pageText: List<String>): StudyPlan? {
        val all = pageText.joinToString("\n")
        val electives = parseElectives(all)
        val best = interpretStream(all) ?: return null
        val p = finish(best)
        return if (electives.isNotEmpty()) p.copy(electives = electives) else p
    }
}
