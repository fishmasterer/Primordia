"""Weapons and ward shields, each drawn to the outline and size of the series it answers to. Real ones are small beside a cell: they
stand on its floor, and most can hang from a flank instead, where they are drawn against that wall."""
import copy, math
import moves
from drives import slant
from iron_and_dome import PLAIN
from metres import Draw

FLASH = {'do': 'glow', 'on': 'fire', 'from': 0.55, 'to': 1}
LIT = {'do': 'glow', 'on': 'shield', 'from': 0.45, 'to': 1}
TURNS = {'do': 'spin', 'on': 'shield', 'axis': 'y', 'to': 5}


class Arm(Draw):
    """Drawn from its own back end at z 0, and put in the middle of its cell."""

    def __init__(self, skin, long_, open_=None):
        super().__init__(skin, join=['down'], open_=open_)
        self.dz, self.lift, self.k = 4 - long_ / 2, 0.0, 1.0

    def b(self, x0, y0, z0, x1, y1, z1, mat, *how):
        k, x0, x1 = self.k, -x1, -x0  # each is written as seen from ahead of it
        return super().b(x0 * k, y0 * k + self.lift, 4 + (z0 + self.dz - 4) * k, x1 * k, y1 * k + self.lift, 4 + (z1 + self.dz - 4) * k, mat, *how)

    def rod(self, x, y, r, z0, z1, mat, *how):
        """A round bar along the part."""
        for w, h in ((0.94, 0.4), (0.72, 0.72), (0.4, 0.94)): self.b(x - r * w, y - r * h, z0, x + r * w, y + r * h, z1, mat, *how)
        return self

    def mouth(self, x, y, r, z, *how):  # what lights up as it fires
        return self.b(x - r, y - r, z - 0.06, x + r, y + r, z + 0.03, 'glow', FLASH, 'gun')

    def cut(self, x0, y0, z0, x1, y1, z1, mat, c=0.15, *how):
        """A bar with its long edges cut."""
        return self.b(x0 + c, y0, z0, x1 - c, y1, z1, mat, *how).b(x0, y0 + c, z0, x1, y1 - c, z1, mat, *how)

    def pad(self, r=0.6, z=None):
        """The round foot it is bolted down by."""
        z = self.long / 2 if z is None else z
        return self.b(-r, 0, z - r * 0.6, r, 0.12, z + r * 0.6, 'engine').b(-r * 0.6, 0, z - r, r * 0.6, 0.12, z + r, 'engine')

    def hangs(self):
        """The same against its left wall, or upside down under what is over it, where nothing is below to stand on."""
        s, own = self.s, self.s.boxes
        dx, low, high = 0.7 - min(b[0] for b in own), min(b[1] for b in own), max(b[4] for b in own)
        dy = (16 - low - high) / 2; out = []
        for b in own:
            c = copy.deepcopy(b)
            for i, by in ((0, dx), (3, dx), (1, dy), (4, dy)): c[i] = round(c[i] + by, 2)
            for h in c[7:]:
                if isinstance(h, dict) and 'at' in h: h['at'] = [round(h['at'][0] + dx, 2), round(h['at'][1] + dy, 2), h['at'][2]]
            out.append(c)
        near = [b for b in out if b[0] < 4 and b[6] != 'glow']
        mid = sorted((b[2] + b[5]) / 2 for b in near)[len(near) // 2]
        out.append([0, 5.6, round(mid - 1.4, 2), 2.4, 10.4, round(mid + 1.4, 2), 'engine'])
        s.join, all_, over = ['down', 'left', 'up'], list(range(len(own))), copy.deepcopy(own)
        for c in over:
            c[1], c[4] = round(16 - c[4], 2), round(16 - c[1], 2)
            for h in c[7:]:
                if isinstance(h, dict) and 'at' in h: h['at'][1] = round(16 - h['at'][1], 2)
        s.when(['left'], 'joined', out, all_, ['down']).when(['up'], 'joined', over, all_, ['down', 'left'])
        return self


# ---- ballistic -----------------------------------------------------------------------------------------------------------

def longthorn_a(d):  # one barrel in a square truss that ends in two prongs, a breech over it and a slug box set cornerwise at either side
    d.b(-0.3, 0.14, 0, 0.3, 0.7, 2, 'engine').rod(0, 0.42, 0.26, 2, 3.7, 'engine', 'gun').mouth(0, 0.42, 0.12, 3.7)
    for y in (0.08, 0.74): d.m(0.26, y, 0.15, 0.36, y + 0.08, 2.85, 'hull')
    d.loft([(2.85, -0.36, 0.36, 0.66, 0.82), (3.4, -0.36, 0.36, 0.64, 0.8), (3.85, -0.2, 0.2, 0.55, 0.7)], PLAIN, 'hull', 0.2).loft([(2.85, -0.36, 0.36, 0.08, 0.16), (3.4, -0.36, 0.36, 0.1, 0.18), (3.85, -0.2, 0.2, 0.2, 0.3)], PLAIN, 'hull', 0.2)
    slant(d, (0.31, 0.12, 2), (0.31, 0.76, 2.8), 6, 0.05, 'hull'); slant(d, (0.31, 0.76, 2), (0.31, 0.12, 2.8), 6, 0.05, 'hull')
    for z in (1.98, 2.4, 2.8): d.b(-0.36, 0.72, z, 0.36, 0.84, z + 0.07, 'hull')
    d.b(-0.45, 0.8, 0.1, 0.45, 1.24, 1.05, 'hull').m(0.4, 0.8, 0.1, 0.6, 1.1, 1.05, 'hull').m(0.29, 1.2, 0.15, 0.35, 1.33, 1, 'engine')
    for x in (-0.6, 0.6): d.rod(x, 0.86, 0.15, 0.05, 1.35, 'engine')
    for k in range(6): d.m(0.8 - 0.36 * (1 - abs(2 * k - 5) / 6), 0.17 + 0.127 * k, 0.12, 0.8 + 0.36 * (1 - abs(2 * k - 5) / 6), 0.3 + 0.127 * k, 2.05, 'trim')


def longthorn_b(d):  # a barrel in a braced beam, and two slug boxes set cornerwise
    d.b(-0.35, 0.55, 0, 0.35, 1.3, 4, 'engine').m(0.35, 0.45, 0, 0.5, 0.6, 4.5, 'hull').m(0.35, 1.3, 0, 0.5, 1.45, 4.7, 'hull').b(-0.4, 1.3, 0.2, 0.4, 1.42, 4, 'hull')
    for z in range(4): slant(d, (0.45, 0.6 if z % 2 else 1.3, 0.3 + z * 1.05), (0.45, 1.3 if z % 2 else 0.6, 1.35 + z * 1.05), 5, 0.06, 'hull')
    d.rod(0, 0.95, 0.3, 4, 4.8, 'hull', 'gun').rod(0, 0.95, 0.2, 4.8, 5, 'engine', 'gun').mouth(0, 0.95, 0.12, 5)
    for k, (x0, x1, y0, y1) in enumerate(((0.55, 0.95, 0.75, 1.05), (0.7, 1.2, 0.45, 1.15), (0.95, 1.34, 0.6, 0.95))): d.m(x0, y0, 0.05, x1, y1, 2.3, 'trim')
    d.b(-0.3, 1.42, 0.3, 0.3, 1.58, 0.9, 'engine').b(-0.5, 0.1, 1.3, 0.5, 0.45, 3.2, 'engine')


def longthorn_c(d):  # a square cage as long as the gun, a barrel down its middle, and swept slug boxes
    for y in (0.35, 1.35): d.m(0.38, y, 0, 0.56, y + 0.17, 5.05, 'hull')
    d.b(-0.42, 0.45, 0, 0.42, 1.4, 1.8, 'engine').rod(0, 0.93, 0.36, 1.8, 4.7, 'engine', 'gun').mouth(0, 0.93, 0.16, 4.72)
    for z in (0, 1.75, 3.1, 4.85): d.b(-0.56, 1.35, z, 0.56, 1.52, z + 0.2, 'trim').b(-0.56, 0.33, z, 0.56, 0.5, z + 0.2, 'trim').m(0.42, 0.45, z, 0.56, 1.4, z + 0.2, 'trim')
    slant(d, (0.5, 0.5, 3.2), (0.5, 1.3, 4.8), 7, 0.06, 'hull')
    for k in range(5): d.m(0.5 + 0.17 * k, 0.1 + 0.16 * k - (0.05 if k < 2 else 0), 0.45, 0.82 + 0.17 * k, 0.62 + 0.15 * k, 2.6, 'hull' if k % 2 else 'engine')
    d.b(-0.75, 0.05, 0.6, 0.75, 0.35, 2.8, 'engine')


def hammerfall_a(d):  # a pair of heavy lobes either side of one barrel
    d.m(0.4, 0.45, 0.1, 1.05, 1.45, 1.6, 'hull').m(0.95, 0.85, 0.1, 1.36, 1.5, 1.5, 'hull').m(0.5, 1.4, 0.3, 1.2, 1.6, 1.3, 'hull').m(0.45, 0.25, 0.2, 0.9, 0.5, 1.4, 'engine')
    d.rod(0, 0.65, 0.42, 0, 2, 'engine').rod(0, 0.65, 0.34, 2, 4.1, 'hull', 'gun').rod(0, 0.65, 0.4, 4, 4.33, 'trim', 'gun').mouth(0, 0.65, 0.16, 4.33)
    d.b(-0.14, 1.05, 1.5, 0.14, 1.4, 4.25, 'engine', 'gun').b(-0.2, 1.3, 0.3, 0.2, 1.78, 2, 'engine').b(-0.6, 0.1, 0.6, 0.6, 0.3, 2.5, 'engine')
    for z in (0.5, 1.05): d.m(1.34, 0.95, z, 1.4, 1.4, z + 0.2, 'trim')


def hammerfall_b(d):  # one great block, and two barrels one over the other
    d.loft([(0, -1.25, 1.25, 0.1, 1.85), (0.3, -1.39, 1.39, 0.05, 1.95), (1.5, -1.39, 1.39, 0.05, 1.95), (1.7, -1.2, 1.2, 0.15, 1.85)], [(0, 0.12, 0.25, 0.25), (0.12, 0.88, 0, 0), (0.88, 1, 0.25, 0.25)], 'hull')
    for y in (0.55, 1.42): d.rod(0, y, 0.36, -0.02, 0.1, 'engine').rod(0, y, 0.32, 1.7, 4.1, 'hull', 'gun').rod(0, y, 0.37, 4, 4.36, 'trim', 'gun').mouth(0, y, 0.15, 4.36)
    d.b(-0.12, 1.65, 1.7, 0.12, 1.92, 4.2, 'engine', 'gun').b(-0.1, 0.85, 1.7, 0.1, 1.12, 4.2, 'engine', 'gun').m(1.36, 0.3, 0.4, 1.45, 1.7, 0.8, 'trim')
    for y in (0.45, 0.95, 1.45): d.m(0.55, y, -0.04, 1.2, y + 0.12, 0.1, 'engine')


def hammerfall_c(d):  # a drum with fins round it, and one long barrel between two rails
    d.b(-1.15, 0.3, 0.2, 1.15, 1.4, 2.2, 'hull').b(-0.95, 0.1, 0.2, 0.95, 1.65, 2.2, 'hull').b(-0.6, 0.1, 0.1, 0.6, 1.85, 2.1, 'hull').rod(0, 0.8, 0.5, 0, 0.3, 'engine')
    d.m(1.05, 0.12, 0.35, 1.5, 1.1, 2, 'trim').m(0.7, 1.5, 0.5, 1.05, 1.95, 2.3, 'engine').rod(0, 0.75, 0.6, 2.2, 2.6, 'engine')
    d.rod(0, 0.75, 0.36, 2.6, 4.8, 'hull', 'gun').rod(0, 0.75, 0.4, 4.6, 4.98, 'engine', 'gun').mouth(0, 0.75, 0.17, 4.98)
    d.b(-0.2, 1.12, 2.1, 0.2, 1.95, 4.9, 'hull', 'gun').b(-0.23, 1.3, 2.9, 0.23, 1.85, 3.3, 'engine', 'gun').b(-0.23, 1.3, 4, 0.23, 1.85, 4.4, 'engine', 'gun').b(-0.15, 0.08, 2.2, 0.15, 0.4, 4.9, 'engine', 'gun')


def burr_a(d):  # a tall narrow sleeve with two barrels in it, and its magazine alongside
    d.cut(-0.94, 0.12, 0, -0.12, 1.28, 3.9, 'hull', 0.15).b(-0.8, 1.2, 0.3, -0.26, 1.32, 3.6, 'engine').b(-0.88, 0.05, 1.2, -0.05, 0.2, 3.4, 'engine')
    for y in (0.45, 0.92): d.rod(-0.53, y, 0.19, 3.85, 4.23, 'engine', 'gun').mouth(-0.53, y, 0.09, 4.23)
    for z in (0.5, 1.9, 3.3): d.b(-0.97, 0.3, z, -0.09, 1.12, z + 0.14, 'trim')
    d.cut(0.06, 0.15, 0.1, 0.94, 1.18, 2, 'trim', 0.18).b(-0.15, 0.4, 0.5, 0.1, 0.9, 1.7, 'engine')
    for k in range(4): d.b(0.9, 0.35 + 0.2 * k, 0.25, 0.97, 0.45 + 0.2 * k, 1.85, 'engine')


def burr_b(d):  # one deep rail with a slot down its roof, a slim box on one flank and a stepped one on the other
    d.b(-0.72, 0.15, 0, -0.42, 1.4, 4.9, 'hull').b(-0.16, 0.15, 0, 0.12, 1.4, 4.9, 'hull').b(-0.42, 0.1, 0, -0.16, 1.05, 4.75, 'engine').b(-0.38, 1.03, 0.6, -0.2, 1.1, 4.6, 'glow', FLASH, 'gun')
    d.loft([(0, -0.7, 0.1, 0.25, 0.4), (0.5, -0.7, 0.1, 0, 0.4), (4.8, -0.7, 0.1, 0, 0.4), (5, -0.6, 0, 0.1, 0.4)], PLAIN, 'engine', 0.15).b(-0.91, 0.28, 0.1, -0.7, 1.22, 4.75, 'hull')
    d.b(0.12, 0.27, 1.15, 0.55, 1.24, 4.85, 'trim').b(0.12, 0.25, 0, 0.91, 1.26, 1.2, 'hull')
    for k in range(6): d.b(0.12, 0.26, 1.3 + 0.62 * k, 0.57, 1.26, 1.36 + 0.62 * k, 'engine').b(-0.46, 1.36, 0.8 + 0.68 * k, -0.1, 1.45, 0.95 + 0.68 * k, 'engine')
    for y in (0.35, 0.62, 0.89, 1.16): d.b(-0.62, y, 4.86, -0.46, y + 0.13, 5, 'engine', 'gun').b(-0.12, y, 4.86, 0.04, y + 0.13, 5, 'engine', 'gun')


def burr_c(d):  # two deep ribbed rails with the slug's road between them, and a box over its breech
    d.m(0.45, 0.12, 0, 1.3, 1.35, 4.95, 'hull').m(0.6, 1.3, 0.1, 1.2, 1.5, 4.9, 'engine').m(1.28, 0.25, 0.1, 1.44, 1.05, 4.9, 'engine')
    for k in range(7): d.m(1.26, 0.18, 0.15 + 0.72 * k, 1.47, 1.2, 0.3 + 0.72 * k, 'trim')
    d.b(-0.45, 0.2, 0, 0.45, 0.8, 4.2, 'engine').b(-0.38, 0.78, 1.5, 0.38, 0.86, 4.5, 'glow', FLASH, 'gun').m(0.38, 0.3, 4.6, 1.2, 1.2, 5, 'engine', 'gun')
    d.b(-0.4, 0.8, 0, 0.4, 2.08, 1.5, 'hull').b(-0.42, 1.7, 0.3, 0.42, 1.85, 1.2, 'trim')


# ---- lasers --------------------------------------------------------------------------------------------------------------

def cinder(long_):  # a fat tube with an open lens, held by a curved shoulder of armour
    def draw(d):
        a, e = (0.2, 1.6) if long_ < 3 else (0.9, 2.4), long_
        d.rod(-0.2, 0.95, 0.6, 0, 0.15, 'engine').rod(-0.2, 0.95, 0.66, 0.15, e - 0.5, 'hull').rod(-0.2, 0.95, 0.7, e * 0.5, e * 0.5 + 0.2, 'trim').ring(-0.2, 0.95, 0.66, 0.66, e - 0.5 + 0, e, 0.12, 'trim')
        d.rod(-0.2, 0.95, 0.36, e - 0.5, e - 0.4, 'engine', 'gun').rod(-0.2, 0.95, 0.26, e - 0.42, e - 0.34, 'glow', FLASH, 'gun')
        d.b(0.45, 0.1, a[0], 1, 1.45, a[1], 'engine').b(0.95, 0.3, a[0] + 0.1, 1.16, 1.3, a[1] - 0.1, 'engine').b(0.25, 1.35, a[0], 0.85, 1.6, a[1], 'engine').b(-0.95, 0.03, a[0], 0.9, 0.3, a[1] + 0.3, 'engine')
        d.b(-1.14, 0.8, a[0], -0.8, 1.15, a[1] + 0.3, 'trim')
        if e > 3: d.b(-0.05, 1.5, e * 0.5, 0.25, 1.68, e - 0.7, 'engine')
    return draw


def cinder_c(d):  # wrapped in a square jacket, and drawn in to a smaller lens
    d.rod(-0.1, 0.95, 0.88, 0.05, 3.3, 'hull').rod(-0.1, 0.95, 0.75, 0, 0.1, 'engine')
    for z, r in ((3.3, 0.84), (3.8, 0.76), (4.3, 0.68)): d.rod(-0.1, 0.95, r, z, z + 0.5, 'hull', 'gun')
    d.ring(-0.1, 0.95, 0.6, 0.6, 4.8, 5, 0.1, 'trim').rod(-0.1, 0.95, 0.42, 4.75, 4.86, 'glow', FLASH, 'gun')
    d.b(-0.75, 1.3, 0.1, 0.8, 1.95, 3.3, 'engine').b(0.75, 0.15, 1, 1.2, 1.6, 3, 'engine').b(1.15, 0.3, 1.2, 1.43, 1.4, 2.8, 'trim').b(-1.43, 0.05, 2, -0.85, 1, 3.3, 'engine').rod(-1.15, 0.5, 0.26, 3.25, 3.45, 'glow').b(-0.7, 0, 0.6, 0.7, 0.15, 2.6, 'engine')


def singe(d):  # a tube lying in a tray whose lip runs out beyond it
    d.cut(-0.59, 0.03, 0, 0.59, 0.55, 2.3, 'hull', 0.08).rod(0, 0.66, 0.42, 0.05, 2.6, 'hull').rod(0, 0.66, 0.45, 1.1, 1.3, 'trim').rod(0, 0.66, 0.3, 2.6, 2.85, 'engine', 'gun').mouth(0, 0.66, 0.16, 2.86)
    d.b(-0.4, 0.12, 2.3, 0.4, 0.24, 3.3, 'engine').m(0.36, 0.18, 2.3, 0.52, 0.42, 3.2, 'engine').m(0.46, 0.36, 2.3, 0.58, 0.64, 2.95, 'engine').b(-0.18, 1.02, 0.4, 0.18, 1.12, 1.8, 'trim')


def flare(d):  # a drum across the mount, the lens out of one side of it and an armoured box at the other
    d.b(-1.15, 0.03, 0.4, 1.15, 0.2, 1.75, 'engine').b(-0.95, 0.4, 0.25, 0.2, 0.95, 1.2, 'hull').b(-0.9, 0.25, 0.45, 0.2, 1.08, 1, 'hull')
    d.rod(-0.35, 0.66, 0.42, 0, 1.6, 'hull').rod(-0.35, 0.66, 0.46, 1.25, 1.4, 'trim').rod(-0.35, 0.66, 0.34, 1.6, 2.02, 'engine', 'gun').mouth(-0.35, 0.66, 0.18, 2.05)
    d.loft([(0, 0.12, 0.95, 0.2, 0.95), (0.5, 0.12, 0.95, 0.15, 1.18), (1, 0.12, 0.95, 0.15, 1.15), (1.7, 0.12, 0.95, 0.15, 0.55)], PLAIN, 'hull', 0.15)
    slant(d, (-1.05, 0.25, 0.7), (-1.05, 0.85, 1.6), 5, 0.06, 'engine', False); d.b(0.93, 0.4, 0.5, 1.14, 0.85, 1, 'engine')


def scorch(d):  # a deep flat-sided tube standing over a scoop, with its works bolted on at one side
    d.cut(-0.77, 0.4, 0.1, -0.02, 1.75, 3.6, 'hull', 0.14).b(-0.8, 0.5, 2.7, 0, 1.7, 3, 'trim').b(-0.6, 0.3, 0, -0.18, 1.6, 0.12, 'engine')
    d.rod(-0.4, 1.42, 0.2, 3.6, 3.7, 'glow').rod(-0.4, 0.55, 0.26, 3.5, 3.75, 'engine', 'gun').mouth(-0.4, 0.55, 0.14, 3.77)
    d.b(-0.72, 0.15, 0.3, -0.08, 0.27, 4.2, 'engine').b(-0.82, 0.2, 0.3, -0.68, 0.5, 4.05, 'engine').b(-0.12, 0.2, 0.3, 0.02, 0.5, 4.05, 'engine').b(-0.75, 0, 0.9, 0.1, 0.18, 2.5, 'engine')
    d.b(0.05, 0.55, 0.3, 0.72, 1.6, 1.5, 'hull').b(0.05, 0.7, 1.5, 0.6, 1.5, 2.6, 'engine').b(0.7, 0.8, 0.5, 0.78, 1.4, 1.3, 'trim')
    for z in (0.7, 1.4, 2.1): d.b(-0.8, 0.8, z, -0.75, 1.4, z + 0.12, 'engine')


def blaze(d):  # a great lens on a turning ring, with one bent plate of armour
    d.rod(-0.2, 1.05, 0.72, 0.25, 2.4, 'hull').rod(-0.2, 1.05, 0.6, 0, 0.25, 'engine').rod(-0.2, 1.05, 0.62, 2.4, 4.1, 'hull').rod(-0.2, 1.05, 0.7, 3.3, 3.6, 'trim')
    d.ring(-0.2, 1.05, 0.62, 0.62, 4.1, 4.4, 0.1, 'engine').rod(-0.2, 1.05, 0.45, 4.08, 4.2, 'glow', FLASH, 'gun')
    d.b(0.4, 0.3, 0.7, 1.15, 1.45, 2.4, 'hull').b(0.45, 1.4, 0.8, 0.95, 1.8, 2.3, 'hull').b(1.1, 0.4, 0.8, 1.36, 1.2, 2.3, 'engine').b(-1.36, 1.05, 2.3, -0.8, 1.65, 3.3, 'engine').rod(-1.1, 1.35, 0.2, 3.3, 3.42, 'glow')
    d.b(-0.8, 0.12, 0.9, 0.8, 0.4, 2.2, 'engine').b(-0.95, 0.12, 1.1, 0.95, 0.22, 2, 'trim')


def sleeve(d, x0, y0, x1, y1, z0, z1, *how):  # an eight-sided case with a lens let into its end
    c = min(x1 - x0, y1 - y0) * 0.28
    d.cut(x0, y0, z0 + 0.12, x1, y1, z1 - 0.1, 'hull', c).cut(x0 + 0.1, y0 + 0.1, z0, x1 - 0.1, y1 - 0.1, z1, 'engine', c)
    return d.b(x0 + 0.24, y0 + 0.24, z1 - 0.02, x1 - 0.24, y1 - 0.24, z1 + 0.05, 'glow', FLASH, 'gun')


def quick_block(d, x0, x1, high, z0, z1):  # the works beside it, sloped at the front
    d.loft([(z0, x0, x1, 0.15, high), (z0 + (z1 - z0) * 0.55, x0, x1, 0.15, high), (z1, x0, x1, 0.15, high * 0.4)], PLAIN, 'trim', 0.2).b(x0 + 0.1, 0.4, z0 - 0.05, x1 - 0.1, high - 0.2, z0, 'engine')
    return d.rod((x0 + x1) / 2, 0.42, 0.13, z1, z1 + 0.25, 'engine')


def quickglass_a(d): sleeve(d, -0.02, 0.32, 1.07, 1.08, 0, 3.35); quick_block(d, -1.07, -0.06, 1.65, 0.1, 2).b(-0.9, 0.02, 0.8, 0.9, 0.3, 2, 'engine')


def quickglass_b(d): sleeve(d, -0.02, 0.18, 1.07, 0.94, 0, 3.35); sleeve(d, -0.02, 1.06, 1.07, 1.82, 0, 3.35); quick_block(d, -1.07, -0.06, 1.7, 0.1, 2).b(-0.9, 0.02, 0.8, 0.9, 0.2, 2, 'engine')


def quickglass_c(d): sleeve(d, 0.15, 0.15, 1.45, 1.92, 0, 5); quick_block(d, -0.6, 0.12, 1.65, 1.7, 3.7); quick_block(d, -1.45, -0.7, 1.65, 1.5, 3.4).b(-1.2, 0.02, 1.8, 1.2, 0.18, 3.4, 'engine')


# ---- particles -----------------------------------------------------------------------------------------------------------

def ghostwire(webs, half):  # long upright plates between two flanges, braced, and open at the front
    def draw(d):
        d.b(-half - 0.05, 0.1, 0, half + 0.25, 1.2, 0.15, 'hull').b(-half, 0.12, 0, half + 0.2, 0.32, 5, 'hull').b(-half + 0.1, 1.03, 0.1, half + 0.1, 1.2, 4.7, 'hull')
        for k in range(webs):
            x = 0.1 + (k - (webs - 1) / 2) * (2 * half - 0.3) / max(1, webs - 1) if webs > 1 else 0.1
            d.b(x - 0.1, 0.32, 0.15, x + 0.1, 1.03, 4.65, 'engine').b(x - 0.05, 0.4, 4.6, x + 0.05, 0.95, 4.75, 'glow', FLASH, 'gun')
        for k in range(4): slant(d, (half, 0.4 if k % 2 else 0.95, 0.4 + k * 1.05), (half, 0.95 if k % 2 else 0.4, 1.4 + k * 1.05), 5, 0.05, 'trim')
        d.b(-half - 0.45, 0.25, 0.9, -half + 0.05, 0.95, 2.4, 'hull').b(-half - 0.3, 0.35, 2.4, -half, 0.75, 2.7, 'engine').b(-0.5, 0, 1.4, 0.7, 0.14, 2.9, 'engine')
        for k in range(4): d.b(-half - 0.49, 0.35, 1 + 0.36 * k, -half - 0.43, 0.9, 1.12 + 0.36 * k, 'engine')
    return draw


def ghostwire_c(d):  # a tall square cage of wires, crossed on every face
    d.b(-0.72, 0.18, 0.1, 0.72, 1.92, 4.6, 'engine')
    for x in (0.7,):
        for y in (0.05, 1.82): d.m(x, y, 0, 0.88, y + 0.2, 5.05, 'hull')
    for z in (0, 0.8, 2.3, 3.8): d.m(0.74, 0.2, z, 0.9, 1.88, z + 0.16, 'trim').b(-0.8, 1.88, z, 0.8, 2.04, z + 0.16, 'trim')
    for a, b_ in ((0.9, 2.3), (2.4, 3.8)): slant(d, (0.8, 0.25, a), (0.8, 1.85, b_), 7, 0.06, 'hull'); slant(d, (0.8, 1.85, a), (0.8, 0.25, b_), 7, 0.06, 'hull')
    for x in (-0.42, 0, 0.42): d.b(x - 0.1, 0.25, 4.5, x + 0.1, 1.85, 5, 'hull', 'gun').b(x + 0.12, 0.3, 4.6, x + 0.28, 1.8, 4.72, 'glow', FLASH, 'gun')


def undertow(half):  # a humped back running down to a long blunt snout
    def draw(d):
        d.loft([(0, -half * 0.8, half * 0.8, 0.6, 1.6), (0.4, -half * 0.85, half * 0.85, 0.45, 1.68), (1.5, -half * 0.85, half * 0.85, 0.3, 1.66), (2.1, -half * 0.8, half * 0.8, 0.2, 1.3)], [(0, 0.8, 0, 0), (0.8, 1, 0.12, 0.12)], 'trim', 0.2)
        d.loft([(0.3, -half, half, 0.55, 1.25), (1.4, -half, half, 0.12, 1.3), (2.8, -half * 0.96, half * 0.96, 0.05, 1.15)], PLAIN, 'hull', 0.2)
        d.loft([(2.8, -half * 0.92, half * 0.92, 0.08, 1.15), (4.6, -half * 0.68, half * 0.68, 0.2, 0.92)], PLAIN, 'hull', 0.2)
        d.b(-half * 0.5, 0.36, 4.5, half * 0.5, 0.76, 4.64, 'glow', FLASH, 'gun').m(half * 0.6, 0.18, 4.5, half * 0.7, 0.94, 4.7, 'engine', 'gun').b(-half * 0.6, 0.84, 4.5, half * 0.6, 0.94, 4.7, 'engine', 'gun').b(-half * 0.6, 0.18, 4.5, half * 0.6, 0.28, 4.7, 'engine', 'gun')
        for k in range(3): d.m(half - 0.02, 0.62 + 0.2 * k, 0.6 + 0.15 * k, half + 0.05, 0.7 + 0.2 * k, 2.1, 'engine')
        slant(d, (half, 0.2, 1.1), (half, 1.25, 2.3), 6, 0.06, 'trim'); d.m(half * 0.3, 1.1, 2.5, half * 0.45, 1.3, 3.2, 'engine').b(-half * 0.4, 1.12, 3, half * 0.4, 1.24, 3.3, 'engine')
    return draw


def undertow_c(d):  # one smooth casing, wires bristling from its tail
    d.loft([(0.45, -1, 1, 0.12, 1.75), (1, -1.1, 1.1, 0, 1.88), (3, -1.1, 1.1, 0, 1.85), (4.8, -0.82, 0.82, 0.22, 1.62)], [(0, 0.12, 0.25, 0.25), (0.12, 0.88, 0, 0), (0.88, 1, 0.25, 0.25)], 'hull', 0.2)
    d.ring(0, 0.92, 0.8, 0.72, 4.75, 4.95, 0.12, 'trim', cut=0.16).b(-0.6, 0.35, 4.72, 0.6, 1.45, 4.85, 'glow', FLASH, 'gun')
    for y in (0.35, 0.75, 1.15, 1.5):
        for x in (0.2, 0.6): d.m(x, y, 0, x + 0.12, y + 0.12, 0.5, 'engine')
    for z in (1.4, 2.9): d.loft([(z, -1.13, 1.13, -0.0, 1.9), (z + 0.12, -1.13, 1.13, 0, 1.9)], [(0, 0.12, 0.25, 0.25), (0.12, 0.88, 0, 0), (0.88, 1, 0.25, 0.25)], 'trim')


def riptide(w, h, long_):  # a plain long box in a deeper sleeve
    def draw(d):
        x = w / 2 - 0.08
        d.cut(-x, 0.3, 0, x, h, long_ - 0.05, 'hull', 0.07).cut(-w / 2, 0.02, 0.05, w / 2, h * 0.36, long_ - 0.02, 'engine', 0.1).b(-x + 0.14, h * 0.42, long_ - 0.08, x - 0.14, h - 0.16, long_, 'glow', FLASH, 'gun')
        d.b(-x - 0.03, 0.3, 0.55, x + 0.03, h + 0.04, 0.7, 'trim').b(-x + 0.05, h * 0.62, long_ - 0.05, x - 0.05, h * 0.68, long_ + 0.03, 'engine', 'gun')
        for k in range(4): d.m(w / 2 - 0.03, 0.08, 0.9 + (long_ - 1.4) * k / 3.3, w / 2 + 0.04, h * 0.4, 1.05 + (long_ - 1.4) * k / 3.3, 'trim')
        d.b(-x + 0.2, 0.2, -0.06, x - 0.2, h - 0.2, 0.02, 'engine').m(x - 0.02, h * 0.6, long_ * 0.62, x + 0.04, h * 0.75, long_ * 0.8, 'engine')
    return draw


def riptide_c(d):  # a tall plain box over a skirt of panels, its stern a sleeve cut from the rest, with three ports ahead
    d.b(-0.8, 0.45, 0.88, 0.8, 1.86, 4.95, 'hull').b(-0.74, 0.4, 0.8, 0.74, 1.8, 0.88, 'engine').b(-0.84, 0.05, 0, 0.84, 1.55, 0.8, 'hull').m(0.35, 1.5, 0, 0.84, 1.88, 0.8, 'hull').b(-0.35, 1.5, 0, 0.35, 1.7, 0.45, 'engine')
    d.cut(-0.86, 0.02, 0.9, 0.86, 0.45, 5, 'engine', 0.12)
    for k in range(5): d.m(0.82, 0.05, 1.05 + 0.8 * k, 0.92, 0.42, 1.15 + 0.8 * k, 'hull')
    for x, y in ((0, 1.35), (-0.36, 0.78), (0.36, 0.78)): d.b(x - 0.25, y - 0.2, 4.9, x + 0.25, y + 0.2, 4.98, 'glow', FLASH, 'gun')
    d.m(0.79, 0.6, 3.15, 0.82, 1.55, 3.45, 'engine').m(0.79, 0.52, 2, 0.84, 0.7, 3, 'trim')
    for k in range(5): d.m(0.79, 1.05 + 0.1 * k, 4.3, 0.82, 1.1 + 0.1 * k, 4.7, 'engine')
    d.b(-0.6, 1.85, 2.6, 0.6, 1.9, 3.1, 'trim').m(0.3, 1.85, 4.1, 0.55, 1.9, 4.3, 'engine')


# ---- missiles ------------------------------------------------------------------------------------------------------------

def caps(d, at, r, z, square=False):  # the lids of its tubes
    for x, y in at:
        if square: d.b(x - r, y - r, z, x + r, y + r, z + 0.16, 'trim', 'gun')
        else: d.rod(x, y, r, z, z + 0.16, 'trim', 'gun')
        d.b(x - r * 0.45, y - r * 0.45, z + 0.14, x + r * 0.45, y + r * 0.45, z + 0.2, 'glow', FLASH, 'gun')
    return d


def longwing_a(d):  # six square tubes strapped together
    for x in (-0.71, 0, 0.71):
        for y in (0.42, 1.08): d.cut(x - 0.33, y - 0.31, 0, x + 0.33, y + 0.31, 3.05, 'hull', 0.1)
    for z in (0.75, 2.2): d.b(-1.08, 0.2, z, 1.08, 1.3, z + 0.22, 'engine')
    d.b(-0.8, 0, 0.6, 0.8, 0.2, 2.6, 'engine'); caps(d, [(x, y) for x in (-0.71, 0, 0.71) for y in (0.42, 1.08)], 0.27, 3.03)


def longwing_b(d):  # a small tube in a tray between two tall slabs
    d.m(0.95, 0.22, 0, 1.77, 1.95, 4.05, 'hull').m(0.92, 0.18, 0.55, 1.8, 1.98, 0.85, 'trim').cut(-0.42, 0.62, 0.3, 0.42, 1.42, 3.6, 'hull', 0.12).b(-1, 0.05, 0.7, 1, 0.62, 2.9, 'engine').b(-0.45, 0.6, 0.8, 0.45, 1.46, 1.05, 'trim')
    caps(d, [(x, y) for x in (-1.36, 1.36) for y in (0.66, 1.5)], 0.33, 4.03); caps(d, [(0, 1.02)], 0.3, 3.58)


def longwing_c(d):  # two great slabs side by side
    d.m(0.2, 0.08, 0, 1.26, 2.26, 5.4, 'hull').m(0.17, 0.05, 4, 1.29, 2.29, 4.8, 'trim').b(-0.2, 0.25, 0.8, 0.2, 1.9, 4.4, 'engine').b(-0.7, 0, 1.4, 0.7, 0.1, 3.8, 'engine').m(1.24, 0.8, 1, 1.3, 1.5, 2.6, 'engine')
    caps(d, [(x, y) for x in (-0.73, 0.73) for y in (0.65, 1.68)], 0.42, 5.38)


def lattice(d, w, y, z0, z1):  # crossed straps over a roof
    for a, b_ in (((-w, z0), (w, z1)), ((w, z0), (-w, z1))):
        for k in range(8): t, u = k / 8, (k + 1) / 8; x0, x1 = sorted((a[0] + (b_[0] - a[0]) * t, a[0] + (b_[0] - a[0]) * u)); d.b(x0 - 0.05, y, a[1] + (b_[1] - a[1]) * t, x1 + 0.05, y + 0.07, a[1] + (b_[1] - a[1]) * u, 'engine')


def wasp_a(d):  # six thin tubes in a row under a strapped lid
    at = [(-1.12 + 0.448 * k, 0.56) for k in range(6)]
    for x, y in at: d.rod(x, y, 0.21, 0.05, 2.45, 'trim')
    d.loft([(0.2, -1.05, 1.05, 0.02, 0.5), (2.3, -1.05, 1.05, 0.02, 0.5)], [(0, 0.5, 0.45, 0.45), (0.5, 1, 0.1, 0.1)], 'engine').b(-0.95, 0.6, 0.2, 0.95, 0.95, 2.3, 'hull'); lattice(d, 0.85, 0.94, 0.3, 2.2)
    d.m(0.95, 0.35, 0.2, 1.3, 0.8, 0.45, 'hull').m(0.95, 0.35, 2, 1.3, 0.8, 2.25, 'hull'); caps(d, at, 0.17, 2.4)


def wasp_b(d):  # five tubes, three under two, in a frame with sloping sides
    at = [(-0.8, 0.8), (0, 0.8), (0.8, 0.8), (-0.4, 1.57), (0.4, 1.57)]
    for x, y in at: d.rod(x, y, 0.3, 0, 3.25, 'trim')
    for z in (0.35, 2.5): d.loft([(z, -1.35, 1.35, 0.35, 1.98), (z + 0.45, -1.35, 1.35, 0.35, 1.98)], [(0, 0.4, 0, 0), (0.4, 0.7, 0.25, 0.25), (0.7, 1, 0.5, 0.5)], 'hull')
    d.loft([(0.4, -1.1, 1.1, 0.02, 0.4), (2.9, -1.1, 1.1, 0.02, 0.4)], [(0, 0.5, 0.4, 0.4), (0.5, 1, 0, 0)], 'engine').m(1.25, 0.6, 0.35, 1.45, 1.05, 2.95, 'engine').b(-0.75, 1.75, 0.6, 0.75, 1.93, 2.7, 'hull'); lattice(d, 0.7, 1.92, 0.6, 2.7); caps(d, at, 0.24, 3.2)


def wasp_c(d):  # four fat tubes in a flat strapped raft
    at = [(-1.26 + 0.84 * k, 0.6) for k in range(4)]
    for x, y in at: d.rod(x, y, 0.38, 0, 4.5, 'trim')
    d.b(-1.78, 0.05, 0.5, 1.78, 1.12, 4, 'hull').m(1.7, 0.05, 1.2, 1.84, 1.2, 1.5, 'engine').m(1.7, 0.05, 2.9, 1.84, 1.2, 3.2, 'engine'); lattice(d, 1.5, 1.12, 0.7, 3.8); caps(d, at, 0.32, 4.46)


def lurker_a(d):  # a smooth crate with six square lids
    d.cut(-1.15, 0.05, 0, 1.15, 1.55, 3.1, 'hull', 0.2).m(1.12, 0.35, 0.6, 1.19, 1.2, 2.6, 'engine').b(-0.95, 0.2, 3.05, 0.95, 1.4, 3.18, 'engine'); caps(d, [(x, y) for x in (-0.68, 0, 0.68) for y in (0.45, 1.13)], 0.31, 3.16, True)
    for x in (-0.6, 0.6): d.b(x - 0.12, 1.5, 2.8, x + 0.12, 1.62, 3.15, 'trim')


def lurker_b(d):  # wider at its foot: three lids under two
    d.loft([(0, -1.45, 1.45, 0.05, 2), (3.9, -1.45, 1.45, 0.05, 2)], [(0, 0.1, 0.18, 0.18), (0.1, 0.42, 0, 0), (0.42, 0.6, 0.18, 0.18), (0.6, 0.9, 0.38, 0.38), (0.9, 1, 0.55, 0.55)], 'hull')
    d.b(-1, 0.2, 3.85, 1, 1.85, 3.98, 'engine'); caps(d, [(-0.9, 0.55), (0, 0.55), (0.9, 0.55), (-0.45, 1.4), (0.45, 1.4)], 0.4, 3.96, True); d.m(1.3, 0.9, 1.2, 1.38, 1.3, 2.8, 'engine').b(-0.8, 1.96, 0.8, 0.8, 2.06, 1, 'trim').b(-0.8, 1.96, 3, 0.8, 2.06, 3.2, 'trim')


def lurker_c(d):  # the longest crate, with four round lids
    d.cut(-1.35, 0.05, 0, 1.35, 2.26, 4.8, 'hull', 0.28).m(1.32, 0.8, 1.2, 1.39, 1.5, 4, 'engine').b(-1.15, 0.2, 4.75, 1.15, 2.1, 4.95, 'engine').cut(-1.4, 0, 4.5, 1.4, 2.32, 4.65, 'trim', 0.3); caps(d, [(x, y) for x in (-0.6, 0.6) for y in (0.62, 1.7)], 0.48, 4.95)


def barb(w, h, long_):  # a case with cut corners, six lids sunk in its end, and a rail under it
    def draw(d):
        d.cut(-w / 2, 0.22, 0.1, w / 2, h, long_ - 0.15, 'hull', 0.2).b(-w * 0.38, 0, 0.3, w * 0.38, 0.25, long_ - 0.4, 'engine').b(-w / 2 + 0.2, 0.4, 0, w / 2 - 0.2, h - 0.2, 0.12, 'engine')
        d.ring(0, (h + 0.22) / 2, w / 2, (h - 0.22) / 2, long_ - 0.2, long_, 0.12, 'trim', cut=0.2)
        caps(d, [(x * w * 0.3, 0.22 + (h - 0.22) * y) for x in (-1, 0, 1) for y in (0.28, 0.72)], min(w * 0.125, (h - 0.22) * 0.19), long_ - 0.2)
        for z in (0.5, long_ - 0.9): d.b(-w / 2 + 0.25, h - 0.03, z, w / 2 - 0.25, h + 0.05, z + 0.15, 'trim')
    return draw


# ---- what stills a ship's works --------------------------------------------------------------------------------------------

def hush(across, up, deep, z):  # a wall of square plates out in front of a squat pod
    def draw(d):
        s = 0.74 if across < 4 else 0.75
        for i in range(across):
            for j in range(up):
                x, y = (i - (across - 1) / 2) * (s + 0.03), 0.2 + 0.375 + j * 0.78
                d.b(x - s / 2, y - 0.36, z, x + s / 2, y + 0.36, z + deep, 'trim', 'gun').b(x - 0.22, y - 0.22, z + deep - 0.02, x + 0.22, y + 0.22, z + deep + 0.04, 'glow', FLASH, 'gun').rod(x, y, 0.27, z - 0.3, z, 'engine')
        w = across * (s + 0.03) / 2 - 0.2
        d.b(-w, 0.85, z - 0.4, w, 1.05, z - 0.25, 'engine').b(-0.12, 0.7, 0.8, 0.12, 1.2, z - 0.3, 'engine').loft([(0, -0.45, 0.45, 0.6, 1.2), (0.3, -0.5, 0.5, 0.45, 1.5), (1.1, -0.5, 0.5, 0.35, 1.5)], PLAIN, 'hull', 0.2)
        d.b(-0.35, 0.1, 0.8, 0.35, 0.6, z - 0.5, 'hull').rod(0, 0.5, 0.35, 1, 1.5, 'engine')
    return draw


def hush_c(d):  # six flared horns on a braced frame, a long pod behind them
    for x in (-1, 0, 1):
        for y in (0.52, 1.36): d.b(x - 0.42, y - 0.36, 2.2, x + 0.42, y + 0.36, 3.5, 'trim').ring(x, y, 0.47, 0.4, 3.5, 4.25, 0.1, 'trim', cut=0.05).b(x - 0.32, y - 0.26, 3.48, x + 0.32, y + 0.26, 3.58, 'glow', FLASH, 'gun')
    d.b(-1.2, 0.35, 1.9, 1.2, 1.55, 2.2, 'engine').loft([(0, -1.2, 1.2, 0.5, 1.1), (0.3, -1.25, 1.25, 0.4, 1.35), (0.9, -1.25, 1.25, 0.35, 1.35)], PLAIN, 'hull', 0.2).b(-0.4, 0.3, 0.9, 0.4, 1, 1.95, 'engine'); slant(d, (0.6, 0.6, 0.9), (1, 1.2, 2), 5, 0.07, 'engine')


def numbfin(half, dish, back, y0, y1, long_, dome=False):  # a wide flat box behind a round dish
    def draw(d):
        m = dish + 0.0
        d.b(-half, y0, 0, half, y1, back + 0.1, 'trim').b(-half * 0.65, y1, 0.15, half * 0.65, y1 + 0.12, back - 0.1, 'engine').b(-half * 0.6, y0 + 0.15, -0.05, half * 0.6, y1 - 0.12, 0.02, 'engine').b(-half * 0.8, 0.1, back * 0.5, half * 0.8, y0, back + 0.1, 'hull')
        d.rod(0, m, dish * 0.9, back, back + 0.2, 'hull').rod(0, m, dish, back + 0.2, long_ - 0.12, 'hull', 'gun').ring(0, m, dish, dish, long_ - 0.15, long_, 0.12, 'engine')
        if dome: d.rod(0, m, dish * 0.8, long_ - 0.14, long_ + 0.05, 'glow', FLASH, 'gun')
        else: d.rod(0, m, dish * 0.82, long_ - 0.14, long_ - 0.06, 'hull', 'gun').rod(0, m, dish * 0.3, long_ - 0.08, long_ + 0.02, 'glow', FLASH, 'gun')
    return draw


def numbfin_c(d):  # an oval drum, hollow and lit from within
    d.b(-0.42, 0.18, 0, 0.42, 1.55, 1.7, 'hull').m(0.42, 0.5, 0.6, 0.88, 1.15, 1.7, 'trim').b(-0.45, 0, 0.5, 0.45, 0.2, 2, 'engine')
    for x, y in ((0.65, 0.35), (0.65, 1.32)): d.rod(x, y, 0.16, 1.2, 1.7, 'engine').rod(-x, y, 0.16, 1.2, 1.7, 'engine')
    d.loft([(1.6, -1.2, 1.2, 0.03, 0.22), (2.78, -1.2, 1.2, 0.03, 0.22)], [(0, 0.5, 0.55, 0.55), (0.5, 1, 0.3, 0.3)], 'hull').loft([(1.6, -1.2, 1.2, 1.44, 1.63), (2.78, -1.2, 1.2, 1.44, 1.63)], [(0, 0.5, 0.3, 0.3), (0.5, 1, 0.55, 0.55)], 'hull').m(1.04, 0.4, 1.6, 1.2, 1.26, 2.78, 'hull').m(0.85, 0.18, 1.6, 1.1, 0.45, 2.78, 'hull').m(0.85, 1.21, 1.6, 1.1, 1.48, 2.78, 'hull').b(-0.95, 0.25, 1.65, 0.95, 1.4, 1.8, 'engine').b(-0.75, 0.5, 1.78, 0.75, 1.15, 1.9, 'glow', FLASH, 'gun')


def stillwater(wide):  # a drum and a shoulder block behind a dish, or behind one great curved plate
    def draw(d):
        d.rod(-0.3, 0.98, 0.5, 0.1, 1.2, 'engine').rod(-0.3, 0.98, 0.62, 1.1, 1.9, 'hull').rod(-0.3, 0.98, 0.2, 0.05, 0.12, 'trim')
        d.loft([(0, 0.45, 1.16, 0.95, 1.4), (0.8, 0.45, 1.16, 0.5, 1.4), (2, 0.45, 1.16, 0.4, 1.4)], PLAIN, 'trim', 0.2).b(0.1, 0.7, 0.8, 0.5, 1.2, 1.8, 'engine').b(-0.75, 0.05, 0.9, 0.2, 0.4, 1.8, 'engine')
        if wide: d.b(-1.35, 0.12, 2, 1.15, 1.66, 2.5, 'hull', 'gun').b(-1.05, 0.12, 2.5, 0.85, 1.66, 2.75, 'hull', 'gun').b(-0.75, 0.2, 2.75, 0.55, 1.58, 2.9, 'glow', FLASH, 'gun')
        else: d.rod(-0.3, 0.92, 0.84, 1.8, 2.3, 'hull', 'gun').rod(-0.3, 0.92, 0.66, 2.3, 2.45, 'glow', FLASH, 'gun').rod(-0.3, 0.92, 0.45, 2.45, 2.6, 'glow', FLASH, 'gun')
    return draw


def stillwater_c(d):  # eight pointed blocks across a broad flat back
    for i in range(4):
        for j in range(2):
            x, y = -1.125 + 0.75 * i, 0.46 + 0.71 * j
            d.b(x - 0.35, y - 0.33, 1.8, x + 0.35, y + 0.33, 3.45, 'hull', 'gun').b(x - 0.24, y - 0.22, 3.45, x + 0.24, y + 0.22, 3.6, 'trim', 'gun').b(x - 0.12, y - 0.11, 3.6, x + 0.12, y + 0.11, 3.76, 'glow', FLASH, 'gun')
    d.loft([(0, -0.7, 0.7, 0.2, 1.5), (0.7, -1.1, 1.1, 0.12, 1.54), (1.7, -1.1, 1.1, 0.12, 1.54)], PLAIN, 'hull', 0.2).m(1.05, 0.2, 0.8, 1.5, 1.4, 1.8, 'engine').b(-1.4, 0.2, 1.65, 1.4, 1.4, 1.85, 'engine').b(-0.8, 1.5, 0.6, 0.8, 1.58, 1.4, 'trim')


# Each maker's shape for each class, and how long it is; most makers build every style of gun in the same few cases. Where a mark has its own, it goes first.
GUNS = {
    'Longthorn': {'A': (longthorn_a, 3.85), 'B': (longthorn_b, 5), 'C': (longthorn_c, 5.05)}, 'Hammerfall': {'A': (hammerfall_a, 4.33), 'B': (hammerfall_b, 4.36), 'C': (hammerfall_c, 4.98)},
    'Burr': {'A': (burr_a, 4.23), 'B': (burr_b, 5), 'C': (burr_c, 5)}, 'Vigil': {'repeater': (hammerfall_b, 4.36), 'beam': (ghostwire_c, 5.05), 'stream': (ghostwire(1, 0.42), 5), 'flicker': (cinder_c, 5), 'launcher': (wasp_a, 2.56)},
    'Cinder': {'A': (cinder(2.8), 2.8), 'B': (cinder(4.5), 4.5), 'C': (cinder_c, 5)}, 'Quickglass': {'A': (quickglass_a, 3.35), 'B': (quickglass_b, 3.35), 'C': (quickglass_c, 5)},
    'Farlight': {'A': (singe, 3.37), 'A2': (flare, 2.08), 'B': (scorch, 4.2), 'C': (blaze, 4.4)},
    'Undertow': {'A': (undertow(0.86), 4.7), 'B': (undertow(1.1), 4.7), 'C': (undertow_c, 4.95)}, 'Ghostwire': {'A': (ghostwire(1, 0.42), 5), 'B': (ghostwire(3, 0.8), 5), 'C': (ghostwire_c, 5.05)},
    'Riptide': {'A': (riptide(1.15, 1.32, 4), 4), 'B': (riptide(1.38, 1.52, 5.02), 5.02), 'C': (riptide_c, 5)},
    'Longwing': {'A': (longwing_a, 3.2), 'B': (longwing_b, 4.2), 'C': (longwing_c, 5.6)}, 'Wasp': {'A': (wasp_a, 2.56), 'B': (wasp_b, 3.45), 'C': (wasp_c, 4.68)},
    'Lurker': {'A': (lurker_a, 3.34), 'B': (lurker_b, 4.2), 'C': (lurker_c, 5.19)}, 'Barb': {'A': (barb(2.17, 1.45, 3.82), 3.82), 'B': (barb(2.97, 1.92, 4.5), 4.5), 'C': (barb(3.94, 2.13, 5.25), 5.25)},
    'Hush': {'A': (hush(2, 2, 0.75, 1.92), 2.67), 'B': (hush(4, 2, 0.78, 2.4), 3.2), 'C': (hush_c, 4.25)},
    'Numbfin': {'A': (numbfin(0.8, 0.75, 1.15, 0.3, 1.1, 1.74, True), 1.74), 'A2': (numbfin(0.9, 0.86, 1.8, 0.45, 1.2, 2.5), 2.5), 'B': (numbfin(1, 0.97, 2.45, 0.75, 1.42, 3.27), 3.27), 'C': (numbfin_c, 2.78)},
    'Stillwater': {'A': (stillwater(False), 2.62), 'B': (stillwater(True), 2.96), 'C': (stillwater_c, 3.76)},
}


def cradle(d):  # what a turret turns in: a ring, a deck, and an arm up either side
    for w, l in ((1.05, 0.55), (0.8, 0.85), (0.5, 1.05)): d.b(-w, 0, 4 - d.dz - l, w, 0.38, 4 - d.dz + l, 'engine')
    z = 4 - d.dz
    d.b(-1.7, 0.35, z - 1.1, 1.7, 0.62, z + 0.9, 'hull').m(1.62, 0.4, z - 1.3, 1.9, 1.1, z + 1.1, 'hull')
    d.loft([(z - 1.6, -1.85, -1.64, 1.1, 1.9), (z - 1.1, -1.85, -1.64, 0.8, 2.28), (z - 0.2, -1.85, -1.64, 0.8, 2.25), (z + 1.5, -1.85, -1.64, 0.9, 1.5)], PLAIN, 'hull', 0.2).loft([(z - 1.6, 1.64, 1.85, 1.1, 1.9), (z - 1.1, 1.64, 1.85, 0.8, 2.28), (z - 0.2, 1.64, 1.85, 0.8, 2.25), (z + 1.5, 1.64, 1.85, 0.9, 1.5)], PLAIN, 'hull', 0.2)
    return d.m(1.82, 1.35, z - 1, 1.96, 2.05, z - 0.3, 'engine').m(1.83, 0.6, z - 0.6, 1.94, 0.75, z + 0.8, 'trim')


def gun(skin, line, style, class_, k):
    """The k-th mark, from nought, of a maker's style in a class."""
    own = GUNS[line]
    draw, long_, *scale = own.get(style) or (k > 0 and own.get(class_ + '2')) or own[class_]
    d = Arm(skin, long_, 'up' if style == 'turret' else 'front'); d.long = long_
    if style == 'turret':
        cradle(d); n = len(d.s.boxes)
        d.k, d.lift = min(1, 3.2 / (2 * max(abs(v) for v in reach(draw, long_)))) * (scale[0] if scale else 1), 0.62
        draw(d)
        d.s.boxes = d.s.boxes[:n] + [[x for x in b if x != 'gun'] for b in d.s.boxes[n:]]
        moves.turret(d.s, n)
        return d.s
    d.k = scale[0] if scale else 1.0
    draw(d); d.pad(0.55)
    return d.hangs().s


def reach(draw, long_):  # how far to either side a gun goes
    d = Arm(('0',) * 4, long_); d.long = long_; draw(d)
    return [v / 2 - 4 for b in d.s.boxes for v in (b[0], b[3])]


# ---- ward shields --------------------------------------------------------------------------------------------------------

def plate_wheel(d, r, y0, y1, mat, *how, z=4.0):
    for w, l in ((1, 0.38), (0.93, 0.6), (0.8, 0.8), (0.6, 0.93), (0.38, 1)): d.b(-r * w, y0, z - r * l, r * w, y1, z + r * l, mat, *how)
    return d


def hoop(d, r, r0, y0, y1, mat, *how):  # a flat ring, open in the middle
    n = 14
    for k in range(n):
        a, b_ = -r + 2 * r * k / n, -r + 2 * r * (k + 1) / n; m = (a + b_) / 2
        far, near = math.sqrt(max(0, r * r - m * m)), math.sqrt(max(0, r0 * r0 - m * m))
        if near > 0.05: d.b(a, y0, 4 + near, b_, y1, 4 + far, mat, *how).b(a, y0, 4 - far, b_, y1, 4 - near, mat, *how)
        else: d.b(a, y0, 4 - far, b_, y1, 4 + far, mat, *how)
    return d


def dome(d, r, y0, high, n, mat, *how, flat=1.0):  # layers of a rounded cap
    for k in range(n):
        t = (k + 0.5) / n
        plate_wheel(d, r * (1 - (t * flat) ** 2) ** 0.5, y0 + high * k / n, y0 + high * (k + 1) / n, mat, *how)
    return d


def orb(d, x, y, z, rx, ry, rz, mat, n=9, *how):
    for k in range(n):
        t = -1 + 2 * (k + 0.5) / n; f = math.sqrt(1 - t * t)
        for w, l in ((1, 0.42), (0.9, 0.7), (0.66, 0.92), (0.36, 1)): d.b(x - rx * f * w, y + ry * (t - 1 / n), z - rz * f * l, x + rx * f * w, y + ry * (t + 1 / n), z + rz * f * l, mat, *how)
    return d


def shield(skin): return Draw(skin, join=['down'])


def legs(d, x, z, y, flank=None):
    for s in (-1, 1):
        for t in (-1, 1):
            if flank is None: d.b(s * x - 0.1, 0, 4 + t * z - 0.1, s * x + 0.1, y, 4 + t * z + 0.1, 'engine').b(s * x - 0.24, 0, 4 + t * z - 0.24, s * x + 0.24, 0.1, 4 + t * z + 0.24, 'engine')
            else: d.b(-4, 1.75 + s * 1 - 0.1, 4 + t * z - 0.1, flank, 1.75 + s * 1 + 0.1, 4 + t * z + 0.1, 'engine').b(-4, 1.75 + s * 1 - 0.24, 4 + t * z - 0.24, -3.9, 1.75 + s * 1 + 0.24, 4 + t * z + 0.24, 'engine')
    return d


def studded(d, x, y):  # an egg of plates with round studs
    orb(d, x, y, 4, 1.42, 1.32, 1.75, 'hull', 9)
    for a, b_, c in ((0, 1.36, 0), (0.75, 1.02, 0.75), (0.75, 1.02, -0.75), (-0.75, 1.02, 0.75), (-0.75, 1.02, -0.75)): d.b(x + a - 0.22, y + b_ - 0.06, 4 + c - 0.22, x + a + 0.22, y + b_ + 0.06, 4 + c + 0.22, 'glow', LIT)
    for s in (-1, 1):
        for t in (-0.75, 0.75): d.b(x + s * 1.42 - 0.06, y - 0.2, 4 + t - 0.2, x + s * 1.42 + 0.06, y + 0.2, 4 + t + 0.2, 'trim')
        d.b(x - 0.22, y - 0.22, 4 + s * 1.76 - 0.05, x + 0.22, y + 0.22, 4 + s * 1.76 + 0.05, 'trim')
    return d


def star(d, flank):  # the four-pointed plate it is held by
    if flank:
        d.b(-4, 0.75, 3, -3.88, 2.75, 5, 'engine')
        for s in (-1, 1):
            for t in (-1, 1): d.b(-4, 1.75 + s * 1.15 - 0.3, 4 + t * 1.15 - 0.3, -3.85, 1.75 + s * 1.15 + 0.3, 4 + t * 1.15 + 0.3, 'engine')
        return d
    d.b(-1, 0, 3, 1, 0.12, 5, 'engine')
    for s in (-1, 1):
        for t in (-1, 1): d.b(s * 1.15 - 0.3, 0, 4 + t * 1.15 - 0.3, s * 1.15 + 0.3, 0.15, 4 + t * 1.15 + 0.3, 'engine')
    return d


def leaning(d, x, y, way, r, half, mat):
    """A flat plate square to a way out from (x, y) and the cell's middle, in four strips that step as it leans."""
    size = sum(v * v for v in way) ** 0.5
    way = [v / size for v in way]
    out = max(range(3), key=lambda i: abs(way[i])); lean = max((i for i in range(3) if i != out), key=lambda i: abs(way[i])); flat = 3 - out - lean
    mid, tall = [x + way[0] * r, y + way[1] * r, 4 + way[2] * r], half * abs(way[out])
    for k in range(4):
        t = -tall + tall * (2 * k + 1) / 4; lo, hi = [0] * 3, [0] * 3
        at = mid[out] - t * way[lean] / way[out]; w = half * (0.72 if k in (0, 3) else 1)
        lo[out], hi[out], lo[lean], hi[lean], lo[flat], hi[flat] = at - 0.1, at + 0.1, mid[lean] + t - tall / 4, mid[lean] + t + tall / 4, mid[flat] - w, mid[flat] + w
        d.b(*lo, *hi, mat)


def plated(d, x, y, many):  # flat plates held off a lit ball
    orb(d, x, y, 4, 0.9, 0.9, 0.9, 'engine', 7)
    for w, h, l in ((0.95, 0.2, 0.3), (0.3, 0.2, 0.95), (0.3, 0.95, 0.3), (0.7, 0.2, 0.7)): d.b(x - w, y - h, 4 - l, x + w, y + h, 4 + l, 'glow', LIT)
    if many:  # twelve five-sided ones
        for s in (-1, 1):
            for t in (-0.618, 0.618):
                for way in ((s, t, 0), (0, s, t), (t, 0, s)): leaning(d, x, y, way, 1.42, 0.72, 'hull')
        return d.b(x - 1.3, y - 0.07, 3.93, x + 1.3, y + 0.07, 4.07, 'engine').b(x - 0.07, y - 1.3, 3.93, x + 0.07, y + 1.3, 4.07, 'engine').b(x - 0.07, y - 0.07, 2.7, x + 0.07, y + 0.07, 5.3, 'engine')
    for s in (-1, 1):  # eight broad six-sided ones: two at either end, and two that lean together above and below
        for t in (-1, 1):
            leaning(d, x, y, (s * 0.62, t, 0), 1.38, 0.95, 'hull')
            z0, z1 = sorted((4 + t * 1.36, 4 + t * 1.48))
            for w, h in ((0.64, 0.4), (0.46, 0.85)): d.b(x + s * 0.72 - w, y - h, z0, x + s * 0.72 + w, y + h, z1, 'hull')
    return d.b(x - 0.1, y - 1.3, 3.9, x + 0.1, y + 1.3, 4.1, 'engine').b(x - 0.1, y - 0.1, 2.7, x + 0.1, y + 0.1, 5.3, 'engine')


def palisade(class_):
    if class_ == 'A': return (lambda d: legs(studded(d, 0, 1.98), 0.85, 0.95, 1.1)), (lambda d: legs(studded(d, -2.1, 1.75), 0, 0.95, 0, -2.9))
    many = class_ == 'C'
    return (lambda d: star(plated(d, 0, 1.92, many), False).b(-0.35, 0.1, 3.65, 0.35, 1, 4.35, 'engine')), (lambda d: star(plated(d, -2.05, 1.75, many), True).b(-3.9, 1.4, 3.65, -2.9, 2.1, 4.35, 'engine'))


def coil(d, x, y):  # a ribbed ring
    for r, a, b_ in ((1.55, -0.72, -0.5), (1.85, -0.5, -0.2), (1.98, -0.2, 0.2), (1.85, 0.2, 0.5), (1.55, 0.5, 0.72)):
        plate_wheel(d, r, y + a, y + b_, 'hull') if x == 0 else [d.b(x - r * w, y + a, 4 - r * l, x + r * w, y + b_, 4 + r * l, 'hull') for w, l in ((1, 0.38), (0.93, 0.6), (0.8, 0.8), (0.6, 0.93), (0.38, 1))]
    for k in range(10):
        a = k * math.pi / 5; c, s = math.cos(a), math.sin(a)
        d.b(x + c * 1.98 - 0.12, y - 0.55, 4 + s * 1.98 - 0.12, x + c * 1.98 + 0.12, y + 0.55, 4 + s * 1.98 + 0.12, 'trim').b(x + c * 1.3 - 0.14, y + 0.68, 4 + s * 1.3 - 0.14, x + c * 1.3 + 0.14, y + 0.84, 4 + s * 1.3 + 0.14, 'trim')
    return d.b(x - 0.5, y + 0.55, 3.5, x + 0.5, y + 0.78, 4.5, 'glow', LIT)


def tower(d):  # four stacked drums split four ways, with a buttress to each
    for k in range(4): plate_wheel(d, 0.94, 0.12 + 0.54 * k, 0.6 + 0.54 * k, 'hull').b(-0.85, 0.6 + 0.54 * k, 3.15, 0.85, 0.66 + 0.54 * k, 4.85, 'glow', LIT)
    d.b(-1.22, 0, 3.75, 1.22, 0.1, 4.25, 'engine').b(-0.25, 0, 2.78, 0.25, 0.1, 5.22, 'engine').b(-1, 0.05, 3.95, 1, 2.3, 4.05, 'engine').b(-0.05, 0.05, 3, 0.05, 2.3, 5, 'engine').b(-0.3, 2.26, 3.7, 0.3, 2.34, 4.3, 'engine')
    for y, w in ((0.1, 1.18), (0.3, 1.08)): d.b(-w, y, 3.92, w, y + 0.2, 4.08, 'trim').b(-0.08, y, 4 - w, 0.08, y + 0.2, 4 + w, 'trim')


def fortress(d):  # a great ball in a low cradle
    orb(d, 0, 1.94, 4, 1.8, 1.56, 1.8, 'hull', 11); hoop(d, 1.3, 1, 0.45, 0.65, 'engine')
    for s in (-1, 1): d.b(s * 1.1 - 0.2, 0, 3.8, s * 1.1 + 0.2, 0.7, 4.2, 'engine').b(-0.2, 0, 4 + s * 1.1 - 0.2, 0.2, 0.7, 4 + s * 1.1 + 0.2, 'engine')
    for x, y, z in ((0, 0.4, 1.76), (0.9, 0.9, 1.1), (-0.9, 0.9, 1.1), (0.9, 0.9, -1.1), (-0.9, 0.9, -1.1), (0, 0.4, -1.76)): d.b(x - 0.12, 1.94 + y - 0.12, 4 + z - 0.12, x + 0.12, 1.94 + y + 0.12, 4 + z + 0.12, 'glow', LIT)
    d.m(1.75, 2.2, 3.88, 1.82, 2.44, 4.12, 'glow', LIT).b(-0.3, 3.44, 3.7, 0.3, 3.5, 4.3, 'trim')


def bastille_legs(d): coil(d, 0, 1.45); d.b(-1.3, 0, 3.75, 1.3, 0.08, 4.25, 'engine').b(-0.25, 0, 2.7, 0.25, 0.08, 5.3, 'engine').b(-0.9, 0.05, 3.94, 0.9, 0.8, 4.06, 'engine').b(-0.06, 0.05, 3.1, 0.06, 0.8, 4.9, 'engine')


def bastille_flank(d): star(coil(d, -1.7, 1.6), True).b(-3.9, 1.1, 3.85, -3.2, 2.2, 4.15, 'engine')


def saucer(d, x, y, r=1.83):  # a thin dished plate
    for q, a, b_ in ((0.8, -0.42, -0.25), (0.93, -0.25, -0.1), (1, -0.1, 0.1), (0.93, 0.1, 0.24), (0.75, 0.24, 0.34)):
        for w, l in ((1, 0.38), (0.93, 0.6), (0.8, 0.8), (0.6, 0.93), (0.38, 1)): d.b(x - r * q * w, y + a, 4 - r * q * l, x + r * q * w, y + b_, 4 + r * q * l, 'hull')
    d.b(x - 0.45, y + 0.32, 3.55, x + 0.45, y + 0.4, 4.45, 'glow', LIT)
    for s in (-1, 1): d.b(x + s * 1.2 - 0.3, y + 0.24, 3.9, x + s * 1.2 + 0.3, y + 0.3, 4.1, 'trim').b(x - 0.1, y + 0.24, 4 + s * 1.2 - 0.3, x + 0.1, y + 0.3, 4 + s * 1.2 + 0.3, 'trim')
    return d


def saucer_flank(d):  # eight thin arms, two and two, back to the wall
    saucer(d, -1.35, 1.75)
    for s in (-1, 1):
        for t in (-1, 1):
            for wide, tall in ((1.95, 0.55), (0.9, 1.05)): slant(d, (-1.6, 1.75 + s * 0.5, 4 + t * 0.6), (-3.9, 1.75 + s * tall, 4 + t * wide), 7, 0.06, 'engine', False); d.b(-4, 1.75 + s * tall - 0.16, 4 + t * wide - 0.16, -3.88, 1.75 + s * tall + 0.16, 4 + t * wide + 0.16, 'engine')
    return d


def saucer_legs(d): saucer(d, 0, 1.2); [slant(d, (0.5, 0.95, 4 + t * 0.5), (1.2, 0.08, 4 + t * 1.2), 5, 0.06, 'engine') for t in (-1, 1)]; [d.b(s * 1.2 - 0.18, 0, 4 + t * 1.2 - 0.18, s * 1.2 + 0.18, 0.1, 4 + t * 1.2 + 0.18, 'engine') for s in (-1, 1) for t in (-1, 1)]


def warden(d):  # a broad ring sloping in to an open middle, on a square foot
    for r, r0, a, b_ in ((2.55, 1.9, 0.72, 0.9), (2.85, 1.65, 0.9, 1.1), (2.75, 1.75, 1.1, 1.28), (2.55, 1.95, 1.28, 1.45)): hoop(d, r, r0, a, b_, 'hull')
    hoop(d, 1.72, 1.5, 0.94, 1.06, 'glow', LIT); d.b(-1.6, 0, 3, 1.6, 0.14, 5, 'engine').b(-1, 0, 2.4, 1, 0.14, 5.6, 'engine')
    for t in (-1, 1): slant(d, (1.3, 0.14, 4 + t * 0.6), (2.1, 0.75, 4 + t * 0.6), 4, 0.07, 'engine')
    for s in (-1, 1): d.b(s * 2.3 - 0.35, 1.42, 3.93, s * 2.3 + 0.35, 1.5, 4.07, 'trim').b(-0.07, 1.42, 4 + s * 2.3 - 0.35, 0.07, 1.5, 4 + s * 2.3 + 0.35, 'trim')


def assurance(d):  # flatter, vaned inside, up on four thin legs
    for r, r0, a, b_ in ((2.1, 1.3, 0.6, 0.8), (2.55, 1.35, 0.8, 1), (2.71, 1.5, 1, 1.14), (2.4, 1.65, 1.14, 1.38)): hoop(d, r, r0, a, b_, 'hull')
    for k in range(12): a = k * math.pi / 6; c, s = math.cos(a) * 1.5, math.sin(a) * 1.5; d.b(c - 0.1, 0.85, 4 + s - 0.1, c + 0.1, 1.3, 4 + s + 0.1, 'engine')
    hoop(d, 1.36, 1.22, 0.85, 0.95, 'glow', LIT)
    for s in (-1, 1): d.b(s * 1.1 - 0.09, 0, 3.0, s * 1.1 + 0.09, 0.65, 3.18, 'engine').b(s * 1.1 - 0.09, 0, 4.82, s * 1.1 + 0.09, 0.65, 5, 'engine').b(s * 1.1 - 0.22, 0, 2.87, s * 1.1 + 0.22, 0.1, 3.31, 'engine').b(s * 1.1 - 0.22, 0, 4.69, s * 1.1 + 0.22, 0.1, 5.13, 'engine')


def moonshell_a(d): plate_wheel(d, 1.65, 0, 0.1, 'trim'); dome(d, 1.4, 0.1, 0.87, 6, 'hull', flat=0.93); [d.b(s * 1.3 - 0.12, 0.08, 3.9, s * 1.3 + 0.12, 0.22, 4.1, 'engine').b(-0.1, 0.08, 4 + s * 1.3 - 0.12, 0.1, 0.22, 4 + s * 1.3 + 0.12, 'engine') for s in (-1, 1)]; plate_wheel(d, 0.5, 0.94, 1.02, 'glow', LIT)


def moonshell_c(d):  # a high dome with a hoop standing off it
    plate_wheel(d, 1.75, 0, 0.5, 'engine'); dome(d, 1.68, 0.5, 1.8, 8, 'hull', flat=0.96); hoop(d, 2.2, 2.08, 0.52, 0.62, 'trim'); plate_wheel(d, 0.45, 2.27, 2.33, 'glow', LIT)
    d.m(1.7, 0.53, 3.95, 2.1, 0.6, 4.05, 'trim').b(-0.05, 0.53, 1.9, 0.05, 0.6, 2.3, 'trim').b(-0.05, 0.53, 5.7, 0.05, 0.6, 6.1, 'trim')
    for x, z in ((1, 1), (-1, 1), (1, -1), (-1, -1)): d.b(x * 1.05 - 0.1, 1.3, 4 + z * 1.05 - 0.1, x * 1.05 + 0.1, 1.5, 4 + z * 1.05 + 0.1, 'glow', LIT)


def greenshell(d): plate_wheel(d, 1.82, 0, 0.1, 'trim'); dome(d, 1.75, 0.1, 1.08, 7, 'hull', flat=0.95); plate_wheel(d, 0.55, 1.15, 1.21, 'glow', LIT); [d.b(s * 1.66 - 0.1, 0.08, 3.88, s * 1.66 + 0.1, 0.3, 4.12, 'engine').b(-0.12, 0.08, 4 + s * 1.66 - 0.1, 0.12, 0.3, 4 + s * 1.66 + 0.1, 'engine') for s in (-1, 1)]


SHIELDS = {('Palisade', c): palisade(c) for c in 'ABC'} | {
    ('Tortoise', 'A'): (bastille_legs, bastille_flank), ('Tortoise', 'B'): (tower, None), ('Tortoise', 'C'): (fortress, None),
    ('Glance', 'A'): (saucer_legs, saucer_flank), ('Glance', 'B'): (warden, None), ('Glance', 'C'): (assurance, None),
    ('Moonshell', 'A'): (moonshell_a, None), ('Moonshell', 'C'): (moonshell_c, None), ('Greenshell', 'A'): (greenshell, None), ('Greenshell', 'B'): (greenshell, None), ('Vigil', 'A'): (greenshell, None), ('Vigil', 'B'): (greenshell, None), ('Vigil', 'C'): (greenshell, None)}


def ward(skin, line, class_):
    standing, hung = SHIELDS[line, class_]
    d = shield(skin); standing(d)
    if hung:
        e = shield(skin); hung(e)
        d.s.join = ['down', 'left']; d.s.when(['left'], 'joined', e.s.boxes, list(range(len(d.s.boxes))), ['down'])
    return d.s
