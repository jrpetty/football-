#!/usr/bin/env python3
"""A CI shard's verdict, off its game tests' log: what failed, and whether they all ran. Exit 1 if either is wanting.

    python3 tools/ci/verdict.py <gametest.log>

[0.380.0] The step that runs the tests never fails (what it found must be published either way), so the job was green
whatever they said: thirty-one tests failed behind ten green ticks. This runs after the publishing. The job may still
fail without holding up the jar (continue-on-error).
"""
import gzip
import os
import re
import sys

BATCH = re.compile(r"Running test batch '([^']+)'")
FAILED = re.compile(r"LogTestReporter/?\]: (?:\(optional\) )?(\S+) failed at [-0-9, ]+[!.]? ?(.*)")


def main():
    path = sys.argv[1]
    opener = gzip.open if path.endswith(".gz") else open
    ran, required, optional, over, last = 0, [], [], None, ""
    with opener(path, "rt", encoding="utf-8", errors="replace") as log:
        for line in log:
            m = BATCH.search(line)
            if m:
                ran, last = ran + 1, m.group(1)
            m = FAILED.search(line)
            if m:
                (optional if "(optional)" in line else required).append((m.group(1), m.group(2).strip()[:300]))
            m = re.search(r"\]: (All \d+ required tests passed|\d+ required tests failed)", line)
            if m:
                over = m.group(1)
    out = ["## Game tests: " + ("%d required failed" % len(required) if required else "all required passed" if over else "none failed")
           + ("" if over else ", but they never finished (the last begun: %s)" % (last or "none"))]
    for title, rows in (("Required", required), ("Optional", optional)):
        if rows:
            out += ["", "**%s, failed:**" % title] + ["- `%s`: %s" % r for r in rows]
    out += ["", "%d batches run." % ran]
    text = "\n".join(out)
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(text + "\n")
    sys.exit(0 if over and not required else 1)


if __name__ == "__main__":
    main()
