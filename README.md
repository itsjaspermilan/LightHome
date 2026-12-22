# Light Home

A minimal, text-only Android home-screen launcher: your apps as a paged list of names, nothing else.

## Features

- Apps shown as large text labels, centered on a vertical pager (no icons, widgets, or folders).
- Page size adapts to screen height (1 to 6 apps per page), with page indicator dots when there is more than one page.
- Custom app order via drag-and-drop; new apps are appended alphabetically.
- Hide apps from the home screen without uninstalling them.
- Swipe down on the first page to open the notification shade; swipe up on the last page to search all apps (hidden ones too) with the keyboard.
- Notification counts: a red badge next to apps with active notifications showing how many (optional).
- Material 3 theming that follows the wallpaper colors and system dark theme; translucent background over the wallpaper.
- Live preview of how apps are split across home pages in settings.

## How to use

**Set as default home app.** Install the app, press the Home button, and choose "Light Home" as the home app (or go to Android Settings > Apps > Default apps > Home app).

**Home screen.**
- Tap an app name to launch it.
- Swipe vertically to move between pages.
- Press Home while already on the launcher to jump back to the first page (and close settings).

**Gestures.**
- Long-press an app name or any empty area of the home screen to open Settings.
- Swipe down on the first page to pull down the notification shade.
- Swipe up on the last page (or on the only page) to slide search up like one more page; it follows your finger and settles open or closed when you let go. The keyboard opens once it is fully up; results include hidden apps, names that start with what you type come first, and the keyboard's Go key opens the top result. Swipe down (with the results scrolled to the top) to slide back to the last page; Back or Home also closes it.
- Back closes Settings.

**Settings.**
- Appearance: "Wallpaper & style" opens the system wallpaper picker; "Display & dark theme" opens Android display settings.
- Notifications: toggle "Notification dots".
- Home pages: preview cards for each page, then the app list grouped by page. Drag the handle (menu icon) to reorder; use the switch to show or hide an app. Hidden apps are listed at the bottom.

**Enabling notification dots.**
1. In Settings, turn on "Notification dots" (on by default).
2. If access has not been granted, Android's Notification access screen for Light Home opens; allow it.
3. Return to the launcher. A badge with the notification count appears beside apps with notifications.

Only notifications that are clearable and not ongoing are counted (group summaries are skipped), and Light Home's own notifications are ignored. Turning the toggle off or revoking access removes the badges.

There is no app drawer; every non-hidden app is on the home pages, and hidden apps are reached through search.

## Permissions

| Permission / capability | Why |
| --- | --- |
| Query launcher apps (`<queries>` for `MAIN`/`LAUNCHER` intents) | List installed launchable apps. |
| Expand status bar (`EXPAND_STATUS_BAR`, normal permission, granted at install) | Open the notification shade when you swipe down on the first page. |
| Notification access (`BIND_NOTIFICATION_LISTENER_SERVICE`, user-granted) | Count active notifications per app for the badges. Only package names are used; notification content is not read or stored. |

No internet or other runtime permissions are requested. App order, hidden apps, and the dots setting are stored locally in app preferences; backup is disabled.

## Build & install

Requirements: JDK 17+ and the Android SDK (the project uses compileSdk 37, minSdk 31 / Android 12, targetSdk 36). Point `local.properties` at your SDK (`sdk.dir=...`) or set `ANDROID_HOME`.

```sh
./gradlew assembleDebug    # APK: app/build/outputs/apk/debug/
./gradlew installDebug     # install on a connected device or emulator
```

### Signing

Android only installs an update if it is signed with the same key as the installed app, so builds look for your own key in `~/Developer/tools/signing.properties`:

```properties
storeFile=/home/you/Developer/tools/local.keystore
storePassword=...
keyAlias=eclipse
keyPassword=...
```

The [Eclipse installer](https://itsjaspermilan.com/eclipse) creates this key the first time it runs. To make one by hand, use `keytool -genkeypair -keystore ~/Developer/tools/local.keystore -alias eclipse -keyalg RSA -keysize 4096 -validity 10000`. If the file is missing, Gradle falls back to the standard Android debug key. No key is stored in this repo, and builds are never signed with anyone else's key. Back your key up: if you lose it, you have to uninstall the apps (which wipes their data) before you can update them.

## Project structure

```
app/src/main/
  AndroidManifest.xml                  HOME launcher activity, notification listener service
  kotlin/dev/lighthome/
    MainActivity.kt                    Entry point; state, app launching, settings intents
    HomeScreen.kt                      Paged text list, page dots, notification count badges
    SearchScreen.kt                    Keyboard search over all apps, including hidden ones
    SettingsScreen.kt                  Reorder/hide apps, page preview, appearance and dots options
    AppRepository.kt                   Installed-app query; persists order, hidden set, dots toggle
    NotificationDotsService.kt         Listener counting notifications per package
    Theme.kt                           Material 3 theme
  res/                                 Icons and base theme
```
