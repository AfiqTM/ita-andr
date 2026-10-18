@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.UUID

/** One file the picker can share (the lecturer's attachments or the student's submitted files) */
class ShareItem(val id: String, val name: String, val url: String?)

/** Submitted files offered in the picker, and which of them start ticked */
class SharePick(val items: List<ShareItem>, val selected: Set<String>)

object Sharer {
    /** Opens Android's share sheet with the given files (Gemini and other apps appear in it). */
    fun present(ctx: Context, files: List<File>) {
        if (files.isEmpty()) return
        val uris = files.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", it) }
        val i = if (uris.size == 1) {
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(files[0].extension.lowercase()) ?: "*/*"
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        val clip = ClipData.newRawUri("files", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        i.clipData = clip
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(i, "Share")
        if (ctx !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
    }

    /** Downloads each file into the cache folder the FileProvider exposes (res/xml/file_paths.xml) */
    suspend fun download(ctx: Context, items: List<ShareItem>): List<File> {
        val out = mutableListOf<File>()
        for (f in items) {
            val u = f.url ?: continue
            val r = MoodleAPI.http(Request.Builder().url(MoodleAPI.fileURL(u)).build())
            if (r.code != 200) throw APIError("Download failed (HTTP ${r.code})")
            out.add(withContext(Dispatchers.IO) {
                val dir = File(ctx.cacheDir, "dl/share-" + UUID.randomUUID()).apply { mkdirs() }
                File(dir, f.name.replace(Regex("[^A-Za-z0-9._ -]"), "_")).apply { writeBytes(r.bytes) }
            })
        }
        return out
    }
}

/** Share icon button (same tap area as the iOS one) */
@Composable
fun ShareButton(label: String = "Share files", onClick: () -> Unit) {
    IconButton(onClick) { Icon(Icons.Filled.Share, label, tint = Theme.accent) }
}

@Composable
fun SharePickerSheet(items: List<ShareItem>, preselected: Set<String>? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(preselected ?: items.map { it.id }.toSet()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val allSelected = selected.size == items.size

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Theme.bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Share, null, tint = Theme.accent)
                T("Share", Theme.txt, 20, FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth().glowCard().clickable {
                selected = if (allSelected) emptySet() else items.map { it.id }.toSet()
            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (allSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                    tint = if (allSelected) Theme.accent else Theme.muted)
                T("Select all", Theme.txt, modifier = Modifier.weight(1f))
                T("${selected.size} of ${items.size}", Theme.muted, 12)
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).glowCard()) {
                items(items, key = { it.id }) { f ->
                    val on = f.id in selected
                    Row(Modifier.fillMaxWidth().clickable { selected = if (on) selected - f.id else selected + f.id }
                        .bottomLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                            tint = if (on) Theme.accent else Theme.muted)
                        T(f.name, Theme.txt, maxLines = 2, modifier = Modifier.weight(1f))
                    }
                }
            }
            error?.let { T(it, Tone.red.copy(alpha = 0.85f), 13) }
            if (busy) Spinner()
            AccentButton(if (busy) "Preparing\u2026" else if (selected.size == 1) "Share file" else "Share files",
                enabled = selected.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                scope.launch {
                    busy = true; error = null
                    try {
                        val files = Sharer.download(ctx, items.filter { it.id in selected })
                        if (files.isEmpty()) error = "Couldn't download the selected files."
                        else { Sharer.present(ctx, files); onDismiss() }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message }
                    busy = false
                }
            }
        }
    }
}
