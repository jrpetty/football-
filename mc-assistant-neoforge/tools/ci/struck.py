#!/usr/bin/env python3
"""What the mod's own guard caught in a server's log: a tick, a round or a job that failed and was carried on past.

    python3 tools/ci/struck.py <log> [<log> ...]

[0.430.0] A failure the guard catches does not stop the game, so nothing here ever went red for one: a curved town's small works
failed every tick after a restart and two releases went out with it. One line per kind of failure, as the other checks write theirs
("[REAL] FAIL ..."), or one PASS. A pretend player's connection that can't be sent the mod's messages is the tests' doing, not a fault.
"""
import gzip
import os
import re
import sys

LINE = re.compile(r"\[MCA-GUARD\] (.+?) failed \(#(\d+)\)(?: \[.*?\])?: (.*?)(?: \S+ carrying on)?$")
OF_THE_TESTS = "may not be sent to the client"


def main():
    worst, said = {}, {}
    for path in sys.argv[1:]:
        if not os.path.exists(path):
            continue
        opener = gzip.open if path.endswith(".gz") else open
        with opener(path, "rt", encoding="utf-8", errors="replace") as log:
            for line in log:
                m = LINE.search(line.rstrip())
                if not m or OF_THE_TESTS in line:
                    continue
                what, n, why = m.group(1), int(m.group(2)), m.group(3)[:200]
                worst[what] = max(worst.get(what, 0), n)
                said.setdefault(what, [])
                if why not in said[what]:
                    said[what].append(why)
    if not worst:
        print("[REAL] PASS nothing failed and was carried on past")
    for what, n in sorted(worst.items(), key=lambda e: -e[1]):
        print("[REAL] FAIL %s failed at least %d times and was carried on past: %s" % (what, n, " | ".join(said[what][:3])))


if __name__ == "__main__":
    main()
