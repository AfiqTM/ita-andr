package com.afiq.italeem

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

// MARK: - Theme polish (port of the iOS overlays and per-theme app icons)

/** CRT scanlines and a vignette over the whole app */
val AppTheme.scanlines: Boolean get() = this == AppTheme.TERMINAL

/** Aged-photograph vignette and film grain over the whole app */
val AppTheme.aged: Boolean get() = this == AppTheme.RED_DEAD

/** Drawn on top of the whole app; touches pass straight through (a Canvas takes no input). */
@Composable
fun ThemeOverlay() {
    // a web page is shown as the site made it: no scanlines / grain / vignette over it
    if (WebOverlay.pages > 0) return
    val t = ThemeStore.theme
    if (t.scanlines) ScanlineOverlay() else if (t.aged) AgedOverlay()
}

/** Faint CRT scanlines (a dark line every 3 dp) and darker screen corners */
@Composable
fun ScanlineOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 3.dp.toPx()
        val h = 1.dp.toPx()
        var y = 0f
        while (y < size.height) {
            drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(size.width, h))
            y += step
        }
        drawRect(Brush.radialGradient(
            0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
            center = center, radius = max(size.width, size.height) * 0.75f))
    }
}

private fun starPath(d: Float): Path {
    val r = d / 2
    val p = Path()
    for (i in 0 until 10) {
        val a = -PI.toFloat() / 2 + i * PI.toFloat() / 5
        val rr = if (i % 2 == 0) r else r * 0.42f
        val x = cos(a) * rr
        val y = sin(a) * rr
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    return p
}

/** Red Dead: faded red grunge stars over the page, a dark vignette and a fixed print-grain speckle */
@Composable
fun AgedOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val rnd = Random(0x9E3779B9)   // fixed sequence, so the grain doesn't change between redraws
        val w = size.width; val hgt = size.height
        // big faded stars, each worn away by dark speckles
        for (i in 0 until 9) {
            val d = (70 + rnd.nextFloat() * 110) * density
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * hgt
            val angle = rnd.nextFloat() * 90f
            translate(cx, cy) {
                rotate(angle, Offset.Zero) {
                    drawPath(starPath(d), Color(0xFFC8281C).copy(alpha = 0.04f + (i % 3) * 0.01f))
                }
            }
            repeat(26) {
                val r = (1 + rnd.nextFloat() * 3.5f) * density
                drawCircle(Color.Black.copy(alpha = 0.55f), r / 2,
                    Offset(cx + (rnd.nextFloat() - 0.5f) * d, cy + (rnd.nextFloat() - 0.5f) * d))
            }
        }
        repeat(500) {
            val r = (rnd.nextFloat() * 1.4f + 0.4f) * density
            drawCircle(Color.White.copy(alpha = 0.03f + rnd.nextFloat() * 0.04f), r / 2,
                Offset(rnd.nextFloat() * w, rnd.nextFloat() * hgt))
        }
        drawRect(Brush.radialGradient(
            0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f),
            center = center, radius = max(w, hgt) * 0.75f))
    }
}

// MARK: - App icon follows the theme (activity aliases in AndroidManifest.xml, one per theme)

object AppIcons {
    private const val PKG = "com.afiq.italeem"
    private const val DEFAULT = "IconDefault"

    private fun alias(t: AppTheme) = when (t) {
        AppTheme.DARK -> "IconDark"
        AppTheme.LIGHT, AppTheme.NOTEBOOK -> "IconLight"
        AppTheme.TERMINAL -> "IconTerminal"
        AppTheme.RETRO -> "IconRetro"
        AppTheme.RED_DEAD -> "IconRedDead"
    }

    /** "Change app icon with theme" switch at the top of the Themes screen (on by default) */
    var followsTheme: Boolean
        get() = Prefs.plain.getBoolean("app.iconFollowsTheme", true)
        set(v) { Prefs.plain.edit().putBoolean("app.iconFollowsTheme", v).apply() }

    fun apply(ctx: Context, theme: AppTheme) {
        val wanted = if (followsTheme) alias(theme) else DEFAULT
        if (Prefs.plain.getString("app.iconAlias", null) == wanted) return
        val pm = ctx.packageManager
        try {
            fun cn(n: String) = ComponentName(ctx.packageName, "$PKG.$n")
            // enable the new one first so the app always has a launcher entry, then switch the others off
            pm.setComponentEnabledSetting(cn(wanted), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (n in listOf(DEFAULT) + AppTheme.values().map { alias(it) }) {
                if (n != wanted) pm.setComponentEnabledSetting(cn(n), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            Prefs.plain.edit().putString("app.iconAlias", wanted).apply()
        } catch (e: Exception) { /* a failure just leaves the old icon */ }
    }
}
