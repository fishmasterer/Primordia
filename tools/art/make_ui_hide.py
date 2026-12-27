"""The creature editor's look, shared with the weapon Shape view: a stitched hide along the bottom of the screen, tabs pinned over
its edge, dark hollows cut in it for what can be chosen, and bone for the one thing to press.

  hide_band                    the shelf: a ragged, stitched top edge and hide under it
  hide_patch                   a stitched piece of hide for a card or a list
  hide_tab, _hover, _on        tabs; the open one is dyed red
  hide_hollow, _hover, _on     a hollow; the chosen one has a gold line
  hide_button, _hover, _off    small buttons, a lighter hide
  hide_bone, _hover, _off      the bone plaque

Usage: python3 tools/art/make_ui_hide.py [out_dir]   (default: the mod's tidepool sprite folder)
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image

from make_ui_contexts import save
from make_ui_ornate import OUT, hexc, mix, noise, shade
from make_ui_themes import edge_lit

DARK = hexc("1A0F0A")
STITCH, STITCH_LOW = hexc("D8C49A"), hexc("8F7650")
BAND, PATCH = hexc("4A2E1F"), hexc("442A1D")
LIGHT, RED, HOLLOW, CHOSEN, BONE = hexc("62402B"), hexc("BE4E30"), hexc("331F15"), hexc("6C4730"), hexc("E9DDBF")
GOLD = hexc("F0D08C")


def grain(c, x, y, seed, much=0.12):
    """Hide: soft blots four pixels wide with a finer grain in them; both repeat every 32 pixels."""
    n = noise((x % 32) // 4, (y % 32) // 4, seed) * 0.65 + noise(x % 32, y % 32, seed + 1) * 0.35
    return shade(c, 1 - much / 2 + n * much)


def ragged(i, seed):
    """How far a cut edge is nicked at a place along it: mostly not at all."""
    return 1 if noise((i % 32) // 3, 0, seed) > 0.72 else 0


def sheet(w, h, face, seed, outline=DARK, stitch=False, nick=True, lit=1.35, low=0.72, ring=None, much=0.12):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    for y in range(h):
        for x in range(w):
            cx, cy = min(x, w - 1 - x), min(y, h - 1 - y)
            if nick:  # the corners stay whole, so that a stretched sprite has no broken joints
                if cx > 5 and cy <= cx:
                    cy -= ragged(x, seed + (0 if y < h / 2 else 7))
                elif cy > 5:
                    cx -= ragged(y, seed + (13 if x < w / 2 else 19))
            d = min(cx, cy)
            if d < 0 or cx + cy < 2:
                continue
            c = grain(face, x, y, seed, much)
            if d == 0 or cx + cy == 2:
                c = outline
            elif d == 1:
                c = ring or shade(c, lit if edge_lit(x, y, w, h, cx, cy) else low)
            elif stitch and min(x, w - 1 - x, y, h - 1 - y) == 4 and max(cx, cy) > 5:
                along = (x if cy <= cx else y) % 5
                c = STITCH if along < 2 else STITCH_LOW if along == 2 else shade(c, 0.7)
            img.putpixel((x, y), c)
    return img


def band():
    """The shelf: 40 wide repeats across the screen; its first 9 rows are the edge."""
    w, h = 40, 48
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    for x in range(w):
        top = 1 if noise(x // 3, 0, 211) > 0.62 else 0
        for y in range(top, h):
            c = grain(BAND, x, y, 201, 0.16)
            if y == top:
                c = DARK
            elif y == top + 1:
                c = shade(c, 1.45)
            elif y == 5:
                c = STITCH if x % 5 < 3 else shade(c, 0.6)
            elif y == 6:
                c = STITCH_LOW if x % 5 == 2 else shade(c, 0.72)
            elif y > h - 4:
                c = shade(c, 0.8)
            img.putpixel((x, y), c)
    return img


def bone(face, seed, dead=False):
    """A slab of worn bone: a pale top edge, a thick dark foot, and a few pores."""
    w, h = 32, 20
    img = sheet(w, h, face, seed, nick=False, lit=1.08, low=0.8, much=0.07)
    for x in range(2, w - 2):
        img.putpixel((x, h - 3), shade(face, 0.86))
        img.putpixel((x, h - 2), shade(face, 0.68))
    if not dead:
        for x, y in ((8, 6), (21, 12), (14, 15), (26, 5)):
            img.putpixel((x, y), shade(face, 0.88))
    return img


def run(out=OUT):
    save(out, band(), "hide_band", (1, 9, 1, 4))
    save(out, sheet(44, 44, PATCH, 221, stitch=True), "hide_patch", 6)
    save(out, sheet(44, 24, LIGHT, 231), "hide_tab", 6)
    save(out, sheet(44, 24, shade(LIGHT, 1.18), 231), "hide_tab_hover", 6)
    save(out, sheet(44, 24, RED, 231, lit=1.3), "hide_tab_on", 6)
    # Sunk, so it is lit the other way about.
    save(out, sheet(44, 44, HOLLOW, 241, lit=0.62, low=1.7, much=0.1), "hide_hollow", 6)
    save(out, sheet(44, 44, mix(HOLLOW, CHOSEN, 0.5), 241, lit=0.8, low=1.5, much=0.1), "hide_hollow_hover", 6)
    save(out, sheet(44, 44, CHOSEN, 241, ring=GOLD, nick=False), "hide_hollow_on", 6)
    save(out, sheet(32, 20, LIGHT, 251, nick=False), "hide_button", 4)
    save(out, sheet(32, 20, shade(LIGHT, 1.25), 251, nick=False), "hide_button_hover", 4)
    save(out, sheet(32, 20, shade(BAND, 0.85), 251, nick=False, lit=1.15), "hide_button_off", 4)
    save(out, bone(BONE, 261), "hide_bone", 4)
    save(out, bone(hexc("F8F0D8"), 261), "hide_bone_hover", 4)
    save(out, bone(hexc("7D6C58"), 261, True), "hide_bone_off", 4)


if __name__ == "__main__":
    run(sys.argv[1] if len(sys.argv) > 1 else OUT)
