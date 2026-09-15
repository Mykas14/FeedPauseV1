# Verification status — September 14, 2026

## Completed

- Compiled all shared application code and the native offline dashboard with the locally installed Kotlin 2.3.10 compiler against Android SDK stubs.
- Compiled Android resources and packaged the launcher activity, accessibility service, service configuration, icon, and theme.
- Converted the application and Kotlin runtime to Android dex using Android Studio's D8 9.4.14.
- Aligned and signed the APK; Android's APK verifier reports a valid **v3 signature**, compatible with the declared API 29 minimum.
- Inspected the packaged manifest: package `org.feedpause.app`, version `0.1.0-offline`, minimum SDK 29, target SDK 35. Its only requested permission is usage access. The accessibility service is guarded by Android's binding permission.
- **59 executable core tests passed.** These cover allowance validation, next-day edits, exact exhaustion, midnight/DST boundaries, event replay, foreground switching, screen locks, startup events, interval reconciliation, missing events, exclusion of blocked/background time, protection decisions after permission loss/restoration, reopening exhausted TikTok, and rejection of clock/suspension anomalies.
- Checked available test targets: `adb devices -l` reported no connected devices, and the emulator reported no configured virtual devices.

The core tests execute the same pure rules used by the service. They do not simulate Android itself or prove that a particular phone delivers accessibility/usage events on time.

## Not yet verified

- APK installation, launch, appearance, and usability on an Android phone/emulator.
- Real TikTok foreground-event behavior, overlay interaction, manufacturer battery restrictions, and service reconnect after reboot.
- Actual blocking latency. **Within two seconds** remains a target, not a recorded measurement.
- Device-level permission revocation/restoration, full-screen lock/unlock, midnight transition, and accurate end-to-end persistent history recovery.
- Jetpack Compose compilation and Android lint. The Compose entry point and pinned Gradle project are provided, but their dependencies were unavailable offline. The delivered APK uses the native offline entry point.

Use `DEVICE-TEST-CHECKLIST.md` to complete these checks before participant testing. No research participants or real usage data were involved in this build.

## Build notes

The initial SDK dex tool was older than Studio's Kotlin compiler. The final script uses Studio's matching newer D8; the final build has no Kotlin metadata compatibility warnings. Remaining output includes deprecation notices from compiling older Android APIs against SDK 37 and Java host warnings from Android's signing tool; compilation and signature verification completed successfully.

Source and build logs are included in the `verification` folder. The APK's SHA-256 digest is recorded in `APK-SHA256.txt`. The source ZIP is a project archive, not an APK; install the separate `FeedPause-debug.apk` file.
