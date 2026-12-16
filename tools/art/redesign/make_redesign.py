"""Writes the redesigned creature parts into the mod's resources.

Usage: python3 tools/art/redesign/make_redesign.py   (from the repository root)
Output: src/main/resources/assets/primordia/parts/<part>/{geo.json, texture.png, mask.png[, anim.json]}, and
build/redesign/manifest.tsv, read by src/test/java/dev/primordia/core/RedesignPreview.java.
Run this after tools/art/make_parts.py and make_head_parts.py: the parts written here replace theirs.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
import limbs  # noqa: E402
import heads  # noqa: E402
import bodies  # noqa: E402
import forms  # noqa: E402

def snap_to_grid():
    """The style guide's grid: cube sizes in whole pixels, origins and pivots on half pixels. Parts built from turned
    pieces land between grid lines; this moves each by under a quarter pixel."""
    import json
    for line in kit.MANIFEST:
        path = os.path.join(kit.OUT, line.split("\t")[0], "geo.json")
        with open(path) as f:
            data = json.load(f)
        for bone in data["minecraft:geometry"][0]["bones"]:
            for c in bone.get("cubes", []):
                c["origin"] = [round(v * 2) / 2 for v in c["origin"]]
                c["size"] = [round(v) for v in c["size"]]
                if "pivot" in c:
                    c["pivot"] = [round(v * 2) / 2 for v in c["pivot"]]
        with open(path, "w") as f:
            json.dump(data, f, indent=1)


if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in limbs.ALL + heads.ALL + bodies.ALL + forms.ALL:
        fn()
    kit.write_manifest()
    snap_to_grid()
    print("wrote", len(kit.MANIFEST), "parts to", os.path.normpath(kit.OUT))
