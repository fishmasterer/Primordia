"""Tier 2 and tier 3 art for every part that has tiers: assets/primordia/parts/<part>_2 and <part>_3.

Each tier starts from the part's own tier 1 art (so a redrawn base flows through on the next run) and adds:
  * more pieces, by family (see the add_* functions): tines on horns and spikes, studs on plates and fins, a knee
    plate and hock spur on legs, forearm spines on arms, cheek teeth on mouths; tier 3 adds a second, bigger set
    (thigh armour and a hip spike, an elbow blade, lower tusks and muzzle spines, more tines);
  * bone that reads older: tier 2 horn roots get dark growth rings, tier 3 roots get bands in the creature's
    detail colour, so a tier 3 weapon carries the creature's own paint.

Sizes are left to the game: tier horns, spikes and tail clubs are drawn bigger at render time (PartTiers.lookScale),
legs, arms, mouths and bodies never grow. The added pieces use a new strip of the texture below the old one.
Mouths keep their muzzle size and get no sabres; mouth_fangs in particular wants a hand pass over these.

Run from the repo root: python3 tools/art/make_tiers.py [part ...]
"""
import copy
import json
import math
import os
import re
import shutil
import sys

from PIL import Image

from make_parts import faces, BASE, ACCENT, DETAIL, FIXED, LIGHT, MID, SHADOW, TOOTH
from make_head_parts import HORN_SH

HERE = os.path.dirname(os.path.abspath(__file__))
ART = os.path.join(HERE, "..", "..", "src", "main", "resources", "assets", "primordia", "parts")
DATA = os.path.join(HERE, "..", "..", "src", "main", "resources", "data", "primordia", "parts")

HORN_DARK, HORN_ROOT = (0x6B, 0x5E, 0x4C), (0x8F, 0x80, 0x66)
SIDES = ("east", "north", "west", "south")
# Drawn by hand at every tier (tools/art/redesign/nether.py, fine_fins.py, fine_wings.py, fine_hides.py and fine_organs.py): left alone here.
HAND_TIERS = {"cinder_hide", "body_plates", "acid_sac", "stun_gland", "beam_organ", "spark_gland", "hollow_bones", "slag_plates", "magma_treads", "fungal_maw", "warp_gland", "soul_howl", "thermal_sails",
              "fin_dorsal", "fin_side", "fin_tail", "tail_fins", "tail_blade", "detail_tail_club", "detail_tail_spikes",
              "wing_membrane", "wing_feather", "wing_stub", "wing_dragon", "wing_great", "wing_insect"}
FLAT_BONES = {"socket", "tail_end", "fin", "fin_tip", "sail", "flare", "wing_arm", "wing_fore", "wing_hand", "jaw", "spout", "sac"}


# ------------------------------------------------------------------------------------------------ geometry

def bbox(cubes):
    x0 = min(c["origin"][0] for c in cubes); x1 = max(c["origin"][0] + c["size"][0] for c in cubes)
    y0 = min(c["origin"][1] for c in cubes); y1 = max(c["origin"][1] + c["size"][1] for c in cubes)
    z0 = min(c["origin"][2] for c in cubes); z1 = max(c["origin"][2] + c["size"][2] for c in cubes)
    return x0, x1, y0, y1, z0, z1


def biggest(bone):
    return max(bone["cubes"], key=lambda c: c["size"][0] * c["size"][1] * c["size"][2] + sum(c["size"]))


class Tier:
    """One tier's copy of a part: new cubes go on a list with their paint and are packed into the new strip."""

    def __init__(self, part, t, geo, tex, mask):
        self.part, self.t = part, t
        self.geo = copy.deepcopy(geo)
        self.g = self.geo["minecraft:geometry"][0]
        self.bones = {b["name"]: b for b in self.g["bones"]}
        self.tex, self.mask = tex.copy(), mask.copy()
        self.added = []   # (cube, paint)

    def children(self, name):
        return [b for b in self.g["bones"] if b.get("parent") == name]

    def cube(self, bone, origin, size, paint, rotation=None, pivot=None):
        c = {"origin": [round(v, 3) for v in origin], "size": list(size)}
        if rotation:
            c["rotation"], c["pivot"] = rotation, pivot
        self.bones[bone].setdefault("cubes", []).append(c)
        self.added.append((c, paint))

    def bone(self, name, parent, pivot, rotation):
        b = {"name": name, "parent": parent, "pivot": [round(v, 3) for v in pivot], "rotation": rotation}
        self.g["bones"].append(b)
        self.bones[name] = b
        return name

    # -------------------------------------------------------------------------------------------- texture

    def px(self, x, y, rgb, channel):
        self.tex.putpixel((x, y), tuple(rgb) + (255,))
        self.mask.putpixel((x, y), channel + (255,))

    def is_horn(self, c):
        """A horn cube is painted mostly in fixed colours (bone keeps its own colour whatever the paint)."""
        u, v = c["uv"]
        w, h, d = (int(s) for s in c["size"])
        x0, y0, fw, fh = faces(u, v, w, h, d)["north"]
        fixed = total = 0
        for x in range(x0, x0 + fw):
            for y in range(y0, y0 + fh):
                if 0 <= x < self.mask.width and 0 <= y < self.mask.height:
                    m = self.mask.getpixel((x, y))
                    if m[3]:
                        total += 1
                        fixed += m[:3] == FIXED
        return total > 0 and fixed * 2 >= total

    def age_root(self, c):
        """Tier 2: dark growth rings on a horn root. Tier 3: bands of the creature's detail colour."""
        u, v = c["uv"]
        w, h, d = (int(s) for s in c["size"])
        for face, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
            if face not in SIDES:
                continue
            for y in range(fh):
                for x in range(fw):
                    px, py = x0 + x, y0 + y
                    if not (0 <= px < self.tex.width and 0 <= py < self.tex.height) or not self.mask.getpixel((px, py))[3]:
                        continue
                    if y == fh - 1:
                        self.px(px, py, HORN_DARK, FIXED)
                    elif self.t == 2 and y % 2 == 1:
                        self.px(px, py, HORN_DARK, FIXED)
                    elif self.t == 3 and y % 2 == 0 and y > 0:
                        self.px(px, py, (MID,) * 3, DETAIL)

    def save(self):
        """Packs the new cubes below the old sheet (shelf packing) and writes the tier folder."""
        tw, th = self.g["description"]["texture_width"], self.g["description"]["texture_height"]
        rects = []
        x = y = shelf = 0
        for c, _ in self.added:
            w, h, d = (max(1, int(round(s))) if s else 0 for s in c["size"])
            cw, ch = 2 * (d + w), d + h
            if x + cw > tw:
                x, y, shelf = 0, y + shelf, 0
            rects.append((c, x, y))
            x += cw
            shelf = max(shelf, ch)
        extra = y + shelf
        nh = th
        while nh < th + extra:
            nh = nh * 2 if nh & (nh - 1) == 0 else -(-(th + extra) // 8) * 8  # a tight sheet stays tight
        tex = Image.new("RGBA", (tw, nh), (0, 0, 0, 0)); tex.paste(self.tex, (0, 0))
        mask = Image.new("RGBA", (tw, nh), (0, 0, 0, 0)); mask.paste(self.mask, (0, 0))
        self.tex, self.mask = tex, mask
        for (c, paint), (_, ux, uy) in zip(self.added, rects):
            c["uv"] = [ux, th + uy]
            w, h, d = (int(s) for s in c["size"])
            for face, (x0, y0, fw, fh) in faces(ux, th + uy, w, h, d).items():
                for yy in range(fh):
                    for xx in range(fw):
                        rgb, ch = paint(face, xx, yy, fw, fh)
                        self.px(x0 + xx, y0 + yy, rgb, ch)
        self.g["description"]["texture_height"] = nh
        self.g["description"]["identifier"] = f"geometry.primordia.{self.part}_{self.t}"
        out = os.path.join(ART, f"{self.part}_{self.t}")
        os.makedirs(out, exist_ok=True)
        with open(os.path.join(out, "geo.json"), "w") as f:
            json.dump(self.geo, f)
        self.tex.save(os.path.join(out, "texture.png"))
        self.mask.save(os.path.join(out, "mask.png"))
        src = os.path.join(ART, self.part)
        if os.path.exists(os.path.join(src, "anim.json")):
            shutil.copy(os.path.join(src, "anim.json"), os.path.join(out, "anim.json"))
        if os.path.exists(os.path.join(src, "glow.png")):
            glow = Image.new("RGBA", (tw, nh), (0, 0, 0, 0)); glow.paste(Image.open(os.path.join(src, "glow.png")), (0, 0))
            glow.save(os.path.join(out, "glow.png"))
        return len(self.added)


# ------------------------------------------------------------------------------------------------ paints

def horn(face, x, y, fw, fh):
    """Off-white horn: pale on top and the upper side rows, shadow lower down."""
    if face == "up" or (face != "down" and y < max(1, fh // 2)):
        return TOOTH, FIXED
    return HORN_SH, FIXED


def plate(ch, band=None):
    """A painted plate in a creature colour, light top row and shadowed bottom, with an optional band colour."""
    def p(face, x, y, fw, fh):
        if face == "down":
            return (SHADOW,) * 3, ch
        if face in SIDES and band and y == fh - 1:
            return (MID,) * 3, band
        return ((LIGHT if y == 0 or face == "up" else MID),) * 3, ch
    return p


def stud(face, x, y, fw, fh):
    return (HORN_ROOT if face in SIDES and y == fh - 1 else TOOTH if face == "up" else HORN_SH), FIXED


# ------------------------------------------------------------------------------------------------ families

def add_leg(T):
    """Legs never get longer: a knee plate and hock spur at tier 2, thigh armour, a hip spike and a shin blade at 3."""
    lo = T.bones.get("ik_lower"); up = T.bones.get("ik_upper")
    if not lo or not lo.get("cubes"):
        return
    x0, x1, y0, y1, z0, z1 = bbox(lo["cubes"])
    kw = min(3, int(x1 - x0))
    T.cube("ik_lower", [-kw / 2, y1 - 3, z0 - 1], [kw, 3, 1], plate(ACCENT, DETAIL if T.t == 3 else None))
    T.cube("ik_lower", [-0.5, y0 + 1, z1], [1, 1, 2], horn)
    if T.t == 3 and up and up.get("cubes"):
        ux0, ux1, uy0, uy1, uz0, uz1 = bbox(up["cubes"])
        T.cube("ik_upper", [ux1, uy1 - 4, uz0 + 0.5], [1, 3, max(2, int(uz1 - uz0) - 1)], plate(ACCENT, DETAIL))
        T.cube("ik_upper", [ux1 + 1, uy1 - 3, -0.5], [2, 1, 1], horn)
        T.cube("ik_lower", [-0.5, y0 + 2, z1], [1, max(2, int(y1 - y0) - 4), 1], horn)


def add_arm(T):
    """Forearm spines at tier 2, an elbow blade at tier 3. They stand on the outside of the forearm, on the bone that rides along with it:
    of ik_lower itself the game draws only the first cube."""
    lo, on = T.bones.get("ik_lower"), "ik_lower_plus" if "ik_lower_plus" in T.bones else "ik_lower"
    if not lo or not lo.get("cubes"):
        return
    x0, x1, y0, y1, z0, z1 = bbox([c for c in lo["cubes"] + T.bones[on].get("cubes", []) if min(c["size"]) > 0 and "rotation" not in c])
    h = y1 - y0
    for k in (0.3, 0.6) if T.t == 2 else (0.2, 0.45, 0.7):
        T.cube(on, [-0.5, y0 + h * k, z0 - 2], [1, 1, 3], horn, [26, 0, 0], [0, y0 + h * k, z0])
    if T.t == 3:
        T.cube(on, [-1, y1 - 3, z0 - 2], [2, 2, 3], horn, [30, 0, 0], [0, y1 - 2, z0])
        T.cube(on, [-0.5, y1 - 2.6, z0 - 4], [1, 1, 3], horn, [30, 0, 0], [0, y1 - 2, z0])


def over(cubes, z, low):
    """How high the muzzle's middle line stands at z, its sloping pieces (turned about x) too."""
    top = low
    for c in cubes:
        (x, y, z0), (w, h, d) = c["origin"], c["size"]
        rx, ry, rz = c.get("rotation", (0, 0, 0))
        if x > -0.4 or x + w < 0.4 or ry or rz: continue
        _, py, pz = c.get("pivot", (0, 0, 0)); a = math.radians(rx)
        for i in range(int(d * 4) + 1):
            dy, dz = y + h - py, z0 + i / 4 - pz
            if abs(pz + dz * math.cos(a) + dy * math.sin(a) - z) < 0.4: top = max(top, py + dy * math.cos(a) - dz * math.sin(a))
    return top


def add_mouth(T):
    """Mouths keep the muzzle: cheek teeth at tier 2, small lower tusks and muzzle spines at tier 3. No sabres."""
    jaw = T.bones.get("jaw"); sock = T.bones.get("socket")
    if jaw and jaw.get("cubes"):
        x0, x1, y0, y1, z0, z1 = bbox(jaw["cubes"])
        zc = z0 + (z1 - z0) * 0.45
        for s, x in ((-1, x0), (1, x1 - 1)):
            T.cube("jaw", [x, y1 - 0.5, zc], [1, 2, 1], horn)
            if T.t == 3:
                T.cube("jaw", [x - s, y1 - 1, z0 + 1], [1, 3, 1], horn)
    if T.t == 3 and sock and sock.get("cubes"):
        sx0, sx1, sy0, sy1, sz0, sz1 = bbox(sock["cubes"])
        for z in (sz0 + (sz1 - sz0) * 0.3, sz0 + (sz1 - sz0) * 0.6):
            T.cube("socket", [-0.5, over(sock["cubes"], z + 0.5, sy0) - 0.3, z], [1, 2, 1], horn)


def chain_roots(T):
    names = [b["name"] for b in T.g["bones"] if b.get("cubes") and b["name"] not in FLAT_BONES]
    roots = [n for n in names if T.bones[n].get("parent") not in names]
    return roots


def spread(items, n):
    if len(items) <= n:
        return items
    return [items[round(i * (len(items) - 1) / (n - 1))] for i in range(n)] if n > 1 else items[:1]


def add_tine(T, name, k):
    c = biggest(T.bones[name])
    x0, x1, y0, y1, z0, z1 = bbox([c])
    cx, py = (x0 + x1) / 2, y0 + (y1 - y0) * 0.6
    b = T.bone(f"{name}_tine{k}", name, (cx, py, z1), [55, 0, 0])
    T.cube(b, [cx - 0.5, py, z1 - 0.5], [1, 2 if T.t == 2 else 3, 1], horn)


def edge(T, c, f):
    """How high a flat piece really reaches at share f of its length: its cut-out picture ends below its box."""
    w, h, d = c["size"]
    if w > 0 and d > 0:
        return c["origin"][1] + h
    u, v = c["uv"]
    n, top = int(max(w, d)), v + int(d)

    def reach(i):
        i = min(n - 1, max(0, i))
        return next((h - r for r in range(int(h)) if T.tex.getpixel((u + i, top + r))[3]), 0)
    # The picture may run either way along the piece, so the lower of the two is always on it.
    return c["origin"][1] + min(reach(int(n * f)), reach(n - 1 - int(n * f)))


def add_detail(T):
    """Horns, spikes, quills, clubs: a tine on the back of each chain's root (more at tier 3), darker roots.
    Plates, sails, fins and wings with no chains get studs along the top instead."""
    roots = chain_roots(T)
    if roots:
        picked = spread(roots, 3 if T.t == 2 else 5)
        for i, r in enumerate(picked):
            add_tine(T, r, 0)
            if T.t == 3 and i < 3:
                kids = [b["name"] for b in T.children(r) if b.get("cubes")]
                if kids:
                    add_tine(T, kids[0], 1)
        for r in roots:
            for c in T.bones[r]["cubes"]:
                if T.is_horn(c):
                    T.age_root(c)
        return
    host = next((b for b in T.g["bones"] if b.get("cubes") and b["name"] != "socket"), None) \
        or next((b for b in T.g["bones"] if b.get("cubes")), None)
    if host is None:
        return
    c = biggest(host)
    x0, x1, y0, y1, z0, z1 = bbox([c])
    along_z = (z1 - z0) >= (x1 - x0)
    n = 3 if T.t == 2 else 5
    sunk = 0 if c["size"][0] > 0 and c["size"][2] > 0 else 0.5
    for i in range(n):
        f = (i + 1) / (n + 1)
        if along_z:
            T.cube(host["name"], [(x0 + x1) / 2 - 0.5, edge(T, c, f) - sunk, z0 + (z1 - z0) * f - 0.5], [1, 1 if T.t == 2 else 2, 1], stud)
        else:
            T.cube(host["name"], [x0 + (x1 - x0) * f - 0.5, edge(T, c, f) - sunk, (z0 + z1) / 2 - 0.5], [1, 1 if T.t == 2 else 2, 1], stud)


def add_wing(T):
    """Wings: a wrist claw at tier 2, and a second, longer spur at tier 3 (the span grows a little in game)."""
    hand = T.bones.get("wing_hand")
    if not hand:
        add_detail(T)
        return
    px, py, pz = hand["pivot"]
    T.cube("wing_hand", [px - 0.5, py, pz - 2], [1, 1, 2], horn)
    if T.t == 3:
        T.cube("wing_hand", [px - 0.5, py + 1, pz - 3], [1, 1, 3], horn)


FAMILY = {"leg": add_leg, "arm": add_arm, "mouth": add_mouth, "wing": add_wing}


def draw(part, slot, tiers):
    geo = json.load(open(os.path.join(ART, part, "geo.json")))
    tex = Image.open(os.path.join(ART, part, "texture.png")).convert("RGBA")
    mask = Image.open(os.path.join(ART, part, "mask.png")).convert("RGBA")
    made = []
    for t in range(2, tiers + 1):
        T = Tier(part, t, geo, tex, mask)
        FAMILY.get(slot, add_detail)(T)
        made.append((f"{part}_{t}", T.save()))
    return made


def main():
    wanted = sys.argv[1:]  # only these parts, or every one
    made = []
    for f in sorted(os.listdir(DATA)):
        text = open(os.path.join(DATA, f)).read()
        m = re.search(r'"tiers"\s*:\s*(\d)', text)
        part = f[:-5]
        if not m or wanted and part not in wanted or part in HAND_TIERS or not os.path.isdir(os.path.join(ART, part)):
            continue
        made += draw(part, re.search(r'"slot"\s*:\s*"([^"]+)"', text).group(1), int(m.group(1)))
    # The starter mouth as each home body wears it (core/look/HomeFace) has art of its own, but no data.
    for part in sorted(p for p in os.listdir(ART) if re.fullmatch(r"mouth_basic_home_[a-z]+", p)):
        if not wanted or part in wanted:
            made += draw(part, "mouth", 3)
    for name, n in made:
        print(f"{name}: +{n} pieces")
    print(f"{len(made)} tier folders")


if __name__ == "__main__":
    main()
