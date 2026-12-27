# Jarvis phase 1: timers, reminders, mail and honesty (approved 2026-12-27)

**Why:** Jarvis promised "I'll let you know at 10:24" and nothing happened. He had no timer; the model invented it.

**Goals**
- Timers, reminders and alarms by voice, several at once, with names; ask what is left; cancel one or all.
- They ring on the Pixel even with the TV off. If the TV is on, Jarvis announces them there too.
- He confirms only what the phone confirmed, and never promises anything else.
- "Any new mail?" speaks the count and shows sender and subject, from the phone's Gmail notifications only.
- The TV finds the phone again by itself when its address changes.

**Not goals:** Google sign-in on the TV, reading the inbox, deliveries (Echo Dot), the vacuum (phase 2).

**Changed the same evening, at the owner's wish:** the TV keeps and announces timers itself, phone or no phone. The
phone holds a backup copy (`remind`, `drop`, `stop`) and rings a timer for 10 seconds. `aurajarvis://tell` now only
says that something was cancelled on the phone. Where the text below differs, this wins.

**Approaches**
- Pixel Clock app: cannot be asked about, or told to cancel, one running timer. Dropped.
- Timers on the TV: silent when the TV is off, and TCL blocks background starts. Dropped.
- **Chosen:** the Jarvis phone app keeps them with exact alarms and is the only place they are stored. When one
  fires it rings, and sends the TV a sealed `aurajarvis://tell` link through the TV's remote service, if the TV is on.

**Requests (TV to phone, one line per field):** `timer/seconds/name`, `remind/epoch ms/kind/text`,
`cancel/kind/name/all`, `status/kind/name`, `mail`. Kinds: `timer`, `alarm`, `reminder`.

**Rules**
- "at 8" with no am/pm means the next 8 o'clock; tomorrow, 1-6 means pm and 7-11 am. The reply always states the time.
- Common English is parsed on the TV; other wording and languages go through the model's `DO:` line.
- Timers survive a phone restart. One missed while the phone was off fires when it starts.
- The phone advertises `_aurajarvis._tcp`; the TV looks for it only when the saved address does not connect.

**Phase 2:** Xiaomi Robot Vacuum S10 over home Wi-Fi, not Google Home. First read only (status, rooms, settings), then one
small room with the owner watching. No mapping commands. Usual clean: entire house, vacuum + mop, strong, high water.
Otherwise ask rooms, mode, suction, water (if mopping), read back, start on yes.
