"""Renders MeshPreviewExport's boxes as a shaded three-quarter view GIF (orthographic, painter's algorithm).

Usage: java -cp out dev.primordia.core.MeshPreviewExport 48 > mesh.csv
       python3 tools/preview_mesh.py mesh.csv creatures.gif
"""
import csv
import math
import sys
from collections import defaultdict

import cairocffi as cairo
from PIL import Image

PANEL, H, SCALE = 340, 320, 105
YAW, PITCH = math.radians(-40), math.radians(24)
LIGHT = (0.35, 0.85, 0.4)
FACES = [(0, 4, 6, 2), (1, 3, 7, 5), (0, 1, 5, 4), (2, 6, 7, 3), (0, 2, 3, 1), (4, 5, 7, 6)]


def norm(v):
    l = math.sqrt(sum(c * c for c in v)) or 1
    return tuple(c / l for c in v)


LIGHT = norm(LIGHT)


def view(p):
    """Rig space -> camera space. Camera looks along -z_cam; x_cam right, y_cam up."""
    x, y, z = p
    # Mirror rig x (creature's right) so the view is not mirrored, then yaw around y and pitch around x.
    x = -x
    cx = x * math.cos(YAW) + z * math.sin(YAW)
    cz = -x * math.sin(YAW) + z * math.cos(YAW)
    cy = y * math.cos(PITCH) - cz * math.sin(PITCH)
    cz2 = y * math.sin(PITCH) + cz * math.cos(PITCH)
    return cx, cy, cz2


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def main(src, dst):
    frames = defaultdict(lambda: defaultdict(list))
    with open(src) as fh:
        for r in csv.DictReader(fh):
            corners = [(float(r[f"c{i}x"]), float(r[f"c{i}y"]), float(r[f"c{i}z"])) for i in range(8)]
            frames[int(r["frame"])][r["body"]].append((int(r["rgb"]), corners))
    bodies = list(next(iter(frames.values())).keys())
    W = PANEL * len(bodies)
    images = []
    for f in sorted(frames):
        surf = cairo.ImageSurface(cairo.FORMAT_RGB24, W, H)
        ctx = cairo.Context(surf)
        ctx.set_source_rgb(0.95, 0.94, 0.9)
        ctx.paint()
        for i, body in enumerate(bodies):
            ox, oy = i * PANEL + PANEL / 2, H * 0.68

            def scr(p):
                return ox + p[0] * SCALE, oy - p[1] * SCALE

            # Ground grid (y = 0).
            ctx.set_line_width(1)
            ctx.set_source_rgba(0.5, 0.45, 0.38, 0.35)
            for k in range(-6, 7):
                a, b = view((k * 0.25, 0, -1.5)), view((k * 0.25, 0, 1.5))
                ctx.move_to(*scr(a)); ctx.line_to(*scr(b)); ctx.stroke()
                a, b = view((-1.5, 0, k * 0.25)), view((1.5, 0, k * 0.25))
                ctx.move_to(*scr(a)); ctx.line_to(*scr(b)); ctx.stroke()

            faces = []
            for rgb, corners in frames[f][body]:
                vc = [view(c) for c in corners]
                centre = tuple(sum(c[k] for c in vc) / 8 for k in range(3))
                world_centre = tuple(sum(c[k] for c in corners) / 8 for k in range(3))
                # Soft blob shadow under each box.
                faces.append((-99, "shadow", [scr(view((world_centre[0], 0, world_centre[2])))], None))
                for idx in FACES:
                    pts = [vc[j] for j in idx]
                    n = norm(cross(sub(pts[1], pts[0]), sub(pts[3], pts[0])))
                    fc = tuple(sum(p[k] for p in pts) / 4 for k in range(3))
                    if dot(n, sub(fc, centre)) < 0:
                        n = tuple(-c for c in n)
                    if n[2] <= 0:  # facing away from the camera (camera looks down -z, sees +z normals)
                        continue
                    faces.append((fc[2], rgb, [scr(p) for p in pts], n))
            for depth, rgb, pts, n in sorted(faces, key=lambda t: t[0]):
                if rgb == "shadow":
                    ctx.set_source_rgba(0, 0, 0, 0.04)
                    ctx.arc(pts[0][0], pts[0][1], 9, 0, 6.283)
                    ctx.fill()
                    continue
                # Light direction in camera space.
                shade = 0.55 + 0.45 * max(0.0, dot(n, norm(view(LIGHT))))
                r, g, b = ((rgb >> 16) & 255) / 255, ((rgb >> 8) & 255) / 255, (rgb & 255) / 255
                ctx.move_to(*pts[0])
                for p in pts[1:]:
                    ctx.line_to(*p)
                ctx.close_path()
                ctx.set_source_rgb(r * shade, g * shade, b * shade)
                ctx.fill_preserve()
                ctx.set_source_rgba(0, 0, 0, 0.25)
                ctx.set_line_width(0.8)
                ctx.stroke()
            ctx.set_source_rgb(0.15, 0.13, 0.1)
            ctx.select_font_face("sans-serif", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
            ctx.set_font_size(15)
            ctx.move_to(i * PANEL + 16, 28)
            ctx.show_text(body)
        img = Image.frombuffer("RGBA", (W, H), bytes(surf.get_data()), "raw", "BGRA", 0, 1).convert("RGB")
        images.append(img.convert("P", palette=Image.ADAPTIVE, colors=96))
    images[0].save(dst, save_all=True, append_images=images[1:], duration=50, loop=0)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
