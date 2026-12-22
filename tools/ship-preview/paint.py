"""Paints the texture of the ship's belt tools from ShipMesh's faces, in the materials ModuleSkin paints modules with (Sky's pick: option B, a white hull with trim in
the species colour, pixel art at 16 texels a block like a Cobblemon model).

  java -cp build/classes/java/main:build/classes/java/test dev.primordia.core.ShipMeshExport > faces.txt
  python3 tools/ship-preview/paint.py faces.txt TEXTURE_DIR [PREVIEW_DIR]

TEXTURE_DIR gets parts.png. Trim is painted grey: the game tints it with the owner's species colour, and the
preview tints it teal. PREVIEW_DIR, if given, gets ships.png, a look at the whole sheet.
"""
import math, random, sys
from PIL import Image, ImageDraw

HULL = (232, 232, 226)
TRIM = (214, 214, 214)
ENGINE = (70, 74, 84)
GLASS, GLASS_DARK = (150, 214, 240), (52, 96, 150)
GLOW = (120, 220, 255)
CORE = (255, 214, 90)
PREVIEW_TINT = (54, 140, 160)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def paint_face(mat, w, h, side, seed):
    rnd = random.Random(seed)
    base = {'HULL': HULL, 'TRIM': TRIM, 'ENGINE': ENGINE, 'GLASS': GLASS, 'GLOW': GLOW, 'CORE': CORE}[mat]
    px = [[base] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            c = base
            if mat in ('HULL', 'TRIM', 'ENGINE'):
                n = rnd.randint(-4, 4)
                c = tuple(max(0, min(255, v + n)) for v in base)
                if side in 'nsew' and h > 2:
                    c = mix(c, shade(c, 0.88), y / (h - 1))
            elif mat == 'GLASS':
                c = mix(GLASS, GLASS_DARK, (y / max(1, h - 1)) * 0.7)
                if (x - y) % 7 in (0, 1) and x < w * 0.6:
                    c = mix(c, (255, 255, 255), 0.5)
            else:
                cx, cy = (w - 1) / 2, (h - 1) / 2
                d = math.hypot((x - cx) / max(1, cx + .5), (y - cy) / max(1, cy + .5))
                c = mix((255, 255, 235), base, min(1, d))
            px[y][x] = c
    if mat in ('HULL', 'TRIM', 'ENGINE') and w > 2 and h > 1:
        dark, light = shade(base, 0.62), shade(base, 1.12)
        for x in range(w):
            px[h - 1][x] = dark
            if h > 2 and side != 'u':
                px[0][x] = light
        for y in range(h):
            px[y][0] = dark
            px[y][w - 1] = dark
        if mat == 'HULL' and w >= 12:
            for x in range(8, w - 2, 8):
                for y in range(1, h - 1):
                    px[y][x] = dark
        if mat == 'HULL' and w >= 6 and h >= 5:
            for (x, y) in ((2, 2), (w - 3, 2), (2, h - 3), (w - 3, h - 3)):
                px[y][x] = shade(base, 0.8)
        if mat == 'ENGINE' and h >= 4:
            for y in range(2, h - 1, 3):
                for x in range(1, w - 1):
                    px[y][x] = shade(base, 0.75)
    return px


def load(path):
    ships, cur = {}, None
    for ln in open(path):
        p = ln.split()
        if not p:
            continue
        if p[0] == '#':
            cur = ships[p[1]] = {'size': (int(p[2]), int(p[3])), 'faces': []}
        else:
            c = [float(x) for x in p[6:]]
            cur['faces'].append({'side': p[0], 'mat': p[1], 'w': int(p[2]), 'h': int(p[3]), 'u': int(p[4]), 'v': int(p[5]),
                                 'corners': [c[0:3], c[3:6], c[6:9], c[9:12]]})
    return ships


def atlas(ship):
    im = Image.new('RGBA', ship['size'], (0, 0, 0, 0))
    for i, f in enumerate(ship['faces']):
        px = paint_face(f['mat'], f['w'], f['h'], f['side'], i * 31 + 7)
        for y in range(f['h']):
            for x in range(f['w']):
                im.putpixel((f['u'] + x, f['v'] + y), px[y][x] + (255,))
    return im


LIGHT = {'u': 1.0, 'd': 0.5, 'n': 0.8, 's': 0.8, 'e': 0.6, 'w': 0.6}
NORMAL = {'u': (0, 1, 0), 'd': (0, -1, 0), 's': (0, 0, 1), 'n': (0, 0, -1), 'e': (1, 0, 0), 'w': (-1, 0, 0)}


def render(ship, tex, yaw=-35, pitch=28, size=(640, 480), tint=PREVIEW_TINT, title=None):
    W, H, S = size[0], size[1], 2
    im = Image.new('RGB', (W * S, H * S))
    dr = ImageDraw.Draw(im)
    for y in range(H * S):
        dr.line([(0, y), (W * S, y)], fill=mix((126, 172, 224), (196, 222, 246), y / (H * S)))
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def proj(p):
        x, y, z = p
        X = x * cy + z * sy
        Z = -x * sy + z * cy
        return X, y * cp - Z * sp, y * sp + Z * cp

    pts = [proj(c) for f in ship['faces'] for c in f['corners']]
    minx, maxx = min(p[0] for p in pts), max(p[0] for p in pts)
    miny, maxy = min(p[1] for p in pts), max(p[1] for p in pts)
    sc = min(W * S * 0.8 / (maxx - minx), H * S * 0.72 / (maxy - miny))
    ox, oy = W * S / 2 - (minx + maxx) / 2 * sc, H * S * 0.54 + (miny + maxy) / 2 * sc
    vis = []
    for f in ship['faces']:
        if proj(NORMAL[f['side']])[2] < 0:
            continue
        vis.append((sum(proj(c)[2] for c in f['corners']) / 4, f))
    vis.sort(key=lambda v: v[0])
    for _, f in vis:
        P = [proj(c) for c in f['corners']]
        lit = f['mat'] in ('GLOW', 'CORE')
        k = 1.0 if lit else LIGHT[f['side']]
        for ty in range(f['h']):
            for tx in range(f['w']):
                c = tex.getpixel((f['u'] + tx, f['v'] + ty))[:3]
                if f['mat'] == 'TRIM':
                    c = tuple(c[i] * tint[i] // 255 for i in range(3))

                def at(u, v):
                    a = [P[0][i] + (P[1][i] - P[0][i]) * u for i in range(2)]
                    b = [P[3][i] + (P[2][i] - P[3][i]) * u for i in range(2)]
                    q = [a[i] + (b[i] - a[i]) * v for i in range(2)]
                    return ox + q[0] * sc, oy - q[1] * sc

                u0, u1, v0, v1 = tx / f['w'], (tx + 1) / f['w'], ty / f['h'], (ty + 1) / f['h']
                dr.polygon([at(u0, v0), at(u1, v0), at(u1, v1), at(u0, v1)], fill=shade(c, k))
    im = im.resize((W, H), Image.LANCZOS)
    if title:
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, W, 28], fill=(36, 28, 24))
        d.text((10, 8), title, fill=(240, 228, 200))
    return im


def main():
    ships = load(sys.argv[1])
    out = sys.argv[2]
    tiles = []
    for name, ship in ships.items():
        tex = atlas(ship)
        tex.save(f'{out}/{name}.png')
        if len(sys.argv) > 3:
            tiles.append(render(ship, tex, title=f'{name.capitalize()}, from the front'))
            tiles.append(render(ship, tex, yaw=150, pitch=22, title=f'{name.capitalize()}, from behind'))
    if tiles:
        sheet = Image.new('RGB', (1280, 480 * ((len(tiles) + 1) // 2)))
        for i, t in enumerate(tiles):
            sheet.paste(t, ((i % 2) * 640, (i // 2) * 480))
        sheet.save(f'{sys.argv[3]}/ships.png')


if __name__ == '__main__':
    main()
