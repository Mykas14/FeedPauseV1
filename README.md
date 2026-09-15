# FeedPause

A voluntary Android TikTok time limiter inspired by the stopping-cue intervention in **Trapped in the Feed**. Set a daily allowance, see today's usage, and get a blocking screen when time runs out. Access returns at local midnight. Changes to an already-set allowance take effect the next day.

## What is delivered

- **FeedPause-debug.apk** (beside this project): compiled, signed, installable prototype for Android 10 or newer. This offline build uses Android's native Views interface.
- **This project:** shared Kotlin timing, storage, and accessibility service; a native offline interface; and the planned Jetpack Compose dashboard in `app/src/compose`.
- **Core tests and build scripts:** repeatable checks and an offline APK build using the tools already installed on this computer.

The supplied APK is a real Android app, not a simulated timer. However, it has **not yet been installed or tested on a phone or emulator**. The Compose version is source-only and has not been compiled because its dependencies and Gradle are not cached. See `VERIFICATION.md` for the precise validation status.

## Install on a phone

1. Transfer **FeedPause-debug.apk** to an Android phone and open it using the phone's Files app. Windows cannot run an APK directly.
2. If Android prompts you, allow that Files app to install this APK, then install FeedPause. You can turn that installation permission off afterward.
3. Open **FeedPause**. Tap **Enable usage access**, read the explanation, continue to Android Settings, select FeedPause, and allow usage access.
4. Return to FeedPause. Tap **Enable TikTok protection**, read the explanation, and enable **FeedPause · TikTok protection** in Android's Accessibility settings.
5. On some Android versions, sideloaded apps have restricted accessibility settings. If the phone offers this option, go to **Settings → Apps → FeedPause → ⋮ → Allow restricted settings**, then return to Accessibility. Names vary by phone. Do not disable Play Protect or any device-wide security feature. If a managed phone prevents access, use another test device.
6. Return to FeedPause and choose **Set today's allowance**. Accepts 1–1,440 whole minutes; suggests 30 minutes. Once saved, edits apply tomorrow.
7. Confirm that the dashboard says **Protection active**. If TikTok is missing, install the standard TikTok app from its normal store listing first.

Earlier usage today is included when Android provides it. A limit lower than time already used can therefore block TikTok immediately.

## Quick demonstration

For a fresh day with no TikTok usage, choose a **1-minute** initial allowance. Otherwise, enable usage access first and choose an initial allowance just above the dashboard's current usage.

Open TikTok. While using it normally, the remaining time should decrease. Switching to another app or locking the phone should stop the counter. When the allowance is exhausted, FeedPause should cover TikTok with **You've reached today's limit**. Tap **Return home**. Reopening TikTok should show the block again.

Changing tomorrow's allowance must not unlock TikTok today. At midnight, the new allowance should apply automatically, including when the blocking screen is open. The two-second blocking target remains a device-test acceptance criterion, not a measured result.

## Privacy and boundaries

- No account, server, analytics, advertising, or runtime internet permission.
- The service receives package/window-change events and reads Android usage events. It does not request screen-content retrieval and does not read messages, passwords, videos, or screen text.
- Only TikTok time intervals, observation coverage, and allowance settings are saved in private app storage. Other app identities are used transiently to detect leaving TikTok and are not saved. Android backup is disabled.
- Standard international TikTok (`com.zhiliaoapp.musically`) and the standard Southeast Asian variant (`com.ss.android.ugc.trill`) share one daily allowance. TikTok Lite, browser TikTok, work profiles, cloned apps, split-screen, and picture-in-picture are outside version-one acceptance testing.
- The entire TikTok app is timed, including messaging and browsing. This is not a detector of doomscrolling, negative content, or mental-health outcomes.
- It is a voluntary tool. Disabling permissions, force-stopping, clearing data, uninstalling, or changing device time can bypass or disrupt it. Other apps and Android Settings remain accessible.
- Android usage history may be missing or delayed. Available history is combined with live observations; a dashboard message identifies detected gaps. A failed usage-history query disables protection until it recovers.

## Build the same offline APK

The script uses the existing installation on this computer: Android Studio at `D:\Android Studio`, Android SDK under the current user's Local AppData, SDK platform `android-37.0`, build tools `36.0.0`, Studio's Kotlin compiler `2.3.10`, and Studio's D8 `9.4.14`. The manifest minimum is API 29 and target is API 35; the locally installed API 37 SDK supplies compile-time stubs only.

From the project folder in PowerShell:

```powershell
.\scripts\test-core.ps1
.\scripts\build-offline.ps1
```

Output: `build/FeedPause-offline-debug.apk`. Parameters let you point to a different Studio/SDK installation. The script performs resource compilation, Kotlin compilation, dex conversion, alignment, signing, and signature verification. It performs no downloads. Use Studio's current D8 because SDK Build Tools 36's older D8 cannot fully interpret Kotlin 2.3 metadata.

Each build directory keeps its own test signing key. Updates to an already installed APK require the same key. If a separately rebuilt APK reports a signing conflict, use a separate test device or intentionally uninstall the old prototype first; uninstalling erases its local history and limits. The delivered APK is signed with a test key, not a release key.

## Build the Compose version

1. Install **Android SDK Platform 35** and **Build-Tools 35.0.0** using Android Studio's SDK Manager.
2. Use **JDK 17** for Gradle. This computer has it at `C:\Program Files\Java\jdk-17`.
3. With internet access available, run the following from the project folder. This explicitly downloads Gradle 8.11.1 from Gradle.org, checks its published SHA-256 checksum, and lets Gradle resolve the pinned Android/Compose dependencies.

```powershell
.\scripts\build-compose.ps1 -DownloadGradle
```

If Gradle 8.11.1 is already installed, pass `-GradleHome` instead. The script generates the standard Gradle wrapper, builds the Compose debug APK, and runs Android lint. Open this folder in Android Studio after setup. Output: `app/build/outputs/apk/debug/app-debug.apk`.

The Compose build uses Kotlin 2.1.20, Android Gradle Plugin 8.9.2, Activity Compose 1.10.1, and Compose BOM 2025.04.01. It compiles `src/main` plus `src/compose`; the offline script compiles `src/main` plus `src/offline`. Both entry points have the same class name and must never be compiled together. The native blocking overlay and native consent/allowance dialogs are shared.

## Implementation notes

`TimeRules.kt` contains the independent day/allowance rules, interval arithmetic, usage-event replay, and protection decisions. `UsageRepository` stores merged intervals and applies live coverage over Android history so background and blocked-screen time do not inflate usage. It replaces reconstructed history rather than adding daily totals, preventing duplicate counting on refresh and restart. Cached history is retained if Android unexpectedly returns no events.

`MonitorService` responds to window changes and checks the active allowance every 500 milliseconds. Screen/lock broadcasts stop active counting; monotonic-clock comparisons reject clock jumps and long suspension gaps. Usage history is refreshed on a background worker, with results applied on the main thread. After a service restart, history recovers gaps and the saved allowance remains in effect. Android controls service reconnect behavior; no unsupported background-service launcher is used.

The UI reports connection health using a recent service heartbeat. It does not promise monitoring if Android kills/disables the service. Device-specific battery restrictions and foreground detection need the field checks in `DEVICE-TEST-CHECKLIST.md`.

## Android references

- [UsageStatsManager and usage access](https://developer.android.com/reference/android/app/usage/UsageStatsManager)
- [Usage event types](https://developer.android.com/reference/android/app/usage/UsageEvents.Event)
- [Accessibility service and overlays](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Android Gradle Plugin 8.9 compatibility](https://developer.android.com/build/releases/agp-8-9-0-release-notes)

The proposal document is research context only. This implementation does not conduct the survey, recruit participants, upload research data, or claim an intervention outcome.
