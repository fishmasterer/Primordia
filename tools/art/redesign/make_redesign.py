"""Writes the redesigned creature parts for review (not into the mod's resources).

Usage: python3 tools/art/redesign/make_redesign.py   (from the repository root)
Output: build/redesign/parts/<part>/{geo.json, texture.png, mask.png[, anim.json]} and manifest.tsv, read by
src/test/java/dev/primordia/core/RedesignPreview.java.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import kit  # noqa: E402
import limbs  # noqa: E402
import heads  # noqa: E402
import bodies  # noqa: E402
import forms  # noqa: E402

if __name__ == "__main__":
    os.makedirs(kit.OUT, exist_ok=True)
    for fn in limbs.ALL + heads.ALL + bodies.ALL + forms.ALL:
        fn()
    kit.write_manifest()
    print("wrote", len(kit.MANIFEST), "parts to", os.path.normpath(kit.OUT))
