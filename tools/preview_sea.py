"""Offline mock render of the Spawnling sea, before and after the sea-life changes. Not the game's renderer:
a small numpy z-buffer rasteriser with underwater fog, for comparing what is in the water."""
import csv, math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 960, 540
MASK = (1 << 64) - 1

# ---------------------------------------------------------------- SeaFlora port (same hash as the Java core)
def s64(v):
    v &= MASK
    return v - (1 << 64) if v >> 63 else v

def jhash(x, y, z, salt):
    h = (x * 0x9E3779B97F4A7C15) ^ (y * 0xC2B2AE3D27D4EB4F) ^ (z * 0x165667B19E3779F9) ^ (salt * 0x27D4EB2F165667C5)
    h &= MASK
    h ^= h >> 33; h = (h * 0xFF51AFD7ED558CCD) & MASK
    h ^= h >> 33; h = (h * 0xC4CEB9FE1A85EC53) & MASK
    h ^= h >> 33
    return h

def unit(x, y, z, salt):
    return (jhash(x, y, z, salt) >> 11) * 2.0 ** -53

KINDS = [("FROND", .10, .32), ("ANEMONE", .06, .14), ("CORAL", .08, .22), ("SPONGE", .06, .16)]
PAL = {"FROND": [0x3F8F4A, 0x5BA34C, 0x2F7A5C, 0x9A3B3B, 0x6E8F2F], "ANEMONE": [0xE07A9A, 0xF09A50, 0xB070D8, 0xF2C14E, 0x5FD0C0],
       "CORAL": [0xD8607A, 0x9A62D0, 0xF08A5D, 0xE8D8C0], "SPONGE": [0xE8C04A, 0xD9893A, 0x8FB84A, 0xC8A0E0]}

def tufts(x, y, z):
    out = []
    if unit(x, y, z, 1) >= 0.75: return out
    main = int(unit(x // 4, 0, z // 4, 2) * 4)
    n = 1 + int(unit(x, y, z, 3) * 6)
    for i in range(n):
        k = main if unit(x, y, z, 10 + i) < 0.7 else int(unit(x, y, z, 20 + i) * 4)
        name, lo, hi = KINDS[k]
        h = lo + unit(x, y, z, 30 + i) * (hi - lo)
        pal = PAL[name]
        rgb = pal[int(unit(x, y, z, 40 + i) * len(pal))]
        out.append((k, 0.1 + unit(x, y, z, 50 + i) * 0.8, 0.1 + unit(x, y, z, 60 + i) * 0.8, h, rgb, unit(x, y, z, 70 + i) * math.pi * 2))
    return out

def vent(x, y, z):
    return unit(x, y, z, 1) >= 0.75 and unit(x, y, z, 90) < 0.025 / 0.25

# ---------------------------------------------------------------- scene
def rgbf(c): return np.array([(c >> 16 & 255) / 255, (c >> 8 & 255) / 255, (c & 255) / 255])

class Scene:
    def __init__(self):
        self.tris = []  # (3x3 verts, color(3), uv(3x2) or None, emissive)
        self.parts = []  # particles: (pos, radius_world, color, alpha, glow)

    def quad(self, a, b, c, d, col, uv=None, emis=0.0):
        a, b, c, d = map(np.asarray, (a, b, c, d))
        if uv is None:
            self.tris.append((np.array([a, b, c]), col, None, emis)); self.tris.append((np.array([a, c, d]), col, None, emis))
        else:
            self.tris.append((np.array([a, b, c]), col, np.array([uv[0], uv[1], uv[2]]), emis))
            self.tris.append((np.array([a, c, d]), col, np.array([uv[0], uv[2], uv[3]]), emis))

    def box(self, lo, hi, col_top, col_side):
        x0, y0, z0 = lo; x1, y1, z1 = hi
        self.quad((x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1), col_top)
        for (a, b, c, d) in [((x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)), ((x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)),
                             ((x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)), ((x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0))]:
            self.quad(a, b, c, d, col_side)

FACES = [(0, 4, 6, 2), (1, 3, 7, 5), (0, 1, 5, 4), (2, 6, 7, 3), (0, 2, 3, 1), (4, 5, 7, 6)]

def load_bodies(path):
    bodies = {}
    for r in csv.DictReader(open(path)):
        pts = np.array([[float(r['c%d%s' % (i, a)]) for a in 'xyz'] for i in range(8)])
        bodies.setdefault(r['body'], {'kind': r['kind'], 'height': float(r['height']), 'boxes': []})['boxes'].append((pts, int(r['rgb'])))
    for b in bodies.values():
        allp = np.concatenate([p for p, _ in b['boxes']])
        b['yext'] = allp[:, 1].max() - allp[:, 1].min()
    return bodies

def put_body(sc, body, pos, yaw, height=None, pitch=0.0):
    s = (height or body['height']) / body['yext']
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    for pts, rgb in body['boxes']:
        p = pts * s
        # pitch around x, then yaw around y (forward is +z)
        y2 = p[:, 1] * cp - p[:, 2] * sp; z2 = p[:, 1] * sp + p[:, 2] * cp
        x3 = p[:, 0] * cy + z2 * sy; z3 = -p[:, 0] * sy + z2 * cy
        w = np.stack([x3 + pos[0], y2 + pos[1], z3 + pos[2]], 1)
        col = rgbf(rgb)
        for f in FACES:
            sc.quad(*[w[i] for i in f], col)

# ---------------------------------------------------------------- terrain
def terrain(sc, seed, flora, rich):
    rng = np.random.default_rng(seed)
    blocks = {}
    for x in range(-14, 15):
        for z in range(-6, 30):
            h = 0
            n = math.sin(x * 0.45 + seed) * math.cos(z * 0.3) + math.sin(z * 0.21 + x * 0.13)
            if n > 1.1 and z > 9: h = 1
            if n < -1.2: h = -1
            blocks[(x, z)] = h
    sand = [rgbf(0xD9CC98), rgbf(0xD2C48E), rgbf(0xDDD2A2), rgbf(0xCFC08A)]
    gravel = rgbf(0x8E8A82)
    for (x, z), h in blocks.items():
        g = unit(x, 7, z, 5) < 0.12
        top = gravel if g else sand[int(unit(x, 3, z, 6) * 4)]
        sc.box((x, h - 1, z), (x + 1, h, z + 1), top, top * 0.8)
    # kelp and seagrass (the same in both)
    kelp = [(-5, 9, 5), (-6, 10, 4), (4, 12, 6), (5, 13, 3), (-2, 18, 5), (7, 6, 4), (-9, 15, 6), (10, 18, 5), (2, 22, 4)]
    kc, kd = rgbf(0x3F7F3A), rgbf(0x2E6630)
    for (x, z, hh) in kelp:
        base = blocks.get((x, z), 0)
        for k in range(hh):
            y0 = base + k
            for a in (0, 1):
                if a == 0: sc.quad((x + .15, y0, z + .5), (x + .85, y0, z + .5), (x + .85, y0 + 1, z + .5), (x + .15, y0 + 1, z + .5), kc if k % 2 else kd)
                else: sc.quad((x + .5, y0, z + .15), (x + .5, y0, z + .85), (x + .5, y0 + 1, z + .85), (x + .5, y0 + 1, z + .15), kd if k % 2 else kc)
    for x in range(-10, 11):
        for z in range(0, 24):
            if unit(x, 9, z, 8) < 0.06 and z > 7:
                base = blocks[(x, z)]
                sc.quad((x + .2, base, z + .2), (x + .8, base, z + .8), (x + .8, base + .8, z + .8), (x + .2, base + .8, z + .2), rgbf(0x4E9A3E))
                sc.quad((x + .8, base, z + .2), (x + .2, base, z + .8), (x + .2, base + .8, z + .8), (x + .8, base + .8, z + .2), rgbf(0x47903A))
    vents = []
    if flora:
        kelpset = {(k[0], k[1]) for k in kelp}
        for (x, z), h in blocks.items():
            if x * x + (z - 4) ** 2 > 14 ** 2 or (x, z) in kelpset: continue
            y = h - 1
            for (k, dx, dz, th, rgb, ph) in tufts(x, y, z):
                w = th * (0.7 if k == 0 else 0.9)
                sway = math.sin(ph * 3) * th * (0.25 if k == 0 else 0.08)
                u0, u1 = k / 4, (k + 1) / 4
                for q in (0, 1):
                    a = ph + q * math.pi / 2
                    ax, az = math.cos(a) * w / 2, math.sin(a) * w / 2
                    px, pz = x + dx, z + dz
                    sc.quad((px - ax, h, pz - az), (px + ax, h, pz + az), (px + ax + sway, h + th, pz + az), (px - ax + sway, h + th, pz - az),
                            rgbf(rgb), uv=[(u0, 1), (u1, 1), (u1, 0), (u0, 0)])
            if vent(x, y, z): vents.append((x + .5, h, z + .5))
    return blocks, vents

# ---------------------------------------------------------------- rasteriser
def render(sc, cam, look, fov=70, fog_density=0.075, atlas=None, title=None):
    cam = np.asarray(cam, float); look = np.asarray(look, float)
    fwd = look - cam; fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0]); right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    f = 0.5 * H / math.tan(math.radians(fov) / 2)
    zbuf = np.full((H, W), np.inf); img = np.zeros((H, W, 3))
    # background water: brighter toward the surface
    ys = np.linspace(0, 1, H)[:, None]
    fogcol_top, fogcol_bot = rgbf(0x3F8FB8), rgbf(0x14415E)
    bg = (fogcol_top * (1 - ys[..., None]) + fogcol_bot * ys[..., None]) * np.ones((1, W, 1))
    img[:] = bg
    light = np.array([0.3, 0.9, 0.25]); light /= np.linalg.norm(light)
    yy, xx = np.mgrid[0:H, 0:W]
    for verts, col, uv, emis in sc.tris:
        rel = verts - cam
        cz = rel @ fwd
        if (cz < 0.02).any(): continue
        sx = W / 2 + (rel @ right) / cz * f; sy = H / 2 - (rel @ up) / cz * f
        x0, x1 = int(max(0, math.floor(sx.min()))), int(min(W - 1, math.ceil(sx.max())))
        y0, y1 = int(max(0, math.floor(sy.min()))), int(min(H - 1, math.ceil(sy.max())))
        if x0 > x1 or y0 > y1: continue
        d = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0])
        if abs(d) < 1e-9: continue
        px = xx[y0:y1 + 1, x0:x1 + 1] + 0.5; py = yy[y0:y1 + 1, x0:x1 + 1] + 0.5
        w1 = ((px - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (py - sy[0])) / d
        w2 = ((sx[1] - sx[0]) * (py - sy[0]) - (px - sx[0]) * (sy[1] - sy[0])) / d
        w0 = 1 - w1 - w2
        inside = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
        if not inside.any(): continue
        iz = w0 / cz[0] + w1 / cz[1] + w2 / cz[2]
        z = 1 / np.where(inside, iz, 1)
        n = np.cross(verts[1] - verts[0], verts[2] - verts[0]); nl = np.linalg.norm(n)
        n = n / nl if nl > 0 else np.array([0, 1, 0])
        if uv is None: shade = 0.55 + 0.45 * abs(n @ light)
        else: shade = 0.85
        c = np.broadcast_to(col * shade, inside.shape + (3,)).copy()
        if uv is not None and atlas is not None:
            u = (w0 * uv[0, 0] / cz[0] + w1 * uv[1, 0] / cz[1] + w2 * uv[2, 0] / cz[2]) * z
            v = (w0 * uv[0, 1] / cz[0] + w1 * uv[1, 1] / cz[1] + w2 * uv[2, 1] / cz[2]) * z
            ti = np.clip((v * atlas.shape[0]).astype(int), 0, atlas.shape[0] - 1); tj = np.clip((u * atlas.shape[1]).astype(int), 0, atlas.shape[1] - 1)
            tex = atlas[ti, tj]
            inside &= tex[..., 3] > 0.5
            c = c * tex[..., :3] * 1.15
        dist = z
        fog = 1 - np.exp(-dist * fog_density)
        fogc = bg[y0:y1 + 1, x0:x1 + 1]
        c = c * (1 - fog[..., None]) + fogc * fog[..., None]
        zb = zbuf[y0:y1 + 1, x0:x1 + 1]
        m = inside & (z < zb)
        zb[m] = z[m]
        img[y0:y1 + 1, x0:x1 + 1][m] = c[m]
    # particles: depth-tested soft dots, glows added
    glow = np.zeros((H, W, 3))
    for pos, rad, col, alpha, isglow in sc.parts:
        rel = np.asarray(pos) - cam; cz = rel @ fwd
        if cz < 0.05: continue
        sx = W / 2 + (rel @ right) / cz * f; sy = H / 2 - (rel @ up) / cz * f
        r = max(0.6, rad / cz * f)
        x0, x1 = int(max(0, sx - r * 3)), int(min(W - 1, sx + r * 3)); y0, y1 = int(max(0, sy - r * 3)), int(min(H - 1, sy + r * 3))
        if x0 > x1 or y0 > y1: continue
        px = xx[y0:y1 + 1, x0:x1 + 1] + 0.5; py = yy[y0:y1 + 1, x0:x1 + 1] + 0.5
        dd = np.sqrt((px - sx) ** 2 + (py - sy) ** 2) / r
        vis = zbuf[y0:y1 + 1, x0:x1 + 1] > cz
        fog = math.exp(-cz * fog_density * 0.8)
        if isglow:
            a = np.exp(-dd ** 2 * 0.8) * alpha * fog * vis
            glow[y0:y1 + 1, x0:x1 + 1] += a[..., None] * col
        else:
            a = np.clip(1.6 - dd, 0, 1) * alpha * fog * vis
            reg = img[y0:y1 + 1, x0:x1 + 1]
            reg[:] = reg * (1 - a[..., None]) + col * a[..., None]
    img = np.clip(img + glow, 0, 1)
    out = Image.fromarray((img * 255).astype(np.uint8))
    # god rays: soft bright streaks from the top
    return out

def label(im, title, sub, tag):
    W2, H2 = im.size
    canvas = Image.new('RGB', (W2, H2 + 62), (22, 30, 36))
    canvas.paste(im, (0, 0))
    d = ImageDraw.Draw(canvas)
    try:
        fb = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 22)
        fs = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 14)
    except Exception:
        fb = fs = ImageFont.load_default()
    d.text((14, H2 + 6), title, fill=(240, 240, 235), font=fb)
    d.text((14, H2 + 36), sub, fill=(200, 210, 210), font=fs)
    tw = d.textlength(tag, font=fs)
    d.rectangle((W2 - tw - 16, 0, W2, 20), fill=(30, 40, 48))
    d.text((W2 - tw - 8, 2), tag, fill=(190, 200, 200), font=fs)
    return canvas
