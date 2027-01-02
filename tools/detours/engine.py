"""Finds the detours that GTT's vehicles are really driving, and draws them on the streets.

The idea: the VEHICLES draw the detour, GTT's notice only confirms it (see notices.py). Reading the way out of the notice's text was
tried first and is fragile: every notice is worded differently and most do not say where the line joins its route again.

  1. a passage: one vehicle on the normal route, then off it, then on it again further on, in the direction of travel;
  2. a drawing: the way along the streets that best follows the passages;
  3. a judgement: every passage is checked against the drawing, in order and without holes.

Pure functions, standard library only. Points are (lat, lon); inside, metres on a flat map around Turin.
"""
import collections
import heapq
import math

K = 111195.0
C = K * math.cos(math.radians(45.06))

ON = 30.0  # metres: on the route. GTT's positions are 6 m off on average, 18 m in the worst tenth
OFF = 45.0  # metres: certainly off it
MAX_SILENCE = 180  # seconds without positions after which a passage is no longer followed
MAX_AWAY = 1800  # seconds away from the route: longer is a break or the depot
MIN_VEHICLES = 3
MAX_HOLE = 120.0  # metres of new road where no vehicle was seen
# Farther than that only if this many vehicles agree and GTT itself names the streets where nobody was seen. Line 17 on 2/1/2027: six vehicles
# on the way the notice describes, left out for 136 m where by chance nobody had sent a position
MAX_NAMED_HOLE = 200.0
MANY_VEHICLES = 5


def xy(p):
    return p[1] * C, p[0] * K


def latlon(p):
    return round(p[1] / K, 6), round(p[0] / C, 6)


class Path:
    """A line on the map that answers quickly "how far is this point, and how many metres from the start"."""

    CELL = 100.0

    def __init__(self, points):
        self.points = points
        self.metres = [0.0]
        for a, b in zip(points, points[1:]):
            self.metres.append(self.metres[-1] + math.dist(a, b))
        self.length = self.metres[-1]
        self.cells = collections.defaultdict(list)
        for i, (a, b) in enumerate(zip(points, points[1:])):
            for cx in range(int(min(a[0], b[0]) // self.CELL), int(max(a[0], b[0]) // self.CELL) + 1):
                for cy in range(int(min(a[1], b[1]) // self.CELL), int(max(a[1], b[1]) // self.CELL) + 1):
                    self.cells[cx, cy].append(i)

    def all_near(self, p):
        """(distance, metres) for every stretch within about 100 m: a route can pass twice in the same place."""
        cx, cy = int(p[0] // self.CELL), int(p[1] // self.CELL)
        found = {}
        for x in (cx - 1, cx, cx + 1):
            for y in (cy - 1, cy, cy + 1):
                for i in self.cells.get((x, y), ()):
                    if i not in found:
                        a, b = self.points[i], self.points[i + 1]
                        dx, dy = b[0] - a[0], b[1] - a[1]
                        ll = dx * dx + dy * dy
                        t = 0.0 if ll == 0 else max(0.0, min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / ll))
                        found[i] = (math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dy), self.metres[i] + t * math.sqrt(ll))
        return list(found.values())

    def nearest(self, p, around=None):
        """The nearest stretch; with [around], the one that fits a vehicle that was there a moment ago."""
        near = self.all_near(p)
        if not near:
            return 999.0, 0.0
        best = min(near)
        if around is not None:
            ahead = [n for n in near if n[0] < best[0] + 15 and -60 < n[1] - around < 2500]
            if ahead:
                return min(ahead, key=lambda n: (n[1] - around, n[0]))
        return best

    def distance(self, p):
        return min((d for d, _ in self.all_near(p)), default=999.0)

    def dense(self, step=15.0):
        out = []
        for a, b in zip(self.points, self.points[1:]):
            n = max(1, int(math.dist(a, b) / step))
            out += [(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(n)]
        return out + [self.points[-1]]

    def at(self, m):
        m = max(0.0, min(self.length, m))
        lo, hi = 0, len(self.metres) - 1
        while hi - lo > 1:
            mid = (lo + hi) // 2
            lo, hi = (mid, hi) if self.metres[mid] <= m else (lo, mid)
        step = self.metres[hi] - self.metres[lo]
        t = 0.0 if step == 0 else (m - self.metres[lo]) / step
        a, b = self.points[lo], self.points[hi]
        return a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t

    def cut(self, a, b):
        a, b = max(0.0, a), min(self.length, b)
        return [self.at(a)] + [p for p, m in zip(self.points, self.metres) if a < m < b] + [self.at(b)]


# ---------------------------------------------------------------------------------------------------------------- passages

Passage = collections.namedtuple("Passage", "vehicle time start end points")
"""[vehicle] left the route at [start] metres and joined it again at [end]; [points] from just before to just after."""


def pieces(track):
    """Splits (time, point) positions where the vehicle fell silent."""
    out = []
    for t, p in track:
        if out and t - out[-1][-1][0] <= MAX_SILENCE:
            out[-1].append((t, p))
        else:
            out.append([(t, p)])
    return out


def follow(piece, route):
    """(distance, metres) of each position, keeping to the same pass where the route crosses itself."""
    out, m = [], None
    for _, p in piece:
        d, m2 = route.nearest(p, m)
        if d <= ON:
            m = m2
        out.append((d, m2))
    return out


def moves_forward(seen, i, step, wanted=100.0):
    """Whether the vehicle drives along the route in its direction next to position [i] (looking back or ahead)."""
    m0, j, travelled = seen[i][1], i + step, 0.0
    while 0 <= j < len(seen) and abs(j - i) <= 12:
        if seen[j][0] > ON:
            break
        travelled = (seen[j][1] - m0) * step
        if travelled < -60:
            return False
        if travelled >= wanted:
            return True
        j += step
    return False


def passages(vehicle, track, route, others=()):
    """Every time the vehicle left the route and joined it again further on. [others]: the line's other routes of the day."""
    out = []
    for piece in pieces(track):
        seen = follow(piece, route)
        i = 0
        while i < len(piece):
            if seen[i][0] > ON:
                i += 1
                continue
            j = i + 1
            # Crossing the route is not joining it again: only a vehicle that then drives along it is back
            while j < len(piece) and (seen[j][0] > ON or (j > i + 1 and not moves_forward(seen, j, 1))):
                j += 1
            away = range(i + 1, j)
            if (j < len(piece) and sum(seen[k][0] > OFF for k in away) >= 2 and 0 < seen[j][1] - seen[i][1] < 8000
                    and piece[j][0] - piece[i][0] <= MAX_AWAY
                    and moves_forward(seen, i, -1) and moves_forward(seen, j, 1)
                    and not any(all(o.distance(piece[k][1]) <= OFF for k in away) for o in others)):
                out.append(Passage(vehicle, piece[i][0], seen[i][1], seen[j][1], [p for _, p in piece[i:j + 1]]))
            i = j
    return out


def stayed(track, route, start, end, drawing):
    """Times when the vehicle drove the normal route between [start] and [end], where the detour is somewhere else.

    The road left out can be very short (a closed bridge: 100 m, with a detour of 900) and a vehicle can cross it between two positions.
    Then the time tells: nobody drives the detour at more than 60 km/h.
    """
    out = []
    for piece in pieces(track):
        seen = follow(piece, route)
        i = 0
        while i < len(piece):
            if not (seen[i][0] <= ON and start - 600 < seen[i][1] <= start + 40):
                i += 1
                continue
            j, inside = i + 1, 0
            while j < len(piece) and seen[j][0] <= OFF and seen[j][1] >= seen[j - 1][1] - 60:
                inside += start + 40 < seen[j][1] < end - 40 and drawing.distance(piece[j][1]) > OFF
                if seen[j - 1][1] <= start + 40 and seen[j][1] >= end - 40:
                    by_detour = seen[j][1] - seen[j - 1][1] - (end - start) + drawing.length
                    inside += by_detour > 17 * (piece[j][0] - piece[j - 1][0])
                if seen[j][1] >= end - 40:
                    if inside:
                        out.append(piece[i][0])
                    break
                j += 1
            i = max(j, i + 1)
    return out


# ----------------------------------------------------------------------------------------------------------------- drawing

class Streets:
    """The streets a bus can drive, from OpenStreetMap ways ({tags, geometry}), and the [routes] of GTT's other lines.

    The other lines matter: they know the tram tracks, the bus lanes across squares and the side roads that the map does not mark as open
    to buses. Without them the drawing took the nearest ordinary street, 50-90 m away.
    """

    def __init__(self, ways, routes=()):
        self.next = collections.defaultdict(list)
        self.cells = collections.defaultdict(list)
        for way in ways:
            tags = way.get("tags", {})
            kind = tags.get("highway")
            for_bus = "yes" in (tags.get("bus"), tags.get("psv")) or "designated" in (tags.get("bus"), tags.get("psv"))
            rails = tags.get("railway") == "tram"
            if not rails and (kind is None or (kind in ("pedestrian", "service", "footway") and not for_bus and kind != "service")):
                continue
            pts = [xy((round(p["lat"], 6), round(p["lon"], 6))) for p in way["geometry"]]
            one = tags.get("oneway") == "yes" or tags.get("junction") in ("roundabout", "circular")
            back = not one or "no" in (tags.get("oneway:bus"), tags.get("oneway:psv")) or "opposite" in str(tags.get("busway"))
            name = tags.get("name", "")
            slow = 1.4 if kind == "service" and not for_bus else 1.0  # car parks and yards: only when nothing else fits
            for a, b in zip(pts, pts[1:]):
                w = math.dist(a, b) * slow
                self.next[a].append((b, w, name))
                self.next[b]
                if back:
                    self.next[b].append((a, w, name))
        for p in self.next:
            self.cells[int(p[0] // 100), int(p[1] // 100)].append(p)
        for route in routes:
            self.add_route(route)

    def add_route(self, route):
        """A GTT route as a one-way road, joined to the streets it runs on."""
        pts = [route.at(m) for m in range(0, int(route.length), 25)]
        added = []
        for a, b in zip(pts, pts[1:]):
            self.next[a].append((b, math.dist(a, b), ""))
            self.next[b]
            added.append(a)
        for a in added:
            for d, q in self.nodes_near(a, 14.0)[:3]:
                self.next[a].append((q, d + 8, ""))  # a little dearer: no hopping between the two for nothing
                self.next[q].append((a, d + 8, ""))
        for a in added:
            self.cells[int(a[0] // 100), int(a[1] // 100)].append(a)

    def nodes_near(self, p, reach=60.0):
        cx, cy = int(p[0] // 100), int(p[1] // 100)
        near = [(math.dist(p, q), q) for x in (cx - 1, cx, cx + 1) for y in (cy - 1, cy, cy + 1) for q in self.cells.get((x, y), ())]
        return sorted(n for n in near if n[0] <= reach)[:12]

    def way(self, starts, goals, cost, limit=20000.0):
        """The cheapest way from any of [starts] to any of [goals] ((distance, node) lists): (nodes, street names)."""
        queue = [(d * 3, p, None, "") for d, p in starts]
        heapq.heapify(queue)
        came, left = {}, {p: d * 3 for d, p in goals}
        best = None
        while queue:
            c, p, prev, name = heapq.heappop(queue)
            if best and c >= best[0]:
                break
            if p in came:
                continue
            came[p] = (prev, name)
            if c > limit:
                break
            if p in left and (best is None or c + left[p] < best[0]):
                best = (c + left[p], p)
            for q, w, n in self.next[p]:
                if q not in came:
                    heapq.heappush(queue, (c + cost(p, q, w), q, p, n))
        if not best:
            return None
        nodes, names, p = [], [], best[1]
        while p is not None:
            nodes.append(p)
            prev, name = came[p]
            names.append(name)
            p = prev
        return nodes[::-1], names[::-1][1:]


    def through(self, layers):
        """The best way that passes next to every position, in order. [layers]: for each position, its (distance, node) list."""
        costs = {p: d * 3 for d, p in layers[0]}
        steps = []
        for before, after in zip(layers, layers[1:]):
            wanted = {p: d * 3 for d, p in after}
            reach = min(costs.values()) + 3 * min(math.dist(a[1], b[1]) for a in before[:1] for b in after[:1]) + 500
            queue = [(c, i, p, None, "") for i, (p, c) in enumerate(costs.items())]
            heapq.heapify(queue)
            came, reached, n = {}, {}, len(queue)
            while queue and len(reached) < len(wanted):
                c, _, p, prev, name = heapq.heappop(queue)
                if p in came:
                    continue
                if c > reach:
                    break
                came[p] = (prev, name)
                if p in wanted:
                    reached[p] = c + wanted[p]
                for q, w, street in self.next[p]:
                    if q not in came:
                        n += 1
                        heapq.heappush(queue, (c + w, n, q, p, street))
            if not reached:
                return None
            steps.append(came)
            costs = reached
        p = min(costs, key=costs.get)
        nodes, names = [p], []
        for came in reversed(steps):
            while came[p][0] is not None:
                names.append(came[p][1])
                p = came[p][0]
                nodes.append(p)
        return nodes[::-1], names[::-1]


def without_spikes(nodes, names):
    """Takes out the bits driven forth and back along the same street: they come from positions next to a corner."""
    out, streets = [nodes[0]], []
    for p, name in zip(nodes[1:], names):
        if len(out) > 1 and out[-2] == p:
            out.pop()
            streets.pop()
        elif p != out[-1]:
            out.append(p)
            streets.append(name)
    return out, streets


Detour = collections.namedtuple("Detour", "route start end line streets supporters hole")
"""The new road [line] replaces [start]-[end] metres of [route]. [supporters]: passages that drove it. [hole]: longest stretch unseen."""


def draw(route, seeds, streets, pull=3.0):
    """The way along the streets that follows the passages in [seeds]. [pull]: how much dearer a street is away from them."""
    chords = [Path(s.points) for s in seeds]

    def cost(p, q, w):
        # Between two positions there are about 160 m of road, so the straight line between them cuts the corners
        mid = ((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)
        d = min(c.distance(mid) for c in chords)
        return w * (1 + pull * max(0.0, min(1.0, (d - 15) / 60)))

    a, b = min(s.start for s in seeds) - 20, max(s.end for s in seeds) + 20
    return new_part(route, streets.way(streets.nodes_near(route.at(a)), streets.nodes_near(route.at(b)), cost), a, b)


def trace(route, seed, streets):
    """The way along the streets of one passage, position by position."""
    layers = [streets.nodes_near(p, 40.0)[:6] for p in seed.points]
    layers = [x for i, x in enumerate(layers) if x and (i == 0 or x != layers[i - 1])]  # standing still says nothing new
    if len(layers) < 3:
        return None
    return new_part(route, streets.through(layers), seed.start, seed.end)


def new_part(route, found, a, b):
    """(line, start, end, street names) of the part of a way that is off the route, between about [a] and [b] metres."""
    if not found:
        return None
    nodes, names = without_spikes(*found)
    # From the last point still on the route to the first one back on it
    far = [route.distance(p) > OFF for p in nodes]
    if not any(far):
        return None
    first, last = far.index(True), len(far) - 1 - far[::-1].index(True)
    while first > 0 and route.distance(nodes[first]) > 12:
        first -= 1
    while last < len(nodes) - 1 and route.distance(nodes[last]) > 12:
        last += 1
    line = nodes[first:last + 1]
    start, end = route.nearest(line[0], a)[1], route.nearest(line[-1], b)[1]
    if end < start:
        return None
    return Path(line), start, end, names[first:last]


def judge(passage, route, line, start, end):
    """(metres of the new road where the passage was seen, distances from it), or None when it did not drive it."""
    whole = Path(route.cut(start - 1500, start) + line.points + route.cut(end, end + 1500))
    if any(whole.distance(p) > OFF for p in passage.points):
        return None
    # Seen on the normal route where the drawing goes round another way: it proves the opposite. One bus with a poor signal had line 68+ drive
    # round a block that the other four never did (29/12/2026, via Denina and corso San Maurizio instead of via Rossini)
    for p in passage.points:
        near, where = route.nearest(p)
        if near <= ON and start + 20 < where < end - 20 and line.distance(p) > near + 20:
            return None
    m, order = [], []
    for p in passage.points:
        if route.distance(p) > OFF:
            m.append(line.nearest(p, order[-1] if order else None)[1])
            order.append(m[-1])
    if any(b < a - 40 for a, b in zip(m, m[1:])):
        return None
    return m, [line.distance(p) for p in passage.points if route.distance(p) > OFF]


def hole(line, route, seen):
    """The longest distance between a point of the new road and the nearest position on it."""
    new = [line.nearest(p)[1] for p in line.dense() if route.distance(p) > OFF]
    if not new or not seen:
        return 9999.0
    return max(min(abs(a - b) for b in seen) for a in new)


def unseen_streets(detour):
    """{street: metres} of the stretches of new road left without positions for too long, from the last one seen to the next."""
    line, out = detour.line, collections.Counter()
    seen = sorted(line.nearest(p)[1] for s in detour.supporters for p in s.points if detour.route.distance(p) > OFF)
    gaps = [(a, b) for a, b in zip([0.0] + seen, seen + [line.length]) if b - a > MAX_HOLE]
    for name, a, b in zip(detour.streets, line.metres, line.metres[1:]):
        out[name] += sum(max(0.0, min(b, y) - max(a, x)) for x, y in gaps)
    return +out


def similar(a, b):
    """Passages that may be the same detour: same stretch, and the points of one near the way of the other."""
    if a.start > b.end or b.start > a.end:
        return False
    pa, pb = Path(a.points), Path(b.points)
    return all(pb.distance(p) < 100 for p in a.points[1:-1]) or all(pa.distance(p) < 100 for p in b.points[1:-1])


def assess(route, drawn, found):
    """The detour as [found] passages see it, and how far from it they were on average."""
    line, start, end, names = drawn
    supporters, seen, far = [], [], []
    for p in found:
        verdict = judge(p, route, line, start, end)
        if verdict and verdict[0]:
            supporters.append(p)
            seen += verdict[0]
            far += verdict[1]
    return Detour(route, start, end, line, names, supporters, hole(line, route, seen)), sum(far) / max(1, len(far))


def detours(found, route, streets, vehicles=MIN_VEHICLES, why=None, named=None):
    """The detours driven by at least [vehicles] different vehicles, the most driven first. [why]: a list that gets what was left out.

    [named]: tells whether GTT names the streets of a {street: metres}, for the stretches where no vehicle was seen.
    """
    out, left = [], list(found)
    while len({p.vehicle for p in left}) >= vehicles:
        best, second, tried, near = None, None, set(), None
        for seed in left[-12:]:
            group = [p for p in left if similar(seed, p)]
            key = tuple(id(p) for p in group)
            if key in tried or len({p.vehicle for p in group}) < vehicles:
                continue
            tried.add(key)
            drawings = [draw(route, group, streets, pull) for pull in (3.0, 10.0)] + [trace(route, p, streets) for p in group[-8:]]
            for drawn in filter(None, drawings):
                detour, far = assess(route, drawn, left)
                n = len({p.vehicle for p in detour.supporters})
                # Two parallel streets can both be within reach of the positions: the nearer one is the right one
                rank = (n, -round(far / 3), -detour.line.length)
                near = max(near or (0, 0), (n, -detour.hole))
                if n >= vehicles and detour.hole <= MAX_HOLE and (best is None or rank > best[0]):
                    best = (rank, detour)
                elif (named and n >= max(vehicles, MANY_VEHICLES) and MAX_HOLE < detour.hole <= MAX_NAMED_HOLE
                        and (second is None or rank > second[0]) and named(unseen_streets(detour))):
                    second = (rank, detour)
        best = best or second  # never instead of a way seen from end to end
        if not best:
            if why is not None:
                left_out = f"at most {near[0]} vehicles on one way, hole {-near[1]:.0f} m" if near else "their stretches have nothing in common, or no street follows them"
                why.append(f"{len(left)} passages of {len({p.vehicle for p in left})} vehicles agree on nothing: {left_out}")
            break
        out.append(best[1])
        used = {id(p) for p in best[1].supporters}
        left = [p for p in left if id(p) not in used and (p.start > best[1].end or p.end < best[1].start)]
    return out
