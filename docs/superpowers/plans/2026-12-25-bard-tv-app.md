# Bard TV app: build steps

**Spec:** `docs/superpowers/specs/2026-12-25-bard-tv-app-design.md`. Built in one session by one builder.

## Decided after the first test (2026-12-25)
- Google Search is not on the Gemini free tier. Owner chose Tavily search (free, 1,000 a month); Gemini writes the answer from the results.
- Pictures come from Tavily's image results, shown only when the answer asks for them. This replaces the Wikipedia idea.
- Keys `GEMINI_API_KEY` and `TAVILY_API_KEY` in `local.properties`. Model `gemini-3.5-flash-lite`.
- Voice: record on the TV, Gemini turns it into text (any of English, Hindi, Telugu), then the normal search and answer.

## Tasks
- [ ] 1. `bard/` module; `Logic.kt` (formatting, end-of-speech, reply parsing) with unit tests first.
- [ ] 2. `Api.kt` (Tavily, Gemini), `Recorder.kt`, `ChatViewModel.kt`, `MainActivity.kt` matching `docs/mockups/ask-app.html`.
- [ ] 3. Check on the emulator: typed question, follow-up, picture question, error and Retry, Back.
- [ ] 4. On the TV, when free: mic test in three languages; install Bard.
- [ ] 5. `keyhook/`: SonyLIV button opens Bard; try the mic button while Bard is on screen (needs key codes from the TV).
- [ ] 6. Remove `spike/`, update `context.md`.
