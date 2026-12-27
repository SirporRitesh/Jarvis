## TTS & Voice Rules (Do Not Change)
- **Leave `local.properties`, `FISH_API_KEY`, and `FISH_REFERENCE_ID` completely untouched.** Never read, modify, or replace them.
- **Keep existing Fish Audio TTS wiring intact** in both `bard` (`FishVoice.kt`, `Speaker.kt`) and `phone` (`FishVoice.kt`, `AssistActivity.kt`).
- **Routing rule:** Connected/public replies use `FishRequest` first with Google TTS only as an offline/error fallback. Private replies (notifications) stay on offline Google TTS.
- Do **not** revert, strip out, or disable `FishRequest` or `BuildConfig.FISH_*` fields during refactors or new features.
- When a task finishes, do **not** run a release build/install with placeholder keys—just run unit tests and give me the `gradlew` + `adb` commands.