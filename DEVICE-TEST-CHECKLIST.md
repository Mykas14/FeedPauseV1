# FeedPause device acceptance checks

These checks are **pending**, not completed results. Record the phone model, Android version, TikTok package/version, FeedPause APK hash, and date when testing. Use a test phone/profile for cases that clear data or change time.

## Setup and accessibility

- [ ] Install on Android 10 or newer and launch successfully.
- [ ] With permissions absent, show protection inactive and a clear setup path.
- [ ] Deny/cancel each consent dialog: no permission is granted and the app remains usable.
- [ ] Enable usage access and the FeedPause accessibility service using Android Settings.
- [ ] The service remains inactive for enforcement until the first allowance is saved.
- [ ] A missing or disabled TikTok installation is clearly identified.
- [ ] Test TalkBack, maximum font size, small screen, rotation, and keyboard input. Buttons and error messages remain reachable.

## Counting and enforcement

- [ ] Set the initial allowance to one minute on a day with no prior TikTok use, or choose just above measured usage.
- [ ] Time TikTok with an independent stopwatch. Include time spent in messaging; check the keyboard does not interrupt the timer.
- [ ] Switch to another app, return home, open the recent-apps screen, and open/dismiss the notification shade. Background time must not be counted and counting must resume when returning to TikTok.
- [ ] Lock the screen and leave it locked for 30 seconds. That time must not be counted. Unlock and return to TikTok.
- [ ] At exhaustion, the blocking screen appears within two seconds under normal operation. Record actual delay; do not mark this passed from a unit test.
- [ ] Blocked TikTok cannot receive taps or scroll gestures through the overlay.
- [ ] Return home and Back leave the user able to use the phone. Settings and other apps remain accessible.
- [ ] Reopen TikTok from launcher, Recents, and a notification: each route is blocked.
- [ ] Leave the block showing for 30 seconds. That interval must not inflate usage.
- [ ] Enable usage access after using TikTok earlier in the day. Dashboard includes available earlier usage; missing history is described without fabricated time.

## Day boundaries and persistence

- [ ] Reject blank, zero, negative, decimal, non-numeric, and >1,440-minute values. Accept 1 and 1,440.
- [ ] Increase/decrease the saved allowance: today's value stays fixed and tomorrow's scheduled value is shown.
- [ ] A larger pending allowance does not bypass an existing block.
- [ ] At real local midnight, a fresh allowance applies and any open blocking screen releases. Test an active TikTok session crossing midnight separately.
- [ ] Reboot, unlock, and reopen TikTok. Verify Android reconnects the service, today's allowance persists, and usage is reconciled without doubling.
- [ ] Close FeedPause's dashboard and remove it from Recents. Test whether protection remains active on that phone.
- [ ] Revoke usage access during TikTok use. The overlay is removed and the dashboard reports inactivity. Regrant it and confirm protection recovers.
- [ ] Disable/re-enable accessibility access. The dashboard reports the loss and recovery of the service.
- [ ] Check behavior after battery saver or manufacturer background restrictions interrupt the service.

## Limits of the prototype

Time-zone/clock tampering, clearing data, uninstalling, force-stop, split-screen, picture-in-picture, cloned apps, work profiles, and TikTok Lite are not tamper-resistant or accepted production scenarios. Do not use clock changes on a participant's everyday phone to simulate midnight. Automated core tests cover midnight arithmetic, including daylight-saving boundaries; a real-device midnight test remains necessary.

If a check fails, record the exact steps, expected/actual outcome, and service/permission state. Do not describe the prototype as device-validated until these checks have actually been run.
