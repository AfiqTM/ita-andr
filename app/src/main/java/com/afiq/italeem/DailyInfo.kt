package com.afiq.italeem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

// MARK: - Noticeboard Models

enum class DailyKind(val raw: String, val title: String) {
    CANCELLED("cancelled", "Cancelled"),
    ONLINE("online", "Online"),
    VENUE("venue", "New venue"),
    RESCHEDULED("rescheduled", "Rescheduled"),
    NOTE("note", "Notice");

    val color: Color
        get() = when (this) {
            CANCELLED -> Tone.red
            ONLINE -> Tone.blue
            VENUE -> Tone.amber
            RESCHEDULED -> Color(0xFFB894F5)
            NOTE -> Theme.accent
        }

    companion object {
        fun from(raw: String?): DailyKind? = values().firstOrNull { it.raw.equals(raw, ignoreCase = true) }
    }
}

@Serializable
data class DailyEntry(
    val id: String = UUID.randomUUID().toString(),
    val kindRaw: String,
    val courseId: Int? = null,
    val courseName: String? = null,
    val summary: String,
    val classDateMillis: Long? = null,
    val startMin: Int? = null,
    val newDateMillis: Long? = null,
    val newStartMin: Int? = null,
    val venue: String? = null,
    val notes: String? = null,
    val source: String = "manual",   // "announcement" | "manual" | "screenshot"
    val byAI: Boolean = false,
    val discussionId: Int? = null,
    val announcementTitle: String? = null,
    val postedAtMillis: Long = System.currentTimeMillis(),
    val edited: Boolean = false,
    val hidden: Boolean = false,
    val fullText: String? = null
) {
    val kind: DailyKind get() = DailyKind.from(kindRaw) ?: DailyKind.NOTE
    val relevantDateMillis: Long? get() = newDateMillis ?: classDateMillis

    fun isPast(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val d = relevantDateMillis
        if (d != null) {
            val todayStart = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return d < todayStart
        }
        return nowMillis - postedAtMillis > 7L * 86400_000L
    }
}

data class DailyDraft(
    val kind: DailyKind,
    val classDateMillis: Long? = null,
    val startMin: Int? = null,
    val newDateMillis: Long? = null,
    val newStartMin: Int? = null,
    val venue: String? = null,
    val summary: String
)

// MARK: - Store

object DailyInfoStore {
    private const val KEY = "dailyinfo.v1"
    private const val KEY_PROCESSED = "dailyinfo.processed.v1"
    private const val KEY_LAST_SEEN = "dailyinfo.lastSeen"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var entries by mutableStateOf<List<DailyEntry>>(emptyList())
        private set
    var lastSeenAt by mutableStateOf(0L)
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanNote by mutableStateOf<String?>(null)
        private set

    val unseenCount: Int
        get() = entries.count { !it.hidden && it.postedAtMillis > lastSeenAt }

    private var processed = mutableMapOf<String, String>()
    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        entries = Prefs.plain.getString(KEY, null)?.let {
            runCatching { json.decodeFromString<List<DailyEntry>>(it) }.getOrNull()
        } ?: emptyList()
        processed = Prefs.plain.getString(KEY_PROCESSED, null)?.let {
            runCatching { json.decodeFromString<Map<String, String>>(it).toMutableMap() }.getOrNull()
        } ?: mutableMapOf()
        lastSeenAt = Prefs.plain.getLong(KEY_LAST_SEEN, 0L)
        runCatching { Notifier.scheduleNoticeboard(entries) }
    }

    fun markAllSeen() {
        loadIfNeeded()
        val now = System.currentTimeMillis()
        lastSeenAt = now
        Prefs.plain.edit().putLong(KEY_LAST_SEEN, now).apply()
    }

    private fun save() {
        Prefs.plain.edit()
            .putString(KEY, json.encodeToString(entries))
            .putString(KEY_PROCESSED, json.encodeToString(processed))
            .apply()
        runCatching { Notifier.scheduleNoticeboard(entries) }
    }

    fun upsert(e: DailyEntry) {
        loadIfNeeded()
        val idx = entries.indexOfFirst { it.id == e.id }
        entries = if (idx >= 0) entries.toMutableList().apply { this[idx] = e } else listOf(e) + entries
        save()
    }

    fun setHidden(id: String, hidden: Boolean) {
        loadIfNeeded()
        entries = entries.map { if (it.id == id) it.copy(hidden = hidden) else it }
        save()
    }

    fun deleteForever(id: String) {
        loadIfNeeded()
        entries = entries.filterNot { it.id == id }
        save()
    }

    fun addCaptured(drafts: List<DailyDraft>, course: Course?, text: String): List<DailyEntry> {
        loadIfNeeded()
        val now = System.currentTimeMillis()
        val added = mutableListOf<DailyEntry>()
        for (d in drafts) {
            val same = entries.firstOrNull {
                !it.hidden && it.kind == d.kind && it.courseId == course?.id &&
                    it.classDateMillis == d.classDateMillis && it.newDateMillis == d.newDateMillis &&
                    (d.kind != DailyKind.VENUE || it.venue == d.venue)
            }
            if (same != null) {
                added.add(same)
                continue
            }
            val e = DailyEntry(
                kindRaw = d.kind.raw,
                courseId = course?.id,
                courseName = course?.subjectName,
                summary = d.summary,
                classDateMillis = d.classDateMillis,
                startMin = d.startMin,
                newDateMillis = d.newDateMillis,
                newStartMin = d.newStartMin,
                venue = d.venue,
                source = "screenshot",
                byAI = true,
                postedAtMillis = now,
                fullText = text.take(2000)
            )
            entries = listOf(e) + entries
            added.add(e)
        }
        save()
        return added
    }

    /** Reads announcements from enrolled courses and classifies new/edited ones via Gemini (or DailyRules fallback). */
    suspend fun scanAnnouncements(courses: List<Course>) {
        if (scanning || courses.isEmpty()) return
        loadIfNeeded()
        scanning = true
        scanNote = null
        try {
            val sinceSec = (System.currentTimeMillis() / 1000L) - 21L * 86400L
            data class Cand(val course: Course, val disc: Discussion, val text: String, val sig: String, val postedMs: Long)
            val cands = mutableListOf<Cand>()
            for (c in courses.take(15)) {
                val forums = tryOrNull {
                    MoodleAPI.call<List<ForumInfo>>("mod_forum_get_forums_by_courses", mapOf("courseids" to listOf(c.id)))
                } ?: continue
                val news = forums.firstOrNull { it.type == "news" } ?: continue
                val discs = tryOrNull {
                    MoodleAPI.call<DiscResp>("mod_forum_get_forum_discussions", mapOf("forumid" to news.id))
                }?.discussions ?: continue
                for (d in discs) {
                    val created = d.created ?: continue
                    if (created < sinceSec) continue
                    val text = (d.message ?: "").plainText
                    val sig = "$created-${text.length}"
                    val key = "d${d.discussion}"
                    if (processed[key]?.startsWith("$sig|") == true) continue
                    cands.add(Cand(c, d, text, sig, created * 1000L))
                }
            }

            if (cands.isNotEmpty()) {
                val aiItems = cands.take(6).map {
                    DailyInfoAI.Item(
                        id = "d${it.disc.discussion}",
                        course = it.course.fullname,
                        postedMillis = it.postedMs,
                        title = it.disc.name ?: it.disc.subject ?: "",
                        text = it.text
                    )
                }
                val aiRes = if (ServerGate.userToken.isNotEmpty()) DailyInfoAI.classify(aiItems) else emptyMap()
                for (cand in cands) {
                    val key = "d${cand.disc.discussion}"
                    val title = cand.disc.name ?: cand.disc.subject ?: ""
                    val drafts = aiRes[key] ?: DailyRules.classify(title, cand.text, cand.postedMs)
                    val byAI = aiRes.containsKey(key)
                    for (d in drafts) {
                        val dayPart = d.classDateMillis?.let { (it / 86400_000L).toString() } ?: "x"
                        val id = "a${cand.disc.discussion}-${d.kind.raw}-$dayPart"
                        val existing = entries.firstOrNull { it.id == id }
                        if (existing?.edited == true || existing?.hidden == true) continue
                        upsert(
                            DailyEntry(
                                id = id,
                                kindRaw = d.kind.raw,
                                courseId = cand.course.id,
                                courseName = cand.course.subjectName,
                                summary = d.summary,
                                classDateMillis = d.classDateMillis,
                                startMin = d.startMin,
                                newDateMillis = d.newDateMillis,
                                newStartMin = d.newStartMin,
                                venue = d.venue,
                                source = "announcement",
                                byAI = byAI,
                                discussionId = cand.disc.discussion,
                                announcementTitle = title,
                                postedAtMillis = cand.postedMs,
                                fullText = cand.text.take(2000)
                            )
                        )
                    }
                    processed[key] = "${cand.sig}|${if (byAI) "ai" else "rules"}"
                }
                save()
            }
        } catch (_: Exception) {
            scanNote = "Couldn't refresh announcements right now."
        } finally {
            scanning = false
        }
    }
}

@Serializable
data class ForumInfo(
    val id: Int,
    val course: Int = 0,
    val type: String? = null,
    val name: String? = null
)

// MARK: - AI Client (Cloudflare Worker -> Gemini 3.5 Flash Lite primary, Workers AI fallback)

object DailyInfoAI {
    data class Item(val id: String, val course: String, val postedMillis: Long, val title: String, val text: String)
    data class ImageOutcome(val drafts: List<DailyDraft>, val courseHint: String?, val extractedText: String?)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    private fun dateFmt(pat: String) = SimpleDateFormat(pat, Locale.US)

    suspend fun classify(items: List<Item>): Map<String, List<DailyDraft>> = withContext(Dispatchers.IO) {
        val tok = ServerGate.userToken
        if (tok.isEmpty() || items.isEmpty()) return@withContext emptyMap()
        val out = mutableMapOf<String, List<DailyDraft>>()
        val today = dateFmt("yyyy-MM-dd EEEE").format(Date())
        val stamp = dateFmt("yyyy-MM-dd EEEE HH:mm")
        for (chunk in items.chunked(6)) {
            val payload = buildJsonObject {
                put("today", today)
                put("items", buildJsonArray {
                    for (it in chunk) {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("course", it.course)
                            put("posted", stamp.format(Date(it.postedMillis)))
                            put("title", it.title)
                            put("text", it.text.take(4000))
                        })
                    }
                })
            }
            try {
                val req = Request.Builder()
                    .url("${ServerGate.BASE_URL}/classify")
                    .header("x-user-token", tok)
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
                    val results = root["results"] as? JsonObject ?: return@use
                    for (it in chunk) {
                        val arr = results[it.id] as? JsonArray ?: continue
                        out[it.id] = arr.mapNotNull { el -> parseDraft(el as? JsonObject, it.postedMillis) }
                    }
                }
            } catch (_: Exception) { }
        }
        out
    }

    suspend fun classifyImage(imageBytes: ByteArray, courses: List<String>, postedMillis: Long = System.currentTimeMillis()): ImageOutcome? =
        withContext(Dispatchers.IO) {
            val tok = ServerGate.userToken
            if (tok.isEmpty()) return@withContext null
            val jpeg = compressJpeg(imageBytes, maxDim = 1280, quality = 74) ?: return@withContext null
            val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
            val payload = buildJsonObject {
                put("today", dateFmt("yyyy-MM-dd EEEE").format(Date(postedMillis)))
                put("mimeType", "image/jpeg")
                put("imageBase64", b64)
                put("courses", buildJsonArray { courses.take(20).forEach { add(JsonPrimitive(it)) } })
            }
            try {
                val req = Request.Builder()
                    .url("${ServerGate.BASE_URL}/classify-image")
                    .header("x-user-token", tok)
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
                    val arr = (root["changes"] as? JsonArray) ?: return@use null
                    val drafts = arr.mapNotNull { el -> parseDraft(el as? JsonObject, postedMillis) }
                    val hint = (root["courseHint"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val ext = (root["extractedText"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    ImageOutcome(drafts, hint, ext)
                }
            } catch (_: Exception) { null }
        }

    private fun compressJpeg(bytes: ByteArray, maxDim: Int, quality: Int): ByteArray? = runCatching {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val maxSide = maxOf(bmp.width, bmp.height)
        val scaled = if (maxSide > maxDim && maxSide > 0) {
            val k = maxDim.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
        } else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        out.toByteArray()
    }.getOrNull()

    private fun parseDraft(o: JsonObject?, postedMillis: Long): DailyDraft? {
        if (o == null) return null
        val kind = DailyKind.from((o["kind"] as? JsonPrimitive)?.contentOrNull) ?: return null
        val df = dateFmt("yyyy-MM-dd")
        fun day(k: String): Long? {
            val s = (o[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (s.isEmpty()) return null
            val d = runCatching { df.parse(s) }.getOrNull() ?: return null
            val cal = Calendar.getInstance().apply {
                time = d
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val ms = cal.timeInMillis
            return if (ms in (postedMillis - 14L * 86400_000L)..(postedMillis + 200L * 86400_000L)) ms else null
        }
        fun mins(k: String): Int? {
            val s = (o[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val p = s.split(":").mapNotNull { it.toIntOrNull() }
            if (p.size < 2 || p[0] !in 0..23 || p[1] !in 0..59) return null
            return p[0] * 60 + p[1]
        }
        val venue = (o["venue"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
        val summary = (o["summary"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.take(700) ?: kind.title
        return DailyDraft(kind, day("classDate"), mins("startTime"), day("newDate"), mins("newStartTime"), venue, summary)
    }
}

// MARK: - Offline keyword fallback

object DailyRules {
    private val cancelRe = Regex("""cancel|no class|no lecture|no lab|dibatal|tiada kelas|tiada kuliah""", RegexOption.IGNORE_CASE)
    private val onlineRe = Regex("""\bonline\b|\bzoom\b|google meet|\bteams\b|\bwebex\b|atas talian|dalam talian|asynchronous""", RegexOption.IGNORE_CASE)
    private val reschedRe = Regex("""reschedul|postpone|moved to|shifted to|replacement|\bganti|ditunda|ditangguh""", RegexOption.IGNORE_CASE)
    private val venueRe = Regex("""new venue|venue changed|moved to room|pindah|tukar tempat""", RegexOption.IGNORE_CASE)

    fun classify(title: String, text: String, postedMillis: Long): List<DailyDraft> {
        val whole = "$title. $text".trim()
        val kind = when {
            cancelRe.containsMatchIn(whole) -> DailyKind.CANCELLED
            reschedRe.containsMatchIn(whole) -> DailyKind.RESCHEDULED
            onlineRe.containsMatchIn(whole) -> DailyKind.ONLINE
            venueRe.containsMatchIn(whole) -> DailyKind.VENUE
            else -> return emptyList()
        }
        val summary = whole.replace(Regex("\\s+"), " ").trim().take(260)
        return listOf(DailyDraft(kind = kind, classDateMillis = postedMillis, summary = summary))
    }

    fun matchCourse(hint: String, courses: List<Course>): Course? {
        val normHint = hint.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (normHint.isEmpty()) return null
        val compact = normHint.replace(" ", "")
        return courses.firstOrNull { c ->
            val name = c.fullname.lowercase().replace(Regex("[^a-z0-9 ]"), " ").trim()
            val sn = (c.shortname ?: "").lowercase().replace(Regex("[^a-z0-9]"), "")
            (name.contains(normHint) || normHint.contains(name)) || (sn.length >= 4 && compact.contains(sn))
        }
    }
}
