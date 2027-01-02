"""python3 -m unittest discover tools/detours. The data are real: line 68 on 25/12/2026, whose detour GTT has put in its own timetable, so
that the right answer is known. Here GTT's old route plays the normal one."""
import datetime
import gzip
import json
import os
import subprocess
import sys
import tempfile
import types
import unittest
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import engine
import notices
import run
import stops

DATA = json.load(gzip.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "testdata", "line68.json.gz"), "rt"))
NORMAL = engine.Path([engine.xy(p) for p in DATA["normal"]])
REAL = engine.Path([engine.xy(p) for p in DATA["real"]])
TRACKS = {v: [(t, engine.xy((a, b))) for t, a, b in x] for v, x in DATA["tracks"].items()}
STREETS = engine.Streets(DATA["ways"])


def found(tracks, route=NORMAL):
    return [p for v, tr in tracks.items() for p in engine.passages(v, tr, route)]


class Drawing(unittest.TestCase):
    def test_the_vehicles_draw_the_detour_gtt_really_drives(self):
        detours = engine.detours(found(TRACKS), NORMAL, STREETS)
        self.assertEqual(1, len(detours))
        d = detours[0]
        self.assertGreaterEqual(len({p.vehicle for p in d.supporters}), 5)
        self.assertLess(max(REAL.distance(p) for p in d.line.dense()), engine.OFF)

    def test_on_its_own_route_there_is_nothing_to_draw(self):
        self.assertEqual([], engine.detours(found(TRACKS, REAL), REAL, STREETS))

    def test_two_vehicles_are_not_enough(self):
        two = dict(sorted(TRACKS.items(), key=lambda x: -len(x[1]))[:2])
        self.assertTrue(found(two))
        self.assertEqual([], engine.detours(found(two), NORMAL, STREETS))

    def test_the_log_says_why_nothing_is_drawn(self):
        # Asking for the reasons changes nothing of what is drawn
        ways = lambda **k: [d.line.points for d in engine.detours(found(TRACKS), NORMAL, STREETS, **k)]
        self.assertEqual(ways(), ways(why=[]))
        why, everyone = [], len({p.vehicle for p in found(TRACKS)})
        self.assertEqual([], engine.detours(found(TRACKS), NORMAL, STREETS, everyone + 1, why))
        self.assertEqual([], why)  # too few vehicles to even try: run.py says so by itself
        self.assertEqual([], engine.detours(found(TRACKS), NORMAL, engine.Streets([]), why=why))
        self.assertIn("agree on nothing", why[0])

    def test_a_stretch_nobody_was_seen_on_needs_many_vehicles_and_gtts_word(self):
        # Line 17 on 2/1/2027: six vehicles agreed, but by chance none had sent a position along 136 m more than allowed
        d = engine.detours(found(TRACKS), NORMAL, STREETS)[0]
        middle = d.line.length / 2
        blind = lambda metres: {v: [(t, p) for t, p in tr if d.line.distance(p) > engine.OFF or abs(d.line.nearest(p)[1] - middle) > metres]
                                for v, tr in TRACKS.items()}
        asked = []
        ways = lambda tracks, answer, **k: engine.detours(found(tracks), NORMAL, STREETS, named=lambda s: asked.append(s) or answer, **k)
        self.assertEqual([], engine.detours(found(blind(150)), NORMAL, STREETS))
        self.assertEqual([], ways(blind(150), False))
        drawn, = ways(blind(150), True)
        self.assertTrue(engine.MAX_HOLE < drawn.hole <= engine.MAX_NAMED_HOLE)
        self.assertGreaterEqual(len({p.vehicle for p in drawn.supporters}), engine.MANY_VEHICLES)
        self.assertLess(max(REAL.distance(p) for p in drawn.line.dense()), engine.OFF)
        self.assertTrue(all(sum(s.values()) > engine.MAX_HOLE for s in asked))
        self.assertEqual([], ways(blind(230), True))  # too long whatever GTT says
        few = dict(sorted(blind(150).items(), key=lambda x: -len(x[1]))[:engine.MANY_VEHICLES - 1])
        self.assertEqual([], ways(few, True))
        # Where everything was seen, GTT's word is not even asked for
        asked.clear()
        self.assertEqual([d.line.points], [x.line.points for x in ways(TRACKS, True)])
        self.assertEqual([], asked)

    def test_the_other_direction_does_not_count(self):
        back = engine.Path(NORMAL.points[::-1])
        for d in engine.detours(found(TRACKS), NORMAL, STREETS):
            for p in found(TRACKS, back):
                self.assertIsNone(engine.judge(p, NORMAL, d.line, d.start, d.end))

    def test_vehicles_back_on_the_normal_route_are_noticed(self):
        d = engine.detours(found(TRACKS), NORMAL, STREETS)[0]
        self.assertEqual([], [t for tr in TRACKS.values() for t in engine.stayed(tr, NORMAL, d.start, d.end, d.line)])
        # one vehicle driving the normal route from end to end, a position every 150 m and 30 s
        normal = [(i * 30, NORMAL.at(m)) for i, m in enumerate(range(int(d.start) - 450, int(d.end) + 450, 150))]
        self.assertEqual(1, len(engine.stayed(normal, NORMAL, d.start, d.end, d.line)))

    def test_crossing_the_route_does_not_end_the_detour(self):
        route = engine.Path([(0.0, 0.0), (3000.0, 0.0), (3000.0, 600.0), (1500.0, 600.0), (1500.0, -600.0), (6000.0, -600.0)])
        way = [(300.0, 0.0), (450.0, 0.0), (600.0, 0.0), (600.0, -150.0), (900.0, -300.0), (1200.0, -300.0), (1500.0, -300.0),
               (1800.0, -300.0), (2100.0, -300.0), (2100.0, -450.0), (2100.0, -600.0), (2250.0, -600.0), (2400.0, -600.0)]
        p = engine.passages("1", [(i * 30, q) for i, q in enumerate(way)], route)
        self.assertEqual(1, len(p))
        self.assertEqual((2100.0, -600.0), p[0].points[-1])


class Stops(unittest.TestCase):
    def test_the_stops_served_for_the_time_being_are_gtts(self):
        d = engine.detours(found(TRACKS), NORMAL, STREETS)[0]
        codes = {s["id"]: s["code"] for s in DATA["stops"]}
        others = [(s["id"], engine.xy(s["at"])) for s in DATA["stops"] if set(s["lines"]) - {"68U"}]
        shown = {codes[e.stop] for e in stops.extra(d, others, set())}
        self.assertTrue(shown)
        self.assertLessEqual(shown, set(DATA["served"]))
        # one moved 25 m to the right of the road is not shown, but the log names it
        x, y = d.line.at(d.line.length / 2)
        (ax, ay), (bx, by) = d.line.at(d.line.length / 2 - 5), d.line.at(d.line.length / 2 + 5)
        n = ((bx - ax) ** 2 + (by - ay) ** 2) ** .5
        right = lambda m: (x + (by - ay) / n * m, y - (bx - ax) / n * m)
        near = lambda *a, **k: [s for s, _ in stops.near_misses(d, *a, **k)]
        self.assertEqual(["far"], near([("on it", right(8)), ("far", right(25)), ("too far", right(60)), ("other side", right(-25))], set()))
        self.assertEqual([], near([("far", right(25))], {"far"}))
        # positions alone never confirm a stop
        self.assertFalse(any(e.declared for e in stops.extra(d, others, set())))

    def test_resolve_stop_ids_normalizes_leading_zeros_and_keeps_duplicates(self):
        table_stops = {
            "S1": ((0.0, 0.0), "0490", "PANETTI"),
            "S2": ((1.0, 1.0), "490", "PANETTI B"),
            "S3": ((2.0, 2.0), " 3286 ", "FERRUCCI"),
        }
        self.assertEqual({"S1", "S2"}, run.resolve_stop_ids({"490"}, table_stops))
        self.assertEqual({"S3"}, run.resolve_stop_ids({"3286", "9999"}, table_stops))


class Notices(unittest.TestCase):
    def notice(self, text, title="Linea 94 deviata", periods=()):
        return notices.Notice("a", {"94U"}, title, text, list(periods))

    def test_streets(self):
        self.assertTrue(notices.names_street(DATA["notice"], "Corso Regina Margherita"))
        self.assertTrue(notices.names_street("per corso Ferraris, percorso normale", "Corso Galileo Ferraris"))
        self.assertTrue(notices.names_street("corso Vittorio Emanuele II (carreggiata centrale)", "Corso Vittorio Emanuele II"))
        self.assertFalse(notices.names_street(DATA["notice"], "Via Tiepolo"))

    def test_a_date_is_not_a_repetition(self):
        self.assertTrue(notices.may_detour(self.notice("Da mercoledi' 16 settembre 2026 dalle ore 10 e sino a nuove comunicazioni."), 0))
        self.assertTrue(notices.may_detour(self.notice("dalle ore 18.00 di mercoledì 28 aprile 2026 e sino a nuove comunicazioni"), 0))

    def test_part_time_detours_keep_the_plain_notice(self):
        for text in ("Tutti i mercoledì dal 13 settembre 2023 dalle ore 6.00 alle ore 15.45 circa",
                     "Da sabato 24 ottobre 2026 dalle ore 17.30 alle ore 6.00.",
                     "sino a nuove comunicazioni le corse serali dopo ore 20.00."):
            self.assertFalse(notices.may_detour(self.notice(text), 0), text)

    def test_works_of_a_single_day_count_only_in_their_hours(self):
        """STAR 1 of 29/12/2026: announced from the 27th, driven that day from 8:49 to 17:13, back on its route after 18."""
        n = self.notice("Martedi\u2019 29 dicembre 2026 dalle ore 7.00 alle ore 18.00 circa da via Accademia Albertina angolo via Dei Mille devia per "
                        "via Accademia Albertina, corso Vittorio Emanuele II, via XX Settembre, corso Matteotti, percorso regolare.",
                        "Linea Star 1 deviata in direzione via Bixio.", [(1798354800, 1798567200)])
        at = lambda day, hour: int(datetime.datetime(2026, 12, day, hour, 30, tzinfo=run.ROME).timestamp())
        self.assertEqual([False, False, True, True, False],
                         [notices.may_detour(n, at(*x)) for x in ((28, 12), (29, 6), (29, 9), (29, 17), (29, 18))])
        self.assertEqual(at(29, 18) - 1800, notices.ends(n, at(29, 12)), "not 19:00, the end of the notice")
        for text in ("Martedi' 29 dicembre 2026 dalle ore 9.00 alle ore 11.00 devia", "Da martedi' 29 dicembre 2026 dalle ore 7.00 alle ore 18.00 devia",
                     "Da giovedi' 7 a venerdi' 29 gennaio 2027 dalle ore 8:00 alle ore 17:00 devia", "Domenica 31 aprile 2026 dalle ore 7 alle ore 18 devia"):
            self.assertFalse(any(notices.may_detour(self.notice(text), at(29, h)) for h in range(24)), text)

    def test_expired_notices_do_not_count(self):
        self.assertFalse(notices.may_detour(self.notice("deviata", periods=[(10, 20)]), 30))
        self.assertTrue(notices.may_detour(self.notice("deviata", periods=[(10, 40)]), 30))

    def test_stops_in_the_text(self):
        added, off, every = notices.stop_numbers(self.notice(
            "Saranno effettuate tutte le fermate esistenti sul percorso deviato, ad eccezione della fermata n. 3286 “Ferrucci”, sita in corso X."))
        self.assertEqual((set(), {"3286"}, True), (added, off, every))
        self.assertEqual(({"490"}, set(), False), notices.stop_numbers(self.notice("E' effettuata la fermata n. 490 “Panetti”, in via Artom.")))
        self.assertEqual((set(), {"2794"}, False), notices.stop_numbers(self.notice("saranno sospese le fermate numero 2794 denominata X")))

    def test_stops_exclusions_lists_and_restored_notices(self):
        self.assertEqual(
            (set(), {"3286"}, True),
            notices.stop_numbers(self.notice(
                "Saranno effettuate tutte le fermate sul percorso deviato, ad esclusione della fermata n. 3286.")),
        )
        self.assertEqual(
            (set(), {"1234", "5678", "9012"}, False),
            notices.stop_numbers(self.notice("Sono sospese le fermate n. 1234, 5678 e 9012 in via Roma.")),
        )
        self.assertEqual(
            ({"490", "491", "492"}, set(), False),
            notices.stop_numbers(self.notice("Sono effettuate le fermate provvisorie n. 490, 491 e 492.")),
        )
        self.assertEqual(
            (set(), set(), False),
            notices.stop_numbers(self.notice("Ripristinate tutte le fermate sul percorso normale.")),
        )

    def test_all_the_stops_of_one_direction_are_not_those_of_the_other(self):
        _, _, every = notices.stop_numbers(self.notice(
            "Direzione Nord: devia per via Roma, effettua tutte le fermate esistenti. Direzione Sud: devia per via Po, nessuna fermata intermedia."))
        self.assertFalse(every)
        _, _, every = notices.stop_numbers(self.notice(
            "Direzione Nord effettua tutte le fermate sul percorso deviato. Direzione Sud effettua tutte le fermate sul percorso deviato."))
        self.assertTrue(every)
        # Line 94, 29/12/2026: one direction only
        self.assertEqual((set(), {"3286"}, True), notices.stop_numbers(self.notice(
            "da giovedì 23 luglio 2026 sino a nuove comunicazioni. Nella sola direzione via Biscaretti: da via Falcone angolo corso Vittorio "
            "Emanuele II, deviata per corso Ferrucci, segue percorso normale. Saranno effettuate tutte le fermate esistenti sul percorso "
            "deviato, ad eccezione della fermata n. 3286 “Ferrucci”.")))


class StopsInWords(unittest.TestCase):
    """Line 17 on 2/1/2027: GTT names the stops by their crossing, without a number."""
    MATCH = ("Saranno effettuate le seguenti fermate: Direzione via Ventimiglia: corso IV Novembre prima di via Caprera (in comune con linea 10). "
             "corso Monte Lungo dopo ingresso parcheggio ex giostrai. corso Sebastopoli prima di corso Unione Sovietica. Direzione Rivoli, via Crea : "
             "corso Monte Lungo dopo piazzale Costantino il Grande. corso IV Novembre dopo via Caprera (in comune con linea 10).")

    def shared(self, text):
        return notices.shared_stops(types.SimpleNamespace(text=text))

    def test_only_the_stops_shared_with_another_line(self):
        self.assertEqual([("corso iv novembre", False, "via caprera", "10"), ("corso iv novembre", True, "via caprera", "10")], self.shared(self.MATCH))

    def test_a_stop_not_served_is_not_confirmed(self):
        for verb in ("Sono sospese le fermate: ", "Non saranno effettuate le fermate: ", "Devia per "):
            self.assertEqual([], self.shared(verb + "corso IV Novembre dopo via Caprera (in comune con linea 10)."))

    def test_one_stop_driven_the_same_way_on_its_side_of_the_crossing(self):
        detour = types.SimpleNamespace(line=engine.Path([(0.0, 0.0), (1000.0, 0.0)]), route=engine.Path([(0.0, 500.0), (1000.0, 500.0)]))
        there, back = (1.0, 0.0), (-1.0, 0.0)
        ours, across, before = ("386", (560.0, 10.0), there), ("387", (565.0, 16.0), back), ("1", (440.0, -5.0), there)
        crossing = [495.0, 505.0]
        found = lambda candidates, crossings, after: getattr(stops.described(detour, candidates, crossings, after), "stop", None)
        self.assertEqual("386", found([ours, across, before], crossing, True))
        self.assertEqual("1", found([ours, across, before], crossing, False))
        self.assertIsNone(found([ours], crossing, False))  # the notice speaks of the other direction
        self.assertIsNone(found([ours, ("2", (600.0, -5.0), there)], crossing, True))  # which of the two?
        self.assertIsNone(found([ours], [], True))
        self.assertIsNone(found([ours], [100.0, 505.0], True))  # the street is met twice


class NamedByTheNotice(unittest.TestCase):
    def test_how_much_of_the_streets_gtt_names(self):
        notice = types.SimpleNamespace(text="deviata in corso IV Novembre, corso Monte Lungo, corso Galileo Ferraris")
        self.assertEqual(1, run.named_by(notice, {"Corso Galileo Ferraris": 300.0}))
        self.assertEqual(.75, run.named_by(notice, {"Corso Galileo Ferraris": 300.0, "Via Tirreno": 100.0}))
        self.assertEqual(0, run.named_by(notice, {"": 300.0}))
        self.assertEqual(0, run.named_by(notice, {}))


class Line68Plus(unittest.TestCase):
    """The real 68+ of 29/12/2026, twelve passages: one bus with a poor signal must not bend the drawing of the others."""

    def test_nobody_is_sent_round_a_block_that_the_buses_do_not_drive(self):
        data = json.load(gzip.open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "testdata", "line68plus.json.gz"), "rt"))
        route = engine.Path([engine.xy(p) for p in data["normal"]])
        tracks = {v: [(t, engine.xy((a, b))) for t, a, b in x] for v, x in data["tracks"].items()}
        found = [p for v, x in tracks.items() for p in engine.passages(v, x, route)]
        detour, = engine.detours(found, route, engine.Streets(data["ways"]))
        self.assertGreaterEqual(len({p.vehicle for p in detour.supporters}), 4)
        self.assertLess(detour.hole, 40)
        self.assertGreater(detour.line.distance(engine.xy((45.07262, 7.69167))), 60)  # via Denina: wrongly drawn before
        self.assertLess(detour.line.distance(engine.xy((45.07493, 7.68947))), 15)  # Rondò Rivella, named by GTT


class WhileWatching(unittest.TestCase):
    """What is published before the end of a run."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.out, self.count = os.path.join(folder.name, "detours.json"), os.path.join(folder.name, "count")
        program = os.path.join(folder.name, "publish")
        with open(program, "w") as f:
            f.write(f'#!/bin/sh\necho x >> "{self.count}"\n')
        os.chmod(program, 0o755)
        self.checks = run.EarlyChecks(types.SimpleNamespace(out=self.out, publish=program, state=folder.name), "", {}, {})

    def check(self, **found):
        with mock.patch.object(run, "evaluate", **found), mock.patch.object(run, "log"):
            self.checks.check()
        return len(open(self.count).readlines()) if os.path.exists(self.count) else 0

    def test_only_a_drawing_that_changes_is_published(self):
        one = {"id": "a", "notice": "n", "skipped": [], "extra": [], "passages": 3}
        self.assertEqual(1, self.check(return_value=[one]))
        self.assertEqual(1, self.check(return_value=[{**one, "passages": 4}]))
        self.assertEqual(2, self.check(return_value=[]))

    def test_without_streets_what_is_published_stays(self):
        self.assertEqual(0, self.check(side_effect=run.NoStreets("68U")))
        self.assertFalse(os.path.exists(self.out))

    def test_a_failed_check_does_not_stop_the_watching(self):
        self.assertEqual(0, self.check(side_effect=ValueError("broken")))

    def test_the_program_publishes_on_its_branch_and_leaves_the_code_alone(self):
        with tempfile.TemporaryDirectory() as d:
            git = lambda *a: subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@t", *a], cwd=d + "/work", check=True,
                                            capture_output=True, text=True).stdout.strip()
            subprocess.run(["git", "init", "-q", "--bare", d + "/origin"], check=True)
            subprocess.run(["git", "init", "-q", "-b", "main", d + "/work"], check=True)
            git("remote", "add", "origin", d + "/origin")
            with open(d + "/work/code", "w") as f:
                f.write("code")
            git("add", "code")
            git("commit", "-q", "-m", "code")
            for text in ("1", "1", "2"):
                with open(d + "/detours.json", "w") as f:
                    f.write(text)
                subprocess.run([os.path.join(os.path.dirname(os.path.abspath(__file__)), "publish.sh"), d + "/detours.json"], cwd=d + "/work",
                               env={**os.environ, "RUNNER_TEMP": d}, check=True, capture_output=True)
            git("fetch", "-q", "origin", "detours-data")
            self.assertEqual("2", git("show", "FETCH_HEAD:detours.json"))
            self.assertEqual("2", git("rev-list", "--count", "FETCH_HEAD"))  # the same file again is not a commit
            self.assertEqual("main", git("branch", "--show-current"))


if __name__ == "__main__":
    unittest.main()
