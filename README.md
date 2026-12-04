# Xperia TV Launcher

Headless-TV launcher for a Sony Xperia 5 with a dead display. Package: `com.rakesh.tvlauncher`.

> **Use the "Extinguish" app to turn off the physical screen. This launcher does not handle screen-off.**

## Build
Open the folder in Android Studio (it generates the Gradle wrapper), Build → Build APK, then `adb install app/build/outputs/apk/debug/app-debug.apk`.
(Build/test it before you rely on it: I wrote it without compiling.)

## One-time ADB setup (PC, while you can still see/control the phone)
1. Settings → Developer options → Wireless debugging ON → "Pair device with pairing code".
2. `adb pair <ip>:<pair-port>` and enter the code, then `adb connect <ip>:<port>`.
3. Install Shizuku, open it, choose "Start via Wireless debugging", pair, tap Start.
   (Wireless debugging needs Wi-Fi; Shizuku must be restarted after each reboot.)
4. Open TV Launcher once and approve the Shizuku permission prompt.
5. Install the app with `adb install`.

## Enable the Accessibility Service (KDE Connect mouse)
Settings → Accessibility → Installed apps → **TV Launcher Auto-Nav** → On → Allow.
Android 13+ may grey it out for sideloaded apps: App info → ⋮ → "Allow restricted settings" first.
Without this service the launcher still launches apps; only macros stop working.

## Default launcher: set / unset
- **Set:** press Home → "Choose a Home app" → TV Launcher → Always. Or Settings → Apps → Default apps → Home app.
- **Unset (escape hatch):** on the launcher, **long-press BACK** → opens Settings → Default apps. Pick Home app → choose the Sony launcher. If that intent fails, it opens main Settings: Apps → Default apps → Home app.
- Launch-on-boot: **only works because it is the default Home app** (Android launches Home after boot). A BOOT_COMPLETED receiver can't start activities on Android 10+, so none is included.

## Editing macros
- File: `/sdcard/Android/data/com.rakesh.tvlauncher/files/macros.json` (visible over MTP; on Android 11+ some PCs can't browse `Android/data`, use the in-app editor or Telegram route instead).
- In-app: Settings → macros.json box → Save. JSON errors show live.
- Telegram: Settings → Export → Saved Messages. Edit on PC, paste back, Save.
- Ops: `WAIT, CLICK_TEXT, CLICK_ID, CLICK_DESC, PRESS_BACK, PRESS_HOME, DPAD, FIND, IF_EXISTS` (full syntax in `MacroEngine.kt` header; every step accepts `"optional":true`).
- Finding view IDs / texts: turn on Debug overlay, or via Shizuku `adb shell uiautomator dump` from the PC.
- A macro triggers when a window from its `package` opens, then waits `cooldownMs` (default 30 s) before it can fire again.

## KDE Connect key mapping
Remote input → arrow keys = DPAD, Enter = select, Esc/Back = BACK (hold ≈1 s for the escape hatch). If Esc doesn't send BACK on your build, use the mouse on the nav gesture, or map Back in the KDE Connect settings.

## Shizuku: needed vs not
| Feature | Needs Shizuku? |
|---|---|
| Grid, focus, launching apps (normal) | No |
| Accessibility macros (incl. DPAD step) | No |
| `am start` fallback when `startActivity` is blocked | **Yes** |
| Settings / export / import | No |

If Shizuku isn't running, only the am-start fallback is disabled.

## Known limits (honest)
- The DPAD macro step moves accessibility focus, not real key events (real key injection would need Shizuku `input keyevent`, deliberately not used).
- Shizuku `newProcess` is called via reflection (private in API 13+); if it breaks, the fallback quietly disables.
- Streaming apps may block accessibility on login/DRM screens; those can't be automated.
- App button texts change by version; adjust macros.json.
