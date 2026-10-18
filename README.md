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
| Tab bar / NavigationStack | `NavigationBar` + type-safe Navigation Compose (`Routes.kt`) |

## Added in the second round (iOS updates ported)

* **Themes** (Others > Themes): Dark, Light, Terminal, Retro, Red Dead Redemption 2 with their palettes, card styles, fonts (`res/font`) and course covers. Applies instantly and is remembered.
* **Others tab** (replaces Profile): To-Do List, Final Exam Calculator, Themes, Offline support switch, Sign out.
* **To-Do List** with history and per-subject To-Do tab on each course; **CAMS Calculator** card on each course's Grades page.
* **Offline support** (simplified): the last answer of read-only calls is saved and shown with an "Offline" pill when there is no connection.

## Added in the third round

* **Notifications** (`Notifier.kt`): local reminders for to-dos and assignments due within 24 hours (scheduled with WorkManager, so they fire with the app closed; Android may delay them a few minutes in Doze), plus new messages, alerts, announcements and forum posts (checked every 60 s while the app is open and about every 15 min in the background). Two channels, \"Messages and alerts\" and \"Deadline reminders\". Android 13+ asks for the notification permission after sign-in.
* **Offline submission queue** (`OfflineQueue.kt`): submit / save / remove with no internet is kept on the phone and sent automatically. WorkManager waits for a connection (even with the app closed, this is the Android equivalent of iOS background uploads), and it is also sent when the app opens or the network returns. A notification says when it went through or why the site refused it; refused jobs stay on the assignment screen with Retry / Discard. A \"still waiting\" reminder fires 1 h before the deadline.
* **Offline course files** (`OfflineFiles.kt`, Others > Offline support): Download course files (off by default), Wi-Fi only unless \"Files on mobile data\" is on, size limit 10 / 25 / 50 MB, refreshed about every 12 h, re-downloaded only when the file changes. Press and hold a file to download / remove just that file. The file screen opens the saved copy when there is no internet. Files are deleted on sign out.
* **Submission sharing** (`Sharing.kt`): lecturer attachments card with a share button, and a share button on every submitted file, both using the picker sheet.
* **Theme polish** (`ThemeEffects.kt`): CRT scanlines + vignette (Terminal), aged stars / grain / vignette (Red Dead), and the home-screen icon follows the theme (activity aliases, switch at the top of Themes).

Not ported yet:

* **Google Drive** (My Drive and the sync with the userscript). It needs a Google OAuth client set up first (Google Cloud project, Android client ID with the app's SHA-1, Drive scope).
* **Animated theme effects**: the gunshot greeting, glitch and the Terminal text glow (the static overlays above are done).
* **Offline form for never-opened assignments**: with no saved copy of an assignment, the iOS app shows a basic text + files form; Android needs the assignment to have been opened online once.

## Differences to know about

* PDF/Office files can't render in an Android WebView, so file links download the file and open it with a viewer app (`FileOpenScreen`).
* The tab bar is hidden on pushed screens (course, chat, ...); back returns to the tab.
* If the official Moodle app is installed, Android may ask which app should handle `moodlemobile://` after sign-in. Pick iTa'leem.
* Add the widget from the launcher's widget picker ("iTa'leem").

> This port was written without being able to compile it in the authoring environment. Expect to fix a few small compile errors on the first build.
