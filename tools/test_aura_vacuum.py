"""Offline tests with a fake S10.    python -I -B tools/test_aura_vacuum.py"""
import json, pathlib, sys, unittest
from unittest import mock
sys.path.append(str(pathlib.Path(__file__).resolve().parent))
import aura_miio as miio, aura_vacuum as v
from aura_vault import Secret, Stop

KEY = "a1" * 16
DEVICE = (111).to_bytes(4, "big")


class Fake:
    def __init__(self, **state):
        self.p = {place: 0 for place in v.READ.values()} | {(2, 1): 4, (3, 1): 90, (10, 2): 7, (10, 3): 1}
        self.p.update({v.READ[k]: x for k, x in state.items()})
        self.seen = set()
        self.asked, self.lost, self.after = [], 0, {(2, 1): 6, (2, 2): 2, (3, 1): 3}

    def exchange(self, packet, addresses, seconds):
        if packet == miio.HELLO:
            return [(b"\x21\x31\x00\x20" + bytes(4) + DEVICE + bytes(20), "192.168.1.5")]
        q = miio.unpack(bytes.fromhex(KEY), packet)
        if q["id"] in self.seen:
            return []
        self.seen.add(q["id"])
        if self.lost:
            self.lost -= 1
            return []
        self.asked.append(q)
        if q["method"] == "get_properties":
            r = [{**a, "code": 0, "value": self.p[a["siid"], a["piid"]]} for a in q["params"]]
            if self.p[2, 1] == 3:
                self.p[2, 1] = 4
        else:
            place = q["params"]["siid"], q["params"]["aiid"]
            r = {"code": 0, "out": []}
            if place in self.after:
                self.p[2, 1] = self.after[place]
        return [(miio.pack(bytes.fromhex(KEY), DEVICE, 1, {"id": q["id"], "result": r}), "192.168.1.5")]

    def run(self, act):
        said, clock = [], [0]
        def sleep(s): clock[0] += s
        vac = {"did": "111", "last_ip": "192.168.1.5", "token": Secret(KEY)}
        with mock.patch.object(miio, "exchange", self.exchange), mock.patch.object(v.aura_vault, "load", lambda r: vac), \
             mock.patch.object(v.time, "sleep", sleep), mock.patch.object(v.time, "monotonic", lambda: clock.__setitem__(0, clock[0] + 1) or clock[0]):
            code = v.main([act], say=said.append)
        return code, "\n".join(said)

    def moves(self):
        names = {p: n for n, p in v.MOVES.items()}
        return [names[p] for q in self.asked if q["method"] == "action" and (p := (q["params"]["siid"], q["params"]["aiid"])) in names]


class Tests(unittest.TestCase):
    def test_reading_moves_nothing(self):
        f = Fake()
        code, said = f.run("read")
        self.assertEqual((0, []), (code, f.moves()))
        self.assertIn("battery: 90", said)
        self.assertNotIn(KEY, said)

    def test_only_reads_and_the_listed_actions_are_ever_sent(self):
        f = Fake(); f.run("read"); f.run("try")
        allowed = set(v.LISTS.values()) | set(v.MOVES.values())
        self.assertEqual({(10, 1), (10, 13), (2, 1), (2, 2), (3, 1)}, allowed)
        for q in f.asked:
            self.assertIn(q["method"], ("get_properties", "action"))
            if q["method"] == "action":
                self.assertIn((q["params"]["siid"], q["params"]["aiid"]), allowed)

    def test_the_trial(self):
        f = Fake(fault=2105)
        code, said = f.run("try")
        self.assertEqual((0, ["start", "pause", "dock"]), (code, f.moves()), said)
        self.assertIn("after start: sweeping and mopping\nafter pause: paused\nafter dock:", said)
        self.assertIn("changed: none", said)

    def test_it_always_goes_home(self):
        for broken in [(2, 1), (2, 2)]:
            f = Fake(); f.after.pop(broken)
            f.run("try")
            self.assertEqual("dock", f.moves()[-1])

    def test_dock_only_docks(self):
        f = Fake(status=1)
        code, said = f.run("dock")
        self.assertEqual((0, ["dock"]), (code, f.moves()))
        self.assertIn("charging", said)

    def test_not_started_unless_all_is_well(self):
        for state in ({"status": 1}, {"fault": 5}, {"battery": 10}, {"building map": 1}, {"unsaved map": 1}):
            f = Fake(**state)
            self.assertEqual((1, []), (f.run("try")[0], f.moves()))

    def test_a_second_run_uses_new_numbers(self):
        f = Fake()
        with mock.patch.object(v.time, "time", side_effect=[5000, 5001]):
            self.assertEqual([0, 0], [f.run("read")[0], f.run("read")[0]])

    def test_lost_messages_are_sent_again(self):
        f = Fake(); f.lost = 2
        self.assertEqual(0, f.run("read")[0])


unittest.main()
