package com.afiq.italeem

import android.net.Uri
import android.webkit.CookieManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max

object Site {
    const val URL = "https://italeemc.iium.edu.my"
    const val HOST = "italeemc.iium.edu.my"
}

val AppJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

class APIError(override val message: String, val code: String? = null) : Exception(message) {
    val isAuth: Boolean
        get() = code == "invalidtoken" || (code == "accessexception" && message.lowercase().contains("token"))
}

/** try { block() } but never swallow coroutine cancellation. */
inline fun <T> tryOrNull(block: () -> T): T? =
    try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

// MARK: - Debug log (only shown on the attendance page when loading fails)

object DebugLog {
    private val lines = mutableListOf<String>()
    @Synchronized fun add(s: String) { lines.add(s) }
    @Synchronized fun reset() { lines.clear() }
    @Synchronized fun text(): String = lines.joinToString("\n")
}

// MARK: - Cookies: OkHttp shares the WebView's cookie store, so a website login also serves the app's
// own page requests (this replaces the iOS syncCookies()).

object WebCookieJar : CookieJar {
    private val cm: CookieManager get() = CookieManager.getInstance()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (c in cookies) {
            var s = c.toString()
            // Moodle's session cookie is session-only; give it a real expiry so it survives relaunches
            if (c.name.startsWith("MoodleSession") && !c.persistent) s += "; Max-Age=604800"
            cm.setCookie(url.toString(), s)
        }
        cm.flush()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val raw = cm.getCookie(url.toString()) ?: return emptyList()
        return raw.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
    }
}

class HttpResult(val code: Int, val path: String, val bytes: ByteArray) {
    fun text(): String = String(bytes, Charsets.UTF_8)
}

// MARK: - Client

object MoodleAPI {
    @Volatile var token = ""
    @Volatile var privateToken: String? = null

    // Moodle's autologin function (and some pages) only work for requests whose User-Agent contains
    // "MoodleMobile", which is how the site recognises the official app.
    const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Mobile Safari/537.36 MoodleMobile"

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(WebCookieJar)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", UA).build())
        }
        .build()

    // Remembered across launches: Moodle enforces its 6-minute limit on the server, so a relaunch must
    // not forget that a key was just handed out.
    private var lastAutologin: Long
        get() = Prefs.plain.getLong("autologin.last", 0L)
        set(v) { Prefs.plain.edit().putLong("autologin.last", v).apply() }

    /** Seconds until Moodle will give out another auto-login key (0 = available now). 370s = safety margin. */
    val autologinWait: Long
        get() = max(0L, 370L - (System.currentTimeMillis() - lastAutologin) / 1000)

    suspend fun http(req: Request): HttpResult = withContext(Dispatchers.IO) {
        client.newCall(req).execute().use { r ->
            HttpResult(r.code, r.request.url.encodedPath, r.body?.bytes() ?: ByteArray(0))
        }
    }

    // Moodle wants arrays as key[0]=..., dicts as key[name]=...
    private fun flatten(v: Any?, prefix: String?, out: MutableList<Pair<String, String>>) {
        when (v) {
            null -> {}
            is Map<*, *> -> for ((k, x) in v) flatten(x, if (prefix != null) "$prefix[$k]" else k.toString(), out)
            is List<*> -> v.forEachIndexed { i, x -> flatten(x, "${prefix ?: ""}[$i]", out) }
            else -> if (prefix != null) out.add(prefix to v.toString())
        }
    }

    // Fields that hold HTML are left alone (they go through plainText later); everything else is entity-decoded
    private val htmlKeys = setOf("message", "intro", "summary", "description", "smallmessage",
        "fullmessage", "fullmessagehtml", "text", "content")

    private fun decodeEntities(v: Any?, key: String?): Any? = when (v) {
        is String -> if (key != null && key in htmlKeys) v else v.decodedEntities
        is JSONArray -> JSONArray().also { a -> for (i in 0 until v.length()) a.put(decodeEntities(v.get(i), key)) }
        is JSONObject -> JSONObject().also { o ->
            val keys = v.keys()
            while (keys.hasNext()) { val k = keys.next(); o.put(k, decodeEntities(v.get(k), k)) }
        }
        else -> v
    }

    /**
     * Every Moodle web-service call goes through here.
     *  - cache-only mode (a screen painting its saved copy): answer from disk, never the network
     *  - read-only call with a saved copy: wait for the site only as long as OfflineQuality allows (4 s, 1.5 s when the
     *    connection is slow, 1 s when unstable), then show the saved copy. The request keeps running in the
     *    background; when it lands it is saved and the open screens swap to it (OfflineCache.freshTick).
     *  - no saved copy, or a write: wait for the site as before
     */
    suspend fun raw(fn: String, params: Map<String, Any?> = emptyMap()): String {
        val mode = kotlin.coroutines.coroutineContext[OfflineMode]
        if (mode?.cacheOnly == true) {
            if (!OfflineCache.isCacheable(fn)) throw java.io.IOException("Not saved")
            return OfflineCache.fallback(fn, params) ?: throw NoSavedCopy()
        }
        val background = mode?.background == true
        // writes (submit, mark read, send ...) and uncacheable reads are never shared or answered from disk
        if (!OfflineCache.isCacheable(fn)) {
            return fetchLive(fn, params).also { if (!background) OfflineCache.markOnline() }
        }
        val key = OfflineCache.key(fn, params)
        val request = OfflineCache.join(key) { fetchLive(fn, params) }

        // a background job always waits for the site (it exists to refresh the saved copy); so does a call with nothing saved
        if (background || !OfflineCache.has(fn, params)) {
            return try {
                request.await().also { if (!background) OfflineCache.markOnline() }
            } catch (e: java.io.IOException) {
                if (background) throw e
                // no connection: use the last saved answer for read-only calls
                OfflineCache.fallback(fn, params)?.let { OfflineCache.showing = true; it } ?: throw e
            }
        }

        return try {
            val live = kotlinx.coroutines.withTimeoutOrNull(OfflineQuality.waitLimitMs) { request.await() }
            if (live != null) {
                OfflineCache.markOnline()
                live
            } else {
                // too slow: saved copy now, the late answer is saved when it arrives and screens swap to it
                val old = OfflineCache.fallback(fn, params)
                if (old != null) {
                    OfflineCache.markStale(key)
                    OfflineCache.showing = true
                    old
                } else request.await()
            }
        } catch (e: java.io.IOException) {
            OfflineCache.fallback(fn, params)?.let { OfflineCache.showing = true; it } ?: throw e
        }
    }

    /** The real request. Runs in the app scope so that a late answer is still saved after the screen is gone. */
    private suspend fun fetchLive(fn: String, params: Map<String, Any?>): String {
        val items = mutableListOf("wstoken" to token, "wsfunction" to fn, "moodlewsrestformat" to "json")
        flatten(params, null, items)
        val fb = FormBody.Builder()
        items.forEach { fb.add(it.first, it.second) }
        val req = Request.Builder().url("${Site.URL}/webservice/rest/server.php").post(fb.build()).build()
        val t0 = System.nanoTime()
        val res = try {
            http(req)
        } catch (e: java.io.IOException) {
            OfflineQuality.recordFailure()
            throw e
        }
        if (res.code >= 500 && OfflineCache.isCacheable(fn)) {   // a read that the server fumbled: the saved copy is used instead
            OfflineQuality.recordFailure()
            throw java.io.IOException("Server error (HTTP ${res.code})")
        }
        OfflineQuality.record((System.nanoTime() - t0) / 1e9, res.bytes.size)
        val body = res.text()
        val t = body.trim()
        if (!(t.startsWith("{") || t.startsWith("["))) return body
        val obj: Any = try {
            if (t.startsWith("{")) JSONObject(t) else JSONArray(t)
        } catch (e: JSONException) { return body }
        if (obj is JSONObject && (obj.has("exception") || obj.has("errorcode"))) {
            throw APIError(
                if (obj.has("message")) obj.optString("message") else "Request failed",
                if (obj.has("errorcode")) obj.optString("errorcode") else null
            )
        }
        val out = decodeEntities(obj, null).toString()
        OfflineCache.live(fn, params, out)
        return out
    }

    suspend inline fun <reified T> call(fn: String, params: Map<String, Any?> = emptyMap()): T =
        AppJson.decodeFromString(raw(fn, params))

    suspend fun siteInfo(): SiteInfo = call("core_webservice_get_site_info")

    // File URLs need the token and the /webservice/ prefix
    fun fileURL(s: String): String {
        var str = s
        if (!str.contains("/webservice/pluginfile.php")) {
            str = str.replace("/pluginfile.php", "/webservice/pluginfile.php")
        }
        str += (if (str.contains("?")) "&" else "?") + "token=" + token
        return str
    }

    // Opens a normal website page already logged in. The key is single-use and Moodle rate-limits it to
    // once per 6 minutes; otherwise the web view's cookie session is used.
    suspend fun autologin(target: String, userid: Int, force: Boolean = false): String {
        val pt = privateToken
        if (pt == null) {
            DebugLog.add("autologin: no private token stored")
            return target
        }
        if (!force && autologinWait > 0) {
            DebugLog.add("autologin: skipped, cooldown ${autologinWait}s left")
            return target
        }
        return try {
            val r: AutoKey = call("tool_mobile_get_autologin_key", mapOf("privatetoken" to pt))
            lastAutologin = System.currentTimeMillis()
            IIUMLoginStore.recordLog("iTa'leem", "Auto sign-in", true)
            Uri.parse(r.autologinurl).buildUpon().clearQuery()
                .appendQueryParameter("userid", userid.toString())
                .appendQueryParameter("key", r.key)
                .appendQueryParameter("urltogo", target)
                .build().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // If Moodle says we're being rate-limited, remember that so we stop hammering it.
            val msg = (e.message ?: "").lowercase()
            if (msg.contains("cooldown") || msg.contains("minute") || msg.contains("wait") || msg.contains("too many")) {
                lastAutologin = System.currentTimeMillis()
            }
            IIUMLoginStore.recordLog("iTa'leem", "Auto sign-in failed", false)
            DebugLog.add("autologin: key request failed: ${e.message}")
            target
        }
    }

    // Username + password (accounts WITHOUT 2FA)
    suspend fun passwordLogin(user: String, pass: String): Session {
        val body = FormBody.Builder()
            .add("username", user).add("password", pass).add("service", "moodle_mobile_app").build()
        val data = http(Request.Builder().url("${Site.URL}/login/token.php").post(body).build()).text()
        val r = AppJson.decodeFromString<TokenResp>(data)
        if (r.token != null) return Session(r.token, r.privatetoken)
        throw APIError(r.error ?: "Login failed", r.errorcode)
    }

    // moodlemobile://token=BASE64(siteid:::token:::privatetoken)
    fun parseAuthRedirect(uri: Uri): Session? {
        val s = uri.toString()
        val i = s.indexOf("token=")
        if (i < 0) return null
        var b64 = Uri.decode(s.substring(i + 6))
        while (b64.length % 4 != 0) b64 += "="
        val dec = try { String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8) }
                  catch (e: IllegalArgumentException) { return null }
        val p = dec.split(":::")
        if (p.size < 2) return null
        return Session(p[1], p.getOrNull(2))
    }

    // ---- Course actions (star / remove from view) ----

    suspend fun setFavourite(courseId: Int, favourite: Boolean) {
        raw("core_course_set_favourite_courses",
            mapOf("courses" to listOf(mapOf("id" to courseId, "favourite" to if (favourite) 1 else 0))))
    }

    // "Removed from view" is stored by Moodle as a user preference, the same one the website uses.
    suspend fun setHidden(courseId: Int, hidden: Boolean, userid: Int) {
        val key = "block_myoverview_hidden_course_$courseId"
        if (hidden) {
            try {
                raw("core_user_update_user_preferences",
                    mapOf("userid" to userid, "preferences" to listOf(mapOf("type" to key, "value" to "1"))))
            } catch (e: APIError) {
                if (e.code != "invalidparameter") throw e
                raw("core_user_set_user_preferences",
                    mapOf("preferences" to listOf(mapOf("name" to key, "value" to "1", "userid" to userid))))
            }
            return
        }
        // Un-hiding = deleting the preference. Sites differ in how they accept that, so each form is tried in turn.
        val failures = mutableListOf<String>()
        for (label in listOf("update/no-value", "update/empty", "set/no-value")) {
            try {
                when (label) {
                    "update/no-value" -> raw("core_user_update_user_preferences",
                        mapOf("userid" to userid, "preferences" to listOf(mapOf("type" to key))))
                    "update/empty" -> raw("core_user_update_user_preferences",
                        mapOf("userid" to userid, "emptypreferences" to listOf(key)))
                    else -> raw("core_user_set_user_preferences",
                        mapOf("preferences" to listOf(mapOf("name" to key, "userid" to userid))))
                }
                return
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failures.add("$label: ${e.message}") }
        }
        throw APIError("Couldn't show this course again. " + failures.joinToString(" | "))
    }

    // The official Moodle app builds its attendance screen from this web-service call, which already includes the
    // totals (total sessions, maximum possible points / percentage).
    suspend fun attendanceMobileContent(cmid: Int, courseId: Int, userid: Int): String? {
        val args = mutableListOf(
            mapOf("name" to "cmid", "value" to cmid.toString()),
            mapOf("name" to "userid", "value" to userid.toString())
        )
        if (courseId > 0) args.add(mapOf("name" to "courseid", "value" to courseId.toString()))
        return try {
            val data = raw("tool_mobile_get_content",
                mapOf("component" to "mod_attendance", "method" to "mobile_course_view", "args" to args))
            val o = try { JSONObject(data) } catch (e: JSONException) {
                DebugLog.add("mobile content: unreadable reply"); return null
            }
            val sb = StringBuilder()
            val templates = o.optJSONArray("templates")
            if (templates != null) for (i in 0 until templates.length()) {
                sb.append(templates.optJSONObject(i)?.optString("html") ?: "").append("\n")
            }
            sb.append(o.optString("otherdata", ""))
            val out = sb.toString()
            DebugLog.add("mobile content: ${out.length} chars")
            if (out.isBlank()) null else out
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("mobile content failed: ${e.message}")
            null
        }
    }

    /** `allowAutologin = false` = only use the existing web session (cookies). Background work (the widget sync)
     *  must pass false so it never uses up Moodle's one-key-per-6-minutes auto-login allowance. */
    suspend fun fetchHTML(url: String, userid: Int, allowAutologin: Boolean = true): String? {
        suspend fun get(u: String, tag: String): String? = try {
            val r = http(Request.Builder().url(u).build())
            DebugLog.add("$tag: status ${r.code}, final path ${r.path}, ${r.bytes.size} bytes")
            if (r.path.contains("/login/")) {
                DebugLog.add("$tag: redirected to login")
                null
            } else r.text()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("$tag: request error $e")
            null
        }

        DebugLog.reset()
        DebugLog.add("fetching path ${Uri.parse(url).path}")
        get(url, "direct")?.let { return it }
        if (!allowAutologin) {
            DebugLog.add("no web session, auto-login not allowed here")
            return null
        }
        // Not forced: respects the 6-minute cooldown so we don't burn a request Moodle will reject
        val al = autologin(url, userid)
        DebugLog.add("autologin returned path ${Uri.parse(al).path}, same as input: ${al == url}")
        if (al != url) get(al, "autologin")?.let { return it }
        return null
    }

    // ---- Assignment submission ----
    // 1) upload to a draft area (returns the draft itemid), 2) save_submission, 3) optionally submit_for_grading

    suspend fun uploadDraft(file: File, itemid: Int): Int {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("token", token)
            .addFormDataPart("filearea", "draft")
            .addFormDataPart("itemid", itemid.toString())
            .addFormDataPart("file_1", file.name.replace("\"", "_"),
                file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        val text = http(Request.Builder().url("${Site.URL}/webservice/upload.php").post(body).build()).text().trim()
        try {
            if (text.startsWith("[")) {
                val id = JSONArray(text).optJSONObject(0)?.optInt("itemid", -1) ?: -1
                if (id >= 0) return id
            } else if (text.startsWith("{")) {
                val e = JSONObject(text).optString("error", "")
                if (e.isNotEmpty()) throw APIError(e)
            }
        } catch (e: JSONException) { /* fall through */ }
        throw APIError("Upload failed for ${file.name}")
    }

    // Downloads a file that is already part of the submission so it can be re-uploaded into a new draft.
    suspend fun downloadToTemp(f: FileRef): File {
        val s = f.fileurl ?: throw APIError("Bad file link")
        val r = http(Request.Builder().url(fileURL(s)).build())
        return withContext(Dispatchers.IO) {
            val dir = File(Prefs.appContext.cacheDir, "keep-" + UUID.randomUUID()).apply { mkdirs() }
            File(dir, (f.filename ?: "file").replace("/", "_")).apply { writeBytes(r.bytes) }
        }
    }

    // A draft item id that has no files in it: saving it clears the submitted files.
    fun emptyDraftId(): Int = (900_000_000..999_999_999).random()

    private fun throwIfWarnings(data: String) {
        val t = data.trim()
        if (!t.startsWith("[")) return
        val m = try { JSONArray(t).optJSONObject(0)?.optString("message", "") } catch (e: JSONException) { null }
        if (!m.isNullOrEmpty()) throw APIError(m.plainText)
    }

    suspend fun saveSubmission(assignId: Int, text: String?, draftItemId: Int?) {
        val pd = mutableMapOf<String, Any?>()
        if (text != null) pd["onlinetext_editor"] = mapOf("text" to text, "format" to 1, "itemid" to 0)
        if (draftItemId != null) pd["files_filemanager"] = draftItemId
        val data = raw("mod_assign_save_submission", mapOf("assignmentid" to assignId, "plugindata" to pd))
        throwIfWarnings(data)
    }

    suspend fun submitForGrading(assignId: Int) {
        val data = raw("mod_assign_submit_for_grading",
            mapOf("assignmentid" to assignId, "acceptsubmissionstatement" to 1))
        throwIfWarnings(data)
    }

    // Removes the student's own submission. Uses Moodle's remove-submission function; if the site does not
    // expose it to the mobile service, falls back to saving an empty submission (blank text, empty file area).
    suspend fun removeSubmission(assignId: Int, userid: Int, hasText: Boolean, hasFiles: Boolean) {
        try {
            val data = try {
                raw("mod_assign_remove_submission", mapOf("userid" to userid, "assignid" to assignId))
            } catch (e: APIError) {
                if (e.code != "invalidparameter") throw e
                raw("mod_assign_remove_submission", mapOf("userid" to userid, "assignmentid" to assignId))
            }
            val t = data.trim()
            if (t.startsWith("{")) {
                val o = JSONObject(t)
                val st = o.opt("status")
                if (st == false || st == 0) {
                    val m = o.optJSONArray("warnings")?.optJSONObject(0)?.optString("message")
                        ?: "Couldn't remove the submission"
                    throw APIError(m.plainText, "removefailed")
                }
            }
        } catch (e: APIError) {
            if (e.code == "removefailed") throw e
            saveSubmission(assignId, if (hasText) "" else null, if (hasFiles) emptyDraftId() else null)
        }
    }
}
