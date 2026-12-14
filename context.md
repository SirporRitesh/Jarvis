# TVLauncher: where we are (saved 2026-12-14, mid-afternoon, for a new session)

## Start here
- **The launcher was just redesigned and is waiting for the owner's verdict** on: tile size, focus growth, motion speed and the TV sounds. They have not given feedback yet. Ask for it first.
- **Do not start plan Tasks 11-14 (Slices 4-6) until the owner says so.**
- Do not install to or change the TV without asking. That happens in Task 14, with the owner present.

## Goal
- A personal launcher ("Aura") for the family's Google TV: no ads, custom UI, and a way back to the original launcher at any time.
- Block ads in videos. Priority: YouTube first, ZEE5 second, JioHotstar last. Ads on live shows and sports are acceptable.
- Owner's constraints: no VPN, no SmartTube.

## The owner's design direction (2026-12-14, after rejecting the first build and first mockups)
- The first build looked "horrendous", like a beginner's web project. Wanted: Apple / tvOS 26 feel, minimal, calm full-screen or blurred background, restrained glass. NOT crowded poster grids or large text-heavy blocks.
- Tiles small to moderate, never huge. No app names under tiles; only TizenTube is marked, as lowercase `Youtube` with a small dot.
- Only the focused tile grows a little. Transitions smooth and gradual, never sudden.
- Keep the TV's own navigation and click sounds, respect the system setting, no doubled sounds.

## What is built now
- `DESIGN.md` is the approved spec; sections 3 and 4 were rewritten to the direction above.
- Plan: `docs/superpowers/plans/2026-12-14-aura-tv-launcher.md`. Tasks 1-10 done, then redesigned (commit `28b16d8`).
- Branch `2026-12-14-aura-tv-launcher`, local commits only, not merged or pushed.
- 40 emulator tests and 35 unit tests pass.
- Screen: a painted dusk wallpaper (drawn in code, no picker), a centred glass dock only as wide as its tiles, 16:9 tiles of 112 x 63 dp, focus scale 1.15 over 260 ms, status pill top right. D-pad Down shows the other apps over the blurred picture.
- The large top panel and its unused logic were deleted (in git history). "Now playing" (Task 12) needs a new small form agreed with the owner.
- `docs/mockups/home-directions.html` holds the earlier three mockups; superseded.

## Not verified
- Sounds: tests confirm one sound is requested per action; nobody has confirmed hearing them.
- Smoothness, loudness and memory on the real TV.
- Whether the Home redirect (Task 11) swallows long-press Home.

## Choices made without the owner (tell them if they ask; change if disliked)
- One wallpaper, no photo picker (offered to add their own photos).
- Folders show four mini icons; the name appears only when opened. Folders cannot be renamed.
- Left and Right stop at the end of a row. Down from the dock goes to the tile underneath.
- First-run dock: installed ones of TizenTube, ZEE5, JioHotstar, Netflix, Prime Video.
- Settings saved by a newer version of the app are ignored and get overwritten on the next change.
- Home / YouTube switches in Settings do nothing yet; "Restore Stock Google TV" only shows a message (Tasks 11 and 13).

## Known minor issues, not fixed
1. Hiding the last app in a folder sends focus to the first tile.
2. A reinstalled pinned app can push another out of a full dock.
3. A damaged config with duplicate folder ids could crash.
4. Errors from the installed-app query are not caught.
5. When TizenTube is removed, stock YouTube returns to the library, not its dock slot.
6. Icon cache is not trimmed in the background; icons can stay stale just after an app update.
7. The add-to-folder menu page has an unguarded focus request.

Fix 3 and 4 before Aura becomes the Home screen. Full ledger: `.superpowers/sdd/2026-12-14-aura-tv-launcher/progress.md` (git-ignored).

## Working on it
- Emulator: `%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe -avd Aura_TV_1080p_API_34 -port 5554 -no-snapshot` (Google TV, 1920x1080, API 34). Keys: arrows, Enter (hold for the app menu), Esc for Back.
- **Always set `ANDROID_SERIAL=emulator-5554` for Gradle device tasks and pass `-s emulator-5554` to adb.** Gradle otherwise installs on every connected device.
- Tests: `./gradlew testDebugUnitTest connectedDebugAndroidTest`. Connected tests uninstall the app afterwards; run `installDebug` again before a review. Pins are lost on uninstall.
- TizenTube (`apk/cobalt-arm.apk`) is installed on the emulator too.
- Very long shell commands fail on this PC; write a script file and run it.

## TV and PC
- TCL "Smart TV Pro", Android 14 (API 34), 32-bit only (`armeabi-v7a`), about 2.4 GB RAM, UI 960 x 540 dp.
- ADB: `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, then `connect 192.168.1.5:5555` (PC already authorised; the IP may change). The PC is currently disconnected from the TV.
- Packages: YouTube `com.google.android.youtube.tv`, ZEE5 `com.graymatrix.did`, JioHotstar `in.startv.hotstar`, stock launcher `com.google.android.apps.tv.launcherx` (HOME priority 2; never disable it).
- Emulators: `Aura_TV_1080p_API_34` (TV) and `Medium_Phone_API_36.0` (phone).

## Changes already made to the TV (from earlier sessions)
- Private DNS set to `dns.adguard-dns.com` (still on). Before: not set. To undo:
  `adb shell settings delete global private_dns_mode` and `adb shell settings delete global private_dns_specifier`
- TizenTube Cobalt v2.0.3 installed. Stock YouTube untouched.
- Developer options and wireless debugging turned on by the owner.
- The launcher itself has never been installed on the TV.

## Ad blocking so far
- AdGuard DNS: YouTube app still plays ads. ZEE5 showed none in one episode and one movie (no paid plan; not properly tested).
- JioHotstar: not tested (trial account).
- TizenTube Cobalt on the TV: no start-of-video ads over several videos, one run of about 15-20 minutes. No full-length test. Owner accepts it.
- TizenTube source: https://github.com/reisxd/TizenTubeCobalt (package `io.gh.reisxd.tizentube.cobalt`). Unofficial, against YouTube's terms, may break. Test as guest, not the main Google account.
- Already told the owner: no patching of YouTube / ZEE5 / JioHotstar apps and no disguising the account to get paid ad-free. Alternatives offered: YouTube Premium Lite, or a helper that mutes / presses Skip.

## Needs the owner in front of the TV
- Press the remote's YouTube button while ADB runs `getevent -lq` (probably `BUTTON_3`, unconfirmed), later test it with an accessibility-service build. Wanted: that button opens TizenTube.
- Check media sessions (for "now playing").
- Stock YouTube is a system app, so `tizentube-bridge` is not expected to install.
