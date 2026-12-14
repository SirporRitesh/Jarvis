# TVLauncher: where we are (as of 2026-12-14, about 1 AM)

## Goal
- A personal launcher for the user's Google TV: no ads, custom UI, and a way back to the original launcher at any time.
- Block ads in videos. Priority: YouTube first, ZEE5 second, JioHotstar last. Ads on live shows and sports are acceptable.
- User's constraints: no VPN, no SmartTube.

## TV and PC
- TCL "Smart TV Pro", Android 14 (API 34), 32-bit only (`armeabi-v7a`).
- ADB: `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, then `connect 192.168.1.5:5555` (PC is already authorised; the IP may change).
- Apps: YouTube `com.google.android.youtube.tv`, ZEE5 `com.graymatrix.did`, JioHotstar `in.startv.hotstar`, stock launcher `com.google.android.apps.tv.launcherx`.
- Emulators on PC: `Medium_Phone_API_36.0` (phone) and `Aura_TV_1080p_API_34` (Google TV, x86). SDK command-line tools now installed in `cmdline-tools/latest`.

## Changes made to the TV
- Private DNS set to `dns.adguard-dns.com` (still on). Before: not set. To undo:
  `adb shell settings delete global private_dns_mode` and `adb shell settings delete global private_dns_specifier`
- TizenTube Cobalt (`cobalt-arm.apk`, v2.0.3) **installed on the TV** on 2026-12-14 and tried (see results below). Stock YouTube is untouched. So steps 1 and 2 under "Next steps" are done.
- Developer options and wireless debugging were turned on by the user.

## Results so far
- AdGuard DNS, YouTube app: **ads still play**.
- AdGuard DNS, ZEE5: no ads in one episode and one movie. **Open question:** does the user have a paid ZEE5 plan? If so, the DNS may not be the reason.
- JioHotstar: not tested (account is on a trial).
- TizenTube Cobalt v2.0.3 (suggested by the user) on the emulator: installs, opens, guest mode works, **video never played**, so ad blocking is **untested**. The ARM-on-x86 translation may be the cause (unconfirmed).

## TizenTube on the TV: first results (2026-12-14, about 2 AM)
- Plays fine; the user says the interface is the same as YouTube's (only the icon differs) and they are fine with that.
- The user watched about 20 minutes and saw no ads. Screen captures of the last 6.5 minutes (to the end of the episode) showed none either.
- Not yet proven. **Waiting for:** the user to run a full video and report the result. Ask for it first.
- Screen captures and the emulator snapshot `snap_2026-12-14_00-50-51` have been deleted.

## Later on 2026-12-14: user's report, accepted as good enough to start design
- TizenTube: several videos opened and one run for about 15 minutes, no start-of-video ads. No full-length test.
- ZEE5: no paid plan, so the earlier open question is answered. No proper test yet; current state accepted.
- New wishes (not yet built or verified): the remote's YouTube button opens TizenTube; TizenTube shows as "YouTube" but stays tellable apart from stock. Proposed: do the name/icon in our launcher's tile (no APK changes); check over ADB what the button sends.

## TizenTube Cobalt
- Source: https://github.com/reisxd/TizenTubeCobalt (releases only). Package `io.gh.reisxd.tizentube.cobalt`.
- v2.0.3 `cobalt-arm.apk` is installed on the TV (copy in `D:\TVLauncher\apk\`).
- Unofficial, against YouTube's terms, may break with YouTube changes. Test as guest, not with the main Google account.

## Assistant's stance (already told to the user)
- Will not patch the YouTube / ZEE5 / JioHotstar apps or disguise the account to get the paid ad-free tier.
- Other options offered: YouTube Premium Lite (about ₹89/month), or a helper that mutes / presses Skip.

## Launcher design (APPROVED 2026-12-14)
- Blueprint: `D:\TVLauncher\DESIGN.md` (section 0 changes accepted; spotlight = offline cards only). Project folder is `D:\TVLauncher`.
- Plan: `D:\TVLauncher\docs\superpowers\plans\2026-12-14-aura-tv-launcher.md`. Waiting for the user to review it and pick how to execute it.
- Emulator: AVD `Aura_TV_1080p_API_34`, created and boot-checked (1920x1080, 320 dpi, API 34; same stock launcher component and HOME priority 2 as the TV). Start it with `emulator.exe -avd Aura_TV_1080p_API_34`. PC was disconnected from the TV so builds cannot install on it.

## TV check, 2026-12-14 about noon (read-only, nothing changed)
- TV was reachable at `192.168.1.5:5555`.
- Stock launcher: `com.google.android.apps.tv.launcherx/.home.HomeActivity`, HOME priority 2.
- Stock YouTube is a system app, so `tizentube-bridge` is not expected to install.
- YouTube button is probably `BUTTON_3` (handled by the stock launcher). NOT confirmed.

## Reminder: needs the user in front of the TV
- Press the remote's YouTube button while ADB runs `getevent -lq`; later test it with an accessibility-service build.
- Do not change anything on the TV before that without asking.

## Build status (2026-12-14, afternoon)
- Plan Tasks 1-10 built, then **visually redesigned** at the owner's direction (DESIGN.md sections 3 and 4 revised): painted wallpaper, small glass dock, nameless 16:9 tiles, only the focused tile grows, gentler motion, TV navigation and click sounds. The top panel is gone.
- 40 emulator tests and 35 unit tests pass. Branch `2026-12-14-aura-tv-launcher`, not merged.
- Waiting for: the owner to check motion, tile size, focus growth and sounds on the emulator. **Do not start Tasks 11-14 (Slices 4-6) until they say so.**
- The emulator cannot prove smoothness or loudness on the real TV. Nothing was installed on the TV.
- Run tests only with `ANDROID_SERIAL=emulator-5554`. Connected tests uninstall the app afterwards.
- Older rulings and deferred minors: `.superpowers/sdd/2026-12-14-aura-tv-launcher/progress.md` (git-ignored).

## Next steps
1. Owner checks the redesign; apply changes.
2. Then Tasks 11-13 and Task 14 on the TV with the owner present.
