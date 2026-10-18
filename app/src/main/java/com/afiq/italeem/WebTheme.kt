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

    private fun rgbOf(v: Long) = "${(v shr 16) and 255},${(v shr 8) and 255},${v and 255}"

    private fun css(t: AppTheme): String {
        val p = t.palette
        val bg = hex(p.bg); val surface = hex(p.surface); val surface2 = hex(p.surface2); val bar = hex(p.titleBar)
        val line = hex(p.line); val txt = hex(p.txt); val muted = hex(p.muted); val accent = hex(p.accent)
        val onAccent = hex(p.onAccent); val glow = hex(p.glow)
        val acc = rgbOf(p.accent); val bgRgb = rgbOf(p.bg); val surfRgb = rgbOf(p.surface); val surf2Rgb = rgbOf(p.surface2)
        val scheme = if (t.light) "light" else "dark"
        val mono = "ui-monospace,Menlo,Consolas,'Courier New',monospace"
        // Never put a text font on anything that is (or looks like) an icon: icon fonts map glyph-by-codepoint, which is
        // what turned the site's header icons into stray letters before.
        val noIcon = ":not(.fa):not(.fas):not(.far):not(.fab):not(.icon):not([class*=\"fa-\"]):not([class*=\"icon-\"])"

        val faces: String; val body: String; val head: String; val extra: String
        when (t) {
            AppTheme.RED_DEAD -> {
                faces = face("ITA-Rocks", "rocks", 400) + face("ITA-Rocks", "rocks", 700) +
                    face("ITA-Zilla", "zilla-r", 400) + face("ITA-Zilla", "zilla-b", 700)
                body = "'ITA-Zilla',Georgia,serif"; head = "'ITA-Rocks',Impact,sans-serif"
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,.sectionname,.activityname{letter-spacing:.06em;font-weight:400!important}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content{border-top:6px solid $accent!important;border-radius:12px!important;box-shadow:0 6px 18px rgba(0,0,0,.7)!important}
                body::after{content:"";position:fixed;inset:0;pointer-events:none;z-index:2147483000;background:radial-gradient(ellipse at center,transparent 45%,rgba(0,0,0,.75) 100%)}"""
            }
            AppTheme.RETRO -> {
                faces = face("ITA-Pixel", "pixel-r", 400) + face("ITA-Pixel", "pixel-b", 700)
                body = mono; head = "'ITA-Pixel',$mono"
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,th,legend,.sectionname{text-shadow:2px 2px 0 $glow}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content{border:2px solid $line!important;box-shadow:3px 3px 0 $glow!important}"""
            }
            AppTheme.TERMINAL -> {
                faces = ""
                body = mono; head = mono
                extra = """
                h1,h2,h3,h4,h5,h6,.card-title,.sectionname{text-shadow:0 0 6px rgba($acc,.55)}
                .card,.block,.generalbox,.activity-item,.course-content .section,.que .content,.modal-content{box-shadow:0 0 14px $glow!important}
                body::after{content:"";position:fixed;inset:0;pointer-events:none;z-index:2147483000;background:repeating-linear-gradient(to bottom,rgba(0,0,0,.16) 0,rgba(0,0,0,.16) 1px,transparent 1px,transparent 3px),radial-gradient(ellipse at center,transparent 55%,rgba(0,0,0,.35) 100%)}"""
            }
            else -> {
                faces = face("ITA-SF", "sf-r", 400) + face("ITA-SF", "sf-m", 500) + face("ITA-SF", "sf-s", 600) + face("ITA-SF", "sf-b", 700) +
                    face("ITA-SFD", "sfd-r", 400) + face("ITA-SFD", "sfd-m", 500) + face("ITA-SFD", "sfd-s", 600) + face("ITA-SFD", "sfd-b", 700)
                body = "'ITA-SF',-apple-system,Roboto,sans-serif"; head = "'ITA-SFD','ITA-SF',-apple-system,Roboto,sans-serif"
                extra = if (t.light) ".card,.block,.generalbox,.activity-item{box-shadow:0 2px 10px rgba(0,0,0,.06)!important}"
                        else ".card,.block,.generalbox,.activity-item,.course-content .section{border-radius:14px!important;box-shadow:0 0 18px $glow!important}"
            }
        }
        // dark themes: hide the page until the colour pass has run once, so the site never flashes white
        val veil = if (t.light) "" else "html:not(.ita-ready) body{visibility:hidden!important}"

        return """
$faces
:root{--amoled-bg:$bg;--amoled-surface:$surface;--amoled-surface-2:$surface2;--amoled-border:$line;
  --amoled-text:$txt;--amoled-muted:$muted;--amoled-accent:$accent;
  --bs-body-bg:$bg;--bs-body-bg-rgb:$bgRgb;--bs-body-color:$txt;--bs-border-color:$line;--bs-link-color:$accent;--bs-link-hover-color:$accent;
  --bs-primary:$accent;--bs-primary-rgb:$acc;--bs-secondary-color:$muted;--bs-emphasis-color:$txt;
  --bs-white:$surface;--bs-white-rgb:$surfRgb;--bs-light-rgb:$surf2Rgb;--bs-secondary-bg:$surface2;--bs-tertiary-bg:$surface;--bs-card-bg:$surface;
  color-scheme:$scheme;accent-color:$accent}
html{background:$bg!important;-webkit-text-size-adjust:100%}
$veil
body{background:$bg!important;color:$txt!important;font-family:$body!important;-webkit-font-smoothing:antialiased}
input,select,textarea,button{font-family:$body}
h1$noIcon,h2$noIcon,h3$noIcon,h4$noIcon,h5$noIcon,h6$noIcon,legend,.card-title,.sectionname,.activityname,.page-header-headings,th{font-family:$head!important}
.btn$noIcon,.badge$noIcon,.nav-tabs .nav-link$noIcon,.breadcrumb-item{font-family:$head}
#page,#page-wrapper,#page-content,#region-main,#region-main-box,#topofscroll,.main-inner,.drawers,.drawer-left,.drawer-right{background-color:$bg!important}
.navbar,nav.navbar,.primary-navigation,.secondary-navigation,.drawer,.moremenu,.fixed-top,.sticky-top,#page-header,.page-header,header{background-color:$bg!important;border-color:$line!important;box-shadow:none!important;color:$txt!important}
.card,.block,.box,.well,.list-group-item,.popover,.modal-content,.dropdown-menu,.generalbox,.activity-item,.course-content .section,.que .content,.que .info,.bg-white,.bg-light,.table-light,.dashboard-card,.dashboard-card-deck .card,.coursebox{background-color:$surface!important;border-color:$line!important;color:$txt}
.text-dark,.text-body,.card-title,.breadcrumb-item,legend{color:$txt!important}
.text-muted,.text-secondary,small,.small,.dimmed_text,.text-black-50{color:$muted!important}
a:not(.btn):not(.nav-link):not(.dropdown-item):not(.page-link):not(.badge){color:$accent}
input,select,textarea,.form-control,.form-select,.custom-select,.input-group-text{background-color:$surface!important;color:$txt!important;border-color:$line!important}
.form-check-input{background-color:$surface!important;border-color:$line!important}
.form-check-input:checked{background-color:$accent!important;border-color:$accent!important}
.btn-primary,.btn-primary:hover,.btn-primary:focus,.btn-primary:active,.bg-primary{background-color:$accent!important;border-color:$accent!important;color:$onAccent!important}
.btn-primary *,.bg-primary *,.progress-bar *{color:$onAccent!important}
.btn-outline-primary,.btn-outline-primary:hover{background:transparent!important;border-color:$accent!important;color:$accent!important}
.btn-secondary,.btn-light,.btn-outline-secondary,.btn-default{background-color:$surface2!important;color:$txt!important;border-color:$line!important}
.btn-secondary *,.btn-light *,.btn-outline-secondary *,.btn-default *{color:$txt!important}
.btn-link{color:$accent!important}
.badge.bg-primary,.badge-primary{background-color:$accent!important;color:$onAccent!important}
.progress{background-color:$line!important}
.progress-bar{background-color:$accent!important;color:$onAccent!important}
.alert{background-color:$surface2!important;color:$txt!important;border-color:$line!important}
table,.table,.generaltable{--bs-table-bg:transparent;--bs-table-color:$txt;--bs-table-striped-bg:$surface;--bs-table-striped-color:$txt;--bs-table-hover-bg:$surface2;--bs-table-hover-color:$txt;--bs-table-border-color:$line;color:$txt;border-color:$line!important}
.table>:not(caption)>*>*,.generaltable td,.generaltable th{background-color:transparent!important;border-color:$line!important}
.generaltable thead th,.table thead th{background-color:$bar!important}
.nav-tabs{border-color:$line!important}
.nav-tabs .nav-link,.nav-pills .nav-link{color:$muted!important;background:transparent!important;border-color:transparent!important}
.nav-link.active,.nav-tabs .nav-link.active,.nav-pills .nav-link.active{color:$accent!important;background:transparent!important;border-bottom-color:$accent!important}
.page-link{background-color:$surface!important;border-color:$line!important;color:$accent!important}
.page-item.active .page-link{background-color:$accent!important;border-color:$accent!important;color:$onAccent!important}
.dropdown-item{color:$txt!important}
.dropdown-item:hover,.dropdown-item:focus{background-color:$line!important}
hr{border-color:$line!important}
.navbar-brand,#page-footer,footer{display:none!important}
*,*::before,*::after{transition:none!important}
$extra
"""
    }

    /** Colour pass for dark themes. Class-name rules alone cannot reach everything on a third-party Moodle theme (white header,
     *  white cards, dark text on dark), so this reads what each element REALLY looks like and fixes whatever is still
     *  light-on-light / dark-on-dark, now and whenever the page changes. No dollar sign allowed in here (Kotlin raw string). */
    private val ENGINE = """
(function(P){
 var w=window,d=document,H=d.documentElement;
 function ready(){ try{H.classList.add('ita-ready')}catch(e){} }
 setTimeout(ready,1400);
 try{
 if(w.__ita){ w.__ita.set(P); return; }
 var E=w.__ita={P:P,on:false,q:[],qs:new Set(),t:0,mo:null,eff:new WeakMap()};
 var SKIP={IMG:1,VIDEO:1,CANVAS:1,IFRAME:1,SCRIPT:1,STYLE:1,NOSCRIPT:1,HEAD:1,META:1,LINK:1,TITLE:1,BR:1,AUDIO:1,SOURCE:1,PICTURE:1,OBJECT:1,EMBED:1};
 function parse(c){ if(!c||c==='transparent')return null; var m=/rgba?\(([^)]+)\)/.exec(c); if(!m)return null;
   var a=m[1].split(/[ ,\/]+/).filter(Boolean).map(parseFloat); if(a.length<3||a.some(isNaN))return null;
   return {r:a[0],g:a[1],b:a[2],a:a.length>3?a[3]:1}; }
 function lum(c){ return (0.2126*c.r+0.7152*c.g+0.0722*c.b)/255; }
 function lumA(a){ return (0.2126*a[0]+0.7152*a[1]+0.0722*a[2])/255; }
 function sat(c){ var mx=Math.max(c.r,c.g,c.b),mn=Math.min(c.r,c.g,c.b); return mx===0?0:(mx-mn)/mx; }
 function hue(c){ var r=c.r/255,g=c.g/255,b=c.b/255,mx=Math.max(r,g,b),mn=Math.min(r,g,b),dd=mx-mn,h=0;
   if(dd===0)return 0; if(mx===r)h=((g-b)/dd)%6; else if(mx===g)h=(b-r)/dd+2; else h=(r-g)/dd+4; h*=60; return h<0?h+360:h; }
 function hsl(h,s,l){ var c=(1-Math.abs(2*l-1))*s,x=c*(1-Math.abs((h/60)%2-1)),m=l-c/2,r=0,g=0,b=0;
   if(h<60){r=c;g=x}else if(h<120){r=x;g=c}else if(h<180){g=c;b=x}else if(h<240){g=x;b=c}else if(h<300){r=x;b=c}else{r=c;b=x}
   return 'rgb('+Math.round((r+m)*255)+','+Math.round((g+m)*255)+','+Math.round((b+m)*255)+')'; }
 function css(a){ return 'rgb('+a[0]+','+a[1]+','+a[2]+')'; }
 function put(el,prop,val){ el.style.setProperty(prop,val,'important'); (el.__itp||(el.__itp=[])).push(prop); }
 function undo(el){ var l=el.__itp; if(l){ for(var i=0;i<l.length;i++) el.style.removeProperty(l[i]); el.__itp=null; } el.removeAttribute('data-ita'); }
 function effOf(el){ var e=E.eff.get(el); if(e!==undefined)return e; var p=el.parentElement; return p?effOf(p):0; }
 function lightBg(c){ var L=lum(c),s=sat(c); return L>0.78||(L>0.6&&s<0.25); }
 function mapBg(c,root){ if(root)return css(E.P.bg);
   if(sat(c)<0.18)return lum(c)>0.93?css(E.P.surface):css(E.P.surface2);
   return hsl(hue(c),Math.min(sat(c),0.55)*0.7,0.11+0.05*(1-lum(c))); }
 function fixText(el,cs,isLink,bgL){
   var c=parse(cs.color); if(!c||c.a<0.1)return;
   var L=lum(c); if(L>=0.55||bgL>=0.5)return;
   var s=sat(c);
   if(isLink&&s>0.3){ put(el,'color',css(E.P.accent)); return; }
   if(s<0.35){ put(el,'color',L<0.28?css(E.P.txt):css(E.P.muted)); return; }
   put(el,'color',hsl(hue(c),Math.min(s,0.7),0.68)); }
 function fixBorders(el,cs){
   var sides=['Top','Right','Bottom','Left'];
   for(var i=0;i<4;i++){ var sd=sides[i]; if(cs['border'+sd+'Style']==='none'||parseFloat(cs['border'+sd+'Width'])===0)continue;
     var c=parse(cs['border'+sd+'Color']); if(c&&c.a>0.1&&lum(c)>0.55) put(el,'border-'+sd.toLowerCase()+'-color',css(E.P.line)); } }
 function gradientLight(img){ var m=img.match(/rgba?\([^)]+\)/g); if(!m)return false;
   for(var i=0;i<m.length;i++){ var c=parse(m[i]); if(c&&c.a>0.3&&!lightBg(c))return false; } return true; }
 function one(el){
   if(el.nodeType!==1||SKIP[el.tagName])return;
   var svg=(el instanceof SVGElement);
   undo(el);
   var cs=getComputedStyle(el); if(cs.display==='none'){ return; }
   var root=(el===d.body||el===H);
   var bgc=parse(cs.backgroundColor), own;
   if(bgc&&bgc.a>0.1){
     if(lightBg(bgc)||(root&&lum(bgc)>0.3)){ var nb=mapBg(bgc,root); put(el,'background-color',nb); own=lum(parse(nb)); }
     else own=lum(bgc);
   }
   var bi=cs.backgroundImage;
   if(bi&&bi!=='none'&&bi.indexOf('gradient')>=0&&gradientLight(bi)){ put(el,'background-image','none'); if(own===undefined)own=lumA(E.P.surface2); }
   var eff=(own!==undefined)?own:effOf(el.parentElement||el);
   E.eff.set(el,eff);
   el.setAttribute('data-ita','1');
   if(eff<0.5){
     if(svg){ var f=parse(cs.fill); if(f&&f.a>0.1&&lum(f)<0.5) put(el,'fill',css(E.P.txt)); var st=parse(cs.stroke); if(st&&st.a>0.1&&lum(st)<0.5) put(el,'stroke',css(E.P.txt)); }
     else { fixText(el,cs,el.tagName==='A',eff); fixBorders(el,cs); }
   }
   if(el.__itp) el.__its=el.getAttribute('style');
 }
 function pump(){
   E.t=0; var n=0, t0=Date.now();
   while(E.q.length&&n<250&&Date.now()-t0<12){ var el=E.q.shift(); E.qs.delete(el); if(el.isConnected){ try{one(el)}catch(e){} } n++; }
   if(E.q.length) E.t=setTimeout(pump,0); else ready();
 }
 function add(el){ if(E.on&&el&&el.nodeType===1&&!E.qs.has(el)){ E.qs.add(el); E.q.push(el); if(!E.t)E.t=setTimeout(pump,0); } }
 function addTree(r){ if(r.nodeType!==1)return; add(r); var all=r.querySelectorAll('*'); var lim=Math.min(all.length,4000); for(var i=0;i<lim;i++)add(all[i]); }
 function start(){
   if(E.mo)return;
   E.mo=new MutationObserver(function(recs){
     for(var i=0;i<recs.length;i++){ var r=recs[i];
       if(r.type==='childList'){ for(var j=0;j<r.addedNodes.length;j++){ var n=r.addedNodes[j]; if(n.nodeType===1){ if(n.id==='italeem-theme')continue; addTree(n); } } }
       else if(r.type==='attributes'){ var tg=r.target;
         if(r.attributeName==='style'&&tg.getAttribute('style')===tg.__its)continue;
         if(tg.id==='italeem-theme')continue;
         E.eff.delete(tg); add(tg); } } });
   E.mo.observe(H,{childList:true,subtree:true,attributes:true,attributeFilter:['class','style']});
 }
 E.set=function(np){
   E.P=np;
   E.on=!np.light;
   var all=d.querySelectorAll('[data-ita]'); for(var i=0;i<all.length;i++){ undo(all[i]); }
   E.eff=new WeakMap(); E.q=[]; E.qs.clear();
   if(!E.on){ if(E.mo){E.mo.disconnect();E.mo=null;} H.classList.add('ita-ready'); return; }
   start(); addTree(H); };
 E.set(P);
 }catch(err){ ready(); }
})(__PALETTE__);
"""

    private fun paletteJson(t: AppTheme): String {
        val p = t.palette
        fun a(v: Long) = "[${(v shr 16) and 255},${(v shr 8) and 255},${v and 255}]"
        return "{light:${t.light},bg:${a(p.bg)},surface:${a(p.surface)},surface2:${a(p.surface2)},line:${a(p.line)}," +
            "txt:${a(p.txt)},muted:${a(p.muted)},accent:${a(p.accent)}}"
    }

    /** Idempotent: running it again (after a theme switch) swaps the style in place and re-colours the page */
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
""" + ENGINE.replace("__PALETTE__", paletteJson(t))
}
