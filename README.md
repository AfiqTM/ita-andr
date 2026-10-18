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

Not ported yet: Google Drive (My Drive + sync with the userscript), offline course-file downloads, the offline submission queue, background uploads, local notifications, per-theme app icons and the animated theme effects (CRT scanlines, glitch, gunshot greeting, grain).

## Differences to know about

* PDF/Office files can't render in an Android WebView, so file links download the file and open it with a viewer app (`FileOpenScreen`).
* The tab bar is hidden on pushed screens (course, chat, ...); back returns to the tab.
* If the official Moodle app is installed, Android may ask which app should handle `moodlemobile://` after sign-in. Pick iTa'leem.
* Add the widget from the launcher's widget picker ("iTa'leem").

> This port was written without being able to compile it in the authoring environment. Expect to fix a few small compile errors on the first build.
