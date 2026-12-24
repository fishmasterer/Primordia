"""Tribe outfit art: four Hide pieces (a dyed layer and an undyed beads layer), three beads, and the armour layers.

Usage: python3 tools/art/outfits/make_outfits.py src/main/resources/assets/primordia/textures
The dyed layer is greyscale so a dye colours it, as vanilla leather does.
"""
import os, random, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'goods'))
from PIL import Image
import kit
from kit import C

kit.RAMP['grey'] = [kit.H(c) for c in ['f4f4f4', 'd6d6d6', 'b0b0b0', '868686', '4c4c4c']]
out = sys.argv[1]
os.makedirs(out + '/item', exist_ok=True)
os.makedirs(out + '/models/armor', exist_ok=True)


def save(c, name, outline=True):
    if outline: c.outline()
    c.img().save(f'{out}/item/{name}.png')


def pair(name, rows, base_key, over_key):
    """One piece: the dyed shape (base) and the undyed details drawn over it (overlay)."""
    b, o = C(), C()
    b.grid(rows, base_key)
    b.outline()
    o.grid(rows, over_key)
    b.img().save(f'{out}/item/{name}.png')
    o.img().save(f'{out}/item/{name}_overlay.png')


G = lambda t: ('grey', t)
base = {'#': G(1), '+': G(2), '=': G(3), 'r': G(2), 'b': G(2), 't': G(2), 'w': G(1), 'f': G(1)}
over = {'r': ('red', 1), 'b': ('bone', 1), 't': ('teal', 2), 'w': ('bone', 0), 'f': ('bone', 2), 'g': ('gold', 1),
        'R': ('red', 2), 'T': ('teal', 1), 'F': ('green', 1), 'k': ('dark', 3)}

pair('hide_headdress', [
    "................",
    "......w..R......",
    ".....wR..Rw.....",
    "....Fw.RR.wT....",
    "....FwRRRRwT....",
    ".....FRRRRT.....",
    "......kRRk......",
    "...##########...",
    "..#++++++++++#..",
    "..#=b=t=b=t=b#..",
    "..#++++++++++#..",
    "...##########...",
    "...f........f...",
    "...f........f...",
    "................",
    "................"], base, {**over, 'k': ('dark', 2)})

pair('hide_mantle', [
    "................",
    "................",
    ".....##..##.....",
    "...####..####...",
    "..#++##bb##++#..",
    "..#++#rtgt#++#..",
    "..#+++#bb#+++#..",
    "..#++++++++++#..",
    "..#+==++++==+#..",
    "..#++++++++++#..",
    "..#++++++++++#..",
    "..##########=#..",
    "..f.f.f.f.f.f...",
    "..f.f.f.f.f.f...",
    "................",
    "................"], base, over)

pair('hide_kilt', [
    "................",
    "................",
    "................",
    "...##########...",
    "...=b=t=r=t=b...",
    "...##########...",
    "...#+++##+++#...",
    "...#+++##+++#...",
    "..#++++##++++#..",
    "..#++++##++++#..",
    "..#+++#..#+++#..",
    "..#f+f#..#f+f#..",
    "...f.f....f.f...",
    "...f.f....f.f...",
    "................",
    "................"], base, over)

pair('hide_wraps', [
    "................",
    "................",
    "................",
    "................",
    "...####..####...",
    "...#=+#..#+=#...",
    "...#+=#..#=+#...",
    "...#=+#..#+=#...",
    "...#+t#..#t+#...",
    "...#++##.#++##..",
    "..#+++++#++++++#",
    "..#=+=+=##=+=+=#",
    "..#########.####",
    "................",
    "................",
    "................"], base, {**over, 't': ('red', 1)})

# ---- beads: what each one is made of, on a loop of string, with its path's colour bead
def bead(name, rows, key):
    c = C(); c.grid(rows, key); save(c, name)

S = ('hide', 2)
bead('fang_bead', [
    "................",
    "....ssssss......",
    "...s......s.....",
    "..s........s....",
    "..s........s....",
    "...s......s.....",
    "....s....s......",
    ".....sRRs.......",
    "......RR........",
    "......ww........",
    "......wb........",
    "......wb........",
    ".......b........",
    ".......f........",
    "................",
    "................"], {'s': S, 'R': ('red', 1), 'w': ('bone', 0), 'b': ('bone', 1), 'f': ('bone', 3)})
bead('feather_bead', [
    "................",
    "....ssssss......",
    "...s......s.....",
    "..s........s....",
    "...s......s.....",
    "....s....s......",
    ".....sGGs.......",
    "......GG........",
    "......wq........",
    ".....wwqb.......",
    ".....wwqb.......",
    "......wqb.......",
    "......wqb.......",
    ".......q........",
    ".......q........",
    "................"], {'s': S, 'G': ('green', 0), 'w': ('bone', 0), 'b': ('bone', 2), 'q': ('dark', 1)})
bead('seed_bead', [
    "................",
    "....ssssss......",
    "...s......s.....",
    "..s........s....",
    "...s......s.....",
    "....s....s......",
    ".....sBBs.......",
    "......BB........",
    ".....gww........",
    "....gwwwd.......",
    "....gwwwd.......",
    "....gwwdd.......",
    ".....gdd........",
    "......d.........",
    "................",
    "................"], {'s': S, 'B': ('teal', 2), 'g': ('gold', 0), 'w': ('gold', 1), 'd': ('gold', 2)})
# The seed bead's path bead is the Middle path's blue.
im = Image.open(f'{out}/item/seed_bead.png').convert('RGBA')
for x, y in [(6, 6), (7, 6), (6, 7), (7, 7)]: im.putpixel((x, y), (0x4A, 0x8F, 0xD0, 255))
im.save(f'{out}/item/seed_bead.png')

bead('stone_bead', [
    "................",
    "....ssssss......",
    "...s......s.....",
    "..s........s....",
    "...s......s.....",
    "....s....s......",
    ".....sNNs.......",
    "......NN........",
    ".....lmm........",
    "....lmmmk.......",
    "....lmmmk.......",
    "....mmmkk.......",
    ".....mkk........",
    "................",
    "................",
    "................"], {'s': S, 'N': ('bone', 2), 'l': ('bone', 1), 'm': ('bone', 2), 'k': ('dark', 1)})
# Worn grey stone, with a grey bead: Hardiness belongs to no path.
im = Image.open(f'{out}/item/stone_bead.png').convert('RGBA')
grey = {'N': (0x9F, 0xA4, 0xA8), 'l': (0xB9, 0xBD, 0xC0), 'm': (0x8B, 0x90, 0x94), 'k': (0x5C, 0x61, 0x66)}
for y, row in enumerate(["", "", "", "", "", "", "......NN", "......NN", ".....lmm", "....lmmmk", "....lmmmk", "....mmmkk", ".....mkk"]):
    for x, k in enumerate(row):
        if k in grey: im.putpixel((x, y), (*grey[k], 255))
im.save(f'{out}/item/stone_bead.png')

# ---- armour layers (64x32, the vanilla armour layout): hide everywhere, beads and fringe on the overlay
rng = random.Random(7)


def hide_layer():
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    for y in range(32):
        for x in range(64):
            v = 200 + rng.randint(-14, 10) - (18 if (y % 4 == 3) else 0)   # grain and a stitch row every 4 px
            if (x + y) % 9 == 0: v -= 10
            im.putpixel((x, y), (v, v, v, 255))
    return im


def overlay(layer):
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    beads = [(0xC8, 0x46, 0x3C), (0xED, 0xE3, 0xC8), (0x4A, 0x8F, 0xD0), (0xE9, 0xC4, 0x6A)]
    put = lambda x, y, c: im.putpixel((x, y), c + (255,))
    if layer == 1:
        for x in range(8, 16): put(x, 5, beads[x % 4])                     # helmet front: a bead band
        for x in (9, 14): put(x, 1, (0xED, 0xE3, 0xC8)); put(x, 2, (0xC8, 0x46, 0x3C))  # feather tips
        for x in range(20, 28): put(x, 22 + abs(x - 23.5).__int__() // 2, beads[x % 4])  # chest: a necklace
        for x in range(20, 28, 2): put(x, 31, (0x8A, 0x62, 0x38))              # chest: fringe
        for x in range(4, 8): put(x, 30, beads[x % 4])                       # boots: a bead row
    else:
        for x in range(4, 8): put(x, 21, beads[x % 4])                       # leggings: a bead belt
        for x in range(4, 8, 2):
            for y in (29, 30, 31): put(x, y, (0x8A, 0x62, 0x38))              # leggings: fringe
    return im


for n in (1, 2):
    hide_layer().save(f'{out}/models/armor/hide_layer_{n}.png')
    overlay(n).save(f'{out}/models/armor/hide_layer_{n}_overlay.png')
print('outfit art written')
