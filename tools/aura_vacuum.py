"""Reads the S10 and tries start, pause and dock, over the home network only. It has no way to write a setting or change a map.

    python -I -S -B tools/aura_vacuum.py read
    python -I -S -B tools/aura_vacuum.py dock
    python -I -S -B tools/aura_vacuum.py try      starts a clean for a moment, pauses it, sends the robot to its dock
"""
import json
import pathlib
import sys
import time

TOOLS = pathlib.Path(__file__).resolve().parent
sys.path.append(str(TOOLS))
import aura_miio
import aura_vault
from aura_vault import Stop

ROOT = TOOLS.parent
READ = {"status": (2, 1), "fault": (2, 2), "mode": (2, 4), "sweep type": (2, 8), "battery": (3, 1), "volume": (4, 2), "repeat": (7, 1),
        "tank": (7, 3), "mop cloth": (7, 4), "suction": (7, 5), "water": (7, 6), "mop route": (7, 7), "side brush left %": (7, 8),
        "main brush left %": (7, 10), "filter left %": (7, 12), "mop left %": (7, 14), "minutes": (7, 22), "area": (7, 23),
        "carpet boost": (7, 44), "remembers map": (10, 1), "current map": (10, 2), "maps": (10, 3), "building map": (10, 14),
        "unsaved map": (10, 19), "quiet hours": (12, 1)}
SETTINGS = ["mode", "sweep type", "volume", "repeat", "suction", "water", "mop route", "carpet boost", "remembers map", "current map", "maps", "quiet hours"]
LISTS = {"map list": (10, 1), "rooms": (10, 13)}  # both only answer a question
MOVES = {"start": (2, 1), "pause": (2, 2), "dock": (3, 1)}
STATUS = ["asleep", "idle", "paused", "going to its dock", "charging", "sweeping", "sweeping and mopping", "mopping", "upgrading"]
CLEANING, DOCKED = (5, 6, 7), 4
NOT_FAULTS = (0, 2103, 2105)  # this model also reports "charging" and "fully charged" as faults


class Robot:
    def __init__(self, vacuum):
        self.did, self.hint, self._key, self.id = vacuum["did"], vacuum["last_ip"], vacuum["token"], int(time.time()) % 1_000_000 * 1000
        # The robot ignores a message number it has seen lately, so each run starts from a new one.

    def ask(self, method, params):
        key = bytes.fromhex(self._key.reveal())
        for _ in range(4):
            ip, device, stamp = aura_miio.find(self.did, self.hint)
            self.id += 1
            for data, _ in aura_miio.exchange(aura_miio.pack(key, device, stamp + 1, {"id": self.id, "method": method, "params": params}), [ip], 4):
                reply = aura_miio.unpack(key, data)
                if reply.get("id") == self.id:
                    if "result" not in reply:
                        raise Stop("The robot refused: " + json.dumps(reply.get("error"))[:200])
                    return reply["result"]
        raise Stop("The robot stopped answering.")

    def read(self, names=tuple(READ)):
        found, names = {}, list(names)
        for i in range(0, len(names), 8):
            part = names[i:i + 8]
            answers = self.ask("get_properties", [{"did": self.did, "siid": READ[n][0], "piid": READ[n][1]} for n in part])
            by_place = {(a.get("siid"), a.get("piid")): a for a in answers}
            for n in part:
                a = by_place.get(READ[n], {})
                found[n] = a.get("value") if a.get("code") == 0 else None
        return found

    def action(self, place, values=()):
        answer = self.ask("action", {"did": self.did, "siid": place[0], "aiid": place[1], "in": list(values)})
        if answer.get("code") != 0:
            raise Stop("The robot refused, code " + str(answer.get("code")))
        return answer.get("out")

    def list(self, name, values=()):
        return self.action(LISTS[name], values)

    def move(self, name):
        return self.action(MOVES[name])

    def wait(self, wanted, seconds):
        """The status once it is one of [wanted], or the last one seen."""
        end = time.monotonic() + seconds
        while True:
            status = self.read(["status"])["status"]
            if status in wanted or time.monotonic() > end:
                return status
            time.sleep(2)


def name(status):
    return STATUS[status] if isinstance(status, int) and 0 <= status < len(STATUS) else str(status)


def show(robot, say):
    now = robot.read()
    for key, value in now.items():
        say(f"{key}: {name(value) if key == 'status' else value}")
    for key, values in (("map list", []), ("rooms", [{"piid": 2, "value": now["current map"]}])):
        try:
            say(f"{key}: {json.dumps(robot.list(key, values), ensure_ascii=True)[:3000]}")
        except Stop as e:
            say(f"{key}: {e}")


def dock(robot, say):
    robot.move("dock")
    seen, end = None, time.monotonic() + 150
    while time.monotonic() < end:
        now = robot.read(["status", "fault"])
        if now != seen:
            say(f"{name(now['status'])}, fault {now['fault']}")
            seen = now
        if now["status"] == DOCKED:
            return
        time.sleep(3)


def trial(robot, say):
    before = robot.read()
    if before["status"] != DOCKED or before["fault"] not in NOT_FAULTS or (before["battery"] or 0) < 30 or before["building map"] or before["unsaved map"]:
        raise Stop(f"Not started: {name(before['status'])}, fault {before['fault']}, battery {before['battery']}, "
                   f"building map {before['building map']}, unsaved map {before['unsaved map']}")
    try:
        robot.move("start")
        status = robot.wait(CLEANING, 40)
        say("after start: " + name(status))
        if status in CLEANING:
            time.sleep(6)
            robot.move("pause")
            say("after pause: " + name(robot.wait((1, 2), 15)))
    finally:  # whatever happened above, it goes home
        for _ in range(3):
            try:
                robot.move("dock")
                break
            except Stop as e:
                say(f"dock: {e}")
                time.sleep(2)
        say("after dock: " + name(robot.wait((3, DOCKED), 20)))
    say("at the end: " + name(robot.wait((DOCKED,), 150)))
    after = robot.read()
    changed = {k: (before[k], after[k]) for k in SETTINGS if before[k] != after[k]}
    say("settings and maps changed: " + (json.dumps(changed) if changed else "none"))


def main(argv, root=ROOT, say=print):
    if argv not in (["read"], ["try"], ["dock"]):
        say("Say read, dock or try.")
        return 2
    try:
        {"read": show, "try": trial, "dock": dock}[argv[0]](Robot(aura_vault.load(root)), say)
        return 0
    except Stop as e:
        say(str(e))
    except Exception as e:
        say("Stopped by an error: " + type(e).__name__)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
