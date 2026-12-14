# Aura TV Launcher: design and technical blueprint

**Status: APPROVED by the owner on 2026-12-14**, including section 0 changes #1 to #7 and spotlight option (a). Project folder: `D:\TVLauncher`. Plan: `docs/superpowers/plans/2026-12-14-aura-tv-launcher.md`.
Evidence tags: **[TV]** read from the TV over ADB (read-only), **[DOC]** published source, **[UNTESTED]** my expectation, to be proven.

## 0. Changes to your spec (please approve)

| # | Your spec | Problem | Proposed |
|---|---|---|---|
| 1 | Boots into our launcher via `set-home-activity` | Stock launcher holds HOME at priority 2 **[TV]**. A sideloaded app cannot outrank it while it is enabled. | Stock stays the system default; our accessibility service redirects Home to us. |
| 2 | Restore stock "resets preferred home activity" | An app cannot set the default home. | Not needed with #1: turn the redirect off and open stock. |
| 3 | ADB command ends `/.HomeActivity` | Wrong name. It is `com.google.android.apps.tv.launcherx/.home.HomeActivity` **[TV]**. | Corrected in section 8. |
| 4 | `tizentube-bridge` as fallback | It needs stock YouTube uninstalled and takes its package ID **[DOC]**. YouTube is a system app on this TV **[TV]**, so it almost certainly cannot install. | Document as not viable. Fallback: watch for stock YouTube opening, then open TizenTube. |
| 5 | `tv-foundation` / `TvLazyRow` | `tv-foundation` 1.0.0 has no lazy layouts (checked in the published library) **[DOC]**. | Compose Foundation `LazyRow`; drop `tv-foundation`. |
| 6 | TMDB spotlight | TMDB cannot know what is in your Netflix account. It can only show popular titles, which is a recommendation row. | **Your call** (section 4). |
| 7 | Frosted glass | Real blur of what is behind a panel is not offered by Compose, and costs too much on this TV. | Translucent layered fill that looks frosted. |

## 1. Intent

A calm, ad-free home screen for the family's TCL Google TV, reversible at any time.

- **Goals:** no ads or recommendations in the launcher; Apple-like spatial feel with our own identity; TizenTube easy for family to find; one-step return to Google TV.
- **Non-goals:** blocking ads inside apps; replacing TV settings or HDMI input handling; store publishing.
- **Anti-goals:** looks like an Apple TV copy; family gets stuck; stock launcher disabled; anything that needs root.

## 2. Target device **[TV]**

| | |
|---|---|
| Model | TCL "Smart TV Pro" (device `G08`; 65T8D per owner) |
| OS | Android 14, API 34, 32-bit ARM |
| Screen | UI 1920x1080 at 320 dpi = **960 x 540 dp** (panel 3840x2160) |
| RAM | 2.4 GB total, about 0.76 GB free when checked |
| Home holder | `com.google.android.apps.tv.launcherx` |
| Remote | `BT_RC833A_B6` (vendor `0417`, product `0304`) |

## 3. Visual system

- **Canvas:** near-black, with a radial gradient tinted from the focused app's icon (`palette-ktx`), crossfade about 600 ms after a 250 ms focus debounce. Dark, muted swatches only, so text stays readable.
- **Status bar:** clock, date, network (Wi-Fi or Ethernet), settings button. Reachable with D-pad Up.
- **Tiles:** continuous-curve squircle (custom `Shape`, 24 dp), about 104 dp, 20 dp gaps, 48 dp side margins (overscan).
- **Focus:** spring scale to 1.08 (our own animation; the `tv-material` card scale is not a spring **[UNTESTED]**), palette-tinted glow (a black shadow is invisible on a black canvas), 1.5 dp rim gradient, white 40% to clear. Label under the focused tile.
- **Icons:** adaptive icons fill the squircle; banner-only or legacy icons sit on a tinted plate. Loaded off the main thread and cached with a size cap.
- **Identity:** our own icon set for chrome; no Apple assets, fonts or symbols.
- **Performance budget:** no live blur, at most one animated gradient, smooth D-pad movement on the real TV.

## 4. Layout

**Zone 1, Top Shelf (about 42%, 227 dp).** Follows the focused Dock tile. First match wins:

1. **Media:** the focused app has a live `MediaSession`: artwork, title, state, resume.
2. **Spotlight:** streaming app with a spotlight card.
3. **App hero:** palette banner, name, Open and App info.

- Needs notification access, granted by ADB (section 7). A session disappears when Android kills the app, likely with this little RAM. Then we show the normal hero, not a stale "resume".
- Whether TizenTube, JioHotstar and Netflix publish artwork is **[UNTESTED]**.
- **Spotlight content (decided):** our own offline cards with original artwork. No network, no key, nothing promotional, no film or series artwork. TMDB is not built.

**Zone 2, Top Dock.** One `LazyRow`, pinned apps, maximum 7, stable keys, focus restored on return.

**Zone 3, Library.** Grid of the other visible apps and folders. Scrolling down fades and collapses the shelf. Folder: 2x2 mini icons in a squircle; opens a centred overlay; Back closes it and returns focus to the folder.

**Back on the home screen** closes overlays, then scrolls to top, then does nothing.

## 5. Apps, overrides, context menu

- Source: `PackageManager`, `LEANBACK_LAUNCHER` and `LAUNCHER`, one tile per package (Leanback preferred). Needs `<queries>` entries (Android 11+), not `QUERY_ALL_PACKAGES`. Refresh on install and removal.
- The TV has many TCL apps (dashboard, exhibit, guard and others) **[TV]**; all show until you hide them.
- `Preferences DataStore` holds `customLabel`, `badgeType`, `isHidden`, pin order and folders (the structured parts as one JSON string).
- **Defaults:** `io.gh.reisxd.tizentube.cobalt` shows as **`Youtube`** (lowercase t) with a corner dot. `com.google.android.youtube.tv` is hidden **only if TizenTube is installed**, so nobody is left without YouTube. Defaults apply once and never overwrite your edits.
- **Long-press OK** (Menu key too): Pin or Unpin, Move Left or Right, Add to, Create or Remove from folder, Edit label and badge, Hide, App info. The release after a long press must not click the first menu item.
- **Settings:** hidden apps, remote buttons, TV settings (Android), Advanced > System > Restore Stock Google TV.

## 6. Home and remote buttons

### Approaches

| | How | Trade-off |
|---|---|---|
| **A (recommended)** | Stock stays default. Accessibility service catches Home and opens us. | Nothing disabled, easy to undo. Brief stock flash after boot. Depends on the service staying on. |
| B | `pm disable-user` on `launcherx`, then `set-home-activity`. | Cleanest boot, but breaks your "never disable" rule, and the stock launcher receives the remote's app buttons **[TV]**, so those would likely stop working. |
| C | `set-home-activity` only. | Does not work here (priority 2). |

We still declare `HOME` and `DEFAULT`, so the app works as a normal home where allowed (emulator, other boxes).

### `HomeButtonAccessibilityService` (approach A)
- Filters key events; on Home, opens us (from our own screen, scrolls to top). Long-press Home must keep its stock behaviour. **[UNTESTED]**
- Opens us after boot, and when the stock `HomeActivity` comes to the front. Only that screen, not other stock panels.
- Does nothing while the screen is off, or while the redirect is switched off.
- Launching from the service should be allowed on Android 14 **[UNTESTED]**; fallback is the "display over other apps" permission.
- A public report says Android TV 14 can switch such services off **[DOC, single forum post]**. Our app shows a warning when it is off.

### YouTube button
- Stock launcher registers as receiver for `BUTTON_3`, `MACRO_1`, `FEATURED_APP_1`, `GUIDE`, `PROFILE_SWITCH` **[TV]**.
- `BUTTON_3` is the likely YouTube key, but this remote's layout file does not list the usual YouTube code **[TV]**. **Not confirmed: needs a physical press.**
- Order of attempts: (1) intercept the key in the service; (2) when stock YouTube opens from the button, open TizenTube (brief flash). Opening stock YouTube from Hidden Apps must stay possible.
- A TCL Android 14 owner reports this button sends a plain app launch and hardware keys may not reach accessibility **[DOC]**. So (2) may be what we end up using.
- Target package is a setting; default TizenTube.

## 7. Setup over ADB

```
adb install aura.apk
adb shell settings put secure enabled_accessibility_services tv.aura.launcher/.HomeButtonAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener tv.aura.launcher/.MediaListenerService
```
No accessibility service was enabled on the TV when checked, so the second line overwrites nothing **[TV]**. Re-check before running it.

## 8. Getting back to stock

1. **In the app:** Settings > Advanced > System > Restore Stock Google TV: switches the redirect off and opens `launcherx`. Home then behaves as stock. A tile in our app switches it back on.
2. **ADB, if the app misbehaves** (any one is enough):
```
adb shell am force-stop tv.aura.launcher
adb uninstall tv.aura.launcher
```
3. **If Home was ever re-pointed (emulator or other device):**
```
adb shell cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity
```
On the emulator, where stock may be missing, the in-app option falls back to `Settings.ACTION_HOME_SETTINGS`.

## 9. Build plan

- Kotlin, Compose, `androidx.tv:tv-material:1.1.0`, Compose Foundation lazy layouts, `palette-ktx:1.0.0`, `datastore-preferences`. Single module, package `tv.aura.launcher`. `minSdk` 31, `targetSdk` 34.
- **Emulator:** only a phone image is installed. Download an Android 14 Google TV image and create a 1080p, 320 dpi TV AVD.

| Slice | Delivers | Proven by |
|---|---|---|
| 1 | Scaffold, app list, static Dock and grid, focus physics | Emulator screenshots |
| 2 | DataStore overrides, context menu, hide, reorder, folders | Unit tests and emulator |
| 3 | Top Shelf hero and ambient backdrop | Emulator |
| 4 | Home redirect, restore stock | Emulator, then TV |
| 5 | Media tier, spotlight | Emulator, then TV |
| 6 | YouTube button | TV only |

The emulator cannot prove TCL button behaviour or real-TV smoothness.

## 10. To check on the TV (owner present)

1. Press the YouTube button while ADB captures (`getevent -lq`).
2. With a test build: do Home and YouTube reach the service?
3. While TizenTube, JioHotstar and Netflix play: `dumpsys media_session` for artwork.

## Sources
- [tizentube-bridge](https://github.com/TobiPeterG/tizentube-bridge)
- [TCL Android 14 button report](https://github.com/rnjnkr/tizentube-cobalt-google-assistant-bridge/issues/1)
- [Jetpack TV releases](https://developer.android.com/jetpack/androidx/releases/tv)
- [Background activity start rules](https://developer.android.com/guide/components/activities/background-starts)
