#!/usr/bin/env python3
"""
Drive a REAL dedicated server over RCON.

The game tests run a village on ground the tests themselves made: flat, tidy,
with ponds and woods put exactly where a village wants them. That proves the
logic and hides everything about real terrain. This runs the same village on
whatever the game's own world generator put at a chosen biome, lets three game
days pass at full speed (/tick sprint), and reports what the folk did.

    soak.py <scenario>      scenario is a biome name (plains, forest, taiga,
                            savanna, desert, ...) or "takeover"

"takeover" instead finds a vanilla village, forces its chunks to generate, and
checks the game's own villagers were turned into folk WITHOUT freezing the
server (the join event fires inside chunk generation, where touching the world
can deadlock it). The takeover is off by default now (the folk and the villagers
are two peoples, kept apart): the workflow turns it on for that scenario only,
and "natural" checks the other way, that a vanilla village's villagers stay
villagers and no town is founded on their ground.

Every line of output starts [REAL]. Only a dead or hung server is a hard
failure; everything else is measurement, read from the published report.
"""
import json
import os
import re
import socket
import struct
import sys
import time

HOST, PORT, PASSWORD = "127.0.0.1", int(os.environ.get("SOAK_RCON_PORT", "25575")), "soak"   # [long6] a local server on another port


def say(msg):
    print("[REAL] " + msg, flush=True)


class Rcon:
    def __init__(self):
        deadline = time.time() + 900          # first start: download, build, generate
        last = None
        while time.time() < deadline:
            try:
                self.sock = socket.create_connection((HOST, PORT), timeout=30)
                break
            except OSError as e:
                last = e
                time.sleep(5)
        else:
            raise SystemExit("[REAL] FATAL server never opened RCON: %s" % last)
        self.sock.settimeout(1800)
        self.n = 0
        want = self._send(3, PASSWORD)
        rid, _, _ = self._recv()
        if rid != want:
            raise SystemExit("[REAL] FATAL rcon login refused")

    def _send(self, ptype, body):
        self.n += 1
        payload = struct.pack("<ii", self.n, ptype) + body.encode("utf-8") + b"\x00\x00"
        self.sock.sendall(struct.pack("<i", len(payload)) + payload)
        return self.n

    def _recvn(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise EOFError("server closed the connection")
            buf += chunk
        return buf

    def _recv(self):
        (length,) = struct.unpack("<i", self._recvn(4))
        data = self._recvn(length)
        rid, rtype = struct.unpack("<ii", data[:8])
        return rid, rtype, data[8:-2].decode("utf-8", "replace")

    def cmd(self, text):
        """Run a command and return everything it printed.

        Vanilla's RCON server reads with a single recv and gives up on the
        connection if a second packet has arrived in the same read, so two
        requests must never be in flight at once — and a slow command (a village
        founding takes seconds) makes that overlap certain. The reply to a long
        answer comes in 4096-byte pieces with no "last one" flag, so a second,
        deliberately unknown request is sent once the FIRST piece has arrived;
        its answer marks the end."""
        want = self._send(2, text)
        out = []
        end = None
        while True:
            rid, _, body = self._recv()
            if rid == want:
                out.append(body)
                if end is None:
                    end = self._send(100, "")
            elif end is not None and rid == end:
                break
        return "".join(out).strip()


def gametime(r):
    m = re.search(r"(\d+)", r.cmd("time query gametime"))
    return int(m.group(1)) if m else -1


LAST_MSPT = [None]


def sprint(r, ticks):
    """Run this many ticks as fast as the machine will go, and wait for them.
    Says how fast that was: a village that is fine at twelve folk and grinds at
    a hundred is a finding, and this is where it shows."""
    start = gametime(r)
    began = time.time()
    r.cmd("tick sprint %dt" % ticks)
    stalled = 0
    last = start
    while True:
        time.sleep(4)
        now = gametime(r)
        if now >= start + ticks:
            took = max(0.001, time.time() - began)
            say("sprint: %d ticks in %.0f s = %.1f ms a tick (%.0f tps)"
                % (ticks, took, 1000.0 * took / ticks, ticks / took))
            LAST_MSPT[0] = round(1000.0 * took / ticks, 2)
            return now
        if now == last:
            stalled += 1
            if stalled > 90:                      # six minutes of no progress
                say("HUNG: game time stuck at %d (wanted %d)" % (now, start + ticks))
                raise SystemExit(2)
        else:
            stalled = 0
        last = now


def daytime(r):
    """The time of day (0 to 23999), or None."""
    m = re.search(r"(\d+)", r.cmd("time query daytime"))
    return int(m.group(1)) % 24000 if m else None


def sprint_to(r, t, nominal):
    """[watch-clears] On to the time of day t, not a set count of ticks. Each sprint ran on by whatever passed
    between two looks at the clock, and over the hundred days that added up to a third of a day: from night
    sixty-two the beds were counted after dawn (nobody asleep), and by day a hundred the dusk's raid came at
    daybreak. Already a little past t (a slow command), it goes on at once rather than a whole day later."""
    now = daytime(r)
    if now is None:
        return sprint(r, nominal)
    ticks = (t - now) % 24000
    if ticks > 20000:
        ticks = 100
    return sprint(r, max(100, ticks))


def monsters(r, x, z):
    """[watch-clears] The town's own count of the monsters about it (the status's Watch clause), and every one of the
    raid's tagged monsters anywhere in the loaded world beside it."""
    status = r.cmd("execute positioned %d 64 %d run village status" % (x, z)).replace("\n", " ")
    m = re.search(r"(monsters about: \d+[^.]*)", status)
    tagged = re.search(r"count: (\d+)", r.cmd("execute if entity @e[tag=raid]"))
    return "%s; the raid's tagged monsters anywhere: %s" % (m.group(1) if m else "no monsters line in the status",
                                                           tagged.group(1) if tagged else "0")


def where(r, what, dim="minecraft:overworld"):
    """/locate → (x, z), or None."""
    out = r.cmd("locate %s" % what)
    m = re.search(r"\[(-?\d+), (~|-?\d+), (-?\d+)\]", out)
    if not m:
        say("locate %s said: %s" % (what, out[:200]))
        return None
    return int(m.group(1)), int(m.group(3))


def report(r, x, z, label, compact=False):
    at = "execute positioned %d 64 %d run " % (x, z)
    say("== %s @tick %d" % (label, gametime(r)))
    say("STATUS " + r.cmd(at + "village status").replace("\n", " | "))
    people = [l for l in r.cmd(at + "village people").split("\n") if l.strip()]
    if people:
        say("PEOPLE " + people[0])
        for line in people[1:7]:
            say("  person: " + line)
    lines = [l for l in r.cmd(at + "village folk").split("\n") if l.strip()]
    if not compact:
        for line in lines:
            say("  " + line)
        return
    # A hundred lines a checkpoint is more than anybody reads: tally instead.
    trades, idle, gated, frozen = {}, 0, 0, 0
    # [mine-safety] Folk sat in a boat or a cart go nowhere, whatever their card says they are doing (Aboard).
    aboard = []
    for line in lines[1:]:
        m = re.search(r" L\d+ (\w[\w ]*?) hp=", line)
        if m:
            trades[m.group(1)] = trades.get(m.group(1), 0) + 1
        a = re.search(r"^(\w+) .* aboard=(\w+)", line.strip())
        if a:
            aboard.append("%s in a %s" % (a.group(1), a.group(2)))
        # A child has no trade and no work to do yet: counted as a child, not as a hand standing idle
        # (the hundred's tallies read its children as ten-odd grown folk with no trade).
        if m and m.group(1) == "Child":
            continue
        if " job=- " in line:
            idle += 1
        if "missing=[" in line:
            gated += 1
        m = re.search(r"sinceWork=(\d+)", line)
        if m and int(m.group(1)) > 6000:
            frozen += 1
    say("TALLY %d folk; trades %s; %d with no job, %d missing something, %d not worked in 5 min; aboard: %s"
        % (max(0, len(lines) - 1), trades, idle, gated, frozen, ", ".join(aboard) if aboard else "none"))
    for line in lines[1:9]:
        say("  " + line)


def tally(r, x, z):
    """Every folk's state by trade: how many are at work, how many have not worked in five
    minutes, and how many are short of something (and of what) — which trades are pulling their
    weight, day by day."""
    lines = [l for l in r.cmd("execute positioned %d 64 %d run village folk" % (x, z)).split("\n") if l.strip()]
    out = {"trades": {}, "idle": {}, "short": {}, "short_of": {}}
    for line in lines[1:]:
        m = re.search(r" L\d+ (\w[\w ]*?) hp=", line)
        if not m:
            continue
        t = m.group(1)
        out["trades"][t] = out["trades"].get(t, 0) + 1
        if t == "Child":
            continue                       # no trade to be idle at yet
        w = re.search(r"sinceWork=(\d+)", line)
        if w and int(w.group(1)) > 6000:
            out["idle"][t] = out["idle"].get(t, 0) + 1
        miss = re.search(r"missing=\[([^\]]*)\]", line)
        if miss:
            out["short"][t] = out["short"].get(t, 0) + 1
            for what in miss.group(1).split(", "):
                if what:
                    out["short_of"][what] = out["short_of"].get(what, 0) + 1
    return out


def setup(r):
    for c in ("gamerule doDaylightCycle true", "gamerule doWeatherCycle false",
              "gamerule randomTickSpeed 15", "gamerule doMobSpawning true",
              "weather clear 1000000", "time set 1000", "difficulty normal"):
        r.cmd(c)


def night(r, x, z, label):
    """Midnight: who has a bed, and who is in it. Every folk should be asleep but the
    guards keeping the watch."""
    status = r.cmd("execute positioned %d 64 %d run village status" % (x, z)).replace("\n", " ")
    m = re.search(r"Beds: (\d+) of (\d+) have one, (\d+) asleep, homes for (\d+)(?: made up of \d+)?, camp (\d+)", status)
    if m:
        up = re.search(r"; up: (.*?)\. Room for|; up: (.*?)\. Growing", status)
        say("NIGHT %s: %s of %s folk have a bed, %s asleep (homes hold %s, %s still at the camp)%s"
            % (label, m.group(1), m.group(2), m.group(3), m.group(4), m.group(5),
               ("; up: " + (up.group(1) or up.group(2))) if up else ""))
    else:
        say("NIGHT %s: no beds line in the status" % label)


def raid(r, x, z):
    """Dusk on the first day: the things that come out at night, put among the
    settlers. Nothing spawns on a server nobody is playing on, so without this
    the village never meets a monster and every defensive rule in the mod goes
    untested. spreadplayers stands them on the surface round the heart."""
    heart = "execute positioned %d 100 %d run " % (x, z)
    for kind, n in (("zombie", 6), ("skeleton", 3), ("creeper", 2), ("spider", 2)):
        for _ in range(n):
            r.cmd(heart + 'summon minecraft:%s ~ ~ ~ {Tags:["raid"],PersistenceRequired:1b}' % kind)
    r.cmd("spreadplayers %d %d 3 14 false @e[tag=raid]" % (x, z))
    say("RAID at dusk: " + r.cmd("execute if entity @e[tag=raid]"))


def village(r, biome, count=12, compact=False, days=3, label=None, raided=True):
    setup(r)
    spot = where(r, "biome minecraft:" + biome)
    if spot is None:
        say("SKIP no %s within reach of this seed" % biome)
        return
    x, z = spot
    say("village of %d goes at %d, %d (%s)" % (count, x, z, biome))
    began = time.time()
    say("spawn: " + r.cmd("village spawnat %d %d %d" % (x, z, count)))
    say("spawning took %.1f s of wall clock" % (time.time() - began))
    done = 0
    marks = sorted(set([300, 1500, 4500, 12000, 13500, 15000, 17000, 41000]
                       + [24000 * d for d in range(1, days + 1)]))
    for upto in marks:
        sprint(r, upto - done)
        done = upto
        if upto in (17000, 41000):
            night(r, x, z, "%s night %d" % (label or biome, 1 + upto // 24000))
            continue
        if upto == 13500:
            if raided:
                raid(r, x, z)
                continue
        report(r, x, z, "%s day %.2f" % (label or biome, done / 24000.0), compact)
        if upto == 15000 and raided:
            say("after the raid: " + r.cmd("execute if entity @e[tag=raid]"))
        if upto >= 24000 * 2:
            say("village list: " + r.cmd("village list").replace("\n", " | "))
    # Where the village stands now (a party may have made camp off the spot it was set down
    # on), for the pictures taken afterwards (photo.py).
    status = r.cmd("execute positioned %d 64 %d run village status" % (x, z))
    m = re.search(r"Village at (-?\d+), (-?\d+)", status)
    with open("village-spot.txt", "w") as fh:
        fh.write("%s %s" % ((m.group(1), m.group(2)) if m else (x, z)))
    # [0.380.0] A town whose shaft has not had its first step cut by the end is stuck, however well the server ran.
    mine = r.cmd("execute positioned %d 64 %d run village mine" % (x, z))
    say("MINE at the end: " + mine.replace("\n", " | "))
    at = mine_state(mine)
    if days >= 3 and at and at[0] == 0:
        say("FAIL the server ran %d game days on %s, and the town's mine has not had a step cut" % (days, label or biome))
        return
    say("PASS the server ran %d game days on %s" % (days, label or biome))


def twin(r, days=3):
    """Two players, two villages: two settlements a thousand blocks apart run side by side,
    and the ground round each is loaded and dropped again in turn, as players coming and
    going would do it. Both should go on growing, and the server should neither choke nor
    lose either village's work."""
    setup(r)
    a = where(r, "biome minecraft:plains") or where(r, "biome minecraft:forest")
    if a is None:
        say("SKIP no plains or forest within reach of this seed")
        return
    # The second village on dry plains (or forest) found from a thousand blocks out: placed
    # blindly at an offset, the first run's village B stood in a lake and every lot was wet.
    b = None
    for biome in ("plains", "forest", "savanna"):
        out = r.cmd("execute positioned %d 64 %d run locate biome minecraft:%s" % (a[0] + 1000, a[1] + 200, biome))
        m = re.search(r"\[(-?\d+), (~|-?\d+), (-?\d+)\]", out)
        if m and abs(int(m.group(1)) - a[0]) + abs(int(m.group(3)) - a[1]) > 400:
            b = (int(m.group(1)), int(m.group(3)))
            break
    if b is None:
        b = (a[0] + 1000, a[1] + 200)
    say("TWIN village A at %d, %d; village B at %d, %d" % (a[0], a[1], b[0], b[1]))
    for x, z in (a, b):
        say("forceload %d,%d: %s" % (x, z, r.cmd("forceload add %d %d %d %d" % (x - 48, z - 48, x + 48, z + 48))))
        say("spawn: " + r.cmd("village spawnat %d %d 10" % (x, z)))
    for day in range(1, days + 1):
        for half in range(2):
            # A player near one village, then the other: the wide ground round one loaded,
            # the other's dropped.
            here, there = (a, b) if half == 0 else (b, a)
            r.cmd("forceload add %d %d %d %d" % (here[0] - 160, here[1] - 160, here[0] + 160, here[1] + 160))
            r.cmd("forceload remove %d %d %d %d" % (there[0] - 160, there[1] - 160, there[0] + 160, there[1] + 160))
            r.cmd("forceload add %d %d %d %d" % (there[0] - 48, there[1] - 48, there[0] + 48, there[1] + 48))
            sprint(r, 12000)
        r.cmd("save-all")
        for name, (x, z) in (("A", a), ("B", b)):
            status = r.cmd("execute positioned %d 64 %d run village status" % (x, z)).replace("\n", " ")
            m = re.search(r"— (\d+) folk.*?, (the \w+ Age)\.", status)
            built = re.search(r"Built: ([^.]*)\.", status)
            say("TWIN day %d village %s: %s folk, %s, built [%s]" % (day, name, m.group(1) if m else "?",
                m.group(2) if m else "?", built.group(1) if built else ""))
    say("village list: " + r.cmd("village list").replace("\n", " | "))
    say("PASS two villages ran %d days side by side" % days)


def epic_day(r, x, z, day, began, last_age, metrics_file="epic-metrics.jsonl"):
    """One game day of the long game: the dusk (every fifth with a raid), the night's beds,
    the morning, then the village in numbers. Returns the age it is in now."""
    # [watch-clears] Each stop at its time of day (sprint_to), and the monsters about the town after the raid's night
    # and at noon the day after: the watch should have the town clear by then.
    if day % 5 == 1:
        # Dusk, with the things that come out at night among them (nothing spawns on
        # a server with nobody on it, so the watch would otherwise never be tested).
        sprint_to(r, 14500, 13500)
        raid(r, x, z)
        sprint_to(r, 18000, 3500)
    elif day % 5 == 2:
        sprint_to(r, 6000, 5000)
        say("MONSTERS at noon after the raid, day %d: %s" % (day, monsters(r, x, z)))
        sprint_to(r, 18000, 12000)
    elif day % 5 == 3:
        # [long6] The raid's leftovers go on the third morning. Summoned to stay (nothing despawns on a server nobody is
        # on), the ones a young town's watch never got to piled up raid on raid: thirteen about the meadow town of
        # eight every morning, its folk indoors from creepers a fifth of each day. A night's monsters are gone by then
        # in a world with a player in it.
        sprint_to(r, 1500, 1000)
        left = re.search(r"count: (\d+)", r.cmd("execute if entity @e[tag=raid]"))
        r.cmd("kill @e[tag=raid]")
        say("MONSTERS the raid's leftovers cleared on day %d: %s" % (day, left.group(1) if left else "0"))
        sprint_to(r, 18000, 16500)
    else:
        sprint_to(r, 18000, 17000)
    night(r, x, z, "the long game, night %d" % day)
    if day % 5 == 1:
        say("MONSTERS the raid's night %d, at midnight: %s" % (day, monsters(r, x, z)))
    sprint_to(r, 1000, 7000)
    if day % 5 == 2 or day % 5 == 1:
        say("MONSTERS morning of day %d: %s" % (day, monsters(r, x, z)))
    status = r.cmd("execute positioned %d 64 %d run village status" % (x, z)).replace("\n", " ")
    listing = r.cmd("village list")
    villages = [l for l in listing.split("\n") if l.strip().startswith("Village at")]
    world = sum(int(m) for m in re.findall(r"— (\d+) folk", listing))
    m = re.search(r"— (\d+) folk.*?, (the \w+ Age)\.", status)
    folk, age = (m.group(1), m.group(2)) if m else ("?", "?")
    # "Built: storage, house ×5, shelter": each kind once, counted (it was a list in brackets once, and read as none at all).
    built = re.search(r"Built: ([^.]*)\.", status)
    names = []
    for b in (built.group(1).split(",") if built else []):
        k = re.match(r"\s*(.+?)(?: ×(\d+))?\s*$", b)
        if k and k.group(1) not in ("nothing", "nothing yet"):
            names += [k.group(1)] * int(k.group(2) or 1)
    renown = re.search(r"Renown (\d+)", status)
    colonies = names.count("colony")
    community = re.search(r"Community: \d+ folk: ([^;]*)", status)
    beds = re.search(r"Beds: (\d+) of (\d+) have one, (\d+) asleep", status)
    say("DAY %d: %s folk, %s, %d buildings, renown %s, %d villages in the world (%d colonies from this one), %d folk in all, %s, %s, %.0f min"
        % (day, folk, age, len(names) - colonies, renown.group(1) if renown else "0",
           len(villages), colonies, world, community.group(1) if community else "no community line",
           ("beds %s/%s" % (beds.group(1), beds.group(2))) if beds else "no beds line",
           (time.time() - began) / 60.0))
    if age != last_age:
        say("AGE on day %d: %s" % (day, age))
        last_age = age
    # The day in numbers, one JSON line a day (epic-metrics.jsonl, and the history across
    # builds the workflow keeps): what a regression looks like is a curve that bends.
    stores = re.search(r"Stores: food (\d+) logs (\d+) stone (\d+) coal (\d+) iron (\d+) diamond (\d+) obsidian (\d+)", status)
    trades = re.search(r"Trades: ([^.]*)\.", status)
    counts = {}
    if trades:
        for n, t in re.findall(r"(\d+) ([a-z]+)", trades.group(1)):
            counts[t] = int(n)
    watch = re.search(r"(\d+) gates (?:open|shut), (\d+) posts", status)
    coins = re.search(r"Treasury: (\d+) coins", status)
    purses = re.search(r"Treasury: \d+ coins, (\d+) in purses", status)
    content = re.search(r"Contentment: (\d+)", status)
    made = re.search(r"homes for (\d+)(?: made up of (\d+))?", status)
    rank = re.search(r"Rank: a (\w+)", status)
    metrics = {
        "day": day, "folk": int(folk) if folk.isdigit() else None, "age": age,
        "buildings": len(names) - colonies, "renown": int(renown.group(1)) if renown else 0,
        "villages": len(villages), "colonies": colonies, "world": world,
        "bedded": int(beds.group(1)) if beds else None, "beds_made": int(made.group(1)) if made else None,
        "beds_planned": int(made.group(2)) if made and made.group(2) else None,
        "trades": counts, "guards": counts.get("guard", 0),
        "gates": int(watch.group(1)) if watch else None, "posts": int(watch.group(2)) if watch else None,
        "coins": int(coins.group(1)) if coins else None, "purses": int(purses.group(1)) if purses else None,
        "contentment": int(content.group(1)) if content else None,
        "minutes": round((time.time() - began) / 60.0, 1),
        "ms_per_tick": LAST_MSPT[0],
        "rank": rank.group(1) if rank else None,
    }
    if stores:
        for i, k in enumerate(["food", "logs", "stone", "coal", "iron", "diamond", "obsidian"]):
            metrics[k] = int(stores.group(i + 1))
    # The newer systems: the scouts' atlas, the elders' dealings, who is at the town's works.
    atlas = re.search(r"Scouts: atlas (\d+), explored (\d+)%", status)
    if atlas:
        metrics["atlas"], metrics["explored"] = int(atlas.group(1)), int(atlas.group(2))
    diplo = re.search(r"Diplomacy: ([^.]*)\.", status)
    if diplo:
        temper = re.search(r"temper (\w+)", diplo.group(1))
        metrics["temper"] = temper.group(1) if temper else None
        metrics["pacts"] = diplo.group(1).count(" pact")
        metrics["allies"] = diplo.group(1).count(" allied")
    works = re.search(r"Town works: ([^.]*)\.", status)
    if works:
        metrics["town_hands"] = 0 if works.group(1).startswith("nobody") else works.group(1).count(",") + 1
    wealth = re.search(r"Wealth: \{([^}]*)\}", status)
    if wealth:
        metrics["wealth"] = {k.strip(): int(v) for k, v in re.findall(r"(\w+)=(\d+)", wealth.group(1))}
    economy = re.search(r"Economy: (\d+) coins' worth made yesterday[^;]*(?:; (\d+) a day this week)?", status)
    if economy:
        metrics["output"] = int(economy.group(1))
        if economy.group(2):
            metrics["output_week"] = int(economy.group(2))
    worth = re.search(r"; worth (\d+)", status)
    if worth:
        metrics["worth"] = int(worth.group(1))
    land = re.search(r"Land: ([^.—]*)", status)
    if land:
        metrics["land"] = land.group(1).strip()
    best = re.search(r"Best paid: ([^(]*)", status)
    if best:
        metrics["best_paid"] = best.group(1).strip()
    try:
        metrics["roles"] = tally(r, x, z)
    except Exception as e:  # noqa: BLE001
        say("tally failed: %s" % e)
    # [long6] How many of the folk are loaded (a town asleep or let go has none), and whether it sleeps.
    loaded = re.search(r"folk \((\d+) loaded", status)
    if loaded:
        metrics["loaded"] = int(loaded.group(1))
    metrics["asleep"] = "asleep, nobody near" in status
    LAST_METRICS[0] = metrics
    say("METRICS " + json.dumps(metrics, separators=(",", ":")))
    try:
        with open(metrics_file, "a") as out:
            out.write(json.dumps(metrics, separators=(",", ":")) + "\n")
    except OSError:
        pass
    say("STATUS " + status)
    if day % 10 == 0 or day == 1:
        # The town's books' own reading of what is driving its growth and what is holding it back.
        try:
            books = r.cmd("execute positioned %d 64 %d run village stats" % (x, z))
            say("BOOKS day %d: %s" % (day, books.replace("\n", " | ")))
        except Exception as e:  # noqa: BLE001
            say("books failed: %s" % e)
    if day % 5 == 0 or day == 1:
        # The economy's own word: food in by where it came from, the fields, the deaths by name, trade and cause.
        try:
            econ = r.cmd("execute positioned %d 64 %d run village larder" % (x, z))
            say("ECONOMY day %d: %s" % (day, econ.replace("\n", " | ")))
        except Exception as e:  # noqa: BLE001
            say("economy failed: %s" % e)
        # The town's mine: where it is, the faces worked out, who works which face and how deep.
        try:
            mine = r.cmd("execute positioned %d 64 %d run village mine" % (x, z))
            say("MINE day %d: %s" % (day, mine.replace("\n", " | ")))
        except Exception as e:  # noqa: BLE001
            say("mine failed: %s" % e)
        report(r, x, z, "the long game, day %d" % day, compact=True)
        for line in villages:
            say("  " + line)
    return last_age


LAST_METRICS = [None]


class FrozenWatch:
    """[long6] The four-hundred-day run on 0.315.0 read the same numbers every day from day one to four hundred (the
    town asleep with no rates of its own, nothing loaded) and passed. A frozen town now fails the run, loudly:
    the same day's numbers for SAME_DAYS days running, nothing new for STALL_DAYS days, or not one folk loaded on
    LOADED_DAYS days running while its heart is force-loaded.

    [growth22] "Nothing new" is counted region-wide, not by the town's own head and buildings alone: the run on 0.319.0
    failed on day 183 with 'no new building and no new folk for 25 days' while the town sent its folk off to colonies
    (its own 107 down to 86, the world's folk 298 up to 420, two new towns, renown 99 up to 126). Progress is any of a
    new best in the town's buildings, its folk, the world's folk, the towns in the world, its colonies, its renown, its
    homes made up (a storey raised, a house refitted), its upgrades (the status line's count, when it has one), or a
    new age. A town where none of these moves (the 0.315.0 case: nothing changes at all) still fails."""
    SAME_DAYS = 5
    STALL_DAYS = int(os.environ.get("HUNDRED_STALL_DAYS", "25"))
    LOADED_DAYS = 2
    # The numbers whose new best is progress (a missing or non-number reading is skipped).
    GROWTH = ("buildings", "folk", "world", "villages", "colonies", "renown", "beds_made", "upgrades")

    def __init__(self, first, held=True):
        self.held = held
        self.same, self.unloaded, self.last_sig = 0, 0, None
        self.best = {}
        self.best_day, self.last_age, self.why = first, None, "the start"

    @staticmethod
    def num(m, k):
        v = m.get(k)
        if isinstance(v, bool):
            return None
        if isinstance(v, (int, float)):
            return v
        return int(v) if str(v).isdigit() else None

    def day(self, day, m):
        """The day's metrics in: None if all is well, else why the town is frozen."""
        if not m:
            return None
        folk = self.num(m, "folk") or 0
        sig = (m.get("buildings"), m.get("folk"), m.get("age"), m.get("food"), m.get("logs"), m.get("stone"),
               m.get("coins"), m.get("output"))
        self.same = self.same + 1 if sig == self.last_sig else 0
        self.last_sig = sig
        moved = []
        for k in self.GROWTH:
            v = self.num(m, k)
            if v is None:
                continue
            if k not in self.best:
                self.best[k] = v
            elif v > self.best[k]:
                moved.append("%s %s" % (k, v))
                self.best[k] = v
        age = m.get("age")
        if age and age != "?" and age != self.last_age:
            if self.last_age is not None:
                moved.append(str(age))
            self.last_age = age
        if moved:
            self.best_day, self.why = day, ", ".join(moved)
        self.unloaded = self.unloaded + 1 if self.held and m.get("loaded") == 0 and folk > 0 else 0
        if self.same >= self.SAME_DAYS:
            return "the same numbers %d days running (%s)" % (self.same + 1, sig)
        if self.unloaded >= self.LOADED_DAYS:
            return "0 of %d folk loaded %d days running, its heart force-loaded" % (folk, self.unloaded)
        if day - self.best_day >= self.STALL_DAYS:
            return ("nothing new for %d days: no new building, folk, town, colony, renown, home or age anywhere in its "
                    "region (best %s buildings, %s folk, %s in the world, renown %s; last moved on day %d: %s)" % (
                        day - self.best_day, self.best.get("buildings"), self.best.get("folk"), self.best.get("world"),
                        self.best.get("renown"), self.best_day, self.why))
        return None


def frozen_replay(path, first=1):
    """[growth22] A run's hundred-metrics.jsonl played through the FrozenWatch: the first day it calls the town frozen,
    or None. (python3 soak.py frozen-replay hundred-metrics.jsonl)"""
    watch = FrozenWatch(first, True)
    with open(path) as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            m = json.loads(line)
            why = watch.day(int(m["day"]), m)
            if why:
                return int(m["day"]), why
    return None


def mine_state(text):
    """[0.380.0] The town's shaft, off its mine's report: (steps cut, levels open, levels planned), or None with no works."""
    m = re.search(r"sunk \d+ blocks to Y-?\d+ \((\d+) steps\); (\d+) of (\d+) levels open", text)
    return tuple(int(g) for g in m.groups()) if m else None


class StuckWatch:
    """[0.380.0] The sixty-day run on 0.379.0 passed with its town's shaft at seven steps from the first day to the
    fifty-first, no stone, no iron, and not a building more from day twenty-eight on: its folk still came, so nothing here
    called it frozen. A shaft with no level open that has not gone down in MINE_DAYS days, or no new building in BUILD_DAYS,
    fails the run by name."""
    MINE_DAYS, BUILD_DAYS = 5, 12

    def __init__(self):
        self.steps, self.steps_day, self.built, self.built_day, self.failed = None, 1, -1, 1, []

    def day(self, day, mine, metrics):
        out = []
        if mine:
            if mine[0] != self.steps or mine[1] > 0:
                self.steps, self.steps_day = mine[0], day
            elif day - self.steps_day == self.MINE_DAYS:
                out.append("the mine's shaft has stood at %d steps since day %d, no level open" % (mine[0], self.steps_day))
        b = FrozenWatch.num(metrics or {}, "buildings")
        if b is not None:
            if b > self.built:
                self.built, self.built_day = b, day
            elif day - self.built_day == self.BUILD_DAYS:
                out.append("no new building since day %d (%d standing)" % (self.built_day, b))
        self.failed += out
        return out


# [long6] HUNDRED_HOLD=0: the heart is not force-loaded, and the town has to keep itself going with nobody near (its
# own chunk keeping while it is young, then asleep with a day of its own in full every few days).
HOLD = os.environ.get("HUNDRED_HOLD", "1") != "0"


def heart_of(r, x, z):
    """[long6] Where the town's heart really is (a founding party may camp off the spot it was set down on)."""
    m = re.search(r"Village at (-?\d+), (-?\d+)", r.cmd("execute positioned %d 64 %d run village status" % (x, z)))
    return (int(m.group(1)), int(m.group(2))) if m else (x, z)


def epic(r, days, minutes, biome="plains"):
    """The long game. One village, founded the way a spawner founds one, left alone
    for as many game days as the machine will run in the time it has: does it keep
    evolving — ages, buildings, people, great works, colonies of its own — or does it
    stall somewhere along the way? One DAY line a game day says where it has got to."""
    setup(r)
    spot = where(r, "biome minecraft:" + biome) or where(r, "biome minecraft:forest")
    if spot is None:
        say("SKIP no %s within reach of this seed" % biome)
        return
    x, z = spot
    say("the long game: a village of 8 at %d, %d (%s), up to %d days or %d minutes" % (x, z, biome, days, minutes))
    say("spawn: " + r.cmd("village spawnat %d %d 8" % (x, z)))
    began = time.time()
    last_age = None
    watch = StuckWatch()
    for day in range(1, days + 1):
        last_age = epic_day(r, x, z, day, began, last_age)
        try:
            mine = mine_state(r.cmd("execute positioned %d 64 %d run village mine" % (x, z)))
        except Exception:  # noqa: BLE001
            mine = None
        for why in watch.day(day, mine, LAST_METRICS[0]):
            say("FAIL STUCK on day %d: %s" % (day, why))
        if time.time() - began > minutes * 60:
            say("STOP the time this run had is spent, after %d game days" % day)
            break
    say("village list at the end: " + r.cmd("village list").replace("\n", " | "))
    say("PASS the long game ran" if not watch.failed else "FAIL the long game ran, and the town stood still: " + "; ".join(watch.failed))


def hundred(r, first, last, minutes, biome="plains"):
    """A hundred days, in legs. A runner has six hours, and a growing town runs slower by
    the day, so the hundred days are run a leg at a time: each leg plays as many days as fit
    in the time it has, the server saves the world, and the next leg loads it and goes on
    from the day after. Where the village is and the day reached are kept beside the world."""
    spotfile, reached = "hundred-spot.txt", "hundred-reached.txt"
    if first <= 1:
        setup(r)
        spot = where(r, "biome minecraft:" + biome) or where(r, "biome minecraft:forest")
        if spot is None:
            say("SKIP no %s within reach of this seed" % biome)
            return
        x, z = spot
        say("the hundred days: a village of 8 at %d, %d (%s)" % (x, z, biome))
        say("spawn: " + r.cmd("village spawnat %d %d 8" % (x, z)))
        # [long6] Its heart held, as the other scenarios hold theirs: nobody plays on this server, and a town with
        # nobody near sleeps (TownLod), but one whose heart is force-loaded runs in full (TownWake). The raids and the
        # readings from the heart itself, which may be off the spot it was set down on.
        hx, hz = heart_of(r, x, z)
        if (hx, hz) != (x, z):
            say("the heart is at %d, %d, %d blocks from the spot" % (hx, hz, int(((hx - x) ** 2 + (hz - z) ** 2) ** 0.5)))
        x, z = hx, hz
        if HOLD:
            say("forceload %d,%d: %s" % (x, z, r.cmd("forceload add %d %d %d %d" % (x - 48, z - 48, x + 48, z + 48))))
        else:
            say("nobody near and nothing held: the town keeps itself (HUNDRED_HOLD=0)")
        with open(spotfile, "w") as fh:
            fh.write("%d %d" % (x, z))
    else:
        for c in ("gamerule doDaylightCycle true", "gamerule doWeatherCycle false", "gamerule randomTickSpeed 15",
                  "gamerule doMobSpawning true", "difficulty normal"):
            r.cmd(c)
        with open(spotfile) as fh:
            x, z = (int(v) for v in fh.read().split())
        say("the hundred days, on from day %d: the village at %d, %d (game time %s)" % (first, x, z, r.cmd("time query gametime").strip()))
        if HOLD:
            say("forceload %d,%d: %s" % (x, z, r.cmd("forceload add %d %d %d %d" % (x - 48, z - 48, x + 48, z + 48))))
    began = time.time()
    last_age, done = None, first - 1
    watch = FrozenWatch(first, HOLD)
    for day in range(first, last + 1):
        last_age = epic_day(r, x, z, day, began, last_age, "hundred-metrics.jsonl")
        done = day
        with open(reached, "w") as fh:
            fh.write(str(done))
        frozen = watch.day(day, LAST_METRICS[0])
        if frozen:
            # [long6] Loudly: the leg fails, and the legs after it find the run over (hundred-frozen.txt).
            say("FAIL FROZEN on day %d: %s" % (day, frozen))
            with open("hundred-frozen.txt", "w") as fh:
                fh.write("day %d: %s" % (day, frozen))
            say("village list: " + r.cmd("village list").replace("\n", " | "))
            if not os.environ.get("SOAK_KEEP"):
                try:
                    r.cmd("stop")
                except Exception:  # noqa: BLE001
                    pass
            raise SystemExit(4)
        if time.time() - began > minutes * 60:
            say("LEG the time this leg had is spent at day %d" % day)
            break
    say("village list: " + r.cmd("village list").replace("\n", " | "))
    say("relations: " + r.cmd("village relations").replace("\n", " | "))
    if done >= last:
        say("PASS the hundred days ran: day %d reached" % done)


def takeover(r):
    setup(r)
    spot = where(r, "structure minecraft:village_plains") or where(r, "structure minecraft:village_taiga")
    if spot is None:
        say("SKIP no vanilla village within reach of this seed")
        return
    x, z = spot
    say("vanilla village near %d, %d" % (x, z))
    # Generating a village's chunks is what fires the join event for its
    # villagers from inside the chunk's own loading — the case that could freeze.
    say("forceload: " + r.cmd("forceload add %d %d %d %d" % (x - 96, z - 96, x + 96, z + 96)))
    sprint(r, 400)
    left = r.cmd("execute if entity @e[type=minecraft:villager]")
    say("villagers left after 400 ticks: " + left)
    report(r, x, z, "takeover")
    sprint(r, 4000)
    left = r.cmd("execute if entity @e[type=minecraft:villager]")
    say("villagers left after 4400 ticks: " + left)
    report(r, x, z, "takeover +4000")
    say("PASS the server generated a vanilla village and kept running")


def natural(r):
    """Nobody founds anything: the world is left to its own config, which lets
    villages appear as ground is generated — what a player who explores will
    meet. The world says where it will look (/village anchors); the ground
    round the first few of those spots is loaded a chunk at a time, the way
    walking up to them would, and whatever the game founds is reported."""
    setup(r)
    sites = r.cmd("village anchors")
    say("the world's village sites: " + sites.replace("\n", " | "))
    spots = [(int(a), int(b)) for a, b in re.findall(r"site at (-?\d+), (-?\d+)", sites)][:4]
    if not spots:
        say("SKIP this seed has no village sites within reach")
        return
    for x, z in spots:
        say("forceload %d,%d: %s" % (x, z, r.cmd("forceload add %d %d %d %d" % (x - 48, z - 48, x + 48, z + 48))))
        sprint(r, 300)
    listing = ""
    for upto in (600, 3000, 12000, 24000):
        sprint(r, upto)
        say("== natural villages after %d more ticks (tick %d)" % (upto, gametime(r)))
        listing = r.cmd("village list")
        for line in listing.split("\n"):
            say("  " + line)
    # One of them, close up.
    m = re.search(r"Village at (-?\d+), (-?\d+)", listing)
    if m:
        x, z = int(m.group(1)), int(m.group(2))
        report(r, x, z, "the first natural village")
        say("PASS the world founded a village of its own and it kept running")
    else:
        say("FAIL no village was founded at any of the world's own sites")
    # [emerald] And the two peoples kept apart while it did: the game's own villagers stay villagers.
    villagers_stay(r)


def count_near(r, kind, x, z, reach):
    """How many of this kind of creature stand within so many blocks of here (by /execute if entity)."""
    out = r.cmd("execute if entity @e[type=%s,x=%d,y=64,z=%d,distance=..%d]" % (kind, x, z, reach))
    m = re.search(r"count:?\s*(\d+)", out)
    return int(m.group(1)) if m else 0


def villagers_stay(r):
    """[emerald] Folk and villagers, two peoples: with the takeover off (as it is unless a world turns it on), a vanilla
    village's chunks are generated (which delivers its villagers to the world, as walking up to it would) and its people
    are counted then and four thousand ticks on. They are all still villagers, none of them folk, and no town has been
    founded on their ground. Asserted: a FAIL line if any villager became folk or a town stands on the village."""
    spot = where(r, "structure minecraft:village_plains") or where(r, "structure #minecraft:village")
    if spot is None:
        say("SKIP no vanilla village within reach of this seed (villagers stay villagers)")
        return
    x, z = spot
    say("a vanilla village near %d, %d: its villagers should stay villagers" % (x, z))
    say("forceload: " + r.cmd("forceload add %d %d %d %d" % (x - 64, z - 64, x + 64, z + 64)))
    sprint(r, 400)
    first = count_near(r, "minecraft:villager", x, z, 96)
    folk_first = count_near(r, "mc_assistant:village_folk", x, z, 64)
    say("villagers at the village after 400 ticks: %d (folk among them: %d)" % (first, folk_first))
    sprint(r, 4000)
    later = count_near(r, "minecraft:villager", x, z, 96)
    folk_later = count_near(r, "mc_assistant:village_folk", x, z, 64)
    say("villagers at the village after 4400 ticks: %d (folk among them: %d)" % (later, folk_later))
    near_towns = []
    for line in r.cmd("village list").split("\n"):
        m = re.search(r"Village at (-?\d+), (-?\d+)", line)
        if m and (int(m.group(1)) - x) ** 2 + (int(m.group(2)) - z) ** 2 < 128 * 128:
            near_towns.append(line.strip())
    say("towns within 128 blocks of the village: %d %s" % (len(near_towns), "; ".join(near_towns)))
    if first > 0 and later > 0 and folk_first == 0 and folk_later == 0 and not near_towns:
        say("PASS the villagers stayed villagers (%d, then %d), and no town was founded on their village" % (first, later))
    elif first == 0:
        say("SKIP the village's villagers never came into the world to be counted")
    else:
        say("FAIL the two peoples mixed: villagers %d then %d, folk at the village %d then %d, towns on it %d"
            % (first, later, folk_first, folk_later, len(near_towns)))
    r.cmd("forceload remove %d %d %d %d" % (x - 64, z - 64, x + 64, z + 64))


def restart1(r):
    """The first half of "did it survive a restart": found a village, let a day
    pass, save the world and let the server be stopped."""
    setup(r)
    spot = where(r, "biome minecraft:plains")
    if spot is None:
        say("SKIP no plains within reach of this seed")
        return
    x, z = spot
    say("village goes at %d, %d" % (x, z))
    say("spawn: " + r.cmd("village spawnat %d %d 12" % (x, z)))
    done = 0
    for upto in (300, 4500, 24000):
        sprint(r, upto - done)
        done = upto
        report(r, x, z, "before the restart, tick %d" % done)
    say("village list before: " + r.cmd("village list").replace("\n", " | "))
    say("saved: " + r.cmd("save-all flush"))
    say("STOPPING: the world is on disk")


def restart2(r):
    """The second half: the same world, a new server. Did the village come back
    — the same people, the same age, the same buildings — and does it carry on?"""
    for c in ("gamerule doDaylightCycle true", "gamerule doWeatherCycle false",
              "gamerule randomTickSpeed 15", "weather clear 1000000"):
        r.cmd(c)
    say("village list straight after the restart: " + r.cmd("village list").replace("\n", " | "))
    sprint(r, 300)
    listing = r.cmd("village list")
    say("village list 300 ticks on: " + listing.replace("\n", " | "))
    m = re.search(r"Village at (-?\d+), (-?\d+)", listing)
    if not m:
        say("FAIL the village did not come back")
        return
    x, z = int(m.group(1)), int(m.group(2))
    report(r, x, z, "after the restart")
    done = 0
    for upto in (4500, 24000):
        sprint(r, upto - done)
        done = upto
        report(r, x, z, "a day after the restart" if upto == 24000 else "after the restart +%d" % upto)
    say("village list at the end: " + r.cmd("village list").replace("\n", " | "))
    say("PASS the village came back from a restart and carried on")


def main():
    scenario = sys.argv[1] if len(sys.argv) > 1 else "plains"
    if scenario == "frozen-replay":
        # [growth22] No server: a metrics file through the FrozenWatch.
        got = frozen_replay(sys.argv[2])
        print("FROZEN on day %d: %s" % got if got else "not frozen")
        sys.exit(4 if got else 0)
    r = Rcon()
    say("connected; scenario %s" % scenario)
    try:
        if scenario == "takeover":
            takeover(r)
        elif scenario == "restart1":
            restart1(r)
        elif scenario == "restart2":
            restart2(r)
        elif scenario == "natural":
            natural(r)
        elif scenario == "crowd":
            # A hundred settlers, the cap: is the server still a server?
            village(r, "plains", count=100, compact=True)
        elif scenario == "pair":
            # What a survival player actually starts with: one or two spawner items, not
            # twelve folk. Can two settlers found a village that grows?
            village(r, "forest", count=2, days=5, label="pair forest", raided=False)
        elif scenario == "twin":
            twin(r)
        elif scenario == "modpack":
            # The mod among others (the workflow puts JEI and Jade in the mods folder).
            village(r, "plains", days=2, label="plains with JEI and Jade")
        elif scenario == "hundred":
            first = int(sys.argv[2]) if len(sys.argv) > 2 else 1
            last = int(sys.argv[3]) if len(sys.argv) > 3 else 100
            minutes = int(sys.argv[4]) if len(sys.argv) > 4 else 300
            hundred(r, first, last, minutes, sys.argv[5] if len(sys.argv) > 5 else "plains")   # [long6] a biome
        elif scenario == "epic":
            days = int(sys.argv[2]) if len(sys.argv) > 2 else 60
            minutes = int(sys.argv[3]) if len(sys.argv) > 3 else 300
            epic(r, days, minutes)
        elif scenario == "long":
            # Ten game days in a forest: does the village grow up — ages, houses,
            # births — or only get through three days?
            village(r, "forest", count=12, days=10, label="long forest")
        else:
            village(r, scenario)
    except (EOFError, OSError) as e:
        say("DIED: the server went away (%s)" % e)
        raise SystemExit(3)
    # Left running when the town is to be photographed next (SOAK_KEEP; photo.py stops it).
    if os.environ.get("SOAK_KEEP"):
        say("server left running for the pictures")
        return
    try:
        r.cmd("stop")
    except Exception:
        pass


if __name__ == "__main__":
    main()
