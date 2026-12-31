package com.afiq.italeem

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Translucent quick-capture entry point triggered by:
 *  - App shortcut / deep link: `italeem://capture` (reads newest screenshot)
 *  - Android share sheet: `ACTION_SEND` with images or `text/plain`
 * Classifies the announcement, saves it to Noticeboard, shows a confirmation Toast, and finishes.
 */
class NoticeboardCaptureActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val mediaPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            captureLatestScreenshot()
        } else {
            finishWithToast("Allow Photos/Media permission so iTa'leem can read your latest screenshot.")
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

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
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
                }
                if (uri == null) {
                    finishWithToast("Couldn't read shared image.")
                    return
                }
                toast("Reading screenshot\u2026")
                scope.launch { processImageUri(uri) }
            }
            i.action == Intent.ACTION_SEND && i.type == "text/plain" -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (text.isEmpty()) {
                    finishWithToast("No text to save.")
                    return
                }
                toast("Saving to Noticeboard\u2026")
                scope.launch { processText(text) }
            }
            else -> {
                // Deep link `italeem://capture` or app shortcut
                val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_IMAGES
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
                    captureLatestScreenshot()
                } else {
                    mediaPermLauncher.launch(perm)
                }
            }
        }
    }

    private fun captureLatestScreenshot() {
        toast("Reading latest screenshot\u2026")
        scope.launch {
            val uri = withContext(Dispatchers.IO) { findLatestScreenshotUri() }
            if (uri == null) {
                finishWithToast("No recent screenshot found.")
                return@launch
            }
            processImageUri(uri)
        }
    }

    private fun findLatestScreenshotUri(): Uri? {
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
            relCol
        )
        var fallback: Uri? = null
        try {
            contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val pathIdx = cursor.getColumnIndex(relCol)
                var checked = 0
                while (cursor.moveToNext() && checked < 25) {
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(collection, id)
                    if (fallback == null) fallback = uri
                    val name = cursor.getString(nameIdx).orEmpty().lowercase()
                    val rel = if (pathIdx >= 0) cursor.getString(pathIdx).orEmpty().lowercase() else ""
                    if (name.contains("screenshot") || rel.contains("screenshot")) {
                        return uri
                    }
                    checked++
                }
            }
        } catch (_: Exception) {
            return null
        }
        return fallback
    }

    private suspend fun processImageUri(uri: Uri) {
        val bytes = withContext(Dispatchers.IO) {
            runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        }
        if (bytes == null || bytes.isEmpty()) {
            finishWithToast("Couldn't read screenshot file.")
            return
        }
        runCatching {
            DailyInfoStore.loadIfNeeded()
            CourseCatalog.loadIfNeeded()
            val courses = CourseCatalog.courses
            val res = DailyInfoAI.classifyImage(bytes, courses.map { it.fullname })
            val matchedCourse = res?.courseHint?.let { DailyRules.matchCourse(it, courses) }
            val drafts = res?.drafts?.takeIf { it.isNotEmpty() }
                ?: res?.extractedText?.let { DailyRules.classify("", it, System.currentTimeMillis()) }
                ?: listOf(DailyDraft(DailyKind.NOTE, summary = res?.extractedText ?: "Screenshot notice"))
            val added = DailyInfoStore.addCaptured(drafts, matchedCourse, res?.extractedText ?: "")
            val first = added.firstOrNull()
            if (first != null) {
                val coursePart = first.courseName?.let { " \u00B7 $it" } ?: ""
                "Saved to Noticeboard: ${first.kind.title}$coursePart"
            } else {
                "No schedule change found."
            }
        }.onSuccess { msg ->
            finishWithToast(msg)
        }.onFailure {
            finishWithToast("Couldn't analyze screenshot.")
        }
    }

    private suspend fun processText(text: String) {
        runCatching {
            DailyInfoStore.loadIfNeeded()
            CourseCatalog.loadIfNeeded()
            val courses = CourseCatalog.courses
            val matchedCourse = DailyRules.matchCourse(text, courses)
            val now = System.currentTimeMillis()
            val aiDrafts = DailyInfoAI.classify(
                listOf(DailyInfoAI.Item(id = "share", course = matchedCourse?.subjectName.orEmpty(), postedMillis = now, title = "", text = text))
            )["share"]
            val drafts = aiDrafts?.takeIf { it.isNotEmpty() }
                ?: DailyRules.classify("", text, now)
            val added = DailyInfoStore.addCaptured(drafts, matchedCourse, text)
            val first = added.firstOrNull()
            if (first != null) {
                val coursePart = first.courseName?.let { " \u00B7 $it" } ?: ""
                "Saved to Noticeboard: ${first.kind.title}$coursePart"
            } else {
                "No schedule change found."
            }
        }.onSuccess { msg ->
            finishWithToast(msg)
        }.onFailure {
            finishWithToast("Couldn't save announcement.")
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
