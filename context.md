# TVLauncher: where we are (saved 2026-12-15)

## Start here
- **Work is paused.** The owner will come back later to redesign the custom launcher UI. Ask what they want before changing it.
- The launcher stopped after **Slices 1-3 (plan Tasks 1-10)** plus one redesign. **Do not start Tasks 11-14 (Slices 4-6) until the owner says so.**
- The owner had a first look at the redesign in the emulator but gave **no verdict** on tile size, focus growth, motion speed or sounds; they said the launcher design will be revisited later.
- Do not install to or change the TV without asking.

## Live on the TV now (TCL 65T8D)
- **Patched "Youtube"**: TizenTube Cobalt 2.0.3 (`io.gh.reisxd.tizentube.cobalt`), renamed `Youtube`, owner's artwork plus a small dot, signed with our key. It is the only TizenTube copy. It sits at the end of the "Your apps" row. The reinstall erased the old sign-in and settings.
- **Private DNS `dns.adguard-dns.com`** (set in an earlier session, not rechecked at wrap-up). Before: not set. To undo:
  `adb shell settings delete global private_dns_mode` and `adb shell settings delete global private_dns_specifier`
- Developer options and wireless debugging are on (turned on by the owner).
- Stock YouTube is untouched. **The Aura launcher has never been installed on the TV.**
- **YouTube remote button now opens the patched "Youtube"** (installed 2026-12-15 with the owner's OK; owner confirmed it works). Helper app `tv.aura.keyhook` (module `keyhook/`): an accessibility service that swallows `KEYCODE_BUTTON_3` (190) and starts `io.gh.reisxd.tizentube.cobalt`. Why it is needed: TCL's `launcherx:coreservices` (`GlobalKeyListener`) launches the package `com.google.android.youtube.tv` by name, so renaming or re-icon-ing TizenTube cannot redirect it.
  - TCL's `TclAppBoot` blocks background binds from new apps (`callee_doesn't_have_OP_AUTO_START_permission`). Fix, needed again after any reinstall: `adb shell cmd appops set tv.aura.keyhook AUTO_START allow`, then switch the service on: `adb shell settings put secure enabled_accessibility_services tv.aura.keyhook/tv.aura.keyhook.YouTubeKeyService`.
  - If TizenTube is missing the button does nothing (no fallback to stock). To undo: `adb uninstall tv.aura.keyhook` and `adb shell settings put secure enabled_accessibility_services ""`.
  - Build: `./gradlew :keyhook:assembleDebug`, APK in `keyhook/build/outputs/apk/debug/`.

## Updating the patched "Youtube"
1. Put the new official **32-bit** APK at `apk/cobalt-arm.apk`.
2. From `D:\TVLauncher`: `python -I patch/build.py apk/cobalt-arm.apk` (writes `patch/out/youtube.apk`).
3. `adb -s 192.168.1.5:5555 install --no-incremental -r patch/out/youtube.apk`
- Needs a JDK, Python with Pillow, Android build tools, and `patch/tools/apktool.jar` (3.0.3, git-ignored; re-download from https://github.com/iBotPeaches/Apktool/releases).
- **`signing/youtube.keystore` and `signing/keystore.pass` are git-ignored and exist only on this PC.** Back them up. Without them an update needs an uninstall.
- TizenTube's own in-app update cannot install over our signature.
- Rollback: uninstall, then install `patch/tv-original.apk` (git-ignored copy of the official 2.0.3).
- The TV's home row crops square icons to a circle, so the dot sits inside the circle on the icon.

## Goal
- A personal launcher ("Aura") for the family's Google TV: no ads, custom UI, and a way back to the original launcher at any time.
- Block ads in videos. Priority: YouTube first, ZEE5 second, JioHotstar last. Ads on live shows and sports are acceptable.
- Owner's constraints: no VPN, no SmartTube.

## The owner's design direction (2026-12-14, after rejecting the first build and first mockups)
- The first build looked "horrendous", like a beginner's web project. Wanted: Apple / tvOS 26 feel, minimal, calm full-screen or blurred background, restrained glass. NOT crowded poster grids or large text-heavy blocks.
- Tiles small to moderate, never huge. No app names under tiles; only TizenTube is marked (`Youtube`, small dot).
- Only the focused tile grows a little. Transitions smooth and gradual, never sudden.
- Keep the TV's own navigation and click sounds, respect the system setting, no doubled sounds.

## Where the launcher stands
- `DESIGN.md` is the approved spec; sections 3 and 4 follow the direction above.
- Plan: `docs/superpowers/plans/2026-12-14-aura-tv-launcher.md`. Tasks 1-10 done, then redesigned (commit `28b16d8`).
- Branch `2026-12-14-aura-tv-launcher`, local commits only, not merged or pushed.
- Screen: a painted dusk wallpaper (drawn in code, no picker), a centred glass dock only as wide as its tiles, 16:9 tiles of 112 x 63 dp, focus scale 1.15 over 260 ms, status pill top right. D-pad Down shows the other apps over the blurred picture. The TizenTube tile shows the owner's `YTicon.png` artwork plus the dot.
- The large top panel and its unused logic were deleted (in git history). "Now playing" (Task 12) needs a new small form agreed with the owner.
- `docs/mockups/home-directions.html` holds the earlier three mockups; superseded.

## Not verified
- Sounds: tests confirm one sound is requested per action; nobody has confirmed hearing them.
- Smoothness, loudness and memory of Aura on the real TV.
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
`ContextMenuTest.editingTheLabelSavesIt` failed once on 2026-12-14, then passed twice on rerun.

## Working on it
- Emulator: `%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe -avd Aura_TV_1080p_API_34 -port 5554 -no-snapshot` (Google TV, 1920x1080, API 34). Keys: arrows, Enter (hold for the app menu), Esc for Back. The unused phone emulator was deleted to free C: space.
- The emulator writes a 2 GB `snapshots\default_boot\ram.img` in its AVD folder each run; safe to delete when it is closed.
- **Always set `ANDROID_SERIAL=emulator-5554` for Gradle device tasks and pass `-s emulator-5554` to adb.** Gradle otherwise installs on every connected device, including the TV.
- Tests: `./gradlew testDebugUnitTest connectedDebugAndroidTest`. Connected tests uninstall the app afterwards; run `installDebug` again before a review. Pins are lost on uninstall.
- Very long shell commands fail on this PC; write a script file and run it.

## TV and PC
- TCL "Smart TV Pro", Android 14 (API 34), 32-bit only (`armeabi-v7a`), about 2.4 GB RAM, UI 960 x 540 dp.
- ADB: `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, then `connect 192.168.1.5:5555` (PC already authorised; the IP may change). Disconnected at wrap-up.
- Packages: YouTube `com.google.android.youtube.tv`, ZEE5 `com.graymatrix.did`, JioHotstar `in.startv.hotstar`, stock launcher `com.google.android.apps.tv.launcherx` (HOME priority 2; never disable it).

## Ad blocking so far
- AdGuard DNS: YouTube app still plays ads. ZEE5 showed none in one episode and one movie (no paid plan; not properly tested).
- JioHotstar: not tested (trial account).
- TizenTube Cobalt on the TV (official build): no start-of-video ads over several videos, one run of about 15-20 minutes. No full-length test, and none yet on the patched build. Owner accepts it.
- TizenTube source: https://github.com/reisxd/TizenTubeCobalt. Unofficial, against YouTube's terms, may break. Use guest mode, not the main Google account.
- Already told the owner: no patching of YouTube / ZEE5 / JioHotstar apps to remove ads and no disguising the account to get paid ad-free. Alternatives offered: YouTube Premium Lite, or a helper that mutes / presses Skip.

## Needs the owner in front of the TV
- Check media sessions (for "now playing").
- Stock YouTube is a system app, so `tizentube-bridge` is not expected to install.

## Boot / lag audit of the TCL TV (2026-12-15, read-only, nothing changed)
- Owner's complaint: after every boot the first seconds lag and input is delayed; fine for a few days after a clean start, then it comes back.
- Findings: storage fine (19% used). RAM is the problem: 2.4 GB total, about 650 of 900 MB swap in use, load average about 22 on 4 cores, about 900 MB available including cache. `katniss:interactor` (Google voice) used about 28% CPU in one sample.
- Many apps stay loaded: YouTube, TizenTube, Spotify, Katniss (3 processes, about 400 MB), Play Store (2), Ambient/dreamx plus smarthome (about 240 MB), `setupwraith` (about 75 MB), TCL game bar, Miracast, AirPlay.
- Third-party apps installed: Apple TV, Spotify, Jio Games, Red Ball 4, Vector Unit game, SonyLIV, ZEE5, JioHotstar, plus our TizenTube and `tv.aura.keyhook`.
- A custom launcher would not fix this: stock `launcherx` is a system app and keeps running. Animation scale 0.5x was rejected by the owner (they do not want the feel toned down) and it would not free memory anyway.
- Owner's decisions so far (nothing done yet; owner said "hold this for a moment"): uninstall unused apps later; no need for `setupwraith` (re-enable with `pm enable` if an account needs adding); wants unneeded TCL apps gone but keep Apple AirPlay (`com.tcl.airplay2`, `com.mediatek.AirplayAPK`, `com.mediatek.airplaydaemon`) and Miracast; keep Katniss because the remote's mic button needs it; Ambient mode question unanswered; the owner will switch off personalised recommendations in the TV's own settings (not reachable over ADB).
- **Never disable the core TCL packages**: `com.tcl.tv`, `com.tcl.tvinput`, `com.tcl.systemserver`, `com.tcl.providers.config`, `com.tcl.inputmethod.international`, `com.tcl.globalkeyoverlay`. They run HDMI, live TV, the remote and the keyboard. Disable only clearly optional ones (`gamebar`, `hotelmenu`, `hearaid`, `exhibit`), with the owner approving the exact list. Use `pm disable-user --user 0`, which is reversible.
- Next step: take a snapshot right after a reboot and compare. Needs wireless debugging re-authorised after the reboot.

## Airtel Xstream Box (HDMI 1; Airtel 4K Xstream IPTV1-VT, model `UIW4078ATL`)
- USB/wireless debugging is locked by operator firmware, so **no ADB on this box**.
- **TO VERIFY (owner will check 2026-12-16):** the box's real IP. The Gemini notes say `192.168.1.128`; the owner remembers `192.168.1.13`. Neither answered a ping from the PC on 2026-12-15 (box probably in standby). Read it on the box under Settings, Network, then correct this section and the static-IP / gateway lines below.
- Wi-Fi uses a static IP (`192.168.1.128`, gateway `192.168.1.1`, prefix 24) with **DNS 1 `94.140.14.49` and DNS 2 `94.140.14.59`**: the owner's personal AdGuard DNS profile on `adguard-dns.io`, linked to the home's public IP. If Airtel Fiber reassigns the public IP (for example after a router reboot), relink it on `adguard-dns.io`.
- Allowlist rule `@@||conviva.com^` stops ZEE5 showing `Error Code: [ATV] MC-500` during playback. `doubleclick.net`, `googlesyndication.com`, `adtrafficquality.google`, `criteo.net` and `app-measurement.com` stay blocked.
- If MC-500 returns, check the AdGuard DNS query log at the time of the error for an ad-stitching or analytics domain that needs an exception.
- DNS cannot remove ZEE5's in-video ads (stitched in by ZEE5's servers); it only cuts banner and tracker ads. Owner was told; no patching of ZEE5 (see "Ad blocking so far").
- Next: check that ZEE5 stays stable on the box over a full episode.
