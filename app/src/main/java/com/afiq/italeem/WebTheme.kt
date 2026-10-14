package com.afiq.italeem

// Dark CSS for web pages (copied verbatim from the iOS WebTheme). Optional: pass theme = true to WebPage.
object WebTheme {
    val js = """
(function(){
  if (window.__amoledTheme) return;
  window.__amoledTheme = true;
  var s=document.createElement('style');
  s.id='amoled-theme';
  s.textContent=`
  :root{--amoled-bg:#000;--amoled-surface:#060606;--amoled-surface-2:#0b0b0b;--amoled-border:#1c1c1c;
    --amoled-text:#e6e6e6;--amoled-muted:#9a9a9a;--amoled-accent:#D2B48C;
    --bs-body-bg:#000;--bs-body-color:#e6e6e6;--bs-border-color:#1c1c1c;--bs-link-color:#D2B48C;
    --bs-primary:#D2B48C;--bs-primary-rgb:210,180,140;--bs-secondary-color:#9a9a9a;--bs-emphasis-color:#e6e6e6;
    color-scheme:dark;accent-color:#D2B48C}
  html,body,#page,#page-wrapper,#page-content,#region-main,#region-main-box,#topofscroll,.main-inner,.drawers{background:#000!important}
  body,#region-main{color:#e6e6e6!important}
  .navbar,nav.navbar,.primary-navigation,.secondary-navigation,.drawer,.drawer-left,.drawer-right,.moremenu{background:#000!important;border-color:transparent!important;box-shadow:none!important}
  .card,.block,.box,.well,.list-group-item,.popover,.modal-content,.dropdown-menu,.generalbox,.activity-item,.course-content .section,.que .content,.que .info,.bg-white,.bg-light,.table-light{background:#060606!important;border-color:#1c1c1c!important;box-shadow:none!important}
  .card,.block,.well,.list-group-item,.popover,.modal-content,.dropdown-menu,.generalbox,.activity-item{color:#e6e6e6}
  h1,h2,h3,h4,h5,h6,legend,.text-dark,.text-body,.card-title,.breadcrumb-item{color:#e6e6e6!important}
  .text-muted,.text-secondary,small,.small,.dimmed_text,.text-black-50{color:#9a9a9a!important}
  a:not(.btn):not(.nav-link):not(.dropdown-item):not(.page-link):not(.badge){color:#D2B48C}
  input,select,textarea,.form-control,.form-select,.custom-select,.input-group-text{background-color:#060606!important;color:#e6e6e6!important;border-color:#1c1c1c!important}
  .form-check-input{background-color:#060606!important;border-color:#3a3a3a!important}
  .form-check-input:checked{background-color:#D2B48C!important;border-color:#D2B48C!important}
  .btn-primary,.btn-primary:hover,.btn-primary:focus,.btn-primary:active,.bg-primary{background:#D2B48C!important;border-color:#D2B48C!important;color:#000!important}
  .btn-primary *,.bg-primary *,.progress-bar *{color:#000!important}
  .btn-outline-primary,.btn-outline-primary:hover{background:transparent!important;border-color:#D2B48C!important;color:#D2B48C!important}
  .btn-secondary,.btn-light,.btn-outline-secondary,.btn-default{background:#0b0b0b!important;color:#e6e6e6!important;border-color:#1c1c1c!important}
  .btn-secondary *,.btn-light *,.btn-outline-secondary *,.btn-default *{color:#e6e6e6!important}
  .btn-link{color:#D2B48C!important}
  .btn-check:checked+.btn,.btn.active,.btn:active{background:#D2B48C!important;border-color:#D2B48C!important;color:#000!important}
  .badge.bg-primary,.badge-primary{background:#D2B48C!important;color:#000!important}
  .progress{background:#1c1c1c!important}
  .progress-bar{background:#D2B48C!important;color:#000!important}
  .alert{background:#0b0b0b!important;color:#e6e6e6!important;border-color:#1c1c1c!important}
  table,.table,.generaltable{--bs-table-bg:transparent;--bs-table-color:#e6e6e6;--bs-table-striped-bg:#060606;--bs-table-striped-color:#e6e6e6;--bs-table-hover-bg:#0b0b0b;--bs-table-hover-color:#e6e6e6;--bs-table-border-color:#1c1c1c;color:#e6e6e6;border-color:#1c1c1c!important}
  .table>:not(caption)>*>*,.generaltable td,.generaltable th,.generaltable .cell{background-color:transparent!important;border-color:#1c1c1c!important}
  .table-striped>tbody>tr:nth-of-type(odd)>*,.generaltable tbody tr:nth-of-type(odd)>*{background-color:#060606!important}
  .generaltable thead th,.generaltable .header,.table thead th{background-color:#0a0a0a!important}
  .nav-tabs{border-color:#1c1c1c!important}
  .nav-tabs .nav-link,.nav-pills .nav-link{color:#9a9a9a!important;background:transparent!important;border-color:transparent!important}
  .nav-link.active,.nav-tabs .nav-link.active,.nav-pills .nav-link.active{color:#D2B48C!important;background:transparent!important;border-bottom-color:#D2B48C!important}
  .page-link{background:#060606!important;border-color:#1c1c1c!important;color:#D2B48C!important}
  .page-item.active .page-link{background:#D2B48C!important;border-color:#D2B48C!important;color:#000!important}
  .dropdown-item{color:#e6e6e6!important}
  .dropdown-item:hover,.dropdown-item:focus{background:#1c1c1c!important}
  hr{border-color:#1c1c1c!important}
  .navbar-brand,#page-footer,footer{display:none!important}
  *,*::before,*::after{transition:none!important}
  `;
  function put(){ (document.documentElement||document).appendChild(s); }   // re-appending moves it to the end
  put();
  document.addEventListener('DOMContentLoaded', put);
  window.addEventListener('load', put);
})();
"""
}
