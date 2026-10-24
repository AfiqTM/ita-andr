package com.afiq.italeem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// MARK: - Others > Academic Tools > Semester Resources (port of SemesterResources.swift)
// PDFs that ship inside the app (app/src/main/assets/semester/*.pdf). To update one, replace the file with the same name.

class SemesterResource(val id: String, val title: String, val subtitle: String, val icon: ImageVector) {
    /** The bundled PDF, copied once to the cache so it can be rendered and shared */
    fun file(ctx: Context): File? = try {
        val out = File(ctx.cacheDir, "dl").apply { mkdirs() }.let { File(it, "$id.pdf") }
        if (!out.exists() || out.length() == 0L) ctx.assets.open("semester/$id.pdf").use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        out
    } catch (e: Exception) { null }

    fun pages(ctx: Context): Int = try {
        file(ctx)?.let { f -> ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } } } ?: 0
    } catch (e: Exception) { 0 }

    companion object {
        val all = listOf(
            SemesterResource("academic_calendar", "Academic Calendar", "Semester I, 2026/2027 \u00B7 lectures, breaks and exams", Icons.Outlined.CalendarMonth),
            SemesterResource("weekly_calendar", "Weekly Calendar", "Week by week, 28 Sep 2026 \u2013 21 Feb 2027", Icons.Outlined.DateRange),
            SemesterResource("cs_study_plan", "CS Study Plan", "Computer Science programme structure (batch 241 and above)", Icons.Outlined.School)
        )
        fun find(id: String) = all.firstOrNull { it.id == id }
    }
}

@Composable
fun SemesterResourcesScreen(back: () -> Unit, go: Go) {
    val ctx = LocalContext.current
    DetailScaffold("Semester Resources", back) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("Semester I, 2026/2027", Theme.txt, 20, FontWeight.Bold)
                T("Calendars and your programme plan, saved in the app so they open with no internet.", Theme.muted, 13)
            }
            SemesterResource.all.forEach { r ->
                val pages by produceState(0, r) { value = withContext(Dispatchers.IO) { r.pages(ctx) } }
                Row(Modifier.fillMaxWidth().glowCard().clickable { go(PdfRoute(r.id, r.title)) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Theme.accent.copy(alpha = 0.14f)), Alignment.Center) {
                        Icon(r.icon, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(r.title, Theme.txt, 15, FontWeight.SemiBold)
                        T(r.subtitle, Theme.muted, 12)
                        if (pages > 0) T("PDF \u00B7 $pages page${if (pages == 1) "" else "s"}", Theme.accent, 11, FontWeight.SemiBold, Modifier.padding(top = 2.dp))
                    }
                    ThinChevron()
                }
            }
        }
    }
}

/** A bundled PDF, drawn page by page (PdfRenderer), with a share button */
@Composable
fun PdfScreen(asset: String, title: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val res = SemesterResource.find(asset)
    val file = remember(asset) { res?.file(ctx) }
    DetailScaffold(title, back, actions = {
        if (file != null) IconButton(onClick = { Sharer.present(ctx, listOf(file)) }) { Icon(Icons.Filled.Share, "Share", tint = Theme.accent) }
    }) { pad ->
        if (file == null) {
            Box(Modifier.padding(pad).fillMaxSize(), Alignment.Center) { T("This file is missing from the app.", Theme.muted) }
        } else PdfPages(file, Modifier.padding(pad).fillMaxSize())
    }
}

@Composable
private fun PdfPages(file: File, modifier: Modifier) {
    val renderer = remember(file) {
        try { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) } catch (e: Exception) { null }
    }
    DisposableEffect(renderer) { onDispose { try { renderer?.close() } catch (e: Exception) { } } }
    if (renderer == null) { Box(modifier, Alignment.Center) { T("Could not open this PDF.", Theme.muted) }; return }
    // PdfRenderer allows one open page at a time, so pages are drawn one after another
    val lock = remember(renderer) { Any() }
    BoxWithConstraints(modifier) {
        val widthPx = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth - 20.dp).roundToPx() }.coerceAtLeast(200)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed((0 until renderer.pageCount).toList()) { _, index ->
                val bmp by produceState<Bitmap?>(null, index, widthPx) {
                    value = withContext(Dispatchers.Default) {
                        synchronized(lock) {
                            try {
                                renderer.openPage(index).use { p ->
                                    val scale = 2f   // sharper than the screen so zoomed text stays readable
                                    val w = (widthPx * scale).toInt()
                                    val h = (w * p.height.toFloat() / p.width).toInt()
                                    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    b.eraseColor(AColor.WHITE)
                                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    b
                                }
                            } catch (e: Exception) { null }
                        }
                    }
                }
                val b = bmp
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.FillWidth)
                else Box(Modifier.fillMaxWidth().height(400.dp), Alignment.Center) { Spinner() }
            }
        }
    }
}
