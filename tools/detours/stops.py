"""Which stops a detour leaves out, and which ones may be served along the way."""
import collections

import engine

Extra = collections.namedtuple("Extra", "stop metres declared")
"""[declared]: GTT's notice says it is served. Otherwise it is only a stop the bus could use: the app must say "not confirmed".

The positions cannot settle it. Measured on 2,376 stops served and 125 only passed by (25/12/2026): a vehicle is seen standing at the
former half of the times, and at a third of the latter just as often, because of traffic lights.
"""


def side(route, m, p):
    """Negative when [p] is on the right of the route, where the doors are."""
    a, b = route.at(m - 12), route.at(m + 12)
    return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])


def skipped(detour, own_stops, named_off=()):
    """Stops of the normal route that the detour leaves out: [own_stops] are (stop, point) in order.

    A stop within reach of the new road is left out of the list: at the two ends the detour may well leave just after it.
    """
    out = []
    for stop, p in own_stops:
        d, m = detour.route.nearest(p)
        if d < 40 and detour.start - 5 < m < detour.end + 5:
            passed = any(engine.math.dist(p, q) < 30 for s in detour.supporters for q in s.points)
            if stop in named_off or (detour.line.distance(p) > 35 and not passed):
                out.append(stop)
    return out


def near_misses(detour, candidates, own, off=(), limit=35):
    """(stop, metres) on the right of the new road, but further than [extra] accepts. Only for the log: whoever checks a detour looks at these."""
    out = []
    for stop, p in candidates:
        d, m = detour.line.nearest(p)
        if stop not in own and stop not in off and 18 <= d < limit and 15 < m < detour.line.length - 15 and detour.route.distance(p) > 35 and side(detour.line, m, p) < 0:
            out.append((stop, d))
    return sorted(out, key=lambda x: x[1])


def described(detour, candidates, crossings, after):
    """The one stop driven the same way as the new road, just [after] (or before) a crossing: an [Extra], or None if none or more than one.

    [candidates]: (stop, point, direction (x, y) in which the other line drives there), already with the right line and name. [crossings]:
    metres of the new road where the other street meets it.

    The direction of the other line, and not the side of the road: on a road with several carriageways and trams in the middle the drawing may
    be ten metres off. On 2/1/2027, line 17 on Corso IV Novembre, two drawings of the same detour had the stop on opposite sides.
    """
    if not crossings or max(crossings) - min(crossings) > 60:
        return None
    found = []
    for stop, p, (x, y) in candidates:
        d, m = detour.line.nearest(p)
        a, b = detour.line.at(m - 12), detour.line.at(m + 12)
        length = engine.math.dist(a, b) * engine.math.hypot(x, y)
        same_way = length and ((b[0] - a[0]) * x + (b[1] - a[1]) * y) / length > 0.8
        if d < 25 and same_way and detour.route.distance(p) > 35 and 0 < (m - max(crossings) if after else min(crossings) - m) < 150:
            found.append(Extra(stop, m, True))
    return found[0] if len(found) == 1 else None


def extra(detour, candidates, own, added=(), off=(), every=False):
    """Stops along the new road. [candidates]: (stop, point) of other lines driven by the same kind of vehicle. [own]: the line's stops.

    18 m, and not more, from GTT's own timetable: of the bus stops on the right of a bus route, those within 15 m belong to the line 94 times
    out of 100, those at 18-24 m once in six, further away almost never: they are around the corner or on the side road (28/12/2026, 5,703 stops).
    """
    out = []
    for stop, p in candidates:
        if stop in own or stop in off:
            continue
        d, m = detour.line.nearest(p)
        if d < 18 and 15 < m < detour.line.length - 15 and detour.route.distance(p) > 35 and side(detour.line, m, p) < 0:
            out.append(Extra(stop, m, every or stop in added))
    return sorted(out, key=lambda e: e.metres)
