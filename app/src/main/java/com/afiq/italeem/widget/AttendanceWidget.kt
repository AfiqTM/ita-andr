package com.afiq.italeem.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.afiq.italeem.AttendanceItem
import com.afiq.italeem.AttendanceSnapshot
import com.afiq.italeem.AttendanceStore
import com.afiq.italeem.MainActivity
import com.afiq.italeem.Prefs
import com.afiq.italeem.formatPercent
import java.text.DateFormat
import java.util.Date

private val bg = Color.Black
private val accent = Color(0xFFD2B48C)   // iTa'leem tan
private val txt = Color(0xFFE6E6E6)
private val muted = Color(0xFF9A9A9A)

class AttendanceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // (Prefs may not be initialised if the widget host wakes us before the Application ran)
        val snap = try { AttendanceStore.load() } catch (e: Exception) { null }
        provideContent { WidgetContent(snap) }
    }

    @androidx.compose.runtime.Composable
    private fun WidgetContent(snap: AttendanceSnapshot?) {
        val height = LocalSize.current.height.value
        val limit = (((height - 44f) / 22f).toInt()).coerceIn(1, 10)
        val compact = LocalSize.current.width.value < 200f

        Column(
            GlanceModifier.fillMaxSize().background(bg).padding(12.dp)
                .clickable(actionStartActivity(android.content.Intent(LocalContext.current, MainActivity::class.java)))
        ) {
            Text("MAX ATTENDANCE", style = TextStyle(color = ColorProvider(muted), fontSize = 10.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(4.dp))
            if (snap != null && snap.items.isNotEmpty()) {
                val shown = snap.items.take(limit)
                for (i in shown) Row(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        i.name, maxLines = 1,
                        style = TextStyle(color = ColorProvider(txt), fontSize = if (compact) 11.sp else 13.sp),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        formatPercent(i.percent),
                        style = TextStyle(color = ColorProvider(accent), fontSize = if (compact) 12.sp else 14.sp, fontWeight = FontWeight.Bold)
                    )
                }
                if (snap.items.size > shown.size) {
                    Text("+${snap.items.size - shown.size} more", style = TextStyle(color = ColorProvider(muted), fontSize = 10.sp))
                }
                if (!compact) {
                    Text(
                        "Updated " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snap.updated)),
                        style = TextStyle(color = ColorProvider(muted), fontSize = 9.sp)
                    )
                }
            } else {
                Text(
                    if (snap == null) "Open iTa'leem once to load your attendance." else "No subjects with attendance.",
                    style = TextStyle(color = ColorProvider(muted), fontSize = 12.sp)
                )
            }
        }
    }

    companion object {
        /** Re-draws every placed copy of the widget (no-op when none are placed). */
        suspend fun refreshAll() {
            try { AttendanceWidget().updateAll(Prefs.appContext) } catch (e: Exception) { /* ignore */ }
        }
    }
}

class AttendanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AttendanceWidget()
}
