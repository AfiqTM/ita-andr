@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.app.Activity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import kotlinx.coroutines.withContext
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// MARK: - Themes (port of Palette / AppTheme / ThemeStore from the iOS app)

enum class CardStyle { GLOW, SOFT, TERMINAL, PIXEL, WESTERN }

private fun c(v: Long) = Color(0xFF000000L or v)

class Palette(
    val bg: Long, val surface: Long, val surface2: Long, val titleBar: Long, val line: Long,
    val txt: Long, val muted: Long, val accent: Long, val onAccent: Long,
    val green: Long, val red: Long, val amber: Long, val blue: Long,
    val glow: Long, val card: CardStyle
) {
    companion object {
        val dark = Palette(0x000000, 0x000000, 0x0b0b0b, 0x060606, 0x1c1c1c, 0xe6e6e6, 0x9a9a9a, 0xD2B48C, 0x000000,
            0x5fbf7f, 0xe0605a, 0xe0b050, 0x5a9be0, 0x1c1c1c, CardStyle.GLOW)
        val light = Palette(0xF7F4EF, 0xFFFFFF, 0xF1EDE6, 0xEEE9E0, 0xE3DDD2, 0x1F1B16, 0x6B6458, 0x8A6A3B, 0xFFFFFF,
            0x2C8A4B, 0xC23B35, 0x9A6A00, 0x2B6CB0, 0x000000, CardStyle.SOFT)
        val terminal = Palette(0x020805, 0x06120B, 0x0A1B11, 0x08160E, 0x15402A, 0xA9F5BC, 0x5FA777, 0x39FF6E, 0x02140A,
            0x39FF6E, 0xFF5C5C, 0xFFC83D, 0x4FB3FF, 0x0C3D20, CardStyle.TERMINAL)
        val retro = Palette(0x000000, 0x0E0D00, 0x1A1800, 0x141200, 0x5A5100, 0xF3EEC4, 0x9B9560, 0xFFE628, 0x000000,
            0x7CFF6B, 0xFF5A4F, 0xFFA928, 0x58B4FF, 0x4A4300, CardStyle.PIXEL)
        val redDead = Palette(0x020202, 0x080808, 0x101010, 0x050505, 0x2E100C, 0xE8E2D8, 0x8E8882, 0xC8281C, 0xFFFFFF,
            0x8FA35A, 0xFF5440, 0xFF8040, 0x7C9BB0, 0x000000, CardStyle.WESTERN)
        val notebook = Palette(0xFAFAFA, 0xFFFFFF, 0xF0F0F0, 0xEFEFEF, 0x0D0D0D, 0x111111, 0x777777, 0xF4C95D, 0x111111,
            0x2FBF7A, 0xE0483F, 0xE0A21E, 0x3A63D8, 0x0D0D0D, CardStyle.PIXEL)
    }
}

enum class AppTheme(
    val key: String, val title: String, val detail: String, val light: Boolean, val mono: Boolean,
    val palette: Palette, val covers: List<Pair<Long, Long>>
) {
    DARK("dark", "Default \u00B7 Dark", "True black with the tan accent. Easy on the eyes at night.", false, false, Palette.dark,
        listOf(0x1b1712L to 0x3a2f22L, 0x14181cL to 0x2c3a46L, 0x1a1417L to 0x3d2a33L,
            0x121a16L to 0x263b2fL, 0x181510L to 0x4a3a22L, 0x15151cL to 0x302f4aL)),
    LIGHT("light", "Default \u00B7 Light", "Warm off-white with a deeper tan accent. Easier to read in bright light.", true, false, Palette.light,
        listOf(0xF1E8DAL to 0xE0CFB4L, 0xDFE8F0L to 0xC3D4E2L, 0xF0DFE5L to 0xE0C3CFL,
            0xDDECE3L to 0xBFD9C9L, 0xF2E9CFL to 0xE3CFA0L, 0xE2E2F1L to 0xC9C8E6L)),
    TERMINAL("terminal", "Terminal", "Terminal look: near-black, neon green, a monospaced font and a green glow.", false, true, Palette.terminal,
        listOf(0x03120AL to 0x0B3A1CL, 0x021512L to 0x0A3A35L, 0x0A1204L to 0x2A3F0AL,
            0x041208L to 0x0F4A24L, 0x02130FL to 0x0C4040L, 0x0A1005L to 0x1E3A12L)),
    NOTEBOOK("notebook", "Notebook \u00B7 Light", "Neo-brutalist: near-white page, thick black outlines, solid block shadows and a soft yellow accent.", true, false, Palette.notebook,
        listOf(0xB4B4B4L to 0x9E9E9EL, 0xC4A860L to 0xBB953AL, 0xC07F4CL to 0xB16129L,
            0xBC708AL to 0xAB4F6EL, 0x7084BDL to 0x4963ACL, 0x70AE90L to 0x3C976FL)),
    RETRO("retro", "Retro", "Old-school arcade: black and olive tiles, yellow accent, hard pixel edges and a pixel-style font.", false, true, Palette.retro,
        listOf(0x0E0D00L to 0x2B2700L, 0x0A0A0AL to 0x2A2A18L, 0x140A00L to 0x3D2600L,
            0x081000L to 0x24330AL, 0x100012L to 0x2E1A36L, 0x00101AL to 0x0A2E44L)),
    RED_DEAD("reddead", "Red Dead Redemption 2", "Rockstar-poster look: black and red, stencil-style caps headings, flat cards with a red banner strip.", false, false, Palette.redDead,
        listOf(0x030303L to 0x1A0605L, 0x050303L to 0x220706L, 0x030303L to 0x140404L,
            0x060303L to 0x260807L, 0x040404L to 0x1E0605L, 0x030202L to 0x160505L));

    val isArchived: Boolean get() = this == RETRO || this == RED_DEAD || this == NOTEBOOK
    val isNotebook: Boolean get() = this == NOTEBOOK

    // Photo covers: dimmed / tinted per theme (same values as the iOS app)
    val coverBrightness: Float get() = when (this) { DARK -> -0.2f; LIGHT -> 0f; TERMINAL -> -0.25f; NOTEBOOK -> -0.2f; RETRO -> -0.15f; RED_DEAD -> -0.4f }
    val coverSaturation: Float get() = when (this) { TERMINAL -> 0.6f; RETRO -> 0.9f; RED_DEAD -> 0.3f; else -> 1f }
    val coverTint: Long? get() = when (this) { TERMINAL -> 0x1FBF55; RETRO -> 0xFFE628; RED_DEAD -> 0xC4281C; else -> null }
    /** The star on a cover sits on a dark circle, so it needs a bright accent in every theme (white for Red Dead) */
    val onCoverAccent: Long get() = when (this) { TERMINAL -> Palette.terminal.accent; RETRO -> Palette.retro.accent; RED_DEAD -> 0xFFFFFF; else -> Palette.dark.accent }
}

/** The chosen theme. Reading `theme` inside a composable makes it redraw when the theme changes. */
object ThemeStore {
    var theme by mutableStateOf(AppTheme.DARK)
        private set

    fun load() {
        val k = Prefs.plain.getString("theme", null)
        val found = AppTheme.values().firstOrNull { it.key == k } ?: AppTheme.DARK
        theme = if (found.isArchived) AppTheme.DARK else found
    }

    fun select(t: AppTheme) {
        theme = t
        Prefs.plain.edit().putString("theme", t.key).apply()
        AppIcons.apply(Prefs.appContext, t)
    }
}

// Every colour reads from the palette of the chosen theme
object Theme {
    private val p: Palette get() = ThemeStore.theme.palette
    val bg: Color get() = c(p.bg)
    val surface: Color get() = c(p.surface)
    val surface2: Color get() = c(p.surface2)
    val titleBar: Color get() = c(p.titleBar)
    val line: Color get() = c(p.line)
    val softLine: Color get() = if (ThemeStore.theme.isNotebook) Color(0xFFDADADA) else c(p.line)
    val txt: Color get() = c(p.txt)
    val muted: Color get() = c(p.muted)
    val accent: Color get() = c(p.accent)
    /** Text / icons drawn on top of an accent-coloured background */
    val onAccent: Color get() = c(p.onAccent)
}

object Tone {
    val green: Color get() = c(ThemeStore.theme.palette.green)
    val red: Color get() = c(ThemeStore.theme.palette.red)
    val amber: Color get() = c(ThemeStore.theme.palette.amber)
    val blue: Color get() = c(ThemeStore.theme.palette.blue)
}

val PixelFamily = FontFamily(Font(R.font.pixel_regular, FontWeight.Normal), Font(R.font.pixel_bold, FontWeight.Bold))
// Chinese Rocks only ships one weight: map every weight to it so Compose never fakes a bold
val RocksFamily = FontFamily(
    Font(R.font.rocks_caps, FontWeight.Normal), Font(R.font.rocks_caps, FontWeight.Medium),
    Font(R.font.rocks_caps, FontWeight.SemiBold), Font(R.font.rocks_caps, FontWeight.Bold)
)
// San Francisco (SF Pro): Text cut for body sizes, Display cut for big titles
val SfTextFamily = FontFamily(
    Font(R.font.sf_text_regular, FontWeight.Normal), Font(R.font.sf_text_medium, FontWeight.Medium),
    Font(R.font.sf_text_semibold, FontWeight.SemiBold), Font(R.font.sf_text_bold, FontWeight.Bold),
    Font(R.font.sf_text_italic, FontWeight.Normal, FontStyle.Italic)
)
val SfDisplayFamily = FontFamily(
    Font(R.font.sf_display_regular, FontWeight.Normal), Font(R.font.sf_display_medium, FontWeight.Medium),
    Font(R.font.sf_display_semibold, FontWeight.SemiBold), Font(R.font.sf_display_bold, FontWeight.Bold),
    Font(R.font.sf_text_italic, FontWeight.Normal, FontStyle.Italic)
)

/** Font for body-sized text in the chosen theme (plain Text() and Material components use this). */
internal fun bodyFamily(t: AppTheme): FontFamily = when (t) {
    AppTheme.RETRO, AppTheme.TERMINAL -> FontFamily.Monospace
    AppTheme.RED_DEAD -> ZillaFamily
    else -> SfTextFamily
}

/** Font for headings / titles in the chosen theme. */
internal fun headingFamily(t: AppTheme): FontFamily = when (t) {
    AppTheme.RETRO -> PixelFamily
    AppTheme.TERMINAL -> FontFamily.Monospace
    AppTheme.RED_DEAD -> RocksFamily
    else -> SfDisplayFamily
}

/** Material's default text styles add 0.5sp of letter spacing and a 24sp line height to every size. That made all text
 *  wider and every pill / chip / row taller than on iOS, so both are reset: natural line height, no extra tracking. */
private fun androidx.compose.ui.text.TextStyle.themed(f: FontFamily) = copy(
    fontFamily = f, letterSpacing = 0.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified
)

/** Material typography with the theme's fonts, so every Text()/Button/TopAppBar follows the theme, not only T(). */
private fun themedTypography(t: AppTheme): Typography {
    val body = bodyFamily(t)
    val head = headingFamily(t)
    val d = Typography()
    return Typography(
        displayLarge = d.displayLarge.themed(head), displayMedium = d.displayMedium.themed(head),
        displaySmall = d.displaySmall.themed(head),
        headlineLarge = d.headlineLarge.themed(head), headlineMedium = d.headlineMedium.themed(head),
        headlineSmall = d.headlineSmall.themed(head),
        titleLarge = d.titleLarge.themed(head), titleMedium = d.titleMedium.themed(head),
        titleSmall = d.titleSmall.themed(head),
        bodyLarge = d.bodyLarge.themed(body), bodyMedium = d.bodyMedium.themed(body),
        bodySmall = d.bodySmall.themed(body),
        labelLarge = d.labelLarge.themed(body), labelMedium = d.labelMedium.themed(body),
        labelSmall = d.labelSmall.themed(body)
    )
}
val ZillaFamily = FontFamily(Font(R.font.zilla_medium, FontWeight.Normal), Font(R.font.zilla_bold, FontWeight.Bold))

@Composable
fun ITaleemTheme(content: @Composable () -> Unit) {
    val t = ThemeStore.theme
    val p = t.palette
    val view = LocalView.current
    SideEffect {
        val w = (view.context as? Activity)?.window
        if (w != null) androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = t.light
            isAppearanceLightNavigationBars = t.light
        }
    }
    val scheme = if (t.light) lightColorScheme(
        primary = c(p.accent), onPrimary = c(p.onAccent), background = c(p.bg), onBackground = c(p.txt),
        surface = c(p.surface), onSurface = c(p.txt), surfaceContainer = c(p.surface), surfaceContainerHigh = c(p.surface2),
        surfaceVariant = c(p.surface2), onSurfaceVariant = c(p.muted), outline = c(p.line)
    ) else darkColorScheme(
        primary = c(p.accent), onPrimary = c(p.onAccent), background = c(p.bg), onBackground = c(p.txt),
        surface = c(p.surface), onSurface = c(p.txt), surfaceContainer = c(p.surface), surfaceContainerHigh = c(p.surface2),
        surfaceVariant = c(p.surface2), onSurfaceVariant = c(p.muted), outline = c(p.line),
        secondaryContainer = c(p.surface2), onSecondaryContainer = c(p.accent)
    )
    MaterialTheme(colorScheme = scheme, typography = themedTypography(t), content = content)
}

// MARK: - Text helpers

private val entityRe = Regex("&(#[xX][0-9A-Fa-f]+|#[0-9]+|[A-Za-z]+);")
private val namedEntities = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "ndash" to "\u2013", "mdash" to "\u2014", "hellip" to "\u2026", "lsquo" to "\u2018",
    "rsquo" to "\u2019", "ldquo" to "\u201C", "rdquo" to "\u201D", "copy" to "\u00A9"
)

private fun String.decodeOnce(): String {
    if (!contains('&')) return this
    return entityRe.replace(this) { m ->
        val ent = m.groupValues[1]
        val rep: String? = when {
            ent.startsWith("#x") || ent.startsWith("#X") ->
                ent.drop(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
            ent.startsWith("#") ->
                ent.drop(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
            else -> namedEntities[ent]
        }
        rep ?: m.value
    }
}

/** "Foo &amp; Bar" -> "Foo & Bar" (Moodle HTML-encodes names; runs twice for double-encoded text).
 *  The result is also cleaned of characters the fonts draw as boxes / stripes (see [cleanGlyphs]). */
val String.decodedEntities: String
    get() {
        var s = this
        repeat(2) { val n = s.decodeOnce(); if (n == s) return s.cleanGlyphs(); s = n }
        return s.cleanGlyphs()
    }

// MARK: - Broken symbols
// Zero-width / direction marks, object-replacement and private-use characters pasted from Word / Teams, stray \r,
// and emoji newer than the phone's emoji font are drawn as boxes or stripes, so all text goes through here first.

private val glyphProbe = android.graphics.Paint()

private fun isRtl(cp: Int) = cp in 0x0590..0x08FF || cp in 0xFB1D..0xFDFF || cp in 0xFE70..0xFEFE

private fun isEmojiish(cp: Int) =
    cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF || cp == 0x2B50 || cp == 0x2B55 ||
        cp == 0xFE0F || cp == 0x200D

private fun needsClean(s: String): Boolean {
    for (ch in s) {
        val c = ch.code
        if (c < 0x20) { if (c != 0x0A && c != 0x09) return true; continue }
        if (c < 0x7F) continue
        if (c in 0x7F..0xA0 || c == 0xAD || c in 0x2000..0x206F && c != 0x2013 && c != 0x2014 && c != 0x2018 && c != 0x2019 &&
            c != 0x201C && c != 0x201D && c != 0x2022 && c != 0x2026 && c != 0x2032 && c != 0x2033 && c != 0x2039 && c != 0x203A) return true
        if (c == 0xFEFF || c == 0xFFFC || c == 0xFFFD || c in 0xE000..0xF8FF || c == 0x034F || c == 0x061C ||
            c == 0x115F || c == 0x1160 || c == 0x17B4 || c == 0x17B5 || c == 0x180E || c == 0x3000 || c == 0x3164 ||
            c == 0xFFA0 || c in 0xFE00..0xFE0F || Character.isSurrogate(ch) || c in 0x2300..0x27BF || c == 0x2B50 || c == 0x2B55) return true
    }
    return false
}

/** Removes / normalises characters that render as boxes. Plain text without any of them comes back untouched. */
fun String.cleanGlyphs(): String {
    if (isEmpty() || !needsClean(this)) return this
    val rtl = this.codePoints().anyMatch { isRtl(it) }
    val src = this.replace("\r\n", "\n").replace('\r', '\n')
    val sb = StringBuilder(src.length)
    var i = 0
    var prev = 0
    while (i < src.length) {
        val cp = src.codePointAt(i)
        i += Character.charCount(cp)
        val keep: Int? = when {
            cp == 0x0A || cp == 0x09 -> cp
            cp == 0x85 -> 0x0A
            cp < 0x20 || cp in 0x7F..0x9F -> null
            cp == 0x2028 || cp == 0x2029 -> 0x0A
            cp == 0x00A0 || cp in 0x2000..0x200A || cp == 0x202F || cp == 0x205F || cp == 0x3000 -> 0x20
            cp == 0xAD || cp == 0x200B || cp in 0x2060..0x2064 || cp == 0xFEFF || cp == 0xFFFC || cp == 0xFFFD -> null
            cp in 0xE000..0xF8FF || cp == 0x034F || cp == 0x115F || cp == 0x1160 || cp == 0x17B4 || cp == 0x17B5 ||
                cp == 0x180E || cp == 0x3164 || cp == 0xFFA0 || cp in 0x206A..0x206F -> null
            cp == 0x200C -> if (rtl) cp else null
            cp == 0x200D -> if (isEmojiish(prev)) cp else null
            cp == 0x200E || cp == 0x200F || cp == 0x061C || cp in 0x202A..0x202E || cp in 0x2066..0x2069 -> if (rtl) cp else null
            cp in 0xFE00..0xFE0F -> if (isEmojiish(prev)) cp else null
            else -> cp
        }
        if (keep != null) { sb.appendCodePoint(keep); prev = keep }
    }
    var out = sb.toString()
    if (out.codePoints().anyMatch { isEmojiish(it) }) out = dropUnrenderable(out)
    return out
}

/** Emoji / symbols the phone cannot draw would show as boxes: drop them (or keep just the base emoji). */
private fun dropUnrenderable(s: String): String {
    val bi = android.icu.text.BreakIterator.getCharacterInstance()
    bi.setText(s)
    val out = StringBuilder(s.length)
    var start = bi.first()
    var end = bi.next()
    while (end != android.icu.text.BreakIterator.DONE) {
        val g = s.substring(start, end)
        val cp0 = g.codePointAt(0)
        var emoji = false
        var k = 0
        while (k < g.length) { val c = g.codePointAt(k); if (isEmojiish(c)) emoji = true; k += Character.charCount(c) }
        if (!emoji) out.append(g)
        else if (synchronized(glyphProbe) { glyphProbe.hasGlyph(g) }) out.append(g)
        else {
            val base = String(Character.toChars(cp0))
            if (isEmojiish(cp0) && cp0 != 0xFE0F && cp0 != 0x200D && synchronized(glyphProbe) { glyphProbe.hasGlyph(base) }) out.append(base)
        }
        start = end
        end = bi.next()
    }
    return out.toString()
}

private val htmlTagRe = Regex("<[a-z/][^>]*>", RegexOption.IGNORE_CASE)
private val brTagRe = Regex("[ \\t\\r\\n]*<br\\s*/?>[ \\t\\r\\n]*", RegexOption.IGNORE_CASE)
private val paraCloseRe = Regex("[ \\t\\r\\n]*</(?:p|h[1-6]|blockquote)>[ \\t\\r\\n]*", RegexOption.IGNORE_CASE)
private val lineCloseRe = Regex("[ \\t\\r\\n]*</(?:div|li|tr)>[ \\t\\r\\n]*", RegexOption.IGNORE_CASE)
private val blockOpenRe = Regex("<(?:p|div|li|ul|ol|h[1-6]|blockquote|tr)(?:\\s[^>]*)?>[ \\t\\r\\n]*", RegexOption.IGNORE_CASE)
private val trailSpaceBeforeNlRe = Regex("[ \\t\\u00A0]+(?=\\n)")
private val blankLineSpaceRe = Regex("(?<=\\n)[ \\t\\u00A0]+(?=\\n)")
private val multiNlRe = Regex("\\n{3,}")

private fun normalizeHtmlBlocks(s: String): String {
    var out = s.replace("\r\n", "\n").replace("\r", "\n")
    if (htmlTagRe.containsMatchIn(out)) {
        out = out
            .replace(brTagRe, "\n")
            .replace(paraCloseRe, "\n\n")
            .replace(lineCloseRe, "\n")
            .replace(blockOpenRe, "")
    }
    return out
}

private fun collapseBlankLines(s: String): String =
    s.replace(trailSpaceBeforeNlRe, "")
        .replace(blankLineSpaceRe, "")
        .replace(multiNlRe, "\n\n")

val String.plainText: String
    get() {
        val s = normalizeHtmlBlocks(this).replace(Regex("<[^>]+>"), "").decodedEntities
        return collapseBlankLines(s).trim()
    }


// MARK: - Clickable links

private val urlRe = Regex("""(?i)\b((?:https?://|www\.)[^\s<>"']+)""")
private val anchorRe = Regex("""(?is)<a\s[^>]*?href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""")
private val trailPunct = ".,;:!?)]}'\"\u201D\u2019"

private fun linkStyle(color: Color) = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))

private fun normUrl(u: String): String = if (u.startsWith("www.", true)) "https://$u" else u

/** Appends [text] to the builder, turning bare URLs (http://, https://, www.) into tappable links */
private fun AnnotatedString.Builder.appendLinked(text: String, color: Color) {
    var last = 0
    for (m in urlRe.findAll(text)) {
        var url = m.groupValues[1]
        // drop trailing punctuation that belongs to the sentence, not the link
        while (url.isNotEmpty() && url.last() in trailPunct) url = url.dropLast(1)
        if (url.length < 5) continue
        append(text.substring(last, m.range.first))
        withLink(LinkAnnotation.Url(normUrl(url), linkStyle(color))) { append(url) }
        last = m.range.first + url.length
    }
    append(text.substring(last))
}

/** Plain text with every bare URL made clickable */
fun String.linkified(color: Color): AnnotatedString = buildAnnotatedString { appendLinked(this@linkified, color) }

val String.hasLink: Boolean get() = contains("http", true) || contains("www.", true)

/** Moodle HTML -> text that keeps links: <a href> anchors become clickable (even when the label is not the URL),
 *  and bare URLs in the remaining text are linkified too. */
fun String.richHtml(color: Color): AnnotatedString {
    fun strip(t: String) = collapseBlankLines(t.replace(Regex("<[^>]+>"), "").decodedEntities)
    val src = normalizeHtmlBlocks(this)
    var trailingNls = 0
    fun trackTrailing(t: String) {
        if (t.isEmpty()) return
        var c = 0
        var i = t.length - 1
        while (i >= 0 && t[i] == '\n') { c++; i-- }
        trailingNls = if (i < 0) (trailingNls + c).coerceAtMost(2) else c.coerceAtMost(2)
    }
    fun clampLeading(t: String): String {
        val allowed = (2 - trailingNls).coerceAtLeast(0)
        var n = 0
        while (n < t.length && t[n] == '\n') n++
        return if (n > allowed) t.substring(n - allowed) else t
    }
    val out = buildAnnotatedString {
        var last = 0
        for (m in anchorRe.findAll(src)) {
            val before = clampLeading(strip(src.substring(last, m.range.first)))
            appendLinked(before, color)
            trackTrailing(before)
            val href = m.groupValues[1].decodedEntities.trim()
            val label = strip(m.groupValues[2]).trim().ifEmpty { href }
            if (href.startsWith("http", true) || href.startsWith("www.", true) || href.startsWith("mailto:", true))
                withLink(LinkAnnotation.Url(normUrl(href), linkStyle(color))) { append(label) }
            else append(label)
            trackTrailing(label)
            last = m.range.last + 1
        }
        val after = clampLeading(strip(src.substring(last)))
        appendLinked(after, color)
    }
    return out.trim()
}

private fun AnnotatedString.trim(): AnnotatedString {
    val t = text
    val a = t.indexOfFirst { !it.isWhitespace() }
    if (a < 0) return AnnotatedString("")
    val b = t.indexOfLast { !it.isWhitespace() } + 1
    return subSequence(a, b)
}

/** Text composable for raw Moodle HTML: shows it as plain text with tappable links */
@Composable
fun HT(
    html: String,
    color: Color = Theme.txt,
    size: Int = 15,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    linkColor: Color = Theme.accent
) = T("", color, size, modifier = modifier, maxLines = maxLines, rich = html.richHtml(linkColor))

fun fmt(ts: Long?, time: Boolean = true): String {
    if (ts == null || ts <= 0) return "-"
    val f = if (time) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            else DateFormat.getDateInstance(DateFormat.MEDIUM)
    return f.format(Date(ts * 1000))
}

// MARK: - Modifiers

/** Card background in the style of the chosen theme: multi-layer soft BlurMaskFilter glow (Dark/Terminal)
 *  matching iOS GlowCard 1:1, soft shadow (Light), hard offset block (Notebook/Retro), red banner strip (Red Dead). */
fun Modifier.glowCard(radius: Dp = 14.dp, compact: Boolean = false): Modifier {
    val theme = ThemeStore.theme
    val p = theme.palette
    val shape = RoundedCornerShape(radius)
    val g = c(p.glow)
    val line = c(p.line)
    val notebook = theme.isNotebook
    var m: Modifier = this
    when (p.card) {
        CardStyle.GLOW, CardStyle.TERMINAL -> m = m.drawBehind {
            val r = radius.toPx()
            // Calibrated to match iOS CoreAnimation Gaussian blur radii cleanly inside 16dp screen padding
            val layers = if (compact) {
                listOf(0.85f to 3.dp.toPx(), 0.45f to 7.dp.toPx())
            } else {
                listOf(0.85f to 3.dp.toPx(), 0.50f to 8.dp.toPx(), 0.25f to 14.dp.toPx())
            }
            val ctx = drawContext.canvas
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            for ((alpha, blur) in layers) {
                paint.color = android.graphics.Color.argb(
                    (alpha * 255).toInt(),
                    ((p.glow shr 16) and 0xFF).toInt(),
                    ((p.glow shr 8) and 0xFF).toInt(),
                    (p.glow and 0xFF).toInt()
                )
                paint.maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
                ctx.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
            }
        }
        CardStyle.SOFT -> m = m.drawBehind {
            val r = radius.toPx()
            val ctx = drawContext.canvas
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val layers = listOf(Triple(0.06f, 6.dp.toPx(), 2.dp.toPx()), Triple(0.04f, 18.dp.toPx(), 6.dp.toPx()))
            for ((alpha, blur, dy) in layers) {
                paint.color = android.graphics.Color.argb((alpha * 255).toInt(), 0, 0, 0)
                paint.maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
                ctx.nativeCanvas.drawRoundRect(0f, dy, size.width, size.height + dy, r, r, paint)
            }
        }
        CardStyle.PIXEL -> m = m.drawBehind {
            val off = if (notebook) 4.dp.toPx() else 3.dp.toPx()
            drawRoundRect(g, topLeft = Offset(off, off), size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx()))
        }
        CardStyle.WESTERN -> m = m.shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
    }
    m = m.clip(shape).background(c(p.surface))
    when (p.card) {
        CardStyle.GLOW -> {}
        CardStyle.PIXEL -> m = m.border(if (notebook) 2.5.dp else 2.dp, line, shape)
        CardStyle.WESTERN -> m = m.border(1.dp, line, shape).drawWithContent {
            drawContent()
            drawPath(tornBandPath(size.width, 9.dp.toPx()), c(p.accent))
        }
        else -> m = m.border(1.dp, line, shape)
    }
    return m
}

/** Matches iOS AssignCardModifier / QuizCardModifier: glowCard + 1dp subtle border in Dark glow mode. */
fun Modifier.assignCard(radius: Dp = 14.dp, border: Color = Theme.line): Modifier {
    val shape = RoundedCornerShape(radius)
    val isGlow = ThemeStore.theme.palette.card == CardStyle.GLOW
    return glowCard(radius).then(if (isGlow) Modifier.border(1.dp, border, shape) else Modifier)
}

/** Banner whose bottom edge is ragged like torn paper; fixed pattern, so it never changes between redraws */
fun tornBandPath(w: Float, h: Float): androidx.compose.ui.graphics.Path {
    var seed = 0xC0FFEEL
    fun next(): Float {
        seed = seed * 6364136223846793005L + 1442695040888963407L
        return (seed ushr 40).toFloat() / (1 shl 24).toFloat()
    }
    val p = androidx.compose.ui.graphics.Path()
    p.moveTo(0f, 0f); p.lineTo(w, 0f)
    var x = w
    p.lineTo(x, h * 0.6f)
    while (x > 0f) {
        x = maxOf(0f, x - (3f + next() * 7f) * (h / 9f))
        p.lineTo(x, h * (0.35f + next() * 0.65f))
    }
    p.close()
    return p
}

fun Modifier.bottomLine(color: Color = Theme.softLine): Modifier = drawBehind {
    drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
}

fun Modifier.topLine(color: Color = Theme.softLine): Modifier = drawBehind {
    drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}

/** Soft top fade mask matching iOS TopFadeMask so scrolling content melts smoothly below headers.
 *  Pass [amount] = 0f when scrolled to top so headers, buttons, and dates are never dimmed at rest. */
fun Modifier.headerTopFade(height: Dp = 24.dp, amount: Float = 1f): Modifier {
    val a = amount.coerceIn(0f, 1f)
    if (a <= 0.01f) return this
    return this
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val h = height.toPx()
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 1f - a),
                    0.45f to Color.Black.copy(alpha = 1f - 0.65f * a),
                    1f to Color.Black,
                    startY = 0f,
                    endY = h
                ),
                size = androidx.compose.ui.geometry.Size(size.width, h),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
        }
}

/** Soft horizontal edge fade mask for horizontally scrollable filter pills and tab rows. */
fun Modifier.horizontalEdgeFade(scroll: androidx.compose.foundation.ScrollState, width: Dp = 24.dp): Modifier {
    val max = scroll.maxValue
    val leftAmt = if (max > 0) (scroll.value / 24f).coerceIn(0f, 1f) else 0f
    val rightAmt = if (max > 0) ((max - scroll.value) / 24f).coerceIn(0f, 1f) else 0f
    if (leftAmt <= 0.01f && rightAmt <= 0.01f) return this
    return this
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = width.toPx().coerceAtMost(size.width / 2f)
            if (leftAmt > 0.01f) {
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 1f - leftAmt),
                        1f to Color.Black,
                        startX = 0f,
                        endX = w
                    ),
                    size = androidx.compose.ui.geometry.Size(w, size.height),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                )
            }
            if (rightAmt > 0.01f) {
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - rightAmt),
                        startX = size.width - w,
                        endX = size.width
                    ),
                    topLeft = Offset(size.width - w, 0f),
                    size = androidx.compose.ui.geometry.Size(w, size.height),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                )
            }
        }
}

// MARK: - Small building blocks

/**
 * Red Dead Redemption 2 font rules. Chinese Rocks is all caps, so it is only used for titles / sub-titles;
 * body text uses Zilla Slab (which has lowercase). A screen can override that:
 *  AUTO  - titles and sub-titles in Rocks, the rest in Zilla (default)
 *  ROCKS - everything in Rocks (My courses page, nav bar, messages list)
 *  BODY  - everything in Zilla except big titles (inside a course)
 */
enum class RdrFont { AUTO, ROCKS, BODY }
val LocalRdrFont = compositionLocalOf { RdrFont.AUTO }

@Composable
fun RdrFontScope(mode: RdrFont, content: @Composable () -> Unit) {
    val rdr = ThemeStore.theme == AppTheme.RED_DEAD
    CompositionLocalProvider(LocalRdrFont provides mode) {
        when {
            rdr && mode == RdrFont.ROCKS -> ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = RocksFamily), content)
            rdr && mode == RdrFont.BODY -> ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = ZillaFamily), content)
            else -> content()
        }
    }
}

private fun themedFont(size: Int, weight: FontWeight?, mono: Boolean, mode: RdrFont, headingOverride: Boolean?): FontFamily {
    val t = ThemeStore.theme
    val heading = size >= 20 || (size >= 15 && (weight ?: FontWeight.Normal) >= FontWeight.SemiBold)
    return when {
        t == AppTheme.RED_DEAD -> when (mode) {
            RdrFont.ROCKS -> RocksFamily
            RdrFont.BODY -> if (size >= 20 || headingOverride == true) RocksFamily else ZillaFamily
            RdrFont.AUTO -> if (headingOverride ?: heading) RocksFamily else ZillaFamily
        }
        mono -> FontFamily.Monospace
        heading -> headingFamily(t)
        else -> bodyFamily(t)
    }
}

@Composable
fun T(
    text: String,
    color: Color = Theme.txt,
    size: Int = 15,
    weight: FontWeight? = null,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    italic: Boolean = false,
    strike: Boolean = false,
    align: TextAlign? = null,
    mono: Boolean = false,
    heading: Boolean? = null,     // Red Dead only: force title (true) / body (false) font instead of guessing from size
    clip: Boolean = false,        // never wrap or add "...", just cut (nav bar labels)
    rich: androidx.compose.ui.text.AnnotatedString? = null,   // styled text (used by the Terminal greeting)
    linkColor: Color? = null,   // colour of tappable links inside plain text (default: theme accent)
    onLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null   // nav bar: shrink a label that does not fit
) {
    val rdrMode = LocalRdrFont.current
    val theme = ThemeStore.theme
    val fam = themedFont(size, weight, mono, rdrMode, heading)
    // same size / spacing tweaks as the iOS app: Chinese Rocks x1.1 with 0.9 pt tracking, Zilla Slab x1.08
    val scale = if (fam === RocksFamily) 1.1f else if (fam === ZillaFamily) 1.08f else 1f
    val isHeading = size >= 20 || (size >= 15 && (weight ?: FontWeight.Normal) >= FontWeight.SemiBold) || heading == true
    val d = LocalDensity.current
    val shadow = when {
        theme == AppTheme.TERMINAL && isHeading -> androidx.compose.ui.graphics.Shadow(Theme.accent.copy(alpha = 0.55f), blurRadius = with(d) { 4.dp.toPx() })
        theme == AppTheme.RETRO && fam === PixelFamily && isHeading ->
            androidx.compose.ui.graphics.Shadow(c(theme.palette.glow), Offset(with(d) { 2.dp.toPx() }, with(d) { 2.dp.toPx() }), 0f)
        else -> null
    }
    val fontPx = size * scale
    // natural line height for one line, a relaxed 1.28 for paragraphs (Material's default was 24sp for everything)
    val lh = if (maxLines != 1 && size >= 14) (fontPx * 1.28f).sp else androidx.compose.ui.unit.TextUnit.Unspecified
    val base = if (shadow != null) LocalTextStyle.current.copy(shadow = shadow) else LocalTextStyle.current
    val ls = when {
        fam === RocksFamily -> 0.9.sp
        fam === SfTextFamily || fam === SfDisplayFamily -> (-0.25).sp
        else -> 0.sp
    }
    val style = base.copy(lineHeight = lh, letterSpacing = ls)
    val common = Triple(text.decodedEntities, fontPx.sp, ls)
    val shown = rich ?: if (!clip && common.first.hasLink) common.first.linkified(linkColor ?: Theme.accent) else null
    if (shown != null) Text(
        shown, color = color, fontSize = common.second, fontWeight = weight, modifier = modifier,
        maxLines = maxLines, softWrap = !clip, letterSpacing = common.third, style = style,
        overflow = if (clip || maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        fontFamily = fam, onTextLayout = onLayout ?: {}
    ) else Text(
        text = common.first, color = color, fontSize = common.second, fontWeight = weight, modifier = modifier,
        maxLines = maxLines, softWrap = !clip, letterSpacing = common.third, style = style,
        overflow = if (clip || maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
        textAlign = align,
        fontFamily = fam, onTextLayout = onLayout ?: {}
    )
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(8.dp), Alignment.Center) {
        CircularProgressIndicator(color = Theme.accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
fun CountBadge(n: Int, color: Color = Theme.accent) {
    Text(
        n.toString(), color = Theme.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(CircleShape).background(color).padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
fun AccentButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Theme.accent, contentColor = Theme.onAccent,
            disabledContainerColor = Theme.accent.copy(alpha = 0.35f), disabledContentColor = Theme.onAccent.copy(alpha = 0.6f)
        ),
        contentPadding = PaddingValues(vertical = 14.dp)
    ) { Text(text, fontWeight = FontWeight.Bold) }
}

@Composable
fun QuietButton(text: String, color: Color = Theme.txt, enabled: Boolean = true, modifier: Modifier = Modifier,
                onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = CircleShape,
        border = BorderStroke(1.dp, Theme.line),
        colors = ButtonDefaults.buttonColors(
            containerColor = Theme.surface2, contentColor = color,
            disabledContainerColor = Theme.surface2, disabledContentColor = color.copy(alpha = 0.4f)
        ),
        contentPadding = PaddingValues(vertical = 13.dp)
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

/** Plain text tabs ("All / In progress / ...") with the selected one in the accent colour. */
@Composable
fun <A> TextTabs(
    items: List<A>, selected: A, label: (A) -> String, onSelect: (A) -> Unit,
    trailing: (@Composable (A) -> Unit)? = null
) {
    val scroll = rememberScrollState()
    Row(Modifier.horizontalEdgeFade(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        for (i in items) {
            val on = i == selected
            Row(
                Modifier.clickable { onSelect(i) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                T(label(i), if (on) Theme.accent else Theme.txt, 15, FontWeight.Medium, heading = true)
                trailing?.invoke(i)
            }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (on) Theme.accent else Theme.surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { T(text, if (on) Theme.onAccent else Theme.txt, 14, FontWeight.SemiBold) }
}

/** Dark text field with the app's border treatment. */
@Composable
fun AppField(
    value: String, onChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, singleLine: Boolean = true, minLines: Int = 1, maxLines: Int = Int.MAX_VALUE,
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    invalid: Boolean = false, password: Boolean = false, container: Color = Theme.surface,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier,
        placeholder = { Text(placeholder, color = Theme.muted.copy(alpha = 0.7f)) },
        singleLine = singleLine, minLines = minLines, maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboard, keyboardActions = keyboardActions,
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
                               else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = shape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Theme.txt, unfocusedTextColor = Theme.txt,
            focusedContainerColor = container, unfocusedContainerColor = container,
            cursorColor = Theme.accent,
            focusedBorderColor = if (invalid) Tone.red.copy(alpha = 0.7f) else Theme.accent,
            unfocusedBorderColor = if (invalid) Tone.red.copy(alpha = 0.7f) else Theme.line
        )
    )
}

/** Pull-to-refresh wrapper (replaces SwiftUI's .refreshable). */
@Composable
fun CardSkeleton(count: Int = 3, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "skeleton")
    val alpha by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(count) {
            Column(
                Modifier.fillMaxWidth().glowCard().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.fillMaxWidth(0.55f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(Theme.surface2.copy(alpha = alpha)))
                Box(Modifier.fillMaxWidth(0.85f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(Theme.surface2.copy(alpha = alpha * 0.8f)))
                Box(Modifier.fillMaxWidth(0.4f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Theme.surface2.copy(alpha = alpha * 0.65f)))
            }
        }
    }
}

@Composable
fun Refreshable(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; try { withContext(OfflineModes.ForceLive) { onRefresh() } } finally { refreshing = false } } },
        modifier = modifier
    ) { content() }
}

/** Nav-bar title in the theme's own lettering (iOS: Chinese Rocks 28 / pixel bold / mono semibold / system semibold) */
@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier) {
    val s = title.decodedEntities
    val col = Theme.txt
    val d = LocalDensity.current
    when (ThemeStore.theme) {
        AppTheme.RED_DEAD -> Text(s, color = col, fontFamily = RocksFamily, fontSize = 26.sp, letterSpacing = 1.2.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        AppTheme.RETRO -> Text(s, color = col, fontFamily = PixelFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            style = LocalTextStyle.current.copy(shadow = androidx.compose.ui.graphics.Shadow(c(Palette.retro.glow), Offset(with(d) { 2.dp.toPx() }, with(d) { 2.dp.toPx() }), 0f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        AppTheme.TERMINAL -> Text(s, color = col, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
            style = LocalTextStyle.current.copy(shadow = androidx.compose.ui.graphics.Shadow(Theme.accent.copy(alpha = 0.6f), blurRadius = with(d) { 5.dp.toPx() })),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        else -> Text(s, color = col, fontFamily = SfDisplayFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
}

/** Pushed screen with a dark top bar, left-aligned 19sp bold title (matching iOS appHeader), optional subtitle, and back arrow. */
@Composable
fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Theme.bg,
        topBar = {
            TopAppBar(
                title = {
                    if (!subtitle.isNullOrEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            ScreenTitle(title)
                            Text(
                                subtitle,
                                color = Theme.muted,
                                fontFamily = SfTextFamily,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        ScreenTitle(title)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Ionicons.AutoMirrored.Filled.ArrowBack, "Back", tint = Theme.accent) }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Theme.bg, titleContentColor = Theme.txt, actionIconContentColor = Theme.accent
                )
            )
        },
        bottomBar = bottomBar,
        content = content
    )
}

val cardBorder: BorderStroke get() = BorderStroke(1.dp, Theme.line)
