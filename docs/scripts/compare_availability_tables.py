#!/usr/bin/env python3
"""Compare the two lending-window rule tables, the web one and the Flutter one, row by row.

`frontend-nextjs/app/lib/availability.ts` and `frontend_flutter/lib/model/availability_rules.dart` are one rule
set written twice, because the backend answers a window set it dislikes with HTTP 200 and reads it back as `[]`
(= bookable any date), so a set that only one client refuses silently un-restricts an owner's item. Their test
files carry the same table; this checks the claim mechanically rather than by eye. Provenance is part of the
comparison on purpose: a row that silently stops citing a measured runbook row is a row that became a guess.

Usage: python3 docs/scripts/compare_availability_tables.py
"""
import os
import re
import sys

# docs/scripts/ -> backend-quarkus/ -> the sibling-repos root, where all three clients live next to each other.
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
WEB = os.path.join(ROOT, "frontend-nextjs", "app", "lib", "availability.test.ts")
MOBILE = os.path.join(ROOT, "frontend_flutter", "test", "model", "availability_rules_test.dart")


def chunks(text, opener, closer):
    """The table literal's own entries, split on an entry opener at the table's indentation."""
    start, end = text.index(opener), text.index(closer)
    body = text[start:end]
    # An entry starts with the opening brace/paren on its own line at four spaces of indentation.
    parts = re.split(r"\n    [\{\(]\n", body)
    return [p for p in parts[1:] if "label:" in p]


def web_rows():
    text = open(WEB, encoding="utf-8").read()
    out = []
    for block in chunks(text, "const table: TableRow[] = [", "it.each(table)"):
        label = re.search(r"label: '(.*?)'", block).group(1)
        source = re.search(r"source: '(.*?)'", block).group(1)
        verdict = re.search(r"verdict: (null|\{[^}]*\})", block).group(1)
        if verdict == "null":
            verdict = "accepts"
        else:
            code = re.search(r"code: '(\w+)'", verdict).group(1)
            index = re.search(r"index: (\d+)", verdict).group(1)
            other = re.search(r"other: (\d+)", verdict)
            verdict = f"{code}@{index}" + (f"/{other.group(1)}" if other else "")
        out.append((label, verdict, source))
    return out


def mobile_rows():
    text = open(MOBILE, encoding="utf-8").read()
    out = []
    for block in chunks(text, "final cases = <(", "// One test per row"):
        label = re.search(r"label: '(.*?)'", block).group(1)
        source = re.search(r"source: '(.*?)'", block).group(1)
        if re.search(r"rejection:\s*null", block):
            verdict = "accepts"
        else:
            flat = re.sub(r"\s+", " ", block)
            code = re.search(r"AvailabilityRejectionCode\.(\w+)", flat).group(1)
            index = re.search(r"AvailabilityRejectionCode\.\w+\s*,\s*(\d+)", flat).group(1)
            other = re.search(r"other:\s*(\d+)", flat)
            verdict = f"{code}@{index}" + (f"/{other.group(1)}" if other else "")
        out.append((label, verdict, source))
    return out


def main():
    web, mobile = web_rows(), mobile_rows()
    print(f"web rows: {len(web)}   mobile rows: {len(mobile)}")
    measured = sum(1 for r in web if r[2].startswith("measured"))
    derived = sum(1 for r in web if r[2].startswith("derived"))
    guards = sum(1 for r in web if r[2].startswith("guard"))
    print(f"provenance: {measured} measured, {derived} derived, {guards} client guards")
    problems = 0
    for i, (w, m) in enumerate(zip(web, mobile), start=1):
        if w != m:
            problems += 1
            print(f"  row {i} differs:\n    web    {w}\n    mobile {m}")
    for extra in web[len(mobile):]:
        problems += 1
        print(f"  web-only row: {extra}")
    for extra in mobile[len(web):]:
        problems += 1
        print(f"  mobile-only row: {extra}")
    if problems:
        print(f"DIFFERENT ({problems})")
        return 1
    print("IDENTICAL")
    return 0


if __name__ == "__main__":
    sys.exit(main())
