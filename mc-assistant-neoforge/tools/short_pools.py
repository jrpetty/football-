#!/usr/bin/env python3
"""List line pools with fewer than N options in the crime/police/justice/court/jail/watch area.

A pool is a pick(...) call (FolkTalk.pick, Lines.pick, ReportLines.pick, Recall.pick, a bare pick) given its options
inline, or a named String[] that a pick is handed (or that lives in ReportLines/Lines). pick(r, SOME_ARRAY) is not a
pool itself: the array is counted where it is declared. Arrays never picked from (indexed words, tuples) are data, not lines.
Usage: python3 tools/short_pools.py src/main/java/com/jrpetty/mcassistant [min=6]
Kept in step with CrimeLinesTest.sixWaysEverywhere, which fails the build on any short one.
"""
import os
import re
import sys

ENTITY = """Accusations Arrests Assize Bailiff Bench Bodies BodyEntity Breadcrumbs Casework Court Crime CrimeBoard CrimeStage
Detective Docket FolkCrimes Incidents Inquiry Jail Jury Justice JusticeStage LawBook Laws Misdeeds Mischief Mystery NightWatch
Outlaws Panic Patrols PlayerCases PlayerLaw PlayerSuspects PlayerTrail Police PoliceStage Prisoners Questioning Reporting
Restraint Roster Scene SearchParties Trial Watch WatchClears WatchDogs WatchHouse WatchKit WatchRanks Witness""".split()


def files(root):
    d = os.path.join(root, "detective")
    for n in sorted(os.listdir(d)):
        if n.endswith(".java"):
            yield os.path.join(d, n)
    for n in ENTITY:
        p = os.path.join(root, "entity", n + ".java")
        if os.path.exists(p):
            yield p


def blank_comments(src):
    """Comments replaced by spaces (newlines kept), strings left alone."""
    out, i, n = [], 0, len(src)
    while i < n:
        c = src[i]
        if c == '"':
            j = i + 1
            if src.startswith('"""', i):
                j = src.index('"""', i + 3) + 3
                out.append(src[i:j]); i = j; continue
            while src[j] != '"':
                j += 2 if src[j] == '\\' else 1
            out.append(src[i:j + 1]); i = j + 1; continue
        if c == "'":
            j = i + 1
            while src[j] != "'":
                j += 2 if src[j] == '\\' else 1
            out.append(src[i:j + 1]); i = j + 1; continue
        if src.startswith("//", i):
            j = src.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i)); i = j; continue
        if src.startswith("/*", i):
            j = src.index("*/", i) + 2
            out.append("".join(ch if ch == "\n" else " " for ch in src[i:j])); i = j; continue
        out.append(c); i += 1
    return "".join(out)


def split_args(src, start, close):
    """Top-level comma-separated parts from src[start] up to the matching close bracket."""
    depth, i, parts, cur = 0, start, [], start
    opens, closes = "([{", ")]}"
    while True:
        c = src[i]
        if c == '"':
            j = i + 1
            while src[j] != '"':
                j += 2 if src[j] == '\\' else 1
            i = j + 1; continue
        if c == "'":
            j = i + 1
            while src[j] != "'":
                j += 2 if src[j] == '\\' else 1
            i = j + 1; continue
        if c in opens:
            depth += 1
        elif c in closes:
            if depth == 0:
                parts.append(src[cur:i])
                return [p.strip() for p in parts if p.strip()], i
            depth -= 1
        elif c == "," and depth == 0:
            parts.append(src[cur:i]); cur = i + 1
        i += 1


PICK = re.compile(r"(?<![\w.])(?:(?:FolkTalk|Lines|ReportLines|Recall)\.)?pick\s*\(")
ARR = re.compile(r"(?:String\s*\[\]\s*(\w+)\s*=\s*(?:new\s+String\s*\[\]\s*)?|new\s+String\s*\[\]\s*)\{")
DECL = re.compile(r"(?:static|private|public)[\w\s.<>\[\]]*String\s+$")


def first_line(text):
    m = re.search(r'"((?:[^"\\]|\\.)*)"', text)
    return m.group(1)[:70] if m else text[:70]


POOL_FILES = ("detective/ReportLines.java", "detective/Lines.java")


def scan(root, low):
    out, arrays, picked = [], [], set()
    for path in files(root):
        src = blank_comments(open(path, encoding="utf-8").read())
        rel = os.path.relpath(path, root)
        for m in PICK.finditer(src):
            if DECL.search(src[max(0, m.start() - 80):m.start()]):
                continue
            args, _ = split_args(src, m.end(), ")")
            opts = args[1:]
            picked.update(o.split(".")[-1] for o in opts if re.fullmatch(r"[\w.]+", o))
            if not any('"' in o for o in opts):
                continue                                    # pick(r, ARRAY): the array is the pool (or not a line pick)
            line = src.count("\n", 0, m.start()) + 1
            out.append((rel, line, "pick", len(opts), first_line(opts[0] if opts else "")))
        for m in ARR.finditer(src):
            if not m.group(1):
                continue                                    # new String[]{...}: a tuple, not a pool
            args, _ = split_args(src, m.end(), "}")
            if not any(a.startswith('"') for a in args):
                continue
            line = src.count("\n", 0, m.start()) + 1
            arrays.append((rel, line, m.group(1), len(args), first_line(args[0] if args else "")))
    # A named array is a pool if a pick is handed it, or it lives in a file of pools; else it is data (indexed words).
    for a in arrays:
        if a[0].replace(os.sep, "/") in POOL_FILES or a[2] in picked:
            out.append(a)
    return out


def main():
    root = sys.argv[1]
    low = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 6
    verbose = "-v" in sys.argv
    pools = scan(root, low)
    short = [p for p in pools if p[3] < low]
    for rel, line, what, n, first in sorted(short):
        print(f"{rel}:{line}  {what}  {n}  \"{first}\"")
    if verbose:
        print()
    print(f"pools: {len(pools)}  short (<{low}): {len(short)}")


if __name__ == "__main__":
    main()
