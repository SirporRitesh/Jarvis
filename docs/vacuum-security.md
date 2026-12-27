# Vacuum control: security design and recovery

Principle: **full functionality, minimum exposure.** Real sign-in made on 2026-12-28: a vacuum shared on its own does give its key, the robot confirmed it, and changing the password did end the session.

## Where things live

```
SETUP, once, on the PC                          EVERY DAY, on the TV (0.7: pause, dock)

Xiaomi (HTTPS, listed hosts only)               you speak
   | QR sign-in, device list                       | words
tools/xiaomi_signin.py                          Jarvis / Gemini  -- sees words, room names, results
   | key, in memory only                           | typed command, e.g. Clean(rooms, mode, suction, water)
the robot proves the key is its own             command checker  -- S10 commands and allowed values
   |                                               |
signing/vacuum.dpapi (encrypted by Windows)     vacuum link  -- the only code that can use the key
   | one sealed hand-over, over home Wi-Fi         | UDP 54321, home network only
   +---------------------------------------->   Android Keystore copy          S10
```

## Decisions

| Topic | Decision |
|---|---|
| Storage on the PC | DPAPI, tied to this Windows user, plus a file permission for that user only. No plain text reaches the disk. |
| Account | A second Xiaomi account, used only for this, with the home (or the vacuum) shared to it. |
| Finding the robot | By device ID, asked on the home network. The address is only a hint, so it may change. |
| Proof | The robot must return its ID, seal a reply with the key, and state the listed model (`ijai.vacuum.v17`) and hardware address. |
| Dependencies | None. Python's own library only, from the signed Python 3.11.2, started with `-I -S -B`. The pinned extractor v1.5.1 stays in `tools/vendor` as the test reference and is never run during a sign-in. |
| AI | Gets no key and no function that returns one. It can only ask for commands on the list. |

## Rules for the TV part

1. The key is encrypted with an Android Keystore key that cannot be exported. One file holds the code that uses it; it offers commands, never the key.
2. The app must be a **release build**. A debug build lets anyone with adb access to the TV read the app's data.
   Wireless debugging should be off, or limited to this PC, once the key is there.
3. Hand-over (`tools/aura_tv.py`): the TV makes a key pair in its Android Keystore and gives out only the public half. The PC encrypts the vacuum's key to it and sends that over adb; only this TV can open it, and that encrypted form is also what the TV stores. The script refuses a debug build.
4. Every S10 capability in Xiaomi's published list can be offered: whole home, rooms, zones, points, edges, modes, suction, water, repeat, pause, dock, find,
   schedules, do-not-disturb, voice and volume, consumables, room names, maps, remote driving. The published list is not proof that this robot's software accepts each one; each is tried before it is offered.
5. Nothing is forbidden. Commands that delete or replace a map, split or merge rooms, or erase a schedule ask for a yes on the TV remote, so that a misheard sentence or the AI cannot do it alone.
6. An empty or non-text room list means "clean everything" to this model, according to a user report, so the checker refuses it.
7. Logs hold the command name and result only.

What stays in the cloud: speech recognition and Jarvis's conversation, as today. So Google may receive the words said, room names included. The map *picture* also comes from Xiaomi's cloud; control does not need it.

## Recovery

**The key may have leaked** (someone needs both the key and access to the home network):
1. `python -I -S -B tools/xiaomi_signin.py --forget`, and on the TV `adb shell am broadcast -n tv.aura.bard/.VacuumKeyReceiver -a forget`.
2. Pair the robot again in the Xiaomi Home app. That makes a new key and the old one stops working (python-miio's documentation; not tried on this S10).
   Check first in the app that the map is backed up: pairing again might lose it.
3. Sign in again with this tool. If the old key was refused by the robot, the replacement worked.
Changing the Xiaomi password does **not** change this key.

**The Xiaomi session or account may have leaked:** change that account's password, which Xiaomi says logs it out everywhere. With a second account, also stop sharing in the main account.
The vacuum key still works after that; follow the steps above if it may have been seen.

**The PC is lost, reinstalled, or the Windows password was reset by force:** the encrypted file cannot be opened. Delete it and sign in again. Do not back it up; it is useless elsewhere.

**The TV is lost or reset:** treat the key as leaked, then run `tools/aura_tv.py` for the new TV.

**The robot does not answer:** its address does not matter. Check it is on this Wi-Fi (guest Wi-Fi or client isolation blocks it) and that Windows' firewall allows Python on the private network.

## Sources
- Xiaomi's S10 capability list: https://home.miot-spec.com/spec/ijai.vacuum.v17
- Extractor, and shared homes since v1.2.0: https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor/issues/46
- Password change logs out everywhere: https://privacy.mi.com/support/faq?locale=en
- New key after pairing again: https://python-miio.readthedocs.io/en/latest/troubleshooting.html
- Room list behaviour on this model: https://github.com/letitbe-dull/xiaomi-vac/issues/7
