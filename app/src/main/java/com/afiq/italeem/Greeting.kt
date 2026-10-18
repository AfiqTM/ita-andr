package com.afiq.italeem

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// MARK: - Greeting intro (port of GreetingBar in the iOS Themes.swift)
//
// "Hello, <name>" on the My courses tab plays an intro once per launch per theme, and it always leaves the way it came:
//  - Red Dead Redemption 2: a muzzle flash at the left edge, a bullet with a long trace crosses the whole row
//    (uncovering the text behind it) and flies off the right edge; the trace then fades out.
//  - Retro: Pac-Man chases a ghost across the row eating the dots under the text, which appears behind him; he eats
//    the power pellet at the end of the text, the ghost turns blue, and both run off the right edge.
//  - Terminal: the text is a grid of random symbols that lock into the letters one by one, left to right, behind a
//    block cursor that blinks a few times and fades out once the last letter has locked.
// Dark and Light have no intro. Skipped when the system animations are switched off.

/** Which themes already played their greeting in this launch (so changing tabs doesn't replay it) */
object GreetingPlayed { val themes = mutableSetOf<String>() }

private object Scramble {
    private val pool = "@#\$8*!%&?<>/\\|[]{}=+~^0123456789ABCDEF".toCharArray()

    /** Second at which the i-th letter (counting across both words) locks in */
    fun lockTime(i: Int): Double = 0.45 + i * 0.085 + ((i * 37) % 11) * 0.012

    fun make(text: String, offset: Int, elapsed: Double, dim: Color): AnnotatedString {
        val step = (max(elapsed, 0.0) * 22).toInt()            // symbols change about 22 times a second
        return buildAnnotatedString {
            text.forEachIndexed { k, ch ->
                val i = offset + k
                if (ch == ' ' || elapsed >= lockTime(i)) append(ch)
                else withStyle(SpanStyle(color = dim)) {
                    append(pool[(i * 7919 + step * 104729 + (step % 3) * 31) % pool.size])
                }
            }
        }
    }
}

private fun animationsOn(ctx: Context): Boolean =
    Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

@Composable
fun GreetingBar(hello: String, name: String, trailing: @Composable () -> Unit) {
    val theme = ThemeStore.theme
    key(theme) { GreetingBarFor(theme, hello, name, trailing) }   // a theme switch starts a fresh bar (and its intro)
}

@Composable
private fun GreetingBarFor(theme: AppTheme, hello: String, name: String, trailing: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val willPlay = remember {
        (theme == AppTheme.RED_DEAD || theme == AppTheme.RETRO || theme == AppTheme.TERMINAL) &&
            animationsOn(ctx) && theme.key !in GreetingPlayed.themes
    }
    var playing by remember { mutableStateOf(willPlay) }
    var started by remember { mutableStateOf(false) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var textSize by remember { mutableStateOf(IntSize.Zero) }
    var trailingW by remember { mutableIntStateOf(0) }

    val progress = remember { Animatable(0f) }   // Red Dead / Retro: 0 = before the start, 1 = the effect has left the row
    val flash = remember { Animatable(0f) }      // muzzle flash
    val fade = remember { Animatable(0f) }       // the effect's trace fading out
    val shake = remember { Animatable(0f) }      // recoil of the text when the shot is fired (dp)
    var clockNs by remember { mutableLongStateOf(0L) }          // frame clock, read while drawing (Pac-Man's mouth)
    var termElapsed by remember { mutableDoubleStateOf(0.0) }   // Terminal: seconds since the decode began
    var termRunning by remember { mutableStateOf(false) }
    var t0 by remember { mutableLongStateOf(0L) }

    val letters = hello.length + name.length

    // frame loop while the intro is on screen
    LaunchedEffect(playing) {
        var lastStep = -1
        while (playing) {
            withFrameNanos { now ->
                clockNs = now
                if (termRunning) {
                    if (t0 == 0L) t0 = now
                    val e = (now - t0) / 1e9
                    val step = (e * 20).toInt()
                    if (step != lastStep) { lastStep = step; termElapsed = e }
                }
            }
        }
    }

    // The name comes from the site info, which loads after the first frame, so read it fresh inside the effect
    val nameNow by rememberUpdatedState(name)

    // Start once the text has been measured (and, briefly, once the name has arrived).
    // Keyed on `playing` only: the old key also flipped with the text width, and a restart after `started` was set
    // left the intro stuck on its first frame forever. `finally` always ends the intro, and the timeout is a safety
    // net (it runs on delay(), not on the frame clock) so a stalled animation can never freeze the greeting.
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        try {
            withTimeoutOrNull(1500) { snapshotFlow { textSize.width }.first { it > 0 } }
            if (textSize.width == 0) return@LaunchedEffect          // never measured: skip the intro
            if (nameNow.isEmpty()) withTimeoutOrNull(1500) { snapshotFlow { nameNow }.first { it.isNotEmpty() } }
            val count = hello.length + nameNow.length
            started = true
            GreetingPlayed.themes.add(theme.key)
            delay(300)
            withTimeoutOrNull(8000) {
                when (theme) {
                    AppTheme.RED_DEAD -> {
                        // shot: flash and a little recoil, then the bullet crosses the row and leaves the screen
                        coroutineScope {
                            launch {
                                coroutineScope {
                                    launch { flash.animateTo(1f, tween(80, easing = LinearOutSlowInEasing)) }
                                    launch { shake.animateTo(-4f, tween(80, easing = LinearOutSlowInEasing)) }
                                }
                                launch { shake.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 630f)) }
                                flash.animateTo(0f, tween(350, easing = FastOutLinearInEasing))
                            }
                            launch { progress.animateTo(1f, tween(1700, easing = CubicBezierEasing(0.25f, 0.1f, 0.35f, 1f))) }
                            launch { delay(1700); fade.animateTo(1f, tween(600, easing = LinearOutSlowInEasing)) }
                            delay(2400)
                        }
                    }
                    AppTheme.RETRO -> {
                        progress.animateTo(1f, tween(2600, easing = LinearEasing))
                        delay(200)
                    }
                    else -> {
                        termRunning = true
                        delay(((Scramble.lockTime(count - 1) + 1.4) * 1000).toLong())
                    }
                }
            }
        } finally {
            playing = false
        }
    }

    val dim = Theme.accent.copy(alpha = 0.55f)
    val laneW = max(rowSize.width - trailingW, 0)

    Box(Modifier.fillMaxWidth().onSizeChanged { rowSize = it }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                    .onSizeChanged { textSize = it }
                    .drawWithContent {
                        // uncover the text behind the bullet / Pac-Man
                        if (playing && theme != AppTheme.TERMINAL && started) {
                            val lane = (laneW - 12.dp.toPx()).coerceAtLeast(0f)
                            val reveal = if (theme == AppTheme.RED_DEAD)
                                -14.dp.toPx() + progress.value * (lane + 90.dp.toPx()) - 6.dp.toPx()
                            else -26.dp.toPx() + progress.value * (lane + 70.dp.toPx()) + 13.dp.toPx()
                            clipRect(right = reveal.coerceIn(0f, size.width)) { this@drawWithContent.drawContent() }
                        } else if (playing && theme != AppTheme.TERMINAL) {
                            clipRect(right = 0f) { this@drawWithContent.drawContent() }
                        } else drawContent()
                    }
            ) {
                val scramble = playing && theme == AppTheme.TERMINAL
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    val size = if (theme == AppTheme.RETRO) 19 else 20
                    T(hello, Theme.muted, size, modifier = Modifier.alignByBaseline(), heading = true,
                        rich = if (scramble) Scramble.make(hello, 0, termElapsed, dim) else null)
                    T(name, Theme.accent, size, FontWeight.SemiBold, Modifier.alignByBaseline(), heading = true,
                        rich = if (scramble) Scramble.make(name, hello.length, termElapsed, dim) else null)
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.onSizeChanged { trailingW = it.width }) { trailing() }
        }

        if (playing) {
            Canvas(
                Modifier.matchParentSize()
                    // the canvas reaches 30 dp past the left edge so the muzzle flash isn't cut off
                    .layout { m, c ->
                        val pad = 30.dp.roundToPx()
                        val p = m.measure(Constraints.fixed(c.maxWidth + pad, c.maxHeight))
                        layout(c.maxWidth, c.maxHeight) { p.place(-pad, 0) }
                    }
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                val pad = 30.dp.toPx()
                val lane = (laneW - 12.dp.toPx()).coerceAtLeast(0f)
                translate(left = pad) {
                    when (theme) {
                        AppTheme.RED_DEAD -> gunshot(progress.value, flash.value, fade.value, lane)
                        AppTheme.RETRO -> pacman(progress.value, clockNs / 1e9, lane, textSize.width.toFloat())
                        else -> terminalCursor(termElapsed, letters, textSize.width.toFloat(), textSize.height.toFloat())
                    }
                }
                // everything fades out over the last 40 dp of the lane, so it dissolves before the chat icon
                val start = pad + max(lane - 40.dp.toPx(), 0f)
                val end = pad + lane
                if (end > start) drawRect(
                    Brush.horizontalGradient(0f to Color.Black, start / size.width to Color.Black, end / size.width to Color.Transparent, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }
}

// ---- Red Dead: muzzle flash + bullet with a trace ----

private fun DrawScope.gunshot(progress: Float, flash: Float, fade: Float, lane: Float) {
    val cy = size.height / 2
    val x = -14.dp.toPx() + progress * (lane + 90.dp.toPx())         // the bullet's centre; ends beyond the right edge
    val tail = (x + 14.dp.toPx()).coerceIn(0f, 260.dp.toPx())
    val a = 1f - fade
    if (tail > 1f) {
        val smoke = tail * 0.9f
        drawRoundRect(                                                // a fainter, wider smoke band under the trace
            Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFC8281C).copy(alpha = 0.25f * a)), startX = x - smoke, endX = x),
            Offset(x - smoke, cy - 4.5.dp.toPx()), Size(smoke, 9.dp.toPx()), CornerRadius(4.5.dp.toPx()))
        drawRoundRect(                                                // trace left behind the bullet
            Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFFE9B0).copy(alpha = 0.7f * a)), startX = x - tail, endX = x),
            Offset(x - tail, cy - 1.5.dp.toPx()), Size(tail, 3.dp.toPx()), CornerRadius(1.5.dp.toPx()))
    }
    drawRoundRect(                                                    // the bullet
        Brush.verticalGradient(listOf(Color(0xFFFFF3C9).copy(alpha = a), Color(0xFFC98A2B).copy(alpha = a)), startY = cy - 3.dp.toPx(), endY = cy + 3.dp.toPx()),
        Offset(x - 9.dp.toPx(), cy - 3.dp.toPx()), Size(18.dp.toPx(), 6.dp.toPx()), CornerRadius(3.dp.toPx()))
    if (flash > 0.01f) {                                              // muzzle flash: a spiky star at the left edge
        val r = 30.dp.toPx() * (0.35f + flash * 0.85f)
        val centre = Offset(0f, cy)
        val burst = Path()
        for (i in 0 until 18) {
            val ang = i * PI.toFloat() / 9f
            val rad = (if (i % 2 == 0) 1f else 0.42f) * r
            val px = centre.x + cos(ang) * rad
            val py = centre.y + sin(ang) * rad
            if (i == 0) burst.moveTo(px, py) else burst.lineTo(px, py)
        }
        burst.close()
        val al = flash * a
        drawPath(burst, Brush.radialGradient(
            listOf(Color.White.copy(alpha = al), Color(0xFFFFB02E).copy(alpha = al), Color(0xFFC8281C).copy(alpha = 0f)),
            center = centre, radius = r))
    }
}

// ---- Retro: Pac-Man chases a ghost across the row ----

private val PacYellow = Color(0xFFFFE628)

private fun DrawScope.pacman(progress: Float, t: Double, lane: Float, textW: Float) {
    val d = 26.dp.toPx()
    val cy = size.height / 2
    val x = -d + progress * (lane + 70.dp.toPx())                     // Pac-Man's left edge (ends beyond the right edge)
    val eaten = x + d * 0.5f
    val scared = eaten > textW                                        // after the power pellet
    val gx = if (scared) x + d * 1.6f else x + d * 1.9f               // the ghost runs ahead of him once it is blue
    val count = max((textW / 16.dp.toPx()).toInt(), 1)
    for (i in 0 until count) {                                        // the dots under the text
        val dx = i * 16.dp.toPx() + 8.dp.toPx()
        if (dx > eaten) drawRect(PacYellow, Offset(dx - 2.dp.toPx(), cy - 2.dp.toPx()), Size(4.dp.toPx(), 4.dp.toPx()))
    }
    if (eaten <= textW + 14.dp.toPx()) {                              // power pellet at the end of the text, blinking
        val on = sin(t * 9) > 0
        drawCircle(PacYellow.copy(alpha = if (on) 1f else 0.25f), 5.dp.toPx(), Offset(textW + 14.dp.toPx(), cy))
    }
    val mouth = (4 + 36 * abs(sin(t * 11))).toFloat()
    drawArc(PacYellow, mouth, 360f - 2 * mouth, true, Offset(x, cy - d / 2), Size(d, d))

    // the ghost: round head, three feet
    val gw = d * 0.92f
    val gy = cy - gw / 2 + (if (sin(t * 14) > 0) 0f else 1.dp.toPx())
    val body = Path().apply {
        moveTo(gx, gy + gw)
        lineTo(gx, gy + gw / 2)
        var a = 180.0
        while (a <= 360.0) {
            lineTo(gx + gw / 2 + (cos(a * PI / 180) * gw / 2).toFloat(), gy + gw / 2 + (sin(a * PI / 180) * gw / 2).toFloat())
            a += 10.0
        }
        lineTo(gx + gw, gy + gw)
        val f = gw / 3
        lineTo(gx + gw - f * 0.5f, gy + gw * 0.8f)
        lineTo(gx + gw - f, gy + gw)
        lineTo(gx + gw - f * 1.5f, gy + gw * 0.8f)
        lineTo(gx + gw - f * 2, gy + gw)
        lineTo(gx + gw - f * 2.5f, gy + gw * 0.8f)
        close()
    }
    val blue = Color(0xFF2A4BFF)
    drawPath(body, if (scared) blue else Color(0xFFFF4A3F))
    for (k in 0..1) {                                                 // eyes
        val ex = gx + 4.dp.toPx() + k * 11.dp.toPx()
        val ey = gy + 7.dp.toPx()
        drawOval(Color.White, Offset(ex, ey), Size(7.dp.toPx(), 8.dp.toPx()))
        drawCircle(if (scared) Color.White else blue, 1.75.dp.toPx(),
            Offset(ex + 3.5.dp.toPx() + (if (scared) 0f else 1.5.dp.toPx()), ey + 4.dp.toPx()))
    }
}

// ---- Terminal: a block cursor that moves along with the locking letters, then blinks a few times and fades out ----

private fun DrawScope.terminalCursor(e: Double, letters: Int, textW: Float, textH: Float) {
    val locked = (0 until letters).count { Scramble.lockTime(it) <= e }
    val after = e - Scramble.lockTime(letters - 1)
    val alpha = if (after < 0) 1.0
        else (if ((after / 0.25).toInt() % 2 == 0) 1.0 else 0.0) * ((1.3 - after) / 0.3).coerceIn(0.0, 1.0)
    if (alpha <= 0.0) return
    val h = max(textH * 0.8f, 14.dp.toPx())
    val x = textW * locked / max(letters, 1) + 2.dp.toPx()
    val top = (size.height - h) / 2
    val accent = Color(ThemeStore.theme.palette.accent or 0xFF000000L)
    drawRoundRect(accent.copy(alpha = (0.18 * alpha).toFloat()), Offset(x - 6.dp.toPx(), top - 6.dp.toPx()),   // glow
        Size(21.dp.toPx(), h + 12.dp.toPx()), CornerRadius(8.dp.toPx()))
    drawRect(accent.copy(alpha = alpha.toFloat()), Offset(x, top), Size(9.dp.toPx(), h))
}
