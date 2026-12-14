# Aura TV Launcher Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An ad-free, reversible home screen for the family's TCL Google TV, as described in `DESIGN.md`.

**Architecture:** One Android app module. Decisions (which apps show, where, what the shelf displays, when to redirect) are pure Kotlin functions with JVM tests; Android classes and Compose screens stay thin around them. Stock Google TV remains the system default home.

**Tech Stack:** Kotlin 2.3.21, AGP 8.13.2, Gradle 8.13, JDK 21, Compose BOM 2026.06.01, `androidx.tv:tv-material:1.1.0`, `activity-compose:1.12.4`, `core-ktx:1.17.0`, `lifecycle-runtime-compose:2.10.0`, `palette-ktx:1.0.0`, `datastore-preferences:1.2.1`, `kotlinx-serialization-json:1.10.0`, JUnit 4.13.2.

**Spec:** `D:\TVLauncher\DESIGN.md`

## Global Constraints

- Project root `D:\TVLauncher`, single module `app`, package and applicationId `tv.aura.launcher`.
- `minSdk 31`, `targetSdk 34`, `compileSdk 36`.
- **Never install to or change the TV outside Task 14.** Set `ANDROID_SERIAL=emulator-5554` before every Gradle device task, and pass `-s emulator-5554` to every `adb` command. Gradle otherwise installs on every connected device.
- Never disable `com.google.android.apps.tv.launcherx`. No root.
- No network permission. No ads, recommendations, Apple assets, fonts or symbols. No film or series artwork in the APK.
- No live blur. At most one animated gradient.
- UI is 960 x 540 dp: side margins 48 dp, tiles about 104 dp, gaps 20 dp, corner 24 dp, focus scale 1.08, rim 1.5 dp white 40% to clear, shelf 227 dp, focus debounce 250 ms, backdrop crossfade 600 ms.
- TizenTube `io.gh.reisxd.tizentube.cobalt` shows as `Youtube` (lowercase t) with a corner dot. `com.google.android.youtube.tv` is hidden only while TizenTube is installed.
- Stock home component: `com.google.android.apps.tv.launcherx/.home.HomeActivity`.

## Review Focus

1. A pinned or foldered app is uninstalled or updating: no crash or blank slot, and it returns to its place when reinstalled (Task 3).
2. TizenTube is removed: stock YouTube reappears by itself (Task 3).
3. Saved settings are corrupt or from a newer version: launcher starts with defaults, never a crash loop on Home (Task 5).
4. The focused tile is hidden, moved or removed: focus lands on a neighbour, never nowhere (Task 6).
5. A user deliberately opens stock YouTube, Google TV or TV settings: we do not pull them back (Tasks 11, 13).

## File map

Under `app/src/main/java/tv/aura/launcher/`:

| Path | Responsibility |
|---|---|
| `MainActivity.kt` | Activity, screen state, launching |
| `apps/` | `AppEntry`, `mergeApps`, `AppRepository` |
| `config/` | `LauncherConfig`, default rules, edit operations, `buildLayout`, `ConfigRepository` |
| `ui/tile/` | `Squircle`, `AppTile`, `IconLoader` |
| `ui/home/` | `HomeScreen`, `StatusBar`, `Dock`, `Library`, `TopShelf`, `AmbientBackdrop` |
| `ui/menu/` | `ContextMenu`, `FolderOverlay`, `EditLabelDialog` |
| `ui/settings/` | `SettingsScreen` |
| `shelf/` | `ShelfContent`, `resolveShelf`, `SpotlightCards`, `pickBackdropColor` |
| `media/` | `MediaListenerService`, `MediaRepository` |
| `home/` | `HomeButtonAccessibilityService`, `RedirectPolicy`, `StockLauncher` |

Tests mirror these under `app/src/test/java/` (JVM) and `app/src/androidTest/java/` (emulator).

---

## Slice 1: something on screen

### Task 1: Scaffold that runs on the TV emulator

**Files:** Create `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle wrapper, `.gitignore`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `MainActivity.kt`, a TV banner drawable.

**Interfaces:** Produces a buildable app with `./gradlew testDebugUnitTest assembleDebug`.

- [ ] **Step 1:** Write the Gradle files with the versions above. `.gitignore`: `build/`, `.gradle/`, `local.properties`, `apk/`, `*.apk`.
- [ ] **Step 2:** Generate the wrapper with the cached Gradle 8.13 distribution (`~/.gradle/wrapper/dists/gradle-8.13-bin/*/gradle-8.13/bin/gradle wrapper --gradle-version 8.13`).
- [ ] **Step 3:** Manifest: `MainActivity` with two intent filters, `MAIN` + `LEANBACK_LAUNCHER` and `MAIN` + `HOME` + `DEFAULT`; `launchMode="singleTask"`; `android.software.leanback` required `false`; touchscreen required `false`.
- [ ] **Step 4:** `MainActivity` shows the text `Aura` on a `#07080B` background.
- [ ] **Step 5:** Run `./gradlew assembleDebug`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 6:** Start AVD `Aura_TV_1080p_API_34`, run `./gradlew installDebug`, launch, take a screenshot. Expected: 1920x1080 image showing `Aura`.
- [ ] **Step 7:** Commit `scaffold Aura TV launcher` (include `DESIGN.md`, this plan and `context.md`).

### Task 2: Installed app list

**Files:** Create `apps/AppEntry.kt`, `apps/MergeApps.kt`, `apps/AppRepository.kt`; test `apps/MergeAppsTest.kt`; modify the manifest.

**Interfaces:**
- Produces: `data class AppEntry(val packageName: String, val activityName: String, val label: String, val isLeanback: Boolean)`
- `fun mergeApps(leanback: List<AppEntry>, phone: List<AppEntry>, self: String): List<AppEntry>`
- `class AppRepository(context: Context) { val apps: StateFlow<List<AppEntry>>; fun refresh() }`

- [ ] **Step 1:** Tests: `leanback entry wins over launcher entry for same package`, `own package is excluded`, `result is sorted by label ignoring case`, `package with two activities yields one tile`.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest`. Expected: FAIL, `mergeApps` unresolved.
- [ ] **Step 3:** Implement `mergeApps`, then `AppRepository` using `queryIntentActivities` for both categories and `LauncherApps.registerCallback` for install, update and removal.
- [ ] **Step 4:** Add `<queries>` with the two `MAIN` intents. No `QUERY_ALL_PACKAGES`.
- [ ] **Step 5:** Tests pass. Commit `list installed apps`.

### Task 3: Layout rules

**Files:** Create `config/LauncherConfig.kt`, `config/Defaults.kt`, `config/ConfigOps.kt`, `config/BuildLayout.kt`; tests `config/BuildLayoutTest.kt`, `config/ConfigOpsTest.kt`.

**Interfaces:**
- `@Serializable data class Override(val customLabel: String? = null, val badge: Badge? = null, val hidden: Boolean? = null)`; `enum class Badge { NONE, DOT }`
- `@Serializable data class Folder(val id: String, val name: String, val packages: List<String>)`
- `@Serializable data class LauncherConfig(val version: Int = 1, val overrides: Map<String, Override> = emptyMap(), val pins: List<String>? = null, val folders: List<Folder> = emptyList(), val redirectHome: Boolean = false, val youtubeTarget: String? = TIZENTUBE, val youtubeRedirect: Boolean = false)`
- `data class Tile(val app: AppEntry, val label: String, val badge: Badge)`; `data class FolderTile(val folder: Folder, val tiles: List<Tile>)`
- `data class HomeLayout(val dock: List<Tile>, val folders: List<FolderTile>, val library: List<Tile>, val hidden: List<Tile>)`
- `fun buildLayout(apps: List<AppEntry>, config: LauncherConfig): HomeLayout`
- `LauncherConfig.pin(pkg, currentDock): LauncherConfig?` (null when the dock already has 7), `unpin(pkg, currentDock)`, `move(pkg, delta, currentDock)` (these three write the dock into `pins`, which covers first run), `setHidden`, `setLabel`, `setBadge`, `createFolder`, `addToFolder`, `removeFromFolder`

Rules: an override field that is null falls back to the default rule, so defaults are never written over user edits. `pins == null` means first run: dock is the installed members of `[TIZENTUBE, "com.graymatrix.did", "in.startv.hotstar", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom"]`.

- [ ] **Step 1:** Tests: `tizentube shows as Youtube with dot` (label exactly `Youtube`), `stock youtube hidden when tizentube installed`, `stock youtube visible when tizentube absent`, `user unhide beats default`, `editing label keeps default badge`, `missing pinned package is skipped but stays in config`, `pinned and foldered apps are not repeated in library`, `empty folder is not shown`, `eighth pin returns null`, `move clamps at both ends`.
- [ ] **Step 2:** Run tests. Expected: FAIL, unresolved references.
- [ ] **Step 3:** Implement. A package lives in exactly one of dock, folder or library; pinning removes it from its folder.
- [ ] **Step 4:** Tests pass. Commit `add layout rules`.

### Task 4: Tiles, focus, Dock, Library, status bar

**Files:** Create `ui/tile/{Squircle,AppTile,IconLoader}.kt`, `ui/home/{HomeScreen,Dock,Library,StatusBar}.kt`; test `androidTest/.../HomeScreenTest.kt`.

**Interfaces:**
- Consumes: `HomeLayout`, `Tile`.
- `object Squircle : Shape` (continuous curve, 24 dp)
- `@Composable fun AppTile(tile: Tile, onClick: () -> Unit, onLongClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier)`
- `@Composable fun HomeScreen(layout: HomeLayout, onOpen: (Tile) -> Unit, onMenu: (Tile) -> Unit, onSettings: () -> Unit)`

- [ ] **Step 1:** Tests: `first dock tile has focus on start`, `dpad down reaches library`, `dpad up from dock reaches settings button`, `back scrolls to top and does not finish activity`, `center click calls onOpen`, `returning from an app restores the focused tile`.
- [ ] **Step 2:** Run `./gradlew connectedDebugAndroidTest`. Expected: FAIL.
- [ ] **Step 3:** Implement with Compose Foundation `LazyRow` / lazy grid and stable keys. Focus scale is our own `animateFloatAsState(spring)`; glow and rim per constraints. `IconLoader` loads off the main thread into an `LruCache` of 24 MB; adaptive icons fill the shape, others sit on a tinted plate.
- [ ] **Step 4:** Status bar: time, date, Wi-Fi or Ethernet icon (`ACCESS_NETWORK_STATE`), settings button.
- [ ] **Step 5:** Tests pass. Screenshot with a focused tile and show it to the owner. Commit `add home screen`.

## Slice 2: make it yours

### Task 5: Saved configuration

**Files:** Create `config/ConfigRepository.kt`, `config/ConfigCodec.kt`; test `config/ConfigCodecTest.kt`.

**Interfaces:**
- `fun encodeConfig(c: LauncherConfig): String`; `fun decodeConfig(s: String?): LauncherConfig`
- `class ConfigRepository(context: Context) { val config: Flow<LauncherConfig>; suspend fun update(transform: (LauncherConfig) -> LauncherConfig) }`

- [ ] **Step 1:** Tests: `round trip preserves folders and overrides`, `null gives default`, `garbage text gives default`, `unknown fields are ignored`, `wrong field type gives default`.
- [ ] **Step 2:** Fail, implement (one JSON string in Preferences DataStore, with a corruption handler), pass.
- [ ] **Step 3:** Wire `MainActivity`: `combine(apps, config)` into `buildLayout`. Commit `persist configuration`.

### Task 6: Long-press menu

**Files:** Create `ui/menu/{ContextMenu,EditLabelDialog}.kt`; modify `HomeScreen.kt`, `MainActivity.kt`; test `androidTest/.../ContextMenuTest.kt`.

**Interfaces:**
- `enum class MenuAction { PIN, UNPIN, MOVE_LEFT, MOVE_RIGHT, ADD_TO_FOLDER, NEW_FOLDER, REMOVE_FROM_FOLDER, EDIT, HIDE, APP_INFO }`
- `fun menuActions(tile: Tile, layout: HomeLayout): List<MenuAction>` in `config/`

- [ ] **Step 1:** JVM tests for `menuActions`: docked tile offers UNPIN and moves but not PIN; full dock omits PIN; end tiles omit the impossible move.
- [ ] **Step 2:** Emulator tests: `long press opens menu and release does not activate an item`, `menu key opens menu`, `back closes menu and refocuses tile`, `hiding focused tile focuses neighbour`, `moved tile keeps focus`.
- [ ] **Step 3:** Fail, implement, pass. APP_INFO uses `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`. EDIT offers label text and dot on or off.
- [ ] **Step 4:** Commit `add tile menu`.

### Task 7: Folders

**Files:** Create `ui/menu/FolderOverlay.kt`; modify `Library.kt`; test `androidTest/.../FolderTest.kt`.

**Interfaces:** `@Composable fun FolderOverlay(folder: FolderTile, onOpen: (Tile) -> Unit, onMenu: (Tile) -> Unit, onDismiss: () -> Unit)`

- [ ] **Step 1:** Tests: `folder opens overlay with first tile focused`, `back closes overlay and refocuses folder`, `focus cannot leave overlay`, `removing last app closes overlay and removes folder`.
- [ ] **Step 2:** Fail, implement (2x2 mini icons on the tile; translucent layered fill, no blur), pass. Commit `add folders`.

### Task 8: Settings

**Files:** Create `ui/settings/SettingsScreen.kt`; test `androidTest/.../SettingsTest.kt`.

**Interfaces:** `@Composable fun SettingsScreen(state: SettingsState, actions: SettingsActions)`; `data class SettingsState(val hidden: List<Tile>, val redirectHome: Boolean, val serviceEnabled: Boolean, val youtubeRedirect: Boolean)`; `interface SettingsActions { fun unhide(pkg: String); fun open(tile: Tile); fun setRedirectHome(on: Boolean); fun setYoutubeRedirect(on: Boolean); fun openTvSettings(); fun restoreStock() }`

- [ ] **Step 1:** Tests: `hidden apps listed and can be unhidden or opened`, `tv settings row calls action`, `restore stock sits under Advanced then System`, `warning shows when redirect on and service off`.
- [ ] **Step 2:** Fail, implement, pass. Home-related actions are wired in Task 11. Commit `add settings`.

## Slice 3: the cinema look

### Task 9: Top Shelf app hero

**Files:** Create `shelf/{ShelfContent,ResolveShelf}.kt`, `ui/home/TopShelf.kt`; test `shelf/ResolveShelfTest.kt`.

**Interfaces:**
- `sealed interface ShelfContent { data class Media(val tile: Tile, val snapshot: MediaSnapshot); data class Spotlight(val tile: Tile, val card: SpotlightCard); data class Hero(val tile: Tile) }`
- `data class MediaSnapshot(val packageName: String, val title: String, val subtitle: String?, val isPlaying: Boolean, val artwork: Bitmap?)`
- `data class SpotlightCard(val packageName: String, val headline: String, val body: String, val artRes: Int)`
- `fun resolveShelf(tile: Tile, sessions: List<MediaSnapshot>, cards: Map<String, SpotlightCard>): ShelfContent`

- [ ] **Step 1:** Tests: `live session for focused package wins`, `session of another app is ignored`, `blank title session is ignored`, `card used when no session`, `hero otherwise`.
- [ ] **Step 2:** Fail, implement, pass.
- [ ] **Step 3:** `TopShelf`: 227 dp, 250 ms debounce, Open and App info; collapses and fades as the library scrolls up. Screenshot both states. Commit `add top shelf`.

### Task 10: Ambient backdrop

**Files:** Create `shelf/PickBackdropColor.kt`, `ui/home/AmbientBackdrop.kt`; test `shelf/PickBackdropColorTest.kt`.

**Interfaces:** `fun pickBackdropColor(darkMuted: Int?, muted: Int?, dominant: Int?): Int` (first non-null in that order, lightness capped at 0.28; all null gives `#1A1D26`); `@Composable fun AmbientBackdrop(color: Color)`

- [ ] **Step 1:** Tests: order of preference, bright colour is darkened to lightness 0.28, fallback colour.
- [ ] **Step 2:** Fail, implement, pass. Palette runs off the main thread and is cached per package; 600 ms crossfade on `#07080B`.
- [ ] **Step 3:** Screenshots on three tiles. **Stop: owner reviews the look before Slice 4.** Commit `add ambient backdrop`.

## Slice 4: Home button

### Task 11: Redirect and restore

**Files:** Create `home/{RedirectPolicy,HomeButtonAccessibilityService,StockLauncher}.kt`, `res/xml/accessibility_service.xml`; test `home/RedirectPolicyTest.kt`.

**Interfaces:**
- `sealed interface Verdict { object Ignore; object OpenLauncher; data class OpenApp(val packageName: String) }`
- `fun onKey(keyCode: Int, isUp: Boolean, config: LauncherConfig, screenOn: Boolean): Pair<Boolean /* consume */, Verdict>`
- `fun onWindow(packageName: String, className: String, config: LauncherConfig, screenOn: Boolean, allowedPackage: String?): Verdict`
- `object StockLauncher { fun open(context: Context); fun isServiceEnabled(context: Context): Boolean }`

- [ ] **Step 1:** Tests: `redirect off ignores everything`, `home down is consumed and up opens launcher`, `screen off ignores`, `stock HomeActivity window redirects`, `other launcherx windows do not`, `tv settings window does not`, `allowed package does not redirect`.
- [ ] **Step 2:** Fail, implement, pass.
- [ ] **Step 3:** Service config: `flagRequestFilterKeyEvents`, `canRequestFilterKeyEvents`, `typeWindowStateChanged`, `canRetrieveWindowContent="false"`.
- [ ] **Step 4:** After boot the stock screen may already be showing when the service connects: in `onServiceConnected`, open the launcher if the redirect is on and uptime is under 2 minutes (test `connect soon after boot opens launcher`, `later connect does not`).
- [ ] **Step 5:** Restore stock: set `redirectHome=false`, then `StockLauncher.open` (stock component, falling back to `Settings.ACTION_HOME_SETTINGS`). Stock is not redirected afterwards. Turning the redirect on again (a Settings switch, plus an `Use Aura for Home` tile shown in the library while it is off) reverses it.
- [ ] **Step 6:** On the emulator enable the service with the two `settings put secure` commands in `DESIGN.md` section 7. Verify: Home opens Aura; restore makes Home open stock; `adb uninstall tv.aura.launcher` leaves a working stock home. Commit `redirect Home with a way back`.

## Slice 5: media and spotlight

### Task 12: Media sessions and offline cards

**Files:** Create `media/{MediaListenerService,MediaRepository}.kt`, `shelf/SpotlightCards.kt`, original vector art in `res/drawable/`; test `shelf/SpotlightCardsTest.kt`.

**Interfaces:** `class MediaRepository(context: Context) { val sessions: StateFlow<List<MediaSnapshot>>; fun resume(packageName: String) }`; `val spotlightCards: Map<String, SpotlightCard>` for TizenTube, ZEE5, JioHotstar, Netflix, Prime Video.

- [ ] **Step 1:** Test: every card's copy is non-blank and names no film or series; TizenTube has a card. Fail, implement, pass.
- [ ] **Step 2:** `MediaListenerService` is an empty `NotificationListenerService` used only to obtain `MediaSessionManager` access; notifications are never read. No access or a `SecurityException` yields an empty list.
- [ ] **Step 3:** Grant on the emulator (`cmd notification allow_listener`), play any media app, verify the Media tier and resume; kill the app and verify the hero returns. Commit `show now playing and spotlight`.

## Slice 6: the YouTube button

### Task 13: YouTube redirect logic

**Files:** Modify `home/RedirectPolicy.kt`, its test, `SettingsScreen.kt`.

**Interfaces:** Adds `val youtubeKeyCodes: Set<Int>` to `LauncherConfig` (default empty until captured on the TV).

- [ ] **Step 1:** Tests: `captured key opens target`, `uncaptured key passes through`, `stock youtube window opens target when enabled`, `does nothing when disabled`, `stock youtube opened from Hidden apps is allowed`, `missing target does nothing`.
- [ ] **Step 2:** Fail, implement, pass. The Hidden-apps allowance lasts until a different app comes to the front. Default stays off. Commit `add YouTube button redirect`.

### Task 14: On the TV (owner present, asks before each change)

- [ ] **Step 1:** `adb connect 192.168.1.5:5555`; run `getevent -lq` while the owner presses the YouTube button. Record the key.
- [ ] **Step 2:** With approval: install the APK and run the `DESIGN.md` section 7 commands, re-checking first that no other accessibility service is enabled.
- [ ] **Step 3:** Check Home, long-press Home, boot, restore stock, and whether the YouTube key reaches the service. If long-press Home loses its stock action, report it to the owner before changing anything.
- [ ] **Step 4:** Set the captured key, or use the window fallback. Play TizenTube, JioHotstar and Netflix and record `dumpsys media_session`.
- [ ] **Step 5:** Judge smoothness and memory on the real TV; record results in `context.md`. Commit.
