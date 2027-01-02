"""Reads GTT's notices. They decide WHETHER a line may have a detour, never where it goes: that is up to the vehicles (engine.py).

A vehicle can leave its route for many reasons (depot, breakdown, a driver's mistake). A detour is published only when GTT announces one
for that line AND the streets the vehicles drive are the streets the notice names.
"""
import collections
import datetime
import re
import struct
import unicodedata
import zoneinfo

Notice = collections.namedtuple("Notice", "id routes title text periods")


def varint(b, i):
    r = s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 127) << s
        s += 7
        if c < 128:
            return r, i


def fields(b):
    """A protobuf message as {field number: [values]}: enough for GTFS-Realtime, without a library."""
    i, out = 0, {}
    while i < len(b):
        k, i = varint(b, i)
        w = k & 7
        if w == 0:
            v, i = varint(b, i)
        elif w == 2:
            n, i = varint(b, i)
            v = b[i:i + n]
            i += n
        elif w == 5:
            v = struct.unpack("<f", b[i:i + 4])[0]
            i += 4
        elif w == 1:
            v = b[i:i + 8]
            i += 8
        else:
            raise ValueError("not a GTFS-Realtime message")
        out.setdefault(k >> 3, []).append(v)
    return out


def string(message, key):
    v = message.get(key, [b""])[0]
    return v.decode("utf-8", "replace") if isinstance(v, bytes) else str(v)


def translated(message, key):
    if key not in message:
        return ""
    return " ".join(string(fields(t), 1) for t in fields(message[key][0]).get(1, []))


def read_notices(data):
    out = []
    for e in fields(data).get(2, []):
        e = fields(e)
        if 5 not in e:
            continue
        a = fields(e[5][0])
        routes = {string(fields(x), 2) for x in a.get(5, [])} - {""}
        periods = [(p.get(1, [0])[0], p.get(2, [2 ** 62])[0]) for p in map(fields, a.get(1, []))]
        out.append(Notice(string(e, 1), routes, re.sub(r"\s+", " ", translated(a, 10)).strip(),
                          re.sub(r"\s+", " ", translated(a, 11)).strip(), periods))
    return out


def read_vehicles(data):
    """(time, vehicle, route, lat, lon) of every vehicle with a position."""
    out = []
    for e in fields(data).get(2, []):
        v = fields(fields(e).get(4, [b""])[0])
        p = fields(v.get(2, [b""])[0])
        d = fields(v.get(8, [b""])[0])
        if 1 not in p or 2 not in p or p[1][0] < 40:  # some vehicles send 0,0
            continue
        out.append((v.get(5, [0])[0], string(d, 2) or string(d, 1), string(fields(v.get(1, [b""])[0]), 5), p[1][0], p[2][0]))
    return out


# ------------------------------------------------------------------------------------------------------------- which notices

DETOUR = re.compile(r"devia|prosegu|percors[oi] (?:alternativ|modificat)|non transit|limitat", re.I)

# "every Wednesday from 6 to 15:45", "evening trips": the vehicles seen at noon say nothing about the other hours, and a detour drawn at
# the wrong hour sends people to the wrong stop. These keep the plain notice. A date ("mercoledi' 16 settembre") is not a repetition.
PART_TIME = re.compile(
    r"\btutti i (?:giorni|lunedi|martedi|mercoledi|giovedi|venerdi|sabat|festiv|feriali)|\bogni\b|\bnei giorni\b|\bnelle (?:sole )?giornate\b"
    r"|\bnelle ore\b|\bserali\b|\bnotturn|\bscolastic|\bmercato\b", re.I)
HOURS = re.compile(r"dalle ore (\d{1,2})(?:[.:](\d\d))? (?:circa )?alle (?:ore )?(\d{1,2})(?:[.:](\d\d))?")

# Works of one day only, "Martedi' 29 dicembre 2026 dalle ore 7.00 alle ore 18.00": the hours say when, they do not repeat. That day the STAR 1
# drove its detour from 8:49 to 17:13 and was back on its route after 18. Shorter works are left to the plain notice: over before they are seen.
MONTHS = "gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre".split()
DATE = re.compile(r"\b(\d{1,2})\W? (" + "|".join(MONTHS) + r")(?: (\d{4}))?\b")
SINCE = re.compile(r"\b(?:da|dal|dall|fino al?|sino al?|al?)\b[^.\d]{0,14}$")  # "da sabato 24 ottobre dalle 17.30 alle 6": every day since then
MIN_HOURS = 4
ROME = zoneinfo.ZoneInfo("Europe/Rome")


def plain(s):
    s = unicodedata.normalize("NFD", s.lower())
    return "".join(c for c in s if not unicodedata.combining(c))


def one_day(text):
    """(start, end) of a notice about a few hours of a single day, or None. [text] is [plain]."""
    dates, hours = list(DATE.finditer(text)), list(HOURS.finditer(text))
    if len(dates) != 1 or len(hours) != 1 or not dates[0][3] or SINCE.search(text[:dates[0].start()]):
        return None
    if not 0 <= hours[0].start() - dates[0].end() <= 3:
        return None
    h1, m1, h2, m2 = (int(x or 0) for x in hours[0].groups())
    try:
        day = datetime.datetime(int(dates[0][3]), MONTHS.index(dates[0][2]) + 1, int(dates[0][1]), tzinfo=ROME)
        start, end = day.replace(hour=h1, minute=m1), day.replace(hour=h2, minute=m2)
    except ValueError:  # "31 aprile", "ore 24"
        return None
    return (start.timestamp(), end.timestamp()) if end.timestamp() - start.timestamp() >= MIN_HOURS * 3600 else None


def may_detour(notice, now):
    if notice.periods and not any(a <= now <= b for a, b in notice.periods):
        return False
    text = plain(notice.title + ". " + notice.text)
    if not DETOUR.search(text) or PART_TIME.search(text):
        return False
    if HOURS.search(text):
        day = one_day(text)
        return day is not None and day[0] <= now <= day[1]
    return True


def ends(notice, now):
    """When the detour is over according to the notice, 0 when it does not say."""
    until = max((e for b, e in notice.periods if e and (b or 0) <= now), default=0)
    day = one_day(plain(notice.title + ". " + notice.text))
    return min(until or int(day[1]), int(day[1])) if day else until


# --------------------------------------------------------------------------------------------------------------- street names

KINDS = "via viale corso piazza piazzale largo lungo strada ponte rondo rotonda rotatoria vicolo sottopasso cavalcaferrovia sp".split()
SMALL = "di del della dello dei degli delle da il la lo le i d l san santa santo comunale".split()


def words(s):
    return [w for w in re.split(r"[^a-z0-9]+", plain(s)) if w]


def core(street):
    return [w for w in words(street) if w not in KINDS and w not in SMALL]


def names_street(text, street):
    """Whether [text] names [street]: OpenStreetMap writes "Corso Galileo Ferraris", GTT also "corso Ferraris"."""
    mine = core(street)
    if not mine:
        return False
    there = set(words(text))
    # The last word is the surname, the one GTT never leaves out; numbers of kings and popes ("Emanuele II") do not count
    key = [w for w in mine if not re.fullmatch(r"[ivx]+", w)] or mine
    return key[-1] in there


# --------------------------------------------------------------------------------------------------------- stops in the text

NUMBER = re.compile(r"(?:ferma\w+|n[.°ro]*|numero|e|,)\s*(?:n[.°ro]*|numero)?\s*(\d{1,5})\b", re.I)
EXCLUSION = re.compile(r"\b(?:eccezione|tranne|esclusion\w*|esclus[aei])\b")
STOP_LIST = re.compile(
    r"ferma\w+\s+(?:(?:provvisori\w*|temporane\w*|esistent\w*)\s+)?(?:(?:numero|n)\s+)?"
    r"(\d{1,5}(?:\s*(?:,|e|ed|-|/)\s*(?:(?:numero|n)\s+)?\d{1,5})*)\b"
)


def sentences(text):
    # "n. 3286" is not the end of a sentence
    return re.split(r"(?<!\bn)[.;]\s+", re.sub(r"\bn[.°]\s*(?=\d)", "numero ", text))


# "Direzione Ivrea: ...", "in direzione Vische - Torrazza: ...", or a sentence that begins with it
DIRECTION = re.compile(r"(?:(?<=[.;:] )|^)(?=(?:nella sola |in )?direzion[ei] )|(?=\b(?:in )?direzion[ei] [^:.;]{2,60}:)")


def directions_of(text):
    """[text] split where GTT starts to speak of another direction; what comes before the first one is left out."""
    cuts = sorted({m.start() for m in DIRECTION.finditer(text)})
    cuts = [c for i, c in enumerate(cuts) if i == 0 or c - cuts[i - 1] > 12]  # "in direzione" also matches at "direzione"
    return [text[a:b] for a, b in zip(cuts, cuts[1:] + [len(text)])]


def stop_numbers(notice):
    """(added, not served, all of them): stops GTT says are served on the detour, those it says are not, and whether it says "all".

    With more than one direction, "all the stops" of one says nothing about the other: it holds only when each of them says so, because a
    stop shown as confirmed makes people wait there. A stop number belongs to one side of the road, so numbers need no such care.
    """
    added, off, every = numbers_in(notice.text)
    parts = directions_of(plain(notice.text))
    if every and len(parts) > 1:
        every = all(numbers_in(p)[2] for p in parts)
    return added, off, every


STREET = r"(?:via|viale|corso|piazza|piazzale|largo|lungo|strada) [^,.;:()]{2,40}?"
SHARED = re.compile(rf"\b({STREET}) (prima|dopo) (?:di |del |della )?({STREET}) ?\(in comune con (?:la )?linea (\w+)\)")
SERVED_OR_NOT = re.compile(r"effettuat|istituit|osservat|servit|sospes|soppress")


def shared_stops(notice):
    """[(street, after, cross street, line)]: stops that GTT describes by words, as those of another line.

    "Corso IV Novembre dopo via Caprera (in comune con linea 10)", line 17 on 2/1/2027, as at every match at the Olimpico. Only this form:
    the other line, the side of the crossing and the name must all agree before a stop is shown ([stops.described]).
    """
    text, out = plain(notice.text), []
    for m in SHARED.finditer(text):
        verbs = list(SERVED_OR_NOT.finditer(text, 0, m.start()))
        if not verbs or verbs[-1][0] in ("sospes", "soppress") or re.search(r"\bnon\b", text[max(0, verbs[-1].start() - 30):verbs[-1].start()]):
            continue
        out.append((m[1], m[2] == "dopo", m[3], m[4].upper()))
    return out


def numbers_in(text):
    added, off, every = set(), set(), False
    for s in sentences(text):
        p = plain(s)
        parts = EXCLUSION.split(p, maxsplit=1)
        served = parts[0]
        left_out = parts[1] if len(parts) > 1 else ""
        off |= set(NUMBER.findall(left_out))
        if (
            re.search(r"tutte le fermate", served)
            and re.search(r"effettu|osservat|servit", served)
            and not re.search(r"sospes|soppress|ripristinat|non ", served)
        ):
            every = True
        numbers = {n for group in STOP_LIST.findall(served) for n in re.findall(r"\d{1,5}", group)}
        if re.search(r"sospes|soppress|non (?:e'?|sono|viene|vengono|sara\w*) (?:effettua|servit)|non transit", served):
            off |= numbers
        elif re.search(r"effettu|istituit|osservat|provvisori|temporane", served):
            added |= numbers
    return added - off, off, every
