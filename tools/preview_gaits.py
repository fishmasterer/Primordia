"""Draws an animated GIF of the procedural gaits from GaitPreviewExport's CSV.

Usage: java -cp out dev.primordia.core.GaitPreviewExport 48 > poses.csv
       python3 tools/preview_gaits.py poses.csv gaits.gif

Side view, camera following the body. On flat ground the ticks scroll at body speed, so a planted foot
(dot) that moves exactly with the ticks proves the feet don't slide.
"""
import csv
import sys
from collections import defaultdict

import cairocffi as cairo
from PIL import Image

PANEL, H = 300, 300
SCALE = 140  # pixels per block

BG = (0.97, 0.96, 0.93)
GROUND = (0.55, 0.5, 0.42)
BODY = (0.42, 0.35, 0.24)
FAR = (0.66, 0.6, 0.48)
NEAR = (0.79, 0.64, 0.15)
INK = (0.15, 0.13, 0.1)


def f3(r, p):
    return float(r[p + "x"]), float(r[p + "y"]), float(r[p + "z"])


def main(src, dst):
    frames = defaultdict(lambda: defaultdict(list))
    with open(src) as fh:
        for r in csv.DictReader(fh):
            frames[int(r["frame"])][r["body"]].append(r)
    bodies = list(next(iter(frames.values())).keys())
    W = PANEL * len(bodies)
    images = []
    for f in sorted(frames):
        surf = cairo.ImageSurface(cairo.FORMAT_RGB24, W, H)
        ctx = cairo.Context(surf)
        ctx.set_source_rgb(*BG)
        ctx.paint()
        ctx.set_line_cap(cairo.LINE_CAP_ROUND)
        ctx.set_line_join(cairo.LINE_JOIN_ROUND)
        for i, body in enumerate(bodies):
            rows = frames[f][body]
            ox, oy0 = i * PANEL + PANEL / 2, H - 80
            cam = float(rows[0]["cam"])
            oy = oy0 + cam * SCALE

            def P(x, y, z):
                # Side view; the creature's right side (x) is nudged left so near and far legs separate.
                return ox + (z - 0.3 * x) * SCALE, oy - y * SCALE

            ctx.save()
            ctx.rectangle(i * PANEL + 8, 36, PANEL - 16, H - 70)
            ctx.clip()
            # Ground profile, filled.
            ground = [r for r in rows if r["kind"] == "ground"]
            ctx.move_to(*P(0, -3, float(ground[0]["az"])))
            for r in ground:
                ctx.line_to(*P(0, float(r["ay"]), float(r["az"])))
            ctx.line_to(*P(0, -3, float(ground[-1]["az"])))
            ctx.close_path()
            ctx.set_source_rgba(*GROUND, 0.18)
            ctx.fill_preserve()
            ctx.set_source_rgb(*GROUND)
            ctx.set_line_width(1.5)
            ctx.stroke()
            if cam == 0 and all(float(r["ay"]) == 0 for r in ground):
                travel = float(rows[0]["travel"])
                for k in range(-12, 13):
                    gx, gy = P(0, 0, k * 0.25 - (travel % 0.25))
                    ctx.move_to(gx, gy)
                    ctx.line_to(gx, gy + 6)
                    ctx.stroke()

            feet = {r["idx"]: r for r in rows if r["kind"] == "foot"}

            def draw_leg(r, colour, width):
                pts = [P(*f3(r, p)) for p in ("a", "b", "c")] + [P(*f3(feet[r["idx"]], "a"))]
                ctx.set_source_rgb(*colour)
                ctx.set_line_width(width)
                ctx.move_to(*pts[0])
                for p in pts[1:]:
                    ctx.line_to(*p)
                ctx.stroke()
                if r["planted"] == "1":
                    ctx.arc(pts[-1][0], pts[-1][1], 4.5, 0, 6.2832)
                    ctx.fill()

            for r in rows:
                if r["kind"] == "legL":
                    draw_leg(r, FAR, 5)
            spine = [r for r in rows if r["kind"] == "spine"]
            ctx.set_source_rgb(*BODY)
            ctx.set_line_width(16)
            ctx.move_to(*P(*f3(spine[0], "a")))
            for r in spine:
                ctx.line_to(*P(*f3(r, "b")))
            ctx.stroke()
            for r in rows:
                if r["kind"] == "legR":
                    draw_leg(r, NEAR, 6)
            ctx.restore()

            ctx.set_source_rgb(*INK)
            ctx.select_font_face("sans-serif", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
            ctx.set_font_size(15)
            ctx.move_to(i * PANEL + 16, 26)
            ctx.show_text(body)
        ctx.set_source_rgb(0.4, 0.38, 0.34)
        ctx.select_font_face("sans-serif", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_NORMAL)
        ctx.set_font_size(12)
        ctx.move_to(16, H - 14)
        ctx.show_text("Dots = planted feet; on flat ground they move with the ticks, so feet don't slide. "
                      "Near legs gold, far legs pale. Stairs: half-slab steps.")
        img = Image.frombuffer("RGBA", (W, H), bytes(surf.get_data()), "raw", "BGRA", 0, 1).convert("RGB")
        images.append(img.convert("P", palette=Image.ADAPTIVE, colors=64))
    images[0].save(dst, save_all=True, append_images=images[1:], duration=40, loop=0)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
