#!/usr/bin/env python3
"""Draws some cubes of the apexes a hair bigger, so that no two faces lie in one place and flicker through each other.

    python3 tools/art/redesign/unflush.py [gradle]

Run it after drawing an apex anew (apex_*.py). The gradle task apexFlush poses every apex, finds the faces that share a
place and says how much bigger to make which cube; this writes that into the geo.json files as "inflate", in pixels.
CoreTests fails for an apex that needs it.
"""
import glob
import json
import os
import subprocess
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..")
PARTS = os.path.join(ROOT, "src/main/resources/assets/primordia/parts")


def cubes(data):
    return [c for b in data["minecraft:geometry"][0]["bones"] for c in b.get("cubes", [])]


def write(path, bigger):
    with open(path) as f:
        text = f.read()
    data = json.loads(text)
    for i, c in enumerate(cubes(data)):
        c.pop("inflate", None)
        if i in bigger:
            c["inflate"] = bigger[i]
    new = json.dumps(data, indent=1 if "\n" in text.strip() else None)
    if new != text.rstrip("\n"):
        with open(path, "w") as f:
            f.write(new)


def main():
    files = {os.path.basename(os.path.dirname(p)): p for p in glob.glob(os.path.join(PARTS, "*_apex_*", "geo.json"))}
    for path in files.values():
        write(path, {})
    said = subprocess.run([sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "gradlew"), "-q", "--console=plain", "apexFlush"], cwd=ROOT, check=True, stdout=subprocess.PIPE, text=True).stdout
    bigger = {}
    for line in said.splitlines():
        words = line.split()
        if len(words) == 3 and words[0] in files:
            bigger.setdefault(words[0], {})[int(words[1])] = float(words[2])
    for name, by in bigger.items():
        write(files[name], by)
    print(sum(map(len, bigger.values())), "cubes of", len(bigger), "parts made bigger")


if __name__ == "__main__":
    main()
