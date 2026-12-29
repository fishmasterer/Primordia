#!/usr/bin/env python3
"""Makes the phone page's art out of the mod's own: panels, title scene, icons, and web fonts from the glyph sheets.
Run after the mod's art changes. Needs Pillow: python3 phone/art.py
Also makes the Mac app's icon. Only that: python3 phone/art.py mac"""
import base64, io, json, struct, subprocess, sys, tempfile
from pathlib import Path
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
ROOT, WEB, RES = HERE.parent, HERE / "web", "src/main/resources/assets/primordia/"


def read(path):
    """From git, because this checkout may only hold part of the files."""
    return subprocess.run(["git", "-C", ROOT, "show", "HEAD:" + RES + path], check=True, capture_output=True).stdout


def image(path):
    return Image.open(io.BytesIO(read("textures/" + path))).convert("RGBA")


def font(sheet, name):
    """A TrueType font in which every pixel of the sheet is a square of 100 units, so whole-number sizes stay sharp."""
    p = next(p for p in json.loads(read(f"font/{sheet}.json"))["providers"] if p["type"] == "bitmap")
    space = next(p for p in json.loads(read(f"font/{sheet}.json"))["providers"] if p["type"] == "space")["advances"][" "]
    img, rows, height, ascent = image(f"font/{sheet}.png"), p["chars"], p["height"], p["ascent"]
    cw, ch, U = img.width // len(rows[0]), img.height // len(rows), 100
    glyphs = [(0, [], 6)]  # (character, rectangles, advance in pixels)
    glyphs.append((32, [], space))
    for r, line in enumerate(rows):
        for c, char in enumerate(line):
            if char == "\0":
                continue
            rects, wide = [], 0
            for y in range(ch):
                x = 0
                while x < cw:
                    if img.getpixel((c * cw + x, r * ch + y))[3] < 128:
                        x += 1
                        continue
                    x0 = x
                    while x < cw and img.getpixel((c * cw + x, r * ch + y))[3] >= 128:
                        x += 1
                    rects.append((x0, ascent - y - 1, x, ascent - y))
                    wide = max(wide, x)
            glyphs.append((ord(char), rects, wide + 1))
    glyphs = [glyphs[0]] + sorted(glyphs[1:])
    glyf, loca = b"", [0]
    for _, rects, _ in glyphs:
        if rects:
            xs, ys = [v for a in rects for v in (a[0], a[2])], [v for a in rects for v in (a[1], a[3])]
            g = struct.pack(">hhhhh", len(rects), min(xs) * U, min(ys) * U, max(xs) * U, max(ys) * U)
            g += b"".join(struct.pack(">H", i * 4 + 3) for i in range(len(rects))) + struct.pack(">H", 0) + b"\x01" * (4 * len(rects))
            pts = [q for x0, y0, x1, y1 in rects for q in ((x0, y0), (x0, y1), (x1, y1), (x1, y0))]
            for axis in (0, 1):
                last = 0
                for q in pts:
                    g += struct.pack(">h", q[axis] * U - last)
                    last = q[axis] * U
            glyf += g + b"\0" * (-len(g) % 4)
        loca.append(len(glyf))
    n, em, up, down = len(glyphs), height * U, ascent * U, (height - ascent) * U
    codes = [(c, i) for i, (c, _, _) in enumerate(glyphs) if c]
    sub = struct.pack(">HHIII", 12, 0, 16 + 12 * len(codes), 0, len(codes)) + b"".join(struct.pack(">III", c, c, i) for c, i in codes)
    # Format 4 as well: some browsers insist on it.
    segs = codes + [(0xFFFF, 0)]
    k = 1
    while k * 2 <= len(segs):
        k *= 2
    f4 = struct.pack(">HHHH", len(segs) * 2, k * 2, k.bit_length() - 1, len(segs) * 2 - k * 2)
    f4 += b"".join(struct.pack(">H", c) for c, _ in segs) + b"\0\0" + b"".join(struct.pack(">H", c) for c, _ in segs)
    f4 += b"".join(struct.pack(">H", (i - c) & 0xFFFF if c != 0xFFFF else 1) for c, i in segs) + b"\0\0" * len(segs)
    f4 = struct.pack(">HHH", 4, len(f4) + 6, 0) + f4
    cmap = struct.pack(">HH", 0, 2) + struct.pack(">HHI", 3, 1, 20) + struct.pack(">HHI", 3, 10, 20 + len(f4)) + f4 + sub
    adv = [a * U for _, _, a in glyphs]
    names = [(1, name), (2, "Regular"), (4, name), (6, name.replace(" ", ""))]
    strings = [s.encode("utf-16-be") for _, s in names]
    nam, off = struct.pack(">HHH", 0, len(names), 6 + 12 * len(names)), 0
    for (i, _), s in zip(names, strings):
        nam += struct.pack(">HHHHHH", 3, 1, 0x409, i, len(s), off)
        off += len(s)
    nam += b"".join(strings)
    os2 = struct.pack(">HhHHH", 4, sum(adv) // n, 400, 5, 0) + struct.pack(">11h", *[U] * 11) + b"\0" * 10 + struct.pack(">4I", 1, 0, 0, 0) + b"PRIM"
    os2 += struct.pack(">HHHhhhHH", 0x40, 32, 0xFFFF, up, -down, 0, up, down) + struct.pack(">II", 1, 0) + struct.pack(">hhHHH", 5 * U, 7 * U, 0, 32, 1)
    tables = {
        b"OS/2": os2, b"cmap": cmap, b"glyf": glyf, b"loca": b"".join(struct.pack(">I", o) for o in loca), b"name": nam,
        b"head": struct.pack(">IIIIHHqqhhhhHHhhh", 0x10000, 0x10000, 0, 0x5F0F3CF5, 0, em, 0, 0, 0, -down, max(adv), up, 0, 8, 2, 1, 0),
        b"hhea": struct.pack(">IhhhHhhhhhhhhhhhH", 0x10000, up, -down, 0, max(adv), 0, 0, max(adv), 1, 0, 0, 0, 0, 0, 0, 0, n),
        b"hmtx": b"".join(struct.pack(">Hh", a, min((r[0] for r in rs), default=0) * U) for a, (_, rs, _) in zip(adv, glyphs)),
        b"maxp": struct.pack(">IHHHHHHHHHHHHHH", 0x10000, n, 4 * max(len(r) for _, r, _ in glyphs), max(len(r) for _, r, _ in glyphs), 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0),
        b"post": struct.pack(">IIhhIIIII", 0x30000, 0, -U, U, 0, 0, 0, 0, 0),
    }
    k = 8
    out, body, off = struct.pack(">IHHHH", 0x10000, len(tables), k * 16, 3, len(tables) * 16 - k * 16), b"", 12 + 16 * len(tables)
    for tag in sorted(tables):
        d = tables[tag]
        pad = d + b"\0" * (-len(d) % 4)
        out += tag + struct.pack(">III", sum(struct.unpack(f">{len(pad) // 4}I", pad)) & 0xFFFFFFFF, off + len(body), len(d))
        body += pad
    return out + body


def icon(size, scale, at=(238, 2), crest=None):
    """The crest over the title scene's night sky, on whole pixels."""
    side = -(-size // scale)
    sky = image("gui/title/scene.png").crop((*at, at[0] + side, at[1] + side)).resize((side * scale,) * 2, Image.NEAREST)
    crest = crest or image("gui/title/crest.png")
    crest = crest.crop(crest.getbbox())
    crest = crest.resize((crest.width * scale, crest.height * scale), Image.NEAREST)
    out = sky.crop((0, 0, size, size))
    out.alpha_composite(crest, ((size - crest.width) // 2, (size - crest.height) // 2))
    return out.convert("RGB")


def small_crest(rows):
    """The crest redrawn by hand for sizes its own pixels do not fit in, in its own colours."""
    full = image("gui/title/crest.png")
    where = {"t": (16, 4), "l": (5, 12), "r": (27, 12), "a": (9, 26), "b": (23, 26), "o": (16, 11), "m": (12, 16), "c": (16, 13), "s": (16, 16)}
    out = Image.new("RGBA", (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, k in enumerate(row):
            if k != ".":
                out.putpixel((x, y), full.getpixel(where[k]))
    return out


SMALL = small_crest((
    ".......ttt.......", ".......ttt.......", ".......ttt.......", ".................", "......mmmmm......", "lll..mmmmmmm..rrr", "lll.mmmcccmmm.rrr",
    "lll.mmccsccmm.rrr", "....mmcssscmm....", "....mmccsccmm....", "....mmmcccmmm....", ".....mmmmmmm.....", "......mmmmm......", ".................",
    "..aaa.......bbb..", "..aaa.......bbb..", "..aaa.......bbb.."))
TINY = small_crest((
    ".....tt.....", ".....tt.....", "............", "ll..mmmm..rr", "ll.mmccmm.rr", "...mcsscm...", "...mcsscm...", "...mmccmm...", "....mmmm....", "............",
    "..aa....bb..", "..aa....bb.."))


def mac_icon():
    """AppIcon.icns: the same picture inside the macOS rounded square, which leaves a margin of about a tenth."""
    art = HERE / "mac/art"
    art.mkdir(exist_ok=True)
    # Size: (side of the rounded square, pixel scale, crest). None is the game's own crest.
    sizes = {16: (14, 1, TINY), 32: (28, 1, SMALL), 64: (52, 2, SMALL), 128: (104, 3, None), 256: (206, 5, None), 512: (412, 10, None), 1024: (824, 20, None)}
    middle = (246, 25)  # of a patch of sky with no star behind the crest
    with tempfile.TemporaryDirectory() as t:
        folder = Path(t) / "AppIcon.iconset"
        folder.mkdir()
        for size, (body, scale, crest) in sizes.items():
            k = 8 if size < 512 else 4  # drawn larger, then reduced, for a smooth edge
            mask = Image.new("L", (body * k,) * 2)
            ImageDraw.Draw(mask).rounded_rectangle((0, 0, body * k - 1, body * k - 1), round(body * k * 0.225), fill=255)
            out = Image.new("RGBA", (size, size))
            at = tuple(m - body // scale // 2 for m in middle)
            out.paste(icon(body, scale, at, crest), ((size - body) // 2,) * 2, mask.resize((body, body), Image.LANCZOS))
            if size < 1024:
                out.save(folder / f"icon_{size}x{size}.png")
            if size > 16:
                out.save(folder / f"icon_{size // 2}x{size // 2}@2x.png")
        (folder / "icon_64x64.png").unlink()  # not a size macOS knows, only 32x32@2x
        subprocess.run(["iconutil", "-c", "icns", folder, "-o", art / "AppIcon.icns"], check=True)
    print("done:", art / "AppIcon.icns")


mac_icon()
if "mac" in sys.argv[1:]:
    sys.exit()
for n in ("scene", "logo", "crest"):
    (WEB / f"{n}.png").write_bytes(read(f"textures/gui/title/{n}.png"))
# The big panel carries sentences here, so its stone texture is calmed: every inner pixel moves most of the way to the average.
panel = image("gui/sprites/tidepool/panel.png")
inner = [(x, y) for y in range(8, 24) for x in range(8, 24)]
mean = [sum(panel.getpixel(q)[i] for q in inner) // len(inner) for i in range(3)]
for q in [(x, y) for y in range(5, 27) for x in range(5, 27)]:
    c = panel.getpixel(q)
    if max(abs(c[i] - mean[i]) for i in range(3)) < 70:
        panel.putpixel(q, tuple((c[i] + 3 * mean[i]) // 4 for i in range(3)) + (255,))
panel.save(WEB / "ui-panel.png", optimize=True)
for n in ("button", "button_pressed", "button_primary", "button_primary_hover", "title_button_primary", "chip", "well", "bar", "medallion", "medallion_rim"):
    (WEB / f"ui-{n}.png").write_bytes(read(f"textures/gui/sprites/tidepool/{n}.png"))
# The signs on the touch controls, one 16-pixel cell each, in the order controls.js names them.
SIGNS = ("icon_attack", "ability_heavy", "icon_speed", "icon_jump", "icon_path_middle", "ability_lunge", "ability_roar", "ability_dash", "ability_style", "wheel_spread_out", "search",
         "icon_role_hauler", "icon_order_stay", "icon_miss", "icon_senses", "icon_compass_ship", "ability_stun", "icon_downed", "icon_level")
signs = Image.new("RGBA", (16 * len(SIGNS), 16))
for i, n in enumerate(SIGNS):
    signs.paste(image(f"gui/sprites/tidepool/{n}.png"), (16 * i, 0))
signs.save(WEB / "signs.png", optimize=True)
for size, scale in ((180, 4), (192, 5), (512, 12)):
    icon(size, scale).save(WEB / f"icon-{size}.png", optimize=True)
css = "".join('@font-face{font-family:"%s";src:url(data:font/ttf;base64,%s)}' % (n, base64.b64encode(font(s, n)).decode())
              for s, n in (("title", "Primordia Title"), ("body", "Primordia Body")))
(WEB / "fonts.js").write_text("// Made by phone/art.py from the mod's glyph sheets.\ndocument.head.append(Object.assign(document.createElement('style'), { textContent: `%s` }));\n" % css)
print("done:", sum(f.stat().st_size for f in WEB.iterdir()) // 1024, "KB in", WEB)
