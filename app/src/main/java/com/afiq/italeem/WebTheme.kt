package com.afiq.italeem

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse

/**
 * Web pages (the Website tab and every activity page) follow the app theme: the chosen theme's colours and fonts
 * are injected as CSS. The app's own font files are served to the page through shouldInterceptRequest from a fake
 * host, so the website really is drawn in Chinese Rocks / Zilla Slab / pixel / SF like the rest of the app.
 */
object WebTheme {
    private const val FONT_HOST = "italeem-fonts.invalid"

    private val fontFiles = mapOf(
        "rocks" to (R.font.rocks_caps to "font/ttf"),
        "zilla-r" to (R.font.zilla_medium to "font/ttf"), "zilla-b" to (R.font.zilla_bold to "font/ttf"),
        "pixel-r" to (R.font.pixel_regular to "font/ttf"), "pixel-b" to (R.font.pixel_bold to "font/ttf"),
        "sf-r" to (R.font.sf_text_regular to "font/otf"), "sf-m" to (R.font.sf_text_medium to "font/otf"),
        "sf-s" to (R.font.sf_text_semibold to "font/otf"), "sf-b" to (R.font.sf_text_bold to "font/otf"),
        "sfd-r" to (R.font.sf_display_regular to "font/otf"), "sfd-m" to (R.font.sf_display_medium to "font/otf"),
        "sfd-s" to (R.font.sf_display_semibold to "font/otf"), "sfd-b" to (R.font.sf_display_bold to "font/otf")
    )

    /** Serves the app's fonts to the page; null for every other request */
    fun intercept(ctx: Context, uri: Uri): WebResourceResponse? {
        if (uri.host != FONT_HOST) return null
        val (res, mime) = fontFiles[uri.lastPathSegment ?: return null] ?: return null
        return try {
            WebResourceResponse(mime, null, 200, "OK", mapOf("Access-Control-Allow-Origin" to "*"),
                ctx.resources.openRawResource(res))
        } catch (e: Exception) { null }
    }

    private fun hex(v: Long) = String.format("#%06X", v and 0xFFFFFF)
    private fun face(name: String, file: String, weight: Int, italic: Boolean = false) =
        "@font-face{font-family:'$name';src:url('https://$FONT_HOST/f/$file');font-weight:$weight;font-style:${if (italic) "italic" else "normal"}}"

    private fun css(t: AppTheme): String {
        val p = t.palette
        val bg = hex(p.bg); val surface = hex(p.surface); val surface2 = hex(p.surface2); val bar = hex(p.titleBar)
        val line = hex(p.line); val txt = hex(p.txt); val muted = hex(p.muted); val accent = hex(p.accent)
        val onAccent = hex(p.onAccent); val glow = hex(p.glow)
        val rgb = "${(p.accent shr 16) and 255},${(p.accent shr 8) and 255},${p.accent and 255}"
        val scheme = if (t.light) "light" else "dark"
        val mono = "ui-monospace,Menlo,Consolas,'Courier New',monospace"

        val faces: String; val body: String; val head: String; val extra: String
        when (t) {
            AppTheme.RED_DEAD -> {
                faces = face("ITA-Rocks", "rocks", 400) + face("ITA-Rocks", "rocks", 700) +
                    face("ITA-Zilla", "zilla-r", 400) + face("ITA-Zilla", "zilla-b", 700)
                body = "'ITA-Zilla',Georgia,serif"; head = "'ITA-Rocks',Impact,sans-serif"
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,.nav-link,.btn,th,legend,.badge,.sectionname,.activityname{letter-spacing:.06em;font-weight:400!important}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content{border-top:6px solid $accent!important;border-radius:12px!important;box-shadow:0 6px 18px rgba(0,0,0,.7)!important}
                body::after{content:"";position:fixed;inset:0;pointer-events:none;z-index:2147483000;background:radial-gradient(ellipse at center,transparent 45%,rgba(0,0,0,.75) 100%)}"""
            }
            AppTheme.RETRO -> {
                faces = face("ITA-Pixel", "pixel-r", 400) + face("ITA-Pixel", "pixel-b", 700)
                body = mono; head = "'ITA-Pixel',$mono"
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,.btn,th,legend,.badge,.sectionname{text-shadow:2px 2px 0 $glow}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content,.btn{border:2px solid $line!important;box-shadow:3px 3px 0 $glow!important}"""
            }
            AppTheme.TERMINAL -> {
                faces = ""
                body = mono; head = mono
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,.nav-link.active,.sectionname{text-shadow:0 0 6px rgba($rgb,.55)}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content{box-shadow:0 0 14px $glow!important}
                body::after{content:"";position:fixed;inset:0;pointer-events:none;z-index:2147483000;background:repeating-linear-gradient(to bottom,rgba(0,0,0,.16) 0,rgba(0,0,0,.16) 1px,transparent 1px,transparent 3px),radial-gradient(ellipse at center,transparent 55%,rgba(0,0,0,.35) 100%)}"""
            }
            else -> {
                faces = face("ITA-SF", "sf-r", 400) + face("ITA-SF", "sf-m", 500) + face("ITA-SF", "sf-s", 600) + face("ITA-SF", "sf-b", 700) +
                    face("ITA-SFD", "sfd-r", 400) + face("ITA-SFD", "sfd-m", 500) + face("ITA-SFD", "sfd-s", 600) + face("ITA-SFD", "sfd-b", 700)
                body = "'ITA-SF',-apple-system,Roboto,sans-serif"; head = "'ITA-SFD','ITA-SF',-apple-system,Roboto,sans-serif"
                extra = if (t.light) ".card,.block,.generalbox,.activity-item{box-shadow:0 2px 10px rgba(0,0,0,.06)!important}" else ""
            }
        }

        return """
$faces
:root{--amoled-bg:$bg;--amoled-surface:$surface;--amoled-surface-2:$surface2;--amoled-border:$line;
  --amoled-text:$txt;--amoled-muted:$muted;--amoled-accent:$accent;
  --bs-body-bg:$bg;--bs-body-color:$txt;--bs-border-color:$line;--bs-link-color:$accent;
  --bs-primary:$accent;--bs-primary-rgb:$rgb;--bs-secondary-color:$muted;--bs-emphasis-color:$txt;
  color-scheme:$scheme;accent-color:$accent}
html,body,#page,#page-wrapper,#page-content,#region-main,#region-main-box,#topofscroll,.main-inner,.drawers{background:$bg!important}
body,#region-main{color:$txt!important;font-family:$body!important}
input,select,textarea,button,.form-control,.form-select,.dropdown-item{font-family:$body!important}
h1,h2,h3,h4,h5,h6,legend,.card-title,.navbar,.nav-link,.nav-tabs .nav-link,.sectionname,.activityname,.page-header-headings,.btn,.badge,th,.breadcrumb-item,.block .card-title{font-family:$head!important}
.fa,.fas,.far,.fab,[class^="fa-"],[class*=" fa-"],.icon,i.icon{font-family:'Font Awesome 6 Free','Font Awesome 5 Free',FontAwesome!important}
.navbar,nav.navbar,.primary-navigation,.secondary-navigation,.drawer,.drawer-left,.drawer-right,.moremenu{background:$bg!important;border-color:transparent!important;box-shadow:none!important}
.card,.block,.box,.well,.list-group-item,.popover,.modal-content,.dropdown-menu,.generalbox,.activity-item,.course-content .section,.que .content,.que .info,.bg-white,.bg-light,.table-light{background:$surface!important;border-color:$line!important}
.card,.block,.well,.list-group-item,.popover,.modal-content,.dropdown-menu,.generalbox,.activity-item{color:$txt}
h1,h2,h3,h4,h5,h6,legend,.text-dark,.text-body,.card-title,.breadcrumb-item{color:$txt!important}
.text-muted,.text-secondary,small,.small,.dimmed_text,.text-black-50{color:$muted!important}
a:not(.btn):not(.nav-link):not(.dropdown-item):not(.page-link):not(.badge){color:$accent}
input,select,textarea,.form-control,.form-select,.custom-select,.input-group-text{background-color:$surface!important;color:$txt!important;border-color:$line!important}
.form-check-input{background-color:$surface!important;border-color:$line!important}
.form-check-input:checked{background-color:$accent!important;border-color:$accent!important}
.btn-primary,.btn-primary:hover,.btn-primary:focus,.btn-primary:active,.bg-primary{background:$accent!important;border-color:$accent!important;color:$onAccent!important}
.btn-primary *,.bg-primary *,.progress-bar *{color:$onAccent!important}
.btn-outline-primary,.btn-outline-primary:hover{background:transparent!important;border-color:$accent!important;color:$accent!important}
.btn-secondary,.btn-light,.btn-outline-secondary,.btn-default{background:$surface2!important;color:$txt!important;border-color:$line!important}
.btn-secondary *,.btn-light *,.btn-outline-secondary *,.btn-default *{color:$txt!important}
.btn-link{color:$accent!important}
.btn-check:checked+.btn,.btn.active,.btn:active{background:$accent!important;border-color:$accent!important;color:$onAccent!important}
.badge.bg-primary,.badge-primary{background:$accent!important;color:$onAccent!important}
.progress{background:$line!important}
.progress-bar{background:$accent!important;color:$onAccent!important}
.alert{background:$surface2!important;color:$txt!important;border-color:$line!important}
table,.table,.generaltable{--bs-table-bg:transparent;--bs-table-color:$txt;--bs-table-striped-bg:$surface;--bs-table-striped-color:$txt;--bs-table-hover-bg:$surface2;--bs-table-hover-color:$txt;--bs-table-border-color:$line;color:$txt;border-color:$line!important}
.table>:not(caption)>*>*,.generaltable td,.generaltable th,.generaltable .cell{background-color:transparent!important;border-color:$line!important}
.table-striped>tbody>tr:nth-of-type(odd)>*,.generaltable tbody tr:nth-of-type(odd)>*{background-color:$surface!important}
.generaltable thead th,.generaltable .header,.table thead th{background-color:$bar!important}
.nav-tabs{border-color:$line!important}
.nav-tabs .nav-link,.nav-pills .nav-link{color:$muted!important;background:transparent!important;border-color:transparent!important}
.nav-link.active,.nav-tabs .nav-link.active,.nav-pills .nav-link.active{color:$accent!important;background:transparent!important;border-bottom-color:$accent!important}
.page-link{background:$surface!important;border-color:$line!important;color:$accent!important}
.page-item.active .page-link{background:$accent!important;border-color:$accent!important;color:$onAccent!important}
.dropdown-item{color:$txt!important}
.dropdown-item:hover,.dropdown-item:focus{background:$line!important}
hr{border-color:$line!important}
.navbar-brand,#page-footer,footer{display:none!important}
*,*::before,*::after{transition:none!important}
$extra
"""
    }

    /** Idempotent: running it again (after a theme switch) swaps the style in place */
    fun js(t: AppTheme): String = """
(function(){
  var s=document.getElementById('italeem-theme');
  if(!s){ s=document.createElement('style'); s.id='italeem-theme'; }
  s.textContent=`${css(t).replace("\\", "\\\\").replace("`", "\\`")}`;
  function put(){ (document.head||document.documentElement||document).appendChild(s); }   // re-appending moves it to the end
  put();
  if(!window.__italeemThemeHooked){
    window.__italeemThemeHooked=true;
    document.addEventListener('DOMContentLoaded', put);
    window.addEventListener('load', put);
  }
})();
"""
}
