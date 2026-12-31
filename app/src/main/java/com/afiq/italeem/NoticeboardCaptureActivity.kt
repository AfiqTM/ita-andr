package com.afiq.italeem

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Process-scoped runner so finishing/destroying the translucent [NoticeboardCaptureActivity]
 * never cancels the MediaStore read, Gemini API call, or Noticeboard save.
 */
private object NoticeboardCaptureRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun showToast(ctx: Context, msg: String, long: Boolean = true) {
        scope.launch(Dispatchers.Main) {
            Toast.makeText(ctx, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }

    fun captureLatestScreenshot(appCtx: Context) {
        scope.launch {
            var latestBytes: ByteArray? = null
            var foundFresh = false
            // Retry briefly in case Samsung Modes & Routines is still writing/indexing the screenshot.
            repeat(4) { attempt ->
                val msFound = findLatestScreenshot(appCtx)
                val fileFound = findLatestScreenshotFile()
                val msAge = msFound?.second ?: Long.MAX_VALUE
                val fileAge = fileFound?.second ?: Long.MAX_VALUE

                var bytes: ByteArray? = null
                var ageSec = Long.MAX_VALUE

                // If a file on disk is newer than MediaStore (e.g. emulator drag-drop / screenshot), scan & read it directly.
                if (fileFound != null && fileAge < msAge) {
                    val f = fileFound.first
                    runCatching { MediaScannerConnection.scanFile(appCtx, arrayOf(f.absolutePath), null, null) }
                    bytes = runCatching { if (f.canRead()) f.readBytes() else null }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) ageSec = fileAge
                }
                if ((bytes == null || bytes.isEmpty()) && msFound != null) {
                    bytes = runCatching {
                        appCtx.contentResolver.openInputStream(msFound.first)?.use { it.readBytes() }
                    }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) ageSec = msAge
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    latestBytes = bytes
                    if (ageSec <= 15L) {
                        foundFresh = true
                        return@repeat
                    }
                }
                if (attempt < 3) delay(700L)
            }
            val bytes = latestBytes
            if (bytes == null || bytes.isEmpty()) {
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                ) {
                    "Set Photos & Videos permission to 'Allow all' for iTa'leem."
                } else {
                    "No recent screenshot found."
                }
                showToast(appCtx, hint)
                return@launch
            }
            // If only an older screenshot existed after retrying, still process it.
            val _fresh = foundFresh
            processImageBytes(appCtx, bytes)
        }
    }

    fun processImageBytes(appCtx: Context, bytes: ByteArray) {
        scope.launch {
            runCatching {
                if (ServerGate.userToken.isEmpty() && MoodleAPI.token.isNotEmpty()) {
                    tryOrNull { ServerGate.verify(MoodleAPI.token) }
                }
                DailyInfoStore.loadIfNeeded()
                withTimeoutOrNull(4_000L) {
                    tryOrNull { CourseCatalog.loadIfNeeded() }
                }
                val courses = CourseCatalog.courses
                val res = DailyInfoAI.classifyImage(bytes, courses.map { it.fullname })
                val matchedCourse = res?.courseHint?.let { DailyRules.matchCourse(it, courses) }
                val drafts = res?.drafts?.takeIf { it.isNotEmpty() }
                    ?: res?.extractedText?.let { DailyRules.classify("", it, System.currentTimeMillis()) }
                    ?: listOf(DailyDraft(DailyKind.NOTE, summary = res?.extractedText ?: "Screenshot notice"))
                val added = withContext(Dispatchers.Main) {
                    DailyInfoStore.addCaptured(drafts, matchedCourse, res?.extractedText ?: "")
                }
                val first = added.firstOrNull()
                if (first != null) {
                    val coursePart = first.courseName?.let { " \u00B7 $it" } ?: ""
                    "Saved to Noticeboard: ${first.kind.title}$coursePart"
                } else {
                    "No schedule change found."
                }
            }.onSuccess { msg ->
                showToast(appCtx, msg)
            }.onFailure {
                showToast(appCtx, "Couldn't analyze screenshot.")
            }
        }
    }

    fun processText(appCtx: Context, text: String) {
        scope.launch {
            runCatching {
                if (ServerGate.userToken.isEmpty() && MoodleAPI.token.isNotEmpty()) {
                    tryOrNull { ServerGate.verify(MoodleAPI.token) }
                }
                DailyInfoStore.loadIfNeeded()
                withTimeoutOrNull(4_000L) {
                    tryOrNull { CourseCatalog.loadIfNeeded() }
                }
                val courses = CourseCatalog.courses
                val matchedCourse = DailyRules.matchCourse(text, courses)
                val now = System.currentTimeMillis()
                val aiDrafts = DailyInfoAI.classify(
                    listOf(
                        DailyInfoAI.Item(
                            id = "share",
                            course = matchedCourse?.subjectName.orEmpty(),
                            postedMillis = now,
                            title = "",
                            text = text
                        )
                    )
                )["share"]
                val drafts = aiDrafts?.takeIf { it.isNotEmpty() }
                    ?: DailyRules.classify("", text, now)
                val added = withContext(Dispatchers.Main) {
                    DailyInfoStore.addCaptured(drafts, matchedCourse, text)
                }
                val first = added.firstOrNull()
                if (first != null) {
                    val coursePart = first.courseName?.let { " \u00B7 $it" } ?: ""
                    "Saved to Noticeboard: ${first.kind.title}$coursePart"
                } else {
                    "No schedule change found."
                }
            }.onSuccess { msg ->
                showToast(appCtx, msg)
            }.onFailure {
                showToast(appCtx, "Couldn't save announcement.")
            }
        }
    }

    private fun findLatestScreenshot(appCtx: Context): Pair<Uri, Long>? {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_ADDED,
            relCol
        )
        val nowSec = System.currentTimeMillis() / 1000L
        var fallback: Pair<Uri, Long>? = null
        try {
            appCtx.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val addIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                val pathIdx = cursor.getColumnIndex(relCol)
                var checked = 0
                while (cursor.moveToNext() && checked < 25) {
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val added = if (addIdx >= 0) cursor.getLong(addIdx) else 0L
                    val ts = maxOf(mod, added)
                    val ageSec = if (ts > 0L) (nowSec - ts).coerceAtLeast(0L) else Long.MAX_VALUE
                    if (fallback == null) fallback = uri to ageSec
                    val name = cursor.getString(nameIdx).orEmpty().lowercase()
                    val rel = if (pathIdx >= 0) cursor.getString(pathIdx).orEmpty().lowercase() else ""
                    if (name.contains("screenshot") || rel.contains("screenshot")) {
                        return uri to ageSec
                    }
                    checked++
                }
            }
        } catch (_: Exception) {
            return null
        }
        return fallback
    }

    private fun findLatestScreenshotFile(): Pair<File, Long>? {
        val nowSec = System.currentTimeMillis() / 1000L
        val exts = setOf("png", "jpg", "jpeg", "webp")
        val screenshotDirs = listOf(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Screenshots"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots")
        )
        val cameraDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera")

        fun newestIn(dirs: List<File>): Pair<File, Long>? {
            var best: File? = null
            var bestMod = 0L
            for (d in dirs) {
                val files = runCatching { d.listFiles() }.getOrNull() ?: continue
                for (f in files) {
                    if (!f.isFile || !f.canRead()) continue
                    if (f.extension.lowercase() !in exts) continue
                    val m = f.lastModified()
                    if (m > bestMod) {
                        bestMod = m
                        best = f
                    }
                }
            }
            val b = best ?: return null
            val ageSec = if (bestMod > 0L) (nowSec - bestMod / 1000L).coerceAtLeast(0L) else Long.MAX_VALUE
            return b to ageSec
        }

        val ss = newestIn(screenshotDirs)
        if (ss != null && ss.second <= 60L) return ss
        val cam = newestIn(listOf(cameraDir))
        return when {
            ss != null && cam != null -> if (ss.second <= cam.second) ss else cam
            else -> ss ?: cam
        }
    }
}

/**
 * Translucent quick-capture entry point triggered by:
 *  - App shortcut / deep link: `italeem://capture` (reads newest screenshot)
 *  - Android share sheet: `ACTION_SEND` with images or `text/plain`
 * Hands off processing to [NoticeboardCaptureRunner] and finishes immediately so the
 * translucent window doesn't block touches or cancel the network call on destroy.
 */
class NoticeboardCaptureActivity : ComponentActivity() {

    private val mediaPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            toast("Reading latest screenshot\u2026")
            NoticeboardCaptureRunner.captureLatestScreenshot(applicationContext)
            finish()
        } else {
            val partial = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
            finishWithToast(
                if (partial) "Set Photos & Videos permission to 'Allow all' for iTa'leem."
                else "Allow Photos/Media permission so iTa'leem can read your latest screenshot."
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs.loadSite() == null) {
            finishWithToast("Sign in to iTa'leem first to save to Noticeboard.")
            return
        }
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) {
            finish()
            return
        }
        when {
            i.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    i.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: i.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (uri == null) {
                    finishWithToast("Couldn't read shared image.")
                    return
                }
                // Read bytes BEFORE finish() while temporary share URI read permission is still active.
                val bytes = runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
                if (bytes == null || bytes.isEmpty()) {
                    finishWithToast("Couldn't read shared image.")
                    return
                }
                toast("Reading screenshot\u2026")
                NoticeboardCaptureRunner.processImageBytes(applicationContext, bytes)
                finish()
            }
            i.action == Intent.ACTION_SEND && i.type == "text/plain" -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (text.isEmpty()) {
                    finishWithToast("No text to save.")
                    return
                }
                toast("Saving to Noticeboard\u2026")
                NoticeboardCaptureRunner.processText(applicationContext, text)
                finish()
            }
            else -> {
                // Deep link `italeem://capture` or app shortcut
                val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_IMAGES
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
                    toast("Reading latest screenshot\u2026")
                    NoticeboardCaptureRunner.captureLatestScreenshot(applicationContext)
                    finish()
                } else {
                    mediaPermLauncher.launch(perm)
                }
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    private fun finishWithToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
        finish()
    }
}
