#!/usr/bin/env python3
"""The job behind the drawn detours: watches GTT's vehicles for a while and writes detours.json for the app.

    run.py --state DIR --out detours.json [--minutes 115] [--publish CMD]   the real thing (GitHub Actions, see docs/DEVIAZIONI.md)
    run.py --state DIR --out detours.json --replay TRACE --alerts FILE --at EPOCH    the same on a recording

It needs no key and no account: GTT's open data and OpenStreetMap. What it remembers between two runs is in DIR (positions of the last days
for the lines with a notice, the streets already asked for); losing it only means confirming the detours again.
"""
import argparse
import collections
import csv
import datetime
import gzip
import hashlib
import http.client
import io
import json
import multiprocessing
import os
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
import zoneinfo

import engine
import notices
import stops

RT = "https://percorsieorari.gtt.to.it/das_gtfsrt/"
GTFS = "https://www.gtt.to.it/open_data/gtt_gtfs.zip"
GTFS_COPY, BUSONE = "https://proxy.busone.app/gtt/gtfs.zip", {"X-BusOne-Client": "ToBus", "X-BusOne-Use": "nonprofit"}
NO_ANSWER = (urllib.error.URLError, OSError, http.client.HTTPException)  # an answer cut halfway is an HTTPException, not an OSError
OVERPASS = "https://overpass-api.de/api/interpreter"
AGENT = {"User-Agent": "ToBus"}
ROME = zoneinfo.ZoneInfo("Europe/Rome")

KEEP_DAYS = 8  # a detour not seen for longer is not shown: a line may not run at the weekend
LATEST = 6  # of the latest passages, how many ...
IN_FORCE = 5  # ... must drive the detour for it to be in force
NAMED = 0.5  # share of the new road on streets that the notice names
CHECK_EVERY = 10 * 60  # s: while watching too, or the works of a single day show up when they are almost over (line 17, 2/1/2027)


def log(*x):
    print(datetime.datetime.now(ROME).strftime("%H:%M:%S"), *x, flush=True)


def get(url, headers=None, data=None, timeout=60):
    return urllib.request.urlopen(urllib.request.Request(url, headers={**AGENT, **(headers or {})}, data=data), timeout=timeout)


# ---------------------------------------------------------------------------------------------------------------- timetable

def download_gtfs(folder):
    """GTT's timetable, asked again only when it has changed. BusOne's copy if GTT does not answer: the routes are the same ones."""
    path, tag = os.path.join(folder, "gtfs.zip"), os.path.join(folder, "gtfs.modified")
    known = open(tag).read() if os.path.exists(tag) and os.path.exists(path) else ""
    for url, headers in ((GTFS, {"If-Modified-Since": known} if known else {}), (GTFS, {}), (GTFS_COPY, BUSONE)):
        start = time.time()
        try:
            with get(url, headers, timeout=40) as r:
                data, modified = r.read(), r.headers.get("Last-Modified", "")
            zipfile.ZipFile(io.BytesIO(data)).getinfo("shapes.txt")
        except urllib.error.HTTPError as x:
            if x.code == 304:
                return path
            log(f"timetable not received from {url}: HTTP {x.code}")
        except (*NO_ANSWER, KeyError, zipfile.BadZipFile) as x:
            log(f"timetable not received from {url} after {time.time() - start:.0f} s: {x!r}")
        else:
            log(f"timetable of {modified} from {url} in {time.time() - start:.0f} s")
            with open(path, "wb") as f:
                f.write(data)
            with open(tag, "w") as f:
                f.write(modified if url == GTFS else "")
            return path
        if os.path.exists(path):
            break
        time.sleep(5)
    if not os.path.exists(path):
        raise OSError("no timetable, from GTT or from BusOne")
    log("using the last timetable")
    return path


class Timetable:
    """What runs on one day: routes, their stops, and which kind of vehicle uses each stop."""

    def __init__(self, path, day):
        self.zip = zipfile.ZipFile(path)
        date = day.strftime("%Y%m%d")
        on = {c["service_id"] for c in self.rows("calendar_dates.txt") if c["date"] == date and c["exception_type"] == "1"}
        if "calendar.txt" in self.zip.namelist():
            week = day.strftime("%A").lower()
            on |= {c["service_id"] for c in self.rows("calendar.txt") if c.get(week) == "1" and c["start_date"] <= date <= c["end_date"]}
            on -= {c["service_id"] for c in self.rows("calendar_dates.txt") if c["date"] == date and c["exception_type"] == "2"}
        self.name, self.kind = {}, {}
        for r in self.rows("routes.txt"):
            self.name[r["route_id"]] = r["route_short_name"]
            self.kind[r["route_id"]] = {"0": "tram", "3": "bus"}.get(r["route_type"], "other")  # the metro has its own stations
        self.trips = collections.Counter()  # (route, direction, shape) -> trips today
        first = {}
        for t in self.rows("trips.txt"):
            if t["service_id"] in on and t["route_id"].endswith("U"):
                key = (t["route_id"], t["direction_id"], t["shape_id"])
                self.trips[key] += 1
                first.setdefault(key, t["trip_id"])
        wanted = {trip: key for key, trip in first.items()}
        raw = collections.defaultdict(list)
        shapes = {k[2] for k in self.trips}
        for p in self.rows("shapes.txt"):
            if p["shape_id"] in shapes:
                raw[p["shape_id"]].append((int(p["shape_pt_sequence"]), engine.xy((float(p["shape_pt_lat"]), float(p["shape_pt_lon"])))))
        self.shape = {k: engine.Path([p for _, p in sorted(v)]) for k, v in raw.items() if len(v) > 1}
        self.stop = {s["stop_id"]: (engine.xy((float(s["stop_lat"]), float(s["stop_lon"]))), s["stop_code"], s["stop_name"])
                     for s in self.rows("stops.txt")}
        calls = collections.defaultdict(list)
        self.used_by = collections.defaultdict(set)
        for s in self.rows("stop_times.txt"):
            key = wanted.get(s["trip_id"])
            if key:
                calls[key].append((int(s["stop_sequence"]), s["stop_id"]))
                self.used_by[s["stop_id"]].add(key[0])
        self.calls = {k: [s for _, s in sorted(v)] for k, v in calls.items()}

    def rows(self, name):
        return csv.DictReader(io.TextIOWrapper(self.zip.open(name), "utf-8-sig"))

    def routes_of(self, line):
        """The line's routes of the day, the busiest first; a route driven only once or twice is a trip to the depot."""
        return sorted((k for k, n in self.trips.items() if k[0] == line and n >= 3 and k[2] in self.shape), key=lambda k: -self.trips[k])


# ------------------------------------------------------------------------------------------------------------------ streets

def box_of(points, margin=400.0):
    xs, ys = [p[0] for p in points], [p[1] for p in points]
    return min(xs) - margin, min(ys) - margin, max(xs) + margin, max(ys) + margin


def ways_in(box, folder, source=None, waits=(0, 20, 60)):
    """OpenStreetMap streets in the area. Asked once per area and kept: streets change less often than detours."""
    south, west = engine.latlon((box[0], box[1]))
    north, east = engine.latlon((box[2], box[3]))
    if source is not None:
        return [w for w in source if any(south < p["lat"] < north and west < p["lon"] < east for p in w["geometry"])]
    # Rounded, so that one more passage does not make it a new area
    area = "%.2f,%.2f,%.2f,%.2f" % (south - .005, west - .005, north + .005, east + .005)
    path = os.path.join(folder, "streets_" + hashlib.sha1(area.encode()).hexdigest()[:12] + ".json")
    if os.path.exists(path) and time.time() - os.path.getmtime(path) < 60 * 86400:
        return json.load(open(path))
    kinds = "motorway_link|trunk|trunk_link|primary|primary_link|secondary|secondary_link|tertiary|tertiary_link|unclassified|residential|living_street|service|busway|pedestrian"
    query = f'[out:json][timeout:50];(way["highway"~"^({kinds})$"]({area});way["railway"="tram"]({area}););out tags geom;'
    for wait in waits:
        time.sleep(wait)
        try:
            with get(OVERPASS, data=urllib.parse.urlencode({"data": query}).encode(), timeout=90) as r:
                answer = json.load(r)
            if answer.get("remark") or not answer["elements"]:
                raise ValueError(answer.get("remark", "empty"))
            keep = [{"tags": w["tags"], "geometry": w["geometry"]} for w in answer["elements"] if "geometry" in w]
            with open(path + ".new", "w") as f:
                json.dump(keep, f)
            os.replace(path + ".new", path)  # never half a file, which would spoil the next runs
            return keep
        except (*NO_ANSWER, ValueError, KeyError) as x:
            log("streets not received:", type(x).__name__, str(x)[:80])
    return None


def street_network(box, ways, table, line):
    inside = lambda p: box[0] < p[0] < box[2] and box[1] < p[1] < box[3]
    parts = []
    for (route, _, shape), n in table.trips.items():
        if route == line or n < 3 or shape not in table.shape:
            continue
        run = []
        for p in table.shape[shape].points + [(0.0, 0.0)]:
            if inside(p):
                run.append(p)
            else:
                if len(run) > 2:
                    parts.append(engine.Path(run))
                run = []
    return engine.Streets(ways, parts)


def streets_driven(detour, ways):
    """{street: metres} of the new road: a street counts where it runs along it, not where it only crosses."""
    named = []
    for w in ways:
        if w["tags"].get("name") and w["tags"].get("highway"):
            named.append((w["tags"]["name"], engine.Path([engine.xy((p["lat"], p["lon"])) for p in w["geometry"]])))
    out = collections.Counter()
    new = [p for p in detour.line.dense(10.0) if detour.route.distance(p) > engine.OFF]
    for a, b in zip(new, new[2:]):
        length = engine.math.dist(a, b)
        if not 5 < length < 60:
            continue
        best = None
        for name, way in named:
            d, m = way.nearest(a)
            if d < 25:
                u, v = way.at(m - 8), way.at(m + 8)
                run = engine.math.dist(u, v)
                along = abs((b[0] - a[0]) * (v[0] - u[0]) + (b[1] - a[1]) * (v[1] - u[1])) / (length * run) if run else 0
                if along > 0.9 and (best is None or d < best[0]):
                    best = (d, name)
        out[best[1] if best else ""] += 10
    return out


# ---------------------------------------------------------------------------------------------------------------- positions

def watch(minutes, lines, tracks, check=None):
    """Adds the vehicles of [lines] to [tracks] every 30 s: one light request, the same the app makes. [check] is called every now and then."""
    end, last, failures, next_check = time.time() + minutes * 60, {}, 0, time.time() + CHECK_EVERY
    while time.time() < end:
        t = time.time()
        if check and t >= next_check:
            next_check = t + CHECK_EVERY
            check()
        try:
            with get(RT + "vehicle_position.aspx", timeout=20) as r:
                for when, vehicle, route, lat, lon in notices.read_vehicles(r.read()):
                    if route in lines and last.get(vehicle) != when and abs(when - t) < 900:
                        last[vehicle] = when
                        tracks[route][vehicle].append((when, round(lat, 5), round(lon, 5)))
            failures = 0
        except (*NO_ANSWER, ValueError, IndexError) as x:
            failures += 1
            log("positions not received:", type(x).__name__)
            if failures >= 8:
                break  # the server does not want us now: do not insist
        time.sleep(max(5, 30 * (1 + min(failures, 4)) - (time.time() - t)))


def replay(path, lines, tracks, until):
    for row in csv.reader(gzip.open(path, "rt")):
        if len(row) >= 5 and row[2] in lines and float(row[3]) > 40 and int(row[0]) <= until:
            tracks[row[2]][row[1]].append((int(row[0]), round(float(row[3]), 5), round(float(row[4]), 5)))


# ------------------------------------------------------------------------------------------------------------------ detours

def simplify(points, tolerance=4.0):
    """Douglas-Peucker: the same line with fewer points."""
    if len(points) < 3:
        return points
    a, b = points[0], points[-1]
    chord = engine.Path([a, b]) if a != b else None
    far, at = max((min(chord.distance(p), engine.math.dist(p, a)) if chord else engine.math.dist(p, a), i) for i, p in enumerate(points[1:-1], 1))
    if far <= tolerance:
        return [a, b]
    return simplify(points[:at + 1], tolerance)[:-1] + simplify(points[at:], tolerance)


def in_force(detour, tracks):
    """Whether the latest passages drive the detour: when the works end, GTT does not say so, but the vehicles do."""
    normal = [t for tr in tracks.values() for t in engine.stayed(tr, detour.route, detour.start, detour.end, detour.line)]
    latest = sorted([(p.time, True) for p in detour.supporters] + [(t, False) for t in normal])[-LATEST:]
    return sum(d for _, d in latest) >= min(IN_FORCE, len(latest)), len(normal)


def stops_in_words(detour, notice, table, ways):
    """[stops.Extra] that [notice] says are served "in common" with another line, also of trams: GTT itself sends the buses there."""
    roads = [(w["tags"].get("name", ""), engine.Path([engine.xy((q["lat"], q["lon"])) for q in w["geometry"]]))
             for w in ways if w["tags"].get("highway")]
    out = {}
    for street, after, cross, line in notices.shared_stops(notice):
        there = {}
        for key, calls in table.calls.items():
            if table.name[key[0]] != line or key[2] not in table.shape:
                continue
            shape = table.shape[key[2]]
            for s in calls:
                if s not in table.stop:
                    continue
                p, _, name = table.stop[s]
                if (notices.names_street(name, cross) and detour.line.distance(p) < 25
                        and any(notices.names_street(street, n) and way.distance(p) < 25 for n, way in roads)):
                    m = shape.nearest(p)[1]
                    a, b = shape.at(m - 12), shape.at(m + 12)
                    there[s] = (s, p, (b[0] - a[0], b[1] - a[1]))
        near = [detour.line.nearest(q) for n, way in roads if notices.names_street(cross, n) for q in way.dense(5.0)]
        found = stops.described(detour, list(there.values()), [m for d, m in near if d < 15], after)
        log(f"   stop in words: {street} {'after' if after else 'before'} {cross}, line {line}: {table.stop[found.stop][1] if found else 'not here'}")
        if found:
            out[found.stop] = found
    return list(out.values())


def resolve_stop_ids(codes, table_stops):
    """Maps public stop numbers (ignoring whitespace/leading zeros) to every matching GTFS stop_id."""
    by_code = collections.defaultdict(set)
    for stop_id, (_, code, _) in table_stops.items():
        clean = (code or "").strip()
        if not clean:
            continue
        by_code[clean.lstrip("0") or "0"].add(stop_id)
    out = set()
    for code in codes:
        clean = (code or "").strip()
        if not clean:
            continue
        out |= by_code.get(clean.lstrip("0") or "0", set())
    return out


class NoStreets(Exception):
    """OpenStreetMap did not answer: nothing can be said about the line."""


def named_by(notice, streets):
    """How much of {street: metres} the notice names, from 0 to 1."""
    return sum(m for s, m in streets.items() if notices.names_street(notice.text, s)) / (sum(streets.values()) or 1)


def detours_of(line, notes, table, tracks, folder, source=None, now=0, strict=False):
    """The published form of the detours of one line, with the reasons for those left out. [strict]: [NoStreets] instead of leaving a line out."""
    out = []
    by_direction = collections.defaultdict(list)
    for key in table.routes_of(line):
        by_direction[key[1]].append(key)
    for direction, keys in sorted(by_direction.items()):
        routes = [table.shape[k[2]] for k in keys]
        found = []
        main = keys[0]
        for vehicle, tr in tracks.items():
            found += engine.passages(vehicle, tr, routes[0], routes[1:])
        if len({p.vehicle for p in found}) < engine.MIN_VEHICLES:
            if found:
                log(f"{line} dir {direction}: {len(found)} passages off the route, vehicles {len({p.vehicle for p in found})}: too few")
            continue
        box = box_of([q for p in found for q in p.points])
        ways = ways_in(box, folder, source, (0,) if strict else (0, 20, 60))  # early checks come back in ten minutes: do not insist
        if ways is None:
            if strict:
                raise NoStreets(line)
            continue
        network = street_network(box, ways, table, line)
        why = []
        # One notice alone must name them: two notices together could describe a road that neither of them closes
        told = lambda streets: any(named_by(n, streets) >= 0.9 for n in notes)
        for d in engine.detours(found, routes[0], network, why=why, named=told):
            driven = streets_driven(d, ways)
            total = sum(driven.values()) or 1
            best = max(notes, key=lambda n: sum(m for s, m in driven.items() if notices.names_street(n.text, s)))
            named = sum(m for s, m in driven.items() if notices.names_street(best.text, s)) / total
            holds, normal = in_force(d, tracks)
            vehicles = len({p.vehicle for p in d.supporters})
            log(f"{line} dir {direction}: {vehicles} vehicles, {len(d.supporters)} passages, {normal} on the normal route, hole {d.hole:.0f} m, "
                f"named {named:.0%}, in force {holds} | " + ", ".join(f"{s or '?'} {m} m" for s, m in driven.most_common(6)))
            if named < NAMED or not holds:
                log("   not published: " + ("the vehicles are back on the normal route" if named >= NAMED else f"the notice names less than {NAMED:.0%} of these streets"))
                continue
            added, off, every = notices.stop_numbers(best)
            added, off = resolve_stop_ids(added, table.stop), resolve_stop_ids(off, table.stop)
            own = [(s, table.stop[s][0]) for s in table.calls.get(main, []) if s in table.stop]
            mine = {s for k in keys for s in table.calls.get(k, [])}
            # A terminus ("CAP") is where another line waits, not a stop for whoever drives past
            others = [(s, v[0]) for s, v in table.stop.items()
                      if not v[2].upper().endswith(" CAP") and any(table.kind[r] == table.kind[line] and r != line for r in table.used_by.get(s, ()))]
            for s, metres in stops.near_misses(d, others, mine, off):
                log(f"   stop not shown: {table.stop[s][1]} {table.stop[s][2]}, {metres:.0f} m from the new road")
            served = {e.stop: e for e in stops.extra(d, others, mine, added, off, every)}
            served.update({e.stop: e for e in stops_in_words(d, best, table, ways) if e.stop not in off and e.stop not in mine})
            show = lambda s: {"id": s, "code": table.stop[s][1], "name": table.stop[s][2],
                              "at": list(engine.latlon(table.stop[s][0]))}
            out.append({
                "id": hashlib.sha1(f"{line}{direction}{best.id}{d.start // 100}".encode()).hexdigest()[:12],
                "line": table.name[line], "route": line, "direction": int(direction), "notice": best.id,
                "until": notices.ends(best, now),
                "seen": max(p.time for p in d.supporters), "vehicles": vehicles, "passages": len(d.supporters),
                "path": [list(engine.latlon(p)) for p in simplify(d.line.points)],
                "replaced": [list(engine.latlon(p)) for p in simplify(d.route.cut(d.start, d.end))],
                "skipped": [show(s) for s in stops.skipped(d, own, off)],
                "extra": [{**show(e.stop), "declared": e.declared} for e in sorted(served.values(), key=lambda e: e.metres)],
            })
        for reason in why:
            log(f"{line} dir {direction}: {reason}")
    return out


def lines_with_notice(notes, now):
    """{line: its notices} for the lines that may be detoured now."""
    by_line = collections.defaultdict(list)
    for n in notes:
        if notices.may_detour(n, now):
            for r in n.routes:
                if r.endswith("U"):
                    by_line[r].append(n)
    return by_line


def evaluate(by_line, tracks, gtfs, folder, now, source=None, strict=False):
    """Every detour proved by [tracks]. The same rules while watching and at the end."""
    table = Timetable(gtfs, datetime.datetime.fromtimestamp(now, ROME) - datetime.timedelta(hours=4))
    out = []
    for line in sorted(by_line):
        ready = {v: [(t, engine.xy((lat, lon))) for t, lat, lon in sorted(set(tr))] for v, tr in tracks[line].items()}
        out += detours_of(line, by_line[line], table, ready, folder, source, now, strict)
    return out


def drawing(detours):
    """What a person would see change: not the counters, which move at every passage."""
    return sorted((d["id"], d["notice"], tuple(s["id"] for s in d["skipped"]), tuple(s["id"] for s in d["extra"])) for d in detours)


class EarlyChecks:
    """Publishes while still watching, only when the drawings change.

    In a process of its own, with a copy of the positions: a slow or failed check must neither stop the watching nor make holes in the tracks.
    """

    def __init__(self, a, gtfs, by_line, tracks):
        self.a, self.gtfs, self.by_line, self.tracks = a, gtfs, by_line, tracks
        self.child = None

    def __call__(self):
        if self.child and self.child.is_alive():
            return
        # The notices again: works may have begun, or ended, since this run started
        try:
            by_line = lines_with_notice(notices.read_notices(get(RT + "alerts.aspx", timeout=20).read()), int(time.time()))
            if by_line:
                self.by_line.clear()
                self.by_line.update(by_line)
        except (*NO_ANSWER, ValueError, IndexError) as x:
            log("notices not received:", type(x).__name__)
        self.child = multiprocessing.get_context("fork").Process(target=self.check, daemon=True)
        self.child.start()

    def check(self):
        try:
            now = int(time.time())
            found = evaluate(self.by_line, self.tracks, self.gtfs, self.a.state, now, strict=True)
            last = self.a.out + ".last"
            before = json.load(open(last)) if os.path.exists(last) else None
            if before == json.loads(json.dumps(drawing(found))):
                return
            write(self.a.out, now, found)
            subprocess.run([self.a.publish, self.a.out], check=True, timeout=180)
            with open(last, "w") as f:
                json.dump(drawing(found), f)
        except NoStreets as x:
            log(f"early check skipped, no streets for {x}")
        except Exception as x:  # the final check is still to come
            log("early check failed:", repr(x)[:200])

    def finish(self):
        """Before the final check, so that two never publish together."""
        if self.child:
            self.child.join(timeout=300)
            if self.child.is_alive():
                self.child.kill()
                self.child.join()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--state", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--minutes", type=float, default=115)
    ap.add_argument("--publish", help="program that publishes the file, to do it while watching too")
    ap.add_argument("--replay", nargs="*", default=[])
    ap.add_argument("--alerts")
    ap.add_argument("--gtfs")
    ap.add_argument("--streets")
    ap.add_argument("--at", type=int, default=0)
    ap.add_argument("--empty", action="store_true", help="publish no detours at all, at once: the emergency switch")
    a = ap.parse_args()
    if a.empty:
        write(a.out, int(time.time()), [])
        return
    os.makedirs(a.state, exist_ok=True)
    now = a.at or int(time.time())
    notes = notices.read_notices(open(a.alerts, "rb").read() if a.alerts else get(RT + "alerts.aspx").read())
    if not notes:
        sys.exit("no notices at all: GTT's feed is not working, the last file stays")
    by_line = lines_with_notice(notes, now)
    log(len(notes), "notices; lines that may have a detour:", " ".join(sorted(by_line)))

    memory = os.path.join(a.state, "positions.json.gz")
    tracks = collections.defaultdict(lambda: collections.defaultdict(list))
    if os.path.exists(memory):
        for line, vehicles in json.load(gzip.open(memory, "rt")).items():
            if line in by_line:
                for v, tr in vehicles.items():
                    tracks[line][v] = [tuple(p) for p in tr if p[0] > now - KEEP_DAYS * 86400]
    if a.replay:
        for path in a.replay:
            replay(path, by_line, tracks, now)
    else:
        timetable = download_gtfs(a.state)  # first: without it an hour of watching would be wasted
        # Without the memory of the last days ten minutes prove nothing, and would clear the detours already published
        checks = EarlyChecks(a, timetable, by_line, tracks) if a.publish and os.path.exists(memory) else None
        watch(a.minutes, by_line, tracks, checks)
        if checks:
            checks.finish()
        now = int(time.time())
        json.dump(tracks, gzip.open(memory, "wt"))

    source = json.load(open(a.streets))["elements"] if a.streets else None
    write(a.out, now, evaluate(by_line, tracks, a.gtfs or timetable, a.state, now, source))


def write(path, now, detours):
    with open(path + ".new", "w") as f:
        json.dump({"version": 1, "checked": now, "credits": "GTT, OpenStreetMap (ODbL)", "detours": detours}, f, ensure_ascii=False, indent=1)
    os.replace(path + ".new", path)
    log(len(detours), "detours written")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # GitHub shows this line on the page of the run, also to who cannot open its log
        import traceback
        where = traceback.extract_tb(error.__traceback__)[-1]
        print(f"::error title=Detours::{error!r} at {os.path.basename(where.filename)}:{where.lineno}".replace("\n", " "), flush=True)
        raise
