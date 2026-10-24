# iTa'leem for Android

Kotlin / Jetpack Compose port of the iOS app (`project-ita-main`). Same features, same colours, same Moodle web-service calls.

## Build

* **Android Studio** (Koala or newer): open this folder, let it sync, press Run. (It generates the Gradle wrapper for you.)
* **GitHub Actions**: push to GitHub; `.github/workflows/build.yaml` builds `app-release.apk` (signed with the debug key so it installs directly) and uploads it as an artifact. Enable "Install unknown apps" on the phone.
* **Command line**: `gradle :app:assembleDebug` with Gradle 8.9, JDK 17 and the Android SDK (API 34).

## iOS → Android mapping

| iOS | Android |
|---|---|
| SwiftUI views | Compose screens (`*Screens.kt`, `Messages.kt`, `UserProfile.kt`, ...) |
| `MoodleAPI` (URLSession) | `Api.kt` (OkHttp + kotlinx.serialization) |
| Keychain | `EncryptedSharedPreferences` (`Prefs.kt`) |
| `ASWebAuthenticationSession` (moodlemobile://) | Chrome Custom Tab + `moodlemobile://` intent filter, handled in `MainActivity` |
| WKWebView + cookie sync | `WebView`; OkHttp shares the WebView `CookieManager` (`WebCookieJar`), so no manual sync |
| WidgetKit widget + app group | Glance widget (`widget/AttendanceWidget.kt`) + file in app storage, refreshed by `AttendanceSync` and an hourly WorkManager job |
| Tab bar / NavigationStack | floating scrollable tab bar (`MainActivity.kt`) + type-safe Navigation Compose (`Routes.kt`) |
| Google login (OAuth + PKCE) | Google Authorization API (`DriveAuth` in `Drive.kt`) |

## Added in the second round (iOS updates ported)

* **Themes** (Others > Themes): Dark, Light, Terminal, Retro, Red Dead Redemption 2 with their palettes, card styles, fonts (`res/font`) and course covers. Applies instantly and is remembered.
* **Others tab** (replaces Profile): To-Do List, Final Exam Calculator, Themes, Offline support switch, Sign out.
* **To-Do List** with history and per-subject To-Do tab on each course; **CAMS Calculator** card on each course's Grades page.
* **Offline support** (`Offline.kt`, port of iOS `Offline.swift`): every read-only call is saved. Screens open from the saved copy first (instant), then the live answer replaces it. Connection quality is timed (`OfflineQuality`): on a good connection the app waits up to 4 s for the site before showing the saved copy, 1.5 s when it has been slow, 1 s when unstable, and a pill says "Website is slow / Internet unstable / Offline, showing saved data". A late answer is still saved and every open screen swaps to it at once. A full download (course lists, alerts, assignments + submission status, quizzes + attempts, grades, every forum with its newest posts, course contents with a change check) runs about every 3 days (WorkManager + when the app opens) and from Others > Offline support > Download now; "Download on mobile data" decides whether it waits for Wi-Fi. Quizzes open a native info screen (`Quiz.kt`) that works offline; attempting one still needs the website.

## Added in the third round

* **Notifications** (`Notifier.kt`): local reminders for to-dos and assignments due within 24 hours (scheduled with WorkManager, so they fire with the app closed; Android may delay them a few minutes in Doze), plus new messages, alerts, announcements and forum posts (checked every 60 s while the app is open and about every 15 min in the background). Two channels, \"Messages and alerts\" and \"Deadline reminders\". Android 13+ asks for the notification permission after sign-in.
* **Offline submission queue** (`OfflineQueue.kt`): submit / save / remove with no internet is kept on the phone and sent automatically. WorkManager waits for a connection (even with the app closed, this is the Android equivalent of iOS background uploads), and it is also sent when the app opens or the network returns. A notification says when it went through or why the site refused it; refused jobs stay on the assignment screen with Retry / Discard. A \"still waiting\" reminder fires 1 h before the deadline.
* **Offline course files** (`OfflineFiles.kt`, Others > Offline support): Download course files (off by default), Wi-Fi only unless \"Files on mobile data\" is on, size limit 10 / 25 / 50 MB, refreshed about every 3 days, re-downloaded only when the file changes. Press and hold a file to download / remove just that file. The file screen opens the saved copy when there is no internet. Files are deleted on sign out.
* **Submission sharing** (`Sharing.kt`): lecturer attachments card with a share button, and a share button on every submitted file, both using the picker sheet.
* **Theme polish** (`ThemeEffects.kt`): CRT scanlines + vignette (Terminal), aged stars / grain / vignette (Red Dead), and the home-screen icon follows the theme (activity aliases, switch at the top of Themes).

## Added in the fourth round

* **Google Drive** (`Drive.kt`): Others > My Drive browses My Drive / Shared with me with search, pins, \"Save to subject\" and a My Drive tab on each course (shown when something is saved). Files download and open in a viewer app (Google Docs / Sheets / Slides are exported as PDF).
* **Sync with website** (`DriveSync.kt`): to-dos, CAMS marks, pins and saved subject files merge through `iTaleem-sync.json` in the root of your Drive, the same file and format the iOS app and the userscript use (newest change per item wins, deleted to-dos stay as tombstones). Runs on sign-in, after every change (2.5 s debounce), when the connection returns and from the Sync now button.
* **Others tab** now matches iOS: My Profile, To-Do List (with count), Final Exam Calculator, My Drive, Themes, Offline support (switch + size, tap for the options page), Sync with website. Sign out sits below the list.
* **Bottom bar**: floating rounded bar like iOS; it scrolls sideways when the tabs don't fit and slides the selected tab into view.

### Google sign-in setup

Sign-in uses Google's Authorization API (`play-services-auth`), not a hand-made OAuth flow, so there is **no client ID to paste**: Google finds your Android OAuth client from the app's package name (`com.afiq.italeem`) and signing-key SHA-1. Checklist:

1. Cloud Console > Credentials > OAuth client ID > **Android**, package `com.afiq.italeem`, the SHA-1 of the key that signs the APK.
2. Enable the **Google Drive API**; add the `.../auth/drive` scope on the consent screen; while the app is in *Testing*, add your Google account as a **test user**.
3. The key must stay the same between builds. GitHub Actions makes a new debug key on every run, so copy your own `debug.keystore` into the repo root as `italeem.keystore` (alias `androiddebugkey`, password `android`); `app/build.gradle.kts` uses it automatically when present.

Not ported yet:

* **Offline form for never-opened assignments**: with no saved copy of an assignment, the iOS app shows a basic text + files form; Android needs the assignment to have been opened online once.

## Differences to know about

* PDF/Office files can't render in an Android WebView, so file links download the file and open it with a viewer app (`FileOpenScreen`).
* The tab bar is hidden on pushed screens (course, chat, ...); back returns to the tab.
* If the official Moodle app is installed, Android may ask which app should handle `moodlemobile://` after sign-in. Pick iTa'leem.
* Add the widget from the launcher's widget picker ("iTa'leem").

> This port was written without being able to compile it in the authoring environment. Expect to fix a few small compile errors on the first build.

## Added in the fifth round (v1.3)

* **Greeting intro** (`Greeting.kt`, port of `GreetingBar` in the iOS `Themes.swift`): Red Dead = muzzle flash + bullet that uncovers "Hello, <name>"; Retro = Pac-Man and the ghost eating the dots under the text; Terminal = symbols that lock into letters behind a block cursor. Plays once per launch per theme, none in Dark / Light, skipped when system animations are off. Terminal headings also get the text glow, Retro headings the hard block shadow.
* **Red Dead look matched to iOS**: torn-paper red banner on cards (`tornBandPath`), Chinese Rocks x1.1 with 0.9 tracking and Zilla Slab x1.08, white cover titles, white star, outlined activity icons, Rocks course tabs with the To-Do count (To-Do / My Drive tabs only when something is saved), centred nav titles in each theme's lettering, cover photo dim / saturation / tint per theme.
* **Web pages follow the theme** (`WebTheme.kt`): the Website tab and every activity page get the theme's colours and fonts (app fonts are served to the page by `shouldInterceptRequest`).
* **Themes screen**: each theme's name is written in that theme's own font.
* Version 1.3 (versionCode 4).

### Installing over an older build

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` is about the *signing key*, not the version. Without `italeem.keystore` in the repo root, every GitHub Actions run signs with a new random debug key, so no two CI builds can update each other. Add your `debug.keystore` as `italeem.keystore` (see above) once, uninstall the old app once (`adb uninstall com.afiq.italeem`), and every later build installs over the previous one.

## Added in the fifth round (iOS 1.4 features)

* **Auto Attendance** (Others > Academic Tools): no server on Android. WorkManager holds one request for the earliest due class (`AutoAttendanceWorker.kt`), so nothing polls and the phone is only woken when a submission is due; a once-a-day light request and app start re-read the attendance pages. It presses "Submit attendance" with the app's own web session.
* **Study Plan Tracker** (`StudyPlan.kt`, `StudyPlanReader.kt`): reads a study-plan PDF on the phone (PDFBox), checks it against the totals the PDF prints, tick tracking, concentration picker, Google Drive sync with the to-dos.
* **Semester Resources**: bundled PDFs (`assets/semester`), rendered with `PdfRenderer`, shareable.
* **Groups** (`Groups.kt`): a Groups tab next to Participants when the course has a Group Selection activity; join / switch / leave (choicegroup web services, or a quiet form post for the groupselect plugin).
* **Course header** (`CourseHeader.kt`): photo, course code, subject and lecturers (saved per course).
* Others tab sections, "Tasks" tab name, website tab icon.
