"""Offline preview of vehicles, drawn the way VehicleRenderer draws them in game: VehicleMesh's boxes with the mod's
vehicle textures (tiled once per block, or fit once per face), cut out by their alpha, tinted by the design's paints.

  java ... dev.primordia.core.VehicleMeshExport > pieces.txt
  python3 render.py OUT_DIR pieces.txt VEHICLE_TEXTURES VANILLA_TEXTURES

VANILLA_TEXTURES holds grass_block_top, dirt_path_top and water_still from the Minecraft client jar, for the ground.
Writes one PNG per sample, plus 00-all-vehicles.png and 00-parts.png contact sheets.
"""
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

FIT = {'BANNER', 'CREST', 'GLOW', 'WHEEL', 'GEAR', 'CRATE', 'SHIELD'}
DISC = {'WHEEL', 'GEAR', 'SHIELD'}
TEXFILE = {r: r.lower() for r in ['PAINT', 'HULL', 'ACCENT', 'CLOTH', 'BANNER', 'CREST', 'WOOD', 'DARK_WOOD', 'IRON', 'PLATE',
                                   'DIAMOND', 'COPPER', 'REDSTONE', 'WHEEL', 'GEAR', 'CRATE', 'ROPE', 'STONE', 'SACK', 'SHIELD', 'GOLD']}
TEXFILE['GLOW'] = 'lantern'

_cache = {}
VT = VANILLA = None


def tex(name, tint=None, vanilla=False):
    k = (name, tint, vanilla)
    if k not in _cache:
        a = np.array(Image.open(f'{VANILLA if vanilla else VT}/{name}.png').convert('RGBA'))
        if vanilla:
            a = a[:a.shape[1]]
        a = a.astype(np.float32)
        if tint is not None:
            a[..., :3] *= np.array([(tint >> 16) & 255, (tint >> 8) & 255, tint & 255]) / 255
        _cache[k] = a
    return _cache[k]


def load(path):
    vs = {}
    cur = None
    for ln in open(path):
        if ln.startswith('#'):
            _, n, p, a, dom = ln.split()
            cur = vs[n] = {'paint': int(p, 16), 'accent': int(a, 16), 'sea': dom == 'SEA', 'pieces': []}
        elif ln.strip():
            v = ln.split()
            cur['pieces'].append(([float(x) for x in v[:6]], v[6], float(v[7]), float(v[8]), float(v[9])))
    return vs


def tint(v, role):
    if role in ('PAINT', 'HULL', 'BANNER', 'SHIELD'):
        return v['paint']
    if role in ('ACCENT', 'CLOTH'):
        return v['accent']
    if role == 'CREST':
        return 0xFFFFFF ^ v['paint']
    return None


def axes(turn, roll, yaw=0.0):
    """Box axes after a turn about x, a roll about z, then a yaw about y (VehicleRenderer.box)."""
    c, s = np.cos(turn), np.sin(turn)
    ax, ay, az = np.array([1, 0, 0.]), np.array([0, c, s]), np.array([0, -s, c])
    cr, sr = np.cos(roll), np.sin(roll)
    rz = np.array([[cr, -sr, 0], [sr, cr, 0], [0, 0, 1.]])
    cy, sy = np.cos(yaw), np.sin(yaw)
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    m = ry @ rz
    return m @ ax, m @ ay, m @ az


# Per face axis: which box axes carry u and v (v runs down the texture).
UVAX = {0: (2, 1), 1: (0, 2), 2: (0, 1)}


def faces(piece):
    (x, y, z, hx, hy, hz), role, turn, roll, yaw = piece
    A = axes(turn, roll, yaw)
    h = (hx, hy, hz)
    C = np.array([x, y, z])
    fit = role in FIT
    for axis in range(3):
        if role in DISC and axis != 0:
            continue
        ua, va = UVAX[axis]
        for sign in (-1, 1):
            c = C + sign * A[axis] * h[axis]
            du, dv = A[ua] * h[ua], A[va] * h[va]
            P = np.array([c - du + dv, c + du + dv, c + du - dv, c - du - dv])  # top-left, top-right, bottom-right, bottom-left
            us, vs = (1.0, 1.0) if fit else (max(2 * h[ua], 1 / 16), max(2 * h[va], 1 / 16))
            if axis == 1:
                UV = np.array([[0, 0], [us, 0], [us, vs], [0, vs]])
            else:
                UV = np.array([[0, 0], [us, 0], [us, vs], [0, vs]])
            yield P, UV, A[axis] * sign, fit


class Canvas:
    def __init__(self, W, H, yaw, pitch, scale, cx, cy, sky=((150, 196, 250), (210, 230, 252))):
        self.W, self.H, self.scale, self.cx, self.cy = W, H, scale, cx, cy
        ya, pa = np.radians(yaw), np.radians(pitch)
        self.R = np.array([[1, 0, 0], [0, np.cos(pa), -np.sin(pa)], [0, np.sin(pa), np.cos(pa)]]) @ \
            np.array([[np.cos(ya), 0, np.sin(ya)], [0, 1, 0], [-np.sin(ya), 0, np.cos(ya)]])
        g = np.linspace(0, 1, H)[:, None, None]
        top, bot = np.array(sky[0], np.float32) / 255, np.array(sky[1], np.float32) / 255
        self.img = np.broadcast_to(top * (1 - g) + bot * g, (H, W, 3)).copy()
        self.zb = np.full((H, W), -1e9, np.float32)
        self.light = np.array([0.35, 0.9, 0.45])
        self.light /= np.linalg.norm(self.light)

    def project(self, P):
        Q = (self.R @ P.T).T
        return np.stack([self.cx + Q[:, 0] * self.scale, self.cy - Q[:, 1] * self.scale], 1), -Q[:, 2]

    def quad(self, P, UV, T, n, fit=False, bright=False, cull=True, shadow=None):
        if cull and (self.R @ n)[2] > 0 and not fit:
            return
        pts, depth = self.project(P)
        W, H = self.W, self.H
        x0, x1 = int(max(0, pts[:, 0].min())), int(min(W, pts[:, 0].max() + 2))
        y0, y1 = int(max(0, pts[:, 1].min())), int(min(H, pts[:, 1].max() + 2))
        if x0 >= x1 or y0 >= y1:
            return
        X, Y = np.meshgrid(np.arange(x0, x1) + 0.5, np.arange(y0, y1) + 0.5)
        if bright:
            k = 1.0
        else:
            nn = n / max(1e-9, np.linalg.norm(n))
            k = 0.5 + 0.42 * max(0.0, float(np.dot(nn, self.light))) + 0.08 * abs(nn[1])
            if (self.R @ n)[2] > 0:  # a cut-out face seen from behind: the far side, in shade
                k *= 0.85
        th, tw = T.shape[0], T.shape[1]
        for tri in ((0, 1, 2), (0, 2, 3)):
            t = list(tri)
            a, b, c = pts[t]
            z3 = depth[t]
            uv = UV[t]
            d = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
            if abs(d) < 1e-9:
                continue
            l1 = ((b[1] - c[1]) * (X - c[0]) + (c[0] - b[0]) * (Y - c[1])) / d
            l2 = ((c[1] - a[1]) * (X - c[0]) + (a[0] - c[0]) * (Y - c[1])) / d
            l3 = 1 - l1 - l2
            m = (l1 >= -1e-6) & (l2 >= -1e-6) & (l3 >= -1e-6)
            if not m.any():
                continue
            z = l1 * z3[0] + l2 * z3[1] + l3 * z3[2]
            u = l1 * uv[0, 0] + l2 * uv[1, 0] + l3 * uv[2, 0]
            w = l1 * uv[0, 1] + l2 * uv[1, 1] + l3 * uv[2, 1]
            if fit:
                px = np.clip((u * tw).astype(int), 0, tw - 1)
                py = np.clip((w * th).astype(int), 0, th - 1)
            else:
                px = (np.floor((u % 1) * tw).astype(int)) % tw
                py = (np.floor((w % 1) * th).astype(int)) % th
            texel = T[py, px]
            sub = self.zb[y0:y1, x0:x1]
            if shadow is not None:
                r = np.hypot(u - 0.5, w - 0.5) * 2
                f = np.clip(1 - r, 0, 1) ** 0.7 * shadow
                self.img[y0:y1, x0:x1][m] *= (1 - f[m])[:, None]
                continue
            upd = m & (z > sub) & (texel[..., 3] >= 128)
            if not upd.any():
                continue
            sub[upd] = z[upd]
            self.img[y0:y1, x0:x1][upd] = np.clip(texel[upd][:, :3] / 255 * k, 0, 1)

    def ground(self, sea, g=7.0, road=True):
        if sea:
            T = tex('water_still', 0x3F76E4, vanilla=True)
            self.quad(np.array([[-g, 0.16, g], [g, 0.16, g], [g, 0.16, -g], [-g, 0.16, -g]]), np.array([[0, 0], [14, 0], [14, 14], [0, 14]], float),
                      T, np.array([0, 1, 0.]), cull=False)
        else:
            self.quad(np.array([[-g, 0, g], [g, 0, g], [g, 0, -g], [-g, 0, -g]]), np.array([[0, 0], [14, 0], [14, 14], [0, 14]], float),
                      tex('grass_block_top', 0x91BD59, vanilla=True), np.array([0, 1, 0.]), cull=False)
            if road:
                self.quad(np.array([[-1.5, 0.002, g], [1.5, 0.002, g], [1.5, 0.002, -g], [-1.5, 0.002, -g]]),
                          np.array([[0, 0], [3, 0], [3, 14], [0, 14]], float), tex('dirt_path_top', vanilla=True), np.array([0, 1, 0.]), cull=False)

    def shadow(self, hw, hl, y=0.004, k=0.45):
        self.quad(np.array([[-hw, y, hl], [hw, y, hl], [hw, y, -hl], [-hw, y, -hl]]), np.array([[0, 0], [1, 0], [1, 1], [0, 1]], float),
                  np.zeros((2, 2, 4), np.float32), np.array([0, 1, 0.]), fit=True, cull=False, shadow=k)

    def draw(self, v):
        for piece in v['pieces']:
            role = piece[1]
            T = tex(TEXFILE[role], tint(v, role))
            for P, UV, n, fit in faces(piece):
                self.quad(P, UV, T, n, fit=fit, bright=role == 'GLOW')

    def image(self, S):
        return Image.fromarray((self.img * 255).astype(np.uint8)).resize((self.W // S, self.H // S), Image.LANCZOS)


def bounds(v):
    pts = []
    for (x, y, z, hx, hy, hz), role, turn, roll, yaw in v['pieces']:
        A = axes(turn, roll, yaw)
        for sx in (-1, 1):
            for sy in (-1, 1):
                for sz in (-1, 1):
                    pts.append(np.array([x, y, z]) + sx * A[0] * hx + sy * A[1] * hy + sz * A[2] * hz)
    return np.array(pts)


def render(v, yaw=212, pitch=-24, W=640, H=480, S=2, ground=True, fill=0.78, sky=None, proj=None):
    """A vehicle framed to fill the picture, on grass or water. Pass a list as proj to get back a function from
    vehicle space to the picture's pixels."""
    pts = bounds(v)
    c = Canvas(W * S, H * S, yaw, pitch, 1, 0, 0, **({'sky': sky} if sky else {}))
    P = (c.R @ pts.T).T
    w, h = P[:, 0].max() - P[:, 0].min(), P[:, 1].max() - P[:, 1].min()
    scale = min(W * S * fill / w, H * S * fill / h)
    c.scale = scale
    c.cx = W * S / 2 - (P[:, 0].max() + P[:, 0].min()) / 2 * scale
    c.cy = H * S / 2 + (P[:, 1].max() + P[:, 1].min()) / 2 * scale
    if ground:
        c.ground(v['sea'])
        ext = np.abs(pts[:, [0, 2]]).max(0)
        c.shadow(min(ext[0], 1.6) + 0.25, min(ext[1], 2.6) + 0.25, y=0.164 if v['sea'] else 0.004, k=0.3 if v['sea'] else 0.42)
    c.draw(v)
    if proj is not None:
        def to_px(x, y, z):
            q, _ = c.project(np.array([[x, y, z]], float))
            return q[0, 0] / S, q[0, 1] / S
        proj.append(to_px)
    return c.image(S)


def font(size):
    for f in ('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'):
        try:
            return ImageFont.truetype(f, size)
        except OSError:
            pass
    return ImageFont.load_default()


def label(im, text, size=17):
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, im.width, size + 14], fill=(34, 26, 18))
    d.text((12, 7), text, fill=(242, 232, 210), font=font(size))
    return im


SAMPLES = {
    'rival-trade': 'Rival city: traders, in the city\'s colour',
    'rival-preach': 'Rival city: preachers',
    'rival-raid': 'Rival city: raiders',
    'rival-plain-trade': 'Before: traders',
    'rival-plain-preach': 'Before: preachers',
    'rival-plain-raid': 'Before: raiders',
    'cargo-wagon': 'Cargo wagon: 2 deck crates, engine at the rear; awning, lantern, bell',
    'war-wagon-ram': 'War wagon: ram at the front, plated sides, engine; shields, lantern',
    'catapult': 'Catapult cart: catapult on the deck; bunting',
    'skiff': 'Skiff: sail on the mast, deck crate; figurehead, lantern, shields',
    'legged-walker': 'Walker: legs, banner on the mast, diamond front, engine',
    'barge': 'Trade barge: sail, oars, 2 deck crates; awning, figurehead',
    'trade-cart': 'Trade cart: deck crate; figurehead, lantern, bunting',
    'war-barge': 'War barge: oars, banner mast, iron front, engine; shields',
    'catapult-thrown': 'Catapult cart, just thrown',
    'ram-skiff': 'Ram skiff: oars and a ram',
    'ram-barge': 'Ram barge: oars, ram and engine',
    'siege-wagon-a': 'Same parts, mounts A: crate at the rear, plated sides',
    'siege-wagon-b': 'Same parts, mounts B: crate on deck, plated front',
}
PARTS = [
    ('chassis-cart', 'Cart (chassis)'), ('chassis-wagon', 'Wagon (chassis)'), ('chassis-skiff', 'Skiff (chassis)'), ('chassis-barge', 'Barge (chassis)'),
    ('part-wheels-under-cart', 'Wheels, under (cart)'), ('part-wheels-under-wagon', 'Wheels, under (wagon)'), ('part-legs-under-wagon', 'Legs, under'),
    ('part-sail-mast-skiff', 'Sail, mast'), ('part-oars-sides-barge', 'Oars, sides'), ('part-cargo_crate-deck-cart', 'Cargo crate, deck'),
    ('part-cargo_crate-rear-cart', 'Cargo crate, rear rack'), ('part-banner_mast-mast-cart', 'Banner mast, mast'), ('part-ram-front-wagon', 'Ram, front'),
    ('part-catapult-deck-cart', 'Catapult, deck'), ('part-spring_engine-deck-wagon', 'Spring engine, deck'), ('part-spring_engine-rear-wagon', 'Spring engine, rear'),
    ('part-iron_plating-sides-cart', 'Iron plating, sides'), ('part-iron_plating-front-cart', 'Iron plating, front'),
    ('part-diamond_plating-sides-cart', 'Diamond plating, sides'), ('part-diamond_plating-front-skiff', 'Diamond plating, front (boat)'),
    ('trim-figurehead', 'Trim: figurehead'), ('trim-lantern', 'Trim: lantern'), ('trim-awning', 'Trim: awning'), ('trim-bunting', 'Trim: bunting'),
    ('trim-shields', 'Trim: shield row'), ('trim-bell', 'Trim: bell'),
]
PARTS += [('part-bolt_thrower-deck-cart', 'Bolt thrower, deck'), ('part-siege_tower-front-wagon', 'Siege tower, front')]
PARTS += [(f'engine-{k}{s}', f'City engine: {n}{t}') for k, n in (('ballista', 'ballista'), ('wall_catapult', 'wall catapult'), ('fire_pots', 'fire pots'))
          for s, t in (('', ''), ('-thrown', ', just shot'), ('-out', ', knocked out'))]


def main():
    global VT, VANILLA
    out, pieces, VT, VANILLA = sys.argv[1:5]
    vs = load(pieces)
    tiles = []
    for k, text in SAMPLES.items():
        im = render(vs[k])
        im.save(f'{out}/{k}.png')
        tiles.append(label(im.copy(), text))
    sheet = Image.new('RGB', (1920, 480 * ((len(tiles) + 2) // 3)))
    for i, t in enumerate(tiles):
        sheet.paste(t, ((i % 3) * 640, (i // 3) * 480))
    sheet.save(f'{out}/00-all-vehicles.png')

    ptiles = []
    for k, text in PARTS:
        im = render(vs[k], W=420, H=340, ground=False, fill=0.72, sky=((58, 52, 46), (92, 80, 66)))
        ptiles.append(label(im, text, 15))
    cols = 4
    ps = Image.new('RGB', (420 * cols, 340 * ((len(ptiles) + cols - 1) // cols)))
    for i, t in enumerate(ptiles):
        ps.paste(t, ((i % cols) * 420, (i // cols) * 340))
    ps.save(f'{out}/00-parts.png')


if __name__ == '__main__':
    main()
