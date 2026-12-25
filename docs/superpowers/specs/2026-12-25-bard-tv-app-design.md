# Bard: an ask-anything app for the TV (design)

Look and behaviour reference: `docs/mockups/ask-app.html`, seen and liked by the owner on 2026-12-25.

## Why
The TV's built-in Gemini answers correctly, but its screen is awkward and pushes videos. The owner wants to ask everyday questions (for example "Does Finn Allen have a match today?") and read a proper answer, like the Gemini app on a phone.

## Goals
- App named **Bard** on the TCL 65T8D (Android 14, 32-bit, 960 x 540 dp).
- One plain dark screen: a greeting using "Ritesh" that differs on each opening, and a typing bar with a mic.
- Ask by voice with the TV remote, or by typing. Speech in English, Hindi and Telugu, without switching a setting if possible; the answer comes back in the language asked.
- After install, the remote's SonyLIV shortcut button opens Bard (through `keyhook/`).
- Answers use Google Search and keep their formatting (headings, bold, bullets), scrollable with Up and Down.
- Follow-up questions work while the chat is open. **+** or Back clears it.
- Pictures when available, best effort.

## Not included
Login or signup, saved chat history, controlling the TV, playing videos, reading answers aloud. No video suggestions.

## Approaches considered
1. **Our own app using the Gemini API (chosen).** Full control of the screen; no phone history.
2. Sideload the phone Gemini app. Has the account, but is built for touch and may not run.
3. Mirror the phone. Nothing to build, but needs the phone every time.

## How it works
- A new module in this repo, separate from the launcher, in Kotlin and Compose like the launcher (builder's call).
- Calls the Gemini API with Google Search grounding, using the owner's free key from Google AI Studio. The key stays in a git-ignored file and is built into the APK, so do not share the APK.
- Pictures come from Wikipedia for the answer's main subject. If there is none, show none. (Builder's call.)
- No network, a bad key or a used-up free limit shows a short plain message with a Retry button.

## Mic test first
Build a tiny throwaway app and answer these before the real one:
1. Can our app hear speech through the remote's mic, in English, Hindi and Telugu? Try sending the recorded audio to Gemini (no language setting needed) and, as a fallback, Android speech recognition (one language at a time).
2. Can the remote's mic button start our mic while Bard is on screen, leaving it unchanged elsewhere (through `keyhook/`)?
3. Does the owner's free key allow search grounding, and which model and daily limit?
4. Which key code does the SonyLIV button send, and can `keyhook` catch it?

If 2 fails: use the on-screen mic button. If 1 fails: stop and ask the owner whether typing is enough. If 3 fails: stop and ask the owner.

## Constraints
- Ask before installing or changing anything on the TV.
- Free tier: Google may use questions to improve its products.
- Do not start launcher Tasks 11-14.
