package com.afiq.italeem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.Calendar
import java.util.concurrent.TimeUnit

// MARK: - iMa'luum Integration (https://imaluum.iium.edu.my)

enum class IMaluumMode(val raw: String) {
    UNLINKED("unlinked"),
    ONE_TIME("oneTime"),
    AUTO_LOGIN("autoLogin");

    companion object {
        fun from(raw: String?): IMaluumMode = values().firstOrNull { it.raw == raw } ?: UNLINKED
    }
}

enum class IMaluumTool(val title: String, val fullTitle: String) {
    TIMETABLE("Timetable", "Class Timetable"),
    CAMS("CAMs", "CAMs"),
    FINAL_EXAM("Final Exam", "Final Exam"),
    RESULT("Result", "Result"),
    MAHALLAH("MyMahallah", "MyMahallah"),
    FINANCE("Finance", "Finance")
}

// MARK: - Models

@Serializable
data class IMaluumTerm(
    val ses: String = "",
    val sem: String = ""
) {
    val id: String get() = "$ses|$sem"
    val label: String get() = "Sem $sem, $ses"
}

@Serializable
data class TimetableClass(
    val code: String,
    val section: Int = 0,
    val title: String,
    val credit: Double = 0.0,
    val day: Int,       // 1 = Mon ... 7 = Sun
    val startMin: Int,  // minutes after midnight
    val endMin: Int,
    val venue: String = ""
) {
    val id: String get() = "$code-$section-$day-$startMin-$endMin"

    val displayTitle: String get() = TimetableText.normalCase(title)

    val shortRange: String get() = "${TimetableText.shortClock(startMin)}–${TimetableText.shortClock(endMin)}"

    /** 1.0 for earlier days this week or classes already ended today, 0..1 while running today, otherwise null. */
    fun progress(nowMillis: Long): Double? {
        if (endMin <= startMin) return null
        val today = TimetableText.weekday(nowMillis)
        if (day < today) return 1.0
        if (day != today) return null
        val m = TimetableText.exactMinutes(nowMillis)
        if (m < startMin.toDouble()) return null
        if (m >= endMin.toDouble()) return 1.0
        return (m - startMin.toDouble()) / (endMin - startMin).toDouble()
    }
}

@Serializable
data class TimetableData(
    val session: String = "",
    val semester: String = "",
    val classes: List<TimetableClass> = emptyList(),
    val updatedMillis: Long = System.currentTimeMillis()
) {
    val codes: Set<String> get() = classes.map { it.code }.toSet()
    val days: List<Int> get() = classes.map { it.day }.distinct().sorted().ifEmpty { listOf(1, 2, 3, 4, 5) }
    val slots: List<Int> get() = classes.map { it.startMin }.distinct().sorted()
    val totalCredits: Double
        get() = classes.distinctBy { it.code }.sumOf { it.credit }

    /** Resets the weekly water effect 1 hour after the last class of the week ends. */
    fun isWeekWaterReset(nowMillis: Long): Boolean {
        val lastEnd = classes.maxOfOrNull { (it.day - 1) * 1440 + it.endMin } ?: return false
        val nowWeekMin = (TimetableText.weekday(nowMillis) - 1) * 1440.0 + TimetableText.exactMinutes(nowMillis)
        return nowWeekMin >= (lastEnd + 60).toDouble()
    }
}

@Serializable
data class IMaluumScheduleSnapshot(
    val current: IMaluumTerm,
    val allSem: List<IMaluumTerm> = emptyList(),
    val timetable: TimetableData,
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class IMaluumCAMItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val markingScore: String = "",
    val actualScore: String = ""
)

@Serializable
data class IMaluumCAMCourse(
    val code: String,
    val section: String = "",
    val name: String,
    val creditHour: String = "",
    val carryMark: String = "",
    val items: List<IMaluumCAMItem> = emptyList()
) {
    val id: String get() = "$code-$section"
}

@Serializable
data class IMaluumCAMSnapshot(
    val courses: List<IMaluumCAMCourse> = emptyList(),
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class IMaluumExamItem(
    val code: String,
    val name: String,
    val section: String = "",
    val date: String = "",
    val time: String = "",
    val venue: String = "",
    val seat: String = ""
) {
    val id: String get() = "$code-$section-$date-$time"
}

@Serializable
data class IMaluumExamSnapshot(
    val exams: List<IMaluumExamItem> = emptyList(),
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class IMaluumResultSubject(
    val code: String = "",
    val title: String = "",
    val grade: String = "",
    val credit: String = ""
) {
    val id: String get() = "$code-$title"
}

@Serializable
data class IMaluumResultSummary(
    val totalPoints: String = "",
    val totalHours: String = "",
    val gpa: String = "",
    val status: String = "",
    val remark: String = "",
    val cumulativePoints: String = "",
    val cumulativeHours: String = "",
    val cgpa: String = ""
)

@Serializable
data class IMaluumResultSnapshot(
    val current: IMaluumTerm,
    val allSem: List<IMaluumTerm> = emptyList(),
    val subjects: List<IMaluumResultSubject> = emptyList(),
    val summary: IMaluumResultSummary? = null,
    val blockMessages: List<String> = emptyList(),
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class IMaluumMahallahRecord(
    val semYear: String = "",
    val mahallah: String = "",
    val block: String = "",
    val room: String = "",
    val compartment: String = "",
    val status: String = "",
    val checkinDate: String = "",
    val checkoutDate: String = ""
) {
    val id: String get() = "$semYear-$mahallah-$block-$room-$compartment"
}

@Serializable
data class IMaluumMahallahSnapshot(
    val records: List<IMaluumMahallahRecord> = emptyList(),
    val savedAtMillis: Long = System.currentTimeMillis()
)

// MARK: - Text & Date Helpers

object TimetableText {
    val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val smallWords = setOf("of", "and", "in", "for", "to", "the", "a", "an", "with", "on", "at", "by", "as")
    private val acronyms = setOf(
        "AI", "IT", "ICT", "UI", "UX", "HCI", "DBMS", "SQL", "OS", "IO", "II", "III", "IV",
        "CS", "SE", "IS", "BIT", "BCS", "BICS", "BIIT", "INFO", "CSC", "FYP", "LAN", "WAN",
        "TCP", "IP", "HTTP", "HTTPS", "API", "OOP", "UML", "CAD", "CAM", "IIUM", "UNGS", "MPU",
        "CCFM", "LEED", "BQ", "TQ", "EN"
    )

    /** 1 = Mon ... 7 = Sun */
    fun weekday(millis: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
    }

    fun exactMinutes(millis: Long): Double {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
    }

    fun shortClock(min: Int): String {
        val h24 = (min / 60) % 24
        val m = min % 60
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return "$h12:${"%02d".format(m)}"
    }

    fun normalCase(raw: String): String {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return ""
        return trimmed.split(" ").mapIndexed { idx, word ->
            val clean = word.trim('(', ')', ',', ':', ';', '-', '/')
            val up = clean.uppercase()
            when {
                clean.isNotEmpty() && acronyms.contains(up) -> word.uppercase()
                idx > 0 && smallWords.contains(clean.lowercase()) -> word.lowercase()
                else -> word.lowercase().replaceFirstChar { it.uppercase() }
            }
        }.joinToString(" ")
    }
}

// MARK: - Store

object IMaluumStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val KEY_MODE = "imaluum.mode"
    private const val KEY_MATRIC = "imaluum.matric"
    private const val KEY_LAST_SYNC = "imaluum.lastSync"
    private const val KEY_CRED_USER = "imaluum.cred.user"
    private const val KEY_CRED_PASS = "imaluum.cred.pass"
    private const val KEY_FINANCE_AT = "imaluum.finance.at"

    private val dir: File
        get() = File(Prefs.appContext.filesDir, "imaluum").also { if (!it.exists()) it.mkdirs() }

    val financePdfFile: File get() = File(dir, "finance.pdf")

    var mode by mutableStateOf(IMaluumMode.UNLINKED)
        private set
    var linkedMatric by mutableStateOf("")
        private set
    var lastSyncMillis by mutableStateOf<Long?>(null)
        private set
    var bannerMessage by mutableStateOf<String?>(null)

    var defaultSchedule by mutableStateOf<IMaluumScheduleSnapshot?>(null)
        private set
    var cams by mutableStateOf<IMaluumCAMSnapshot?>(null)
        private set
    var exams by mutableStateOf<IMaluumExamSnapshot?>(null)
        private set
    var defaultResult by mutableStateOf<IMaluumResultSnapshot?>(null)
        private set
    var mahallah by mutableStateOf<IMaluumMahallahSnapshot?>(null)
        private set
    var financePdfUpdatedAt by mutableStateOf<Long?>(null)
        private set

    val isLinked: Boolean get() = mode != IMaluumMode.UNLINKED
    val hasFinancePdf: Boolean get() = financePdfFile.exists() && financePdfFile.length() > 100

    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        mode = IMaluumMode.from(Prefs.plain.getString(KEY_MODE, null))
        linkedMatric = Prefs.plain.getString(KEY_MATRIC, "") ?: ""
        val ls = Prefs.plain.getLong(KEY_LAST_SYNC, 0L)
        lastSyncMillis = if (ls > 0L) ls else null
        val fa = Prefs.plain.getLong(KEY_FINANCE_AT, 0L)
        financePdfUpdatedAt = if (fa > 0L && financePdfFile.exists()) fa else null

        defaultSchedule = readJson("schedule_default.json", IMaluumScheduleSnapshot.serializer())
        cams = readJson("cams.json", IMaluumCAMSnapshot.serializer())
        exams = readJson("exams.json", IMaluumExamSnapshot.serializer())
        defaultResult = readJson("result_default.json", IMaluumResultSnapshot.serializer())
        mahallah = readJson("mahallah.json", IMaluumMahallahSnapshot.serializer())
    }

    fun saveCredentials(user: String, pass: String) {
        Prefs.secure.edit()
            .putString(KEY_CRED_USER, user.trim())
            .putString(KEY_CRED_PASS, pass)
            .apply()
    }

    fun loadCredentials(): Pair<String, String>? {
        val u = Prefs.secure.getString(KEY_CRED_USER, null) ?: return null
        val p = Prefs.secure.getString(KEY_CRED_PASS, null) ?: return null
        if (u.isBlank() || p.isEmpty()) return null
        return u to p
    }

    fun clearCredentials() {
        Prefs.secure.edit().remove(KEY_CRED_USER).remove(KEY_CRED_PASS).apply()
    }

    fun setLinked(newMode: IMaluumMode, matric: String) {
        mode = newMode
        linkedMatric = matric.trim()
        Prefs.plain.edit()
            .putString(KEY_MODE, newMode.raw)
            .putString(KEY_MATRIC, linkedMatric)
            .apply()
        if (newMode == IMaluumMode.ONE_TIME) clearCredentials()
    }

    fun touchSync() {
        val now = System.currentTimeMillis()
        lastSyncMillis = now
        Prefs.plain.edit().putLong(KEY_LAST_SYNC, now).apply()
    }

    fun saveSchedule(snap: IMaluumScheduleSnapshot, isDefault: Boolean) {
        if (isDefault) {
            defaultSchedule = snap
            writeJson("schedule_default.json", IMaluumScheduleSnapshot.serializer(), snap)
        }
        writeJson("schedule_${safeKey(snap.current.id)}.json", IMaluumScheduleSnapshot.serializer(), snap)
        touchSync()
    }

    fun loadSchedule(term: IMaluumTerm): IMaluumScheduleSnapshot? =
        readJson("schedule_${safeKey(term.id)}.json", IMaluumScheduleSnapshot.serializer())

    fun saveCAMs(snap: IMaluumCAMSnapshot) {
        cams = snap
        writeJson("cams.json", IMaluumCAMSnapshot.serializer(), snap)
        touchSync()
    }

    fun saveExams(snap: IMaluumExamSnapshot) {
        exams = snap
        writeJson("exams.json", IMaluumExamSnapshot.serializer(), snap)
        touchSync()
    }

    fun saveResult(snap: IMaluumResultSnapshot, isDefault: Boolean) {
        if (isDefault) {
            defaultResult = snap
            writeJson("result_default.json", IMaluumResultSnapshot.serializer(), snap)
        }
        writeJson("result_${safeKey(snap.current.id)}.json", IMaluumResultSnapshot.serializer(), snap)
        touchSync()
    }

    fun loadResult(term: IMaluumTerm): IMaluumResultSnapshot? =
        readJson("result_${safeKey(term.id)}.json", IMaluumResultSnapshot.serializer())

    fun saveMahallah(snap: IMaluumMahallahSnapshot) {
        mahallah = snap
        writeJson("mahallah.json", IMaluumMahallahSnapshot.serializer(), snap)
        touchSync()
    }

    fun saveFinancePdf(bytes: ByteArray) {
        financePdfFile.writeBytes(bytes)
        val now = System.currentTimeMillis()
        financePdfUpdatedAt = now
        Prefs.plain.edit().putLong(KEY_FINANCE_AT, now).apply()
        touchSync()
    }

    fun unlink() {
        IMaluumClient.clearSession()
        clearCredentials()
        mode = IMaluumMode.UNLINKED
        linkedMatric = ""
        lastSyncMillis = null
        bannerMessage = null
        defaultSchedule = null
        cams = null
        exams = null
        defaultResult = null
        mahallah = null
        financePdfUpdatedAt = null
        Prefs.plain.edit()
            .remove(KEY_MODE)
            .remove(KEY_MATRIC)
            .remove(KEY_LAST_SYNC)
            .remove(KEY_FINANCE_AT)
            .apply()
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun safeKey(raw: String): String = raw.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun <T> writeJson(name: String, serializer: kotlinx.serialization.KSerializer<T>, value: T) {
        runCatching { File(dir, name).writeText(json.encodeToString(serializer, value)) }
    }

    private fun <T> readJson(name: String, serializer: kotlinx.serialization.KSerializer<T>): T? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return runCatching { json.decodeFromString(serializer, f.readText()) }.getOrNull()
    }
}

// MARK: - Client

class IMaluumException(message: String, val isBadCreds: Boolean = false, val isRateLimited: Boolean = false) : Exception(message)

object IMaluumClient {
    private const val BASE = "https://imaluum.iium.edu.my"
    private const val CAS_LOGIN = "https://cas.iium.edu.my:8448/cas/login?service=https%3A%2F%2Fimaluum.iium.edu.my%2Fhome"
    private const val UA = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cookieStore = HashMap<String, MutableList<Cookie>>()
    private val loginMutex = Mutex()
    private var isAuthenticated = false

    private val jar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(cookieStore) {
                val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                for (c in cookies) {
                    list.removeAll { it.name == c.name && it.path == c.path }
                    list.add(c)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            synchronized(cookieStore) {
                val out = mutableListOf<Cookie>()
                cookieStore.forEach { (host, list) ->
                    list.removeAll { it.expiresAt < now }
                    if (url.host == host || url.host.endsWith(".$host") || host.endsWith(".iium.edu.my") && url.host.endsWith(".iium.edu.my")) {
                        out.addAll(list.filter { it.matches(url) })
                    }
                }
                return out
            }
        }
    }

    private val http = OkHttpClient.Builder()
        .cookieJar(jar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun clearSession() {
        isAuthenticated = false
        synchronized(cookieStore) { cookieStore.clear() }
    }

    private fun cookieValue(name: String): String? {
        synchronized(cookieStore) {
            for (list in cookieStore.values) {
                list.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.value }
            }
        }
        return null
    }

    suspend fun login(user: String, pass: String) = withContext(Dispatchers.IO) {
        clearSession()
        val getReq = Request.Builder().url(CAS_LOGIN).header("User-Agent", UA).build()
        val (pageUrl, html) = http.newCall(getReq).execute().use { res ->
            res.request.url.toString() to (res.body?.string().orEmpty())
        }
        if (pageUrl.contains("imaluum.iium.edu.my") && !isLoginLanding(pageUrl, html)) {
            isAuthenticated = true
            return@withContext
        }
        val form = parseLoginForm(html, pageUrl)
            ?: throw IMaluumException("Couldn't read the iMa'luum sign-in form.")
        val body = FormBody.Builder().apply {
            for ((k, v) in form.fields) add(k, v)
            add(form.userField, user.trim())
            add(form.passField, pass)
            if (!form.fields.containsKey("_eventId")) add("_eventId", "submit")
            add("submit", "LOGIN")
        }.build()

        val postReq = Request.Builder()
            .url(form.action)
            .header("User-Agent", UA)
            .header("Referer", pageUrl)
            .post(body)
            .build()
        val (finalUrl, finalHtml) = http.newCall(postReq).execute().use { res ->
            res.request.url.toString() to (res.body?.string().orEmpty())
        }
        if (finalUrl.contains("imaluum.iium.edu.my") && !isLoginLanding(finalUrl, finalHtml)) {
            isAuthenticated = true
            IIUMLoginStore.recordLog(
                "iMa'luum",
                if (IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) "Auto sign-in" else "One-time sign-in",
                true
            )
            return@withContext
        }
        if (finalUrl.contains("cas.iium.edu.my")) {
            val lower = finalHtml.lowercase()
            if (listOf("invalid", "incorrect", "wrong", "failed", "bad credentials").any { lower.contains(it) }) {
                val msg = "IIUM rejected the matric no. or password."
                IIUMLoginStore.recordLog("iMa'luum", msg, false)
                throw IMaluumException(msg, isBadCreds = true)
            }
            val msg = "iMa'luum sign-in didn't complete."
            IIUMLoginStore.recordLog("iMa'luum", msg, false)
            throw IMaluumException(msg)
        }
        val msg = "Unexpected response from iMa'luum."
        IIUMLoginStore.recordLog("iMa'luum", msg, false)
        throw IMaluumException(msg)
    }

    private suspend fun ensureSession(force: Boolean = false) = loginMutex.withLock {
        if (!force && isAuthenticated) return@withLock
        if (IMaluumStore.mode != IMaluumMode.AUTO_LOGIN) {
            if (isAuthenticated) return@withLock
            throw IMaluumException("iMa'luum account is not linked for auto sign-in.")
        }
        val creds = IMaluumStore.loadCredentials()
            ?: throw IMaluumException("No saved IIUM login found.")
        login(creds.first, creds.second)
    }

    private suspend fun fetchWithMeta(url: String, headers: Map<String, String> = emptyMap()): Triple<Int, String, String> =
        withContext(Dispatchers.IO) {
            val b = Request.Builder().url(url).header("User-Agent", UA)
            headers.forEach { (k, v) -> b.header(k, v) }
            http.newCall(b.build()).execute().use { res ->
                Triple(res.code, res.request.url.toString(), res.body?.string().orEmpty())
            }
        }

    private suspend fun fetchString(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val (code, _, body) = fetchWithMeta(url, headers)
        return code to body
    }

    private suspend fun authedGet(path: String, headers: Map<String, String> = emptyMap(), allowRetry: Boolean = true): Triple<Int, String, String> {
        ensureSession()
        val url = if (path.startsWith("http")) path else "$BASE$path"
        var (code, finalUrl, body) = fetchWithMeta(url, headers)
        if (code == 429) {
            if (allowRetry) {
                delay(2_500L)
                return authedGet(path, headers, allowRetry = false)
            }
            throw IMaluumException("iMa'luum is rate-limiting requests (HTTP 429).", isRateLimited = true)
        }
        if (isLoginLanding(finalUrl, body.take(2048)) || code == 401 || code == 419) {
            isAuthenticated = false
            if (allowRetry && IMaluumStore.mode == IMaluumMode.AUTO_LOGIN) {
                ensureSession(force = true)
                return authedGet(path, headers, allowRetry = false)
            }
            throw IMaluumException("Session expired.")
        }
        return Triple(code, finalUrl, body)
    }

    private suspend fun fetchHtmlAuthed(path: String): String = authedGet(path).third

    private fun extractAttr(attr: String, inHtml: String): String? =
        firstMatch(inHtml, """\b${Regex.escape(attr)}\s*=\s*["']([^"']*)["']""")

    private fun extractMetaContent(name: String, inHtml: String): String? =
        firstMatch(inHtml, """<meta[^>]*name\s*=\s*["']${Regex.escape(name)}["'][^>]*content\s*=\s*["']([^"']+)["']""")
            ?: firstMatch(inHtml, """<meta[^>]*content\s*=\s*["']([^"']+)["'][^>]*name\s*=\s*["']${Regex.escape(name)}["']""")

    suspend fun fetchSchedule(term: IMaluumTerm? = null): IMaluumScheduleSnapshot {
        val query = if (term != null && term.ses.isNotEmpty() && term.sem.isNotEmpty()) {
            "?ses=${URLEncoder.encode(term.ses, "UTF-8")}&sem=${URLEncoder.encode(term.sem, "UTF-8")}"
        } else ""
        val (_, resolvedPageUrl, pageHtml) = authedGet("/MyAcademic/schedule$query")

        // Port of iOS fetchSchedule: extract #schedule-app data-token and data-endpoint
        val appTag = Regex("""<[^>]*\bid\s*=\s*["']schedule-app["'][^>]*>""", RegexOption.IGNORE_CASE)
            .find(pageHtml)?.value ?: pageHtml
        val token = extractAttr("data-token", appTag) ?: extractAttr("data-token", pageHtml) ?: ""
        val rawEndpoint = (extractAttr("data-endpoint", appTag) ?: extractAttr("data-endpoint", pageHtml))
            ?.replace("&amp;", "&")
        val endpointUrl = when {
            !rawEndpoint.isNullOrEmpty() -> runCatching {
                java.net.URL(java.net.URL(resolvedPageUrl), rawEndpoint).toString()
            }.getOrDefault("$BASE/MyAcademic/schedule/data$query")
            else -> "$BASE/MyAcademic/schedule/data$query"
        }

        val csrf = extractMetaContent("csrf-token", pageHtml) ?: ""
        val xsrf = cookieValue("XSRF-TOKEN")?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        val hdrs = buildMap {
            put("X-Requested-With", "XMLHttpRequest")
            put("Accept", "application/json")
            put("Referer", resolvedPageUrl)
            if (token.isNotEmpty()) put("X-Page-Token", token)
            if (csrf.isNotEmpty()) put("X-CSRF-TOKEN", csrf)
            if (!xsrf.isNullOrEmpty()) put("X-XSRF-TOKEN", xsrf)
        }
        val (_, _, body) = authedGet(endpointUrl, hdrs)
        val snap = parseScheduleJson(body, term)
        IMaluumStore.saveSchedule(snap, isDefault = term == null)
        return snap
    }

    suspend fun fetchCAMs(): IMaluumCAMSnapshot {
        val html = fetchHtmlAuthed("/MyAcademic/cam")
        val snap = IMaluumCAMSnapshot(parseCAMHtml(html), System.currentTimeMillis())
        IMaluumStore.saveCAMs(snap)
        return snap
    }

    suspend fun fetchFinalExams(): IMaluumExamSnapshot {
        val html = fetchHtmlAuthed("/MyAcademic/final-exam")
        val snap = IMaluumExamSnapshot(parseFinalExamHtml(html), System.currentTimeMillis())
        IMaluumStore.saveExams(snap)
        return snap
    }

    suspend fun fetchResult(term: IMaluumTerm? = null): IMaluumResultSnapshot {
        val query = if (term != null && term.ses.isNotEmpty() && term.sem.isNotEmpty()) {
            "?ses=${URLEncoder.encode(term.ses, "UTF-8")}&sem=${URLEncoder.encode(term.sem, "UTF-8")}"
        } else ""
        val html = fetchHtmlAuthed("/MyAcademic/result$query")
        val snap = parseResultHtml(html, term)
        IMaluumStore.saveResult(snap, isDefault = term == null)
        return snap
    }

    suspend fun fetchMahallah(): IMaluumMahallahSnapshot {
        val html = fetchHtmlAuthed("/MyMahallah/mahallah")
        val snap = IMaluumMahallahSnapshot(parseMahallahHtml(html), System.currentTimeMillis())
        IMaluumStore.saveMahallah(snap)
        return snap
    }

    suspend fun fetchFinancePdf(): ByteArray = withContext(Dispatchers.IO) {
        ensureSession()
        val req = Request.Builder().url("$BASE/MyFinancial").header("User-Agent", UA).build()
        val (code, ct, bytes) = http.newCall(req).execute().use { res ->
            Triple(res.code, res.header("Content-Type").orEmpty(), res.body?.bytes() ?: ByteArray(0))
        }
        if (code == 429) throw IMaluumException("iMa'luum is rate-limiting requests (HTTP 429).", isRateLimited = true)
        if (!ct.lowercase().contains("pdf") && bytes.size < 1000) {
            throw IMaluumException("iMa'luum did not return a PDF statement.")
        }
        IMaluumStore.saveFinancePdf(bytes)
        bytes
    }

    suspend fun syncAll(): Boolean {
        var anyOk = false
        val pause = 600L
        runCatching { fetchSchedule(); anyOk = true }
        delay(pause)
        runCatching { fetchCAMs(); anyOk = true }
        delay(pause)
        runCatching { fetchFinalExams(); anyOk = true }
        delay(pause)
        runCatching { fetchResult(); anyOk = true }
        delay(pause)
        runCatching { fetchMahallah(); anyOk = true }
        delay(pause)
        runCatching { fetchFinancePdf(); anyOk = true }
        return anyOk
    }

    fun updateFailureBanner(e: Throwable) {
        IMaluumStore.bannerMessage = when {
            !OfflineNet.onlineState -> "Offline · showing last saved iMa'luum info"
            e is IMaluumException && e.isRateLimited -> "iMa'luum rate-limited (HTTP 429) · wait a moment"
            e is IMaluumException && e.isBadCreds -> "Unable to sign in (wrong password) · showing last saved info"
            else -> "${e.message ?: "Unable to sign in"} · showing last saved info"
        }
    }

    // MARK: - Parsers

    private data class LoginForm(val action: String, val userField: String, val passField: String, val fields: Map<String, String>)

    private fun isLoginLanding(url: String, html: String): Boolean {
        if (url.contains("cas.iium.edu.my")) return true
        val l = html.lowercase()
        return l.contains("name=\"password\"") && l.contains("execution")
    }

    private fun parseLoginForm(html: String, baseUrl: String): LoginForm? {
        val m = Regex("""<form\b([^>]*)>([\s\S]*?)</form>""", RegexOption.IGNORE_CASE).find(html) ?: return null
        val attrs = m.groupValues[1]
        val inner = m.groupValues[2]
        val actionRaw = firstMatch(attrs, """action=["']([^"']*)["']""") ?: ""
        val action = when {
            actionRaw.startsWith("http") -> actionRaw
            actionRaw.startsWith("/") -> {
                val u = java.net.URL(baseUrl)
                val port = if (u.port > 0) ":${u.port}" else ""
                "${u.protocol}://${u.host}$port$actionRaw"
            }
            actionRaw.isNotEmpty() -> baseUrl.substringBeforeLast("/") + "/$actionRaw"
            else -> baseUrl
        }
        val fields = linkedMapOf<String, String>()
        var userField = "username"
        var passField = "password"
        Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE).findAll(inner).forEach { im ->
            val ia = im.groupValues[1]
            val type = (firstMatch(ia, """type=["']([^"']*)["']""") ?: "text").lowercase()
            val name = firstMatch(ia, """name=["']([^"']*)["']""") ?: return@forEach
            val value = decodeHtml(firstMatch(ia, """value=["']([^"']*)["']""") ?: "")
            when {
                type == "password" -> passField = name
                type == "text" && name.lowercase().contains("user") -> userField = name
                type == "hidden" -> fields[name] = value
            }
        }
        return LoginForm(action, userField, passField, fields)
    }

    private fun JsonElement?.str(): String = when (this) {
        is JsonPrimitive -> this.contentOrNull ?: ""
        else -> ""
    }

    private fun parseScheduleJson(body: String, fallbackTerm: IMaluumTerm?): IMaluumScheduleSnapshot {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw IMaluumException("Unexpected timetable response.")
        val d = (root["data"] as? JsonObject) ?: root
        val ses = d["ses"].str().ifEmpty { fallbackTerm?.ses ?: "" }
        val sem = d["sem"].str().ifEmpty { fallbackTerm?.sem ?: "" }
        val current = IMaluumTerm(ses, sem)
        val allSem = (d["all_sem"] as? JsonArray)?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val s = o["ses"].str(); val m = o["sem"].str()
            if (s.isNotEmpty() && m.isNotEmpty()) IMaluumTerm(s, m) else null
        } ?: emptyList()

        val classes = mutableListOf<TimetableClass>()
        (d["subjects"] as? JsonArray)?.forEach { el ->
            val subj = el as? JsonObject ?: return@forEach
            val status = subj["stat"].str().lowercase()
            if (status.contains("withdraw") || status.contains("drop")) return@forEach
            val code = subj["code"].str().trim()
            if (code.isEmpty()) return@forEach
            val sect = subj["sect"].str().trim().toIntOrNull() ?: 0
            val title = formatSubjectTitle(subj["title"].str().trim().ifEmpty { code })
            val credit = subj["chr"].str().trim().toDoubleOrNull() ?: 0.0
            (subj["schedule"] as? JsonArray)?.forEach { sl ->
                val slot = sl as? JsonObject ?: return@forEach
                val days = parseDays(slot["day"].str())
                val start = parseHHMM(slot["start"].str()) ?: return@forEach
                val end = parseHHMM(slot["ends"].str()) ?: return@forEach
                if (end <= start) return@forEach
                val venue = slot["venue"].str().trim()
                for (dayNum in days) {
                    val c = TimetableClass(code, sect, title, credit, dayNum, start, end, venue)
                    if (classes.none { it.id == c.id }) classes.add(c)
                }
            }
        }
        classes.sortWith(compareBy({ it.day }, { it.startMin }))
        return IMaluumScheduleSnapshot(
            current = current,
            allSem = allSem,
            timetable = TimetableData(ses, sem, classes, System.currentTimeMillis()),
            savedAtMillis = System.currentTimeMillis()
        )
    }

    private fun parseDays(raw: String): List<Int> {
        val s = raw.uppercase().trim()
        if (s.isEmpty() || s == "-") return emptyList()
        val full = mapOf(
            "MON" to 1, "MONDAY" to 1, "TUE" to 2, "TUES" to 2, "TUESDAY" to 2,
            "WED" to 3, "WEDNESDAY" to 3, "THU" to 4, "THUR" to 4, "THURS" to 4, "THURSDAY" to 4,
            "FRI" to 5, "FRIDAY" to 5, "SAT" to 6, "SATURDAY" to 6, "SUN" to 7, "SUNDAY" to 7
        )
        full[s]?.let { return listOf(it) }
        val short = mapOf(
            "M" to 1, "MON" to 1, "T" to 2, "TUE" to 2, "W" to 3, "WED" to 3,
            "TH" to 4, "THU" to 4, "F" to 5, "FRI" to 5, "S" to 6, "SAT" to 6, "SU" to 7, "SUN" to 7
        )
        return s.split(Regex("[-,/\\s]+")).mapNotNull { short[it] }.distinct()
    }

    private fun parseHHMM(raw: String): Int? {
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 3..4) return null
        val hStr = if (digits.length == 3) digits.take(1) else digits.take(2)
        val mStr = digits.takeLast(2)
        val h = hStr.toIntOrNull() ?: return null
        val m = mStr.toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    private fun dataTableRows(html: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        Regex("""<table\b[^>]*>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE).findAll(html).forEach { tm ->
            val table = tm.groupValues[1]
            val body = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE).find(table)?.groupValues?.get(1)
                ?: table.replace(Regex("""<thead\b[^>]*>[\s\S]*?</thead>""", RegexOption.IGNORE_CASE), "")
            Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE).findAll(body).forEach { rm ->
                out.add(rm.groupValues[1] to rm.groupValues[2])
            }
        }
        return out
    }

    private fun extractTDs(rowHtml: String): List<String> =
        Regex("""<td\b[^>]*>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE).findAll(rowHtml)
            .map { cleanHtml(it.groupValues[1]) }
            .toList()

    private fun parseCAMHtml(html: String): List<IMaluumCAMCourse> {
        val courses = mutableListOf<IMaluumCAMCourse>()
        for ((attrs, rowHtml) in dataTableRows(html)) {
            val cells = extractTDs(rowHtml)
            if (cells.size < 5) continue
            val code = cells[0]
            val isCourse = attrs.lowercase().contains("lightgrey") || attrs.lowercase().contains("lightgray") || code.isNotEmpty()
            if (isCourse && code.isNotEmpty()) {
                courses.add(IMaluumCAMCourse(code, cells[1], cells[2], cells[3], cells[4], emptyList()))
            } else if (courses.isNotEmpty() && cells[2].isNotEmpty()) {
                val last = courses.removeAt(courses.lastIndex)
                courses.add(last.copy(items = last.items + IMaluumCAMItem(name = cells[2], markingScore = cells[3], actualScore = cells[4])))
            }
        }
        return courses
    }

    private fun parseFinalExamHtml(html: String): List<IMaluumExamItem> {
        val out = mutableListOf<IMaluumExamItem>()
        for ((_, rowHtml) in dataTableRows(html)) {
            val cells = extractTDs(rowHtml)
            if (cells.size < 7 || cells[0].isEmpty()) continue
            out.add(IMaluumExamItem(cells[0], cells[1], cells[2], cells[3], cells[4], cells[5], cells[6]))
        }
        return out
    }

    private fun parseMahallahHtml(html: String): List<IMaluumMahallahRecord> {
        val out = mutableListOf<IMaluumMahallahRecord>()
        for ((_, rowHtml) in dataTableRows(html)) {
            val cells = extractTDs(rowHtml)
            if (cells.size < 8 || cells[0].isEmpty()) continue
            out.add(
                IMaluumMahallahRecord(
                    mahallah = cells[0],
                    block = cells[1],
                    status = cells[2],
                    checkinDate = cells[3],
                    checkoutDate = cells[4],
                    room = cells[5],
                    compartment = cells[6],
                    semYear = cells[7]
                )
            )
        }
        return out
    }

    private fun parseResultHtml(html: String, fallbackTerm: IMaluumTerm?): IMaluumResultSnapshot {
        val marker = "window.__RESULT__"
        val idx = html.indexOf(marker)
        if (idx < 0) throw IMaluumException("Couldn't find result data on iMa'luum.")
        val eqIdx = html.indexOf('=', idx + marker.length)
        if (eqIdx < 0) throw IMaluumException("Malformed result data on iMa'luum.")
        val start = html.indexOf('{', eqIdx)
        if (start < 0) throw IMaluumException("Malformed result object on iMa'luum.")
        val objLit = extractBalancedBraces(html, start)
            ?: throw IMaluumException("Incomplete result data on iMa'luum.")
        val jsonStr = normalizeJsObjectToJson(objLit)
        val root = runCatching { json.parseToJsonElement(jsonStr).jsonObject }.getOrNull()
            ?: throw IMaluumException("Couldn't parse result data.")
        val curObj = root["current"] as? JsonObject
        val current = IMaluumTerm(
            ses = curObj?.get("ses").str().ifEmpty { fallbackTerm?.ses ?: "" },
            sem = curObj?.get("sem").str().ifEmpty { fallbackTerm?.sem ?: "" }
        )
        val data = (root["data"] as? JsonObject) ?: JsonObject(emptyMap())
        val allSem = (data["all_sem"] as? JsonArray)?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val s = o["ses"].str(); val m = o["sem"].str()
            if (s.isNotEmpty() && m.isNotEmpty()) IMaluumTerm(s, m) else null
        } ?: emptyList()
        val subjects = (data["subjects"] as? JsonArray)?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            IMaluumResultSubject(o["code"].str(), formatSubjectTitle(o["title"].str()), o["grade"].str(), o["chr"].str())
        } ?: emptyList()
        val cgpaArr = data["cgpa"] as? JsonArray
        val summary = (cgpaArr?.firstOrNull() as? JsonObject)?.let { c ->
            IMaluumResultSummary(
                totalPoints = c["tot_pts"].str(),
                totalHours = c["tot_hrs"].str(),
                gpa = c["gpa"].str(),
                status = c["status"].str(),
                remark = c["remark"].str(),
                cumulativePoints = c["cc_pts"].str(),
                cumulativeHours = c["cc_hrs"].str(),
                cgpa = c["cgpa"].str()
            )
        }
        val blocks = (data["block"] as? JsonArray)?.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }
                is JsonObject -> el["msg"].str().takeIf { it.isNotBlank() }
                else -> null
            }
        } ?: emptyList()
        return IMaluumResultSnapshot(current, allSem, subjects, summary, blocks, System.currentTimeMillis())
    }

    private fun extractBalancedBraces(text: String, start: Int): String? {
        var depth = 0
        var inStr: Char? = null
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (inStr != null) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == inStr) inStr = null
                continue
            }
            when (ch) {
                '"', '\'' -> inStr = ch
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    /** Converts JS object literal (single quotes, unquoted keys, trailing commas) into strict JSON. */
    private fun normalizeJsObjectToJson(src: String): String {
        val noSingle = Regex("""'([^'\\]*(?:\\.[^'\\]*)*)'""").replace(src) { m ->
            val inner = m.groupValues[1].replace("\\'", "'").replace("\"", "\\\"")
            "\"$inner\""
        }
        val quotedKeys = Regex("""([{,]\s*)([A-Za-z_][A-Za-z0-9_]*)\s*:""").replace(noSingle) { m ->
            "${m.groupValues[1]}\"${m.groupValues[2]}\":"
        }
        return quotedKeys.replace(Regex(""",(\s*[}\]])"""), "$1")
    }

    private fun firstMatch(text: String, pattern: String): String? =
        Regex(pattern, RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(1)

    private fun decodeHtml(s: String): String =
        s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&nbsp;", " ")

    private fun cleanHtml(raw: String): String =
        decodeHtml(raw.replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
}
