"""Tribe item icons (16x16) and UI sprites (9x9 icons, 16x16 glyphs), drawn with pixelkit. Called by make_tribe.py."""
from pixelkit import Icon, Mat

# Materials: outline, shadow, mid, light, highlight. Outlines are a dark of the material's own hue.
WOOD = Mat("3E2414", "7A5030", "A0703E", "C99A5E", "E2BE8A")
WOOD_DARK = Mat("2A170C", "4A2E18", "6A4628", "8A6238", "A07A4A")
BONE = Mat("5E4B33", "B8A784", "D9CBA8", "EDE3C8", "FBF6E6")
STONE = Mat("2C2C30", "5C5C64", "86868E", "ABABB2", "D0D0D6")
OCHRE = Mat("5A2E10", "A0561E", "C9772E", "E6A050", "F4C47A")
TEAL = Mat("0E3E3A", "1B7F73", "36B3A4", "5CE1CF", "B4F5EC")
GLOW = Mat("0E3E3A", "5CE1CF", "7FF0E0", "B4F5EC", "E6FFFA", flat=True)
HIDE = Mat("4A2C16", "8A5A34", "B07A4A", "CF9A66", "E6BC8A")
WICKER = Mat("4A3010", "9A6A26", "C2913A", "E2B866", "F4D696")
BERRY = Mat("4A0E1A", "8A1A2A", "C2283A", "E2505E", "FF9AA0")
LEAF = Mat("1E3A14", "3E6E2A", "5E9A3A", "86C25A", "B6E68A")
MEAT = Mat("4A1A12", "8E3B2A", "B85A3A", "D8805A", "F0B090")
CAKE = Mat("4A2A12", "9A6A34", "C4924E", "E0B878", "F4D8A0")
MOUTH = Mat("3A0E1A", "5A2133", "8E3B4A", "A85060", flat=True)
REDPAINT = Mat("4A140E", "8A2A1E", "B8452E", "D86A4A", flat=True)
FEATHER = Mat("5E4B33", "C8BCA0", "E6DDC6", "F6F0E0", "FFFFFF")
SAND = Mat("5A4014", "B08030", "E9C46A", "F4DC9C", "FFF0C8")


def totem():
    i = Icon()
    # feather crest
    i.line(6, 1, 6, 3, FEATHER); i.line(8, 0, 8, 3, OCHRE); i.line(10, 1, 10, 3, TEAL)
    i.rect(4, 3, 12, 13, WOOD)                       # post
    i.rect(3, 4, 13, 5, WOOD_DARK)                   # brow ledge
    i.rect(4, 6, 12, 7, WOOD)
    i.rect(5, 6, 6, 6, GLOW); i.rect(10, 6, 11, 6, GLOW)   # eyes
    i.rect(5, 8, 11, 9, MOUTH)                       # mouth
    i.rect(2, 8, 3, 9, BONE); i.rect(13, 8, 14, 9, BONE)    # tusks
    i.px(2, 7, BONE); i.px(14, 7, BONE)
    i.rect(4, 11, 12, 11, TEAL)                      # woven band
    i.rect(3, 13, 13, 14, WOOD_DARK)                 # plinth
    i.dots([(6, 8), (8, 8), (10, 8)], "EDE3C8")      # teeth
    i.dots([(5, 11), (7, 11), (9, 11), (11, 11)], "1B7F73")
    i.dot(8, 0, "F4C47A"); i.dot(6, 1, "FFFFFF")
    return i.image()


def basket():
    i = Icon()
    # handle
    for x, y in [(4, 5), (4, 4), (5, 3), (6, 2), (7, 2), (8, 2), (9, 2), (10, 3), (11, 4), (11, 5)]:
        i.px(x, y, WOOD)
    # food heaped on top
    i.ellipse(6.5, 6.5, 2, 1.7, BERRY)
    i.ellipse(9.5, 6, 1.8, 1.6, LEAF)
    i.ellipse(10.5, 7, 1.6, 1.4, BERRY)
    # body: a tapering woven bowl
    i.poly([(2, 7), (14, 7), (12.5, 14), (3.5, 14)], WICKER)
    i.rect(2, 7, 13, 7, WOOD)                        # rim
    i.image()  # (no-op; keeps shading consistent if extended)
    img = i
    for y in range(8, 14):
        for x in range(3, 13):
            if img.m[y][x] is WICKER and (x + y * 2) % 4 == 0:
                img.dot(x, y, "9A6A26")
    img.dots([(6, 6), (10, 6)], "FF9AA0")
    return img.image()


def mallet():
    i = Icon()
    i.line(2, 14, 8, 8, WOOD, 2)                     # haft
    i.poly([(6, 5), (10.5, 0.5), (15.5, 5.5), (11, 10)], STONE)   # stone head, turned 45 degrees
    i.line(7, 8, 9, 6, OCHRE)                        # lashing
    i.line(8, 9, 10, 7, OCHRE)
    i.dots([(11, 3), (12, 3), (10, 4)], "D0D0D6")
    return i.image()


def spear():
    i = Icon()
    i.line(1, 14, 9, 6, WOOD, 2)                     # shaft
    i.poly([(8.5, 6.5), (11, 2), (15, 0.5), (13.5, 5), (9.5, 7.5)], BONE)   # knapped bone point
    i.line(8, 7, 9, 8, OCHRE); i.line(7, 8, 8, 9, OCHRE)   # binding
    i.px(4, 12, TEAL); i.px(3, 12, TEAL); i.px(3, 13, FEATHER); i.px(2, 12, FEATHER)  # tied feather
    i.dots([(12, 2), (13, 2)], "FFFFFF")
    return i.image()


def shield():
    i = Icon()
    i.ellipse(8, 8, 7, 7, WICKER)                    # wicker rim
    i.ellipse(8, 8, 5.6, 5.6, HIDE)                  # stretched hide
    i.poly([(3, 6), (8, 9), (13, 6), (13, 8), (8, 11), (3, 8)], REDPAINT)   # painted chevron
    i.ellipse(8, 8, 1.6, 1.6, BONE)                  # bone boss
    i.dot(7, 7, "FBF6E6")
    return i.image()


def pack():
    i = Icon()
    i.line(1, 1, 14, 14, WOOD, 1)                    # carrying pole
    i.ellipse(8, 9.5, 5.5, 4.8, HIDE)                # bundle
    i.rect(7, 4, 9, 6, HIDE)                         # gathered neck
    i.rect(6, 5, 10, 5, TEAL)                        # tie
    i.line(4, 9, 12, 9, TEAL)                        # cord round the middle
    i.px(11, 3, TEAL); i.px(12, 2, TEAL)             # loose end
    i.dots([(5, 7), (6, 7)], "E6BC8A")
    return i.image()


def fishing_spear():
    i = Icon()
    i.line(1, 14, 7, 8, WOOD, 2)                     # shaft
    i.line(5, 4, 10, 9, BONE)                        # crossbar
    i.line(5, 4, 8, 1, BONE); i.line(7, 6, 13, 0, BONE); i.line(10, 9, 14, 5, BONE)   # three prongs
    i.px(9, 1, BONE); i.px(15, 5, BONE)              # barbs
    i.line(6, 8, 7, 9, TEAL)                         # cord
    return i.image()


def healer_staff():
    i = Icon()
    # crooked branch: a kink two thirds up
    i.line(2, 14, 6, 10, WOOD, 2); i.line(6, 10, 6, 8, WOOD, 2); i.line(7, 8, 9, 6, WOOD, 2)
    i.ellipse(11, 4.5, 3.6, 3.2, LEAF)               # herb bundle
    i.ellipse(11.5, 4, 1.3, 1.3, GLOW)               # glowing seed
    i.line(8, 7, 9, 8, OCHRE)
    i.dots([(9, 3), (13, 6)], "B6E68A"); i.dot(11, 3, "E6FFFA")
    return i.image()


def berry_cake():
    i = Icon()
    i.ellipse(8, 10, 6.5, 3.6, CAKE)                 # side
    i.ellipse(8, 8.5, 6.5, 3.2, Mat("4A2A12", "C4924E", "E0B878", "F4D8A0"))   # top, lighter
    for (x, y) in [(5, 8), (8, 7), (11, 8), (7, 10), (10, 9)]:
        i.ellipse(x + .5, y + .5, 1.1, 1.1, BERRY)
    i.dots([(5, 8), (8, 7), (11, 8), (7, 10), (10, 9)], "FF9AA0")
    i.dots([(6, 9), (9, 8), (12, 9)], "6A4222")      # seeds
    return i.image()


def smoked_meat():
    i = Icon()
    i.line(2, 14, 13, 3, BONE)                       # skewer
    i.px(14, 2, BONE); i.px(13, 2, BONE)
    for cx, cy in ((5, 10.5), (8, 7.5), (11, 4.5)):
        i.ellipse(cx, cy, 2.4, 2.0, MEAT)
    i.dots([(4, 9), (7, 6), (10, 3)], "F0B090")      # fat shine
    i.dots([(6, 11), (9, 8), (12, 5)], "4A1A12")     # char
    return i.image()


def gift_bundle():
    i = Icon()
    i.poly([(1, 9), (8, 4), (15, 9), (8, 15)], LEAF)     # broad leaf folded round the food
    i.line(8, 5, 8, 14, Mat("1E3A14", "2E5A20", "3E6E2A", "4E7E34", flat=True))  # midrib
    i.ellipse(8, 4, 2.2, 1.6, TEAL)                  # cord bow
    i.px(5, 3, TEAL); i.px(11, 3, TEAL)
    i.line(10, 3, 13, 0, FEATHER)                    # tucked feather
    i.px(7, 9, BERRY); i.px(9, 11, BERRY)
    i.dots([(7, 9), (9, 11)], "FF9AA0")
    return i.image()


RIVAL_BONE = Mat("4A3020", "B8A784", "D9CCB0", "EDE3C8", "FBF6E6")


def rival_totem():
    i = Icon()
    i.line(4, 0, 5, 3, BONE); i.line(11, 0, 10, 3, BONE)      # horns
    i.rect(4, 3, 11, 13, RIVAL_BONE)
    i.rect(4, 4, 11, 5, REDPAINT)                    # scowl paint
    i.rect(5, 6, 6, 6, Mat("4A2A00", "C08020", "FFD07A", "FFE6A8", flat=True))
    i.rect(9, 6, 10, 6, Mat("4A2A00", "C08020", "FFD07A", "FFE6A8", flat=True))
    i.rect(5, 8, 10, 9, MOUTH)
    i.rect(4, 11, 11, 11, REDPAINT)
    i.rect(3, 13, 12, 14, WOOD_DARK)
    i.dots([(6, 9), (8, 9), (10, 8)], "EDE3C8")
    i.dots([(5, 5), (10, 5)], "4A140E")               # angry brow notches
    return i.image()


ITEMS = {"totem": totem, "tribe_basket": basket, "tribe_mallet": mallet, "tribe_spear": spear,
         "tribe_shield": shield, "tribe_pack": pack, "tribe_fishing_spear": fishing_spear,
         "tribe_healer_staff": healer_staff, "berry_cake": berry_cake, "smoked_meat": smoked_meat,
         "gift_bundle": gift_bundle, "rival_totem": rival_totem}


# UI sprites: one shared near-black outline (#0B1316) as the kit's icons have, bold silhouettes, 2 to 3 tones.
INK = "0B1316"


def _ui(n=9):
    return Icon(n, outline=INK)


def role_gatherer():
    i = _ui()
    i.rect(1, 4, 7, 4, WOOD)
    i.poly([(1, 4.5), (8, 4.5), (6.8, 8), (2.2, 8)], WICKER)
    i.ellipse(3.5, 3.5, 1.4, 1.3, BERRY); i.ellipse(5.8, 3.3, 1.3, 1.2, LEAF)
    i.dot(3, 3, "FF9AA0")
    return i.image()


def role_builder():
    i = _ui()
    i.line(1, 7, 4, 4, WOOD, 2)
    i.poly([(3.5, 3.5), (5.5, 1), (8.5, 3.5), (6, 6)], STONE)
    i.dot(5, 2, "D0D0D6")
    return i.image()


def role_hunter():
    i = _ui()
    i.line(1, 7, 5, 3, WOOD, 2)
    i.poly([(4.5, 3.5), (6, 1), (8.5, 0.5), (7.5, 3), (5.5, 4.5)], BONE)
    i.dot(6, 1, "FBF6E6")
    return i.image()


def role_guard():
    i = _ui()
    i.poly([(1, 1), (8, 1), (8, 4), (4.5, 8.5), (1, 4)], HIDE)
    i.poly([(2, 3), (4.5, 4.5), (7, 3), (7, 4.5), (4.5, 6), (2, 4.5)], REDPAINT)
    return i.image()


def role_trader():
    i = _ui()
    i.line(0, 1, 8, 8, WOOD)
    i.ellipse(4.5, 5.2, 3, 2.6, HIDE)
    i.rect(2, 5, 6, 5, TEAL)
    return i.image()


def role_idle():
    i = _ui()
    i.ellipse(4.5, 4.5, 3.3, 3.3, SAND)
    i.ellipse(5.8, 3.6, 2.6, 2.6, Mat(INK, INK, INK, INK, flat=True))  # crescent moon: resting
    img = i.image()
    for y in range(9):
        for x in range(9):
            if img.getpixel((x, y))[:3] == (11, 19, 22) and i.m[y][x] is not None:
                img.putpixel((x, y), (0, 0, 0, 0))
    return _reoutline(img)


def food():
    i = _ui()
    i.line(5, 1, 7, 0, WOOD)
    i.ellipse(4.5, 5.2, 3.3, 3.0, BERRY)
    i.ellipse(6.5, 2, 1.4, 1, LEAF)
    i.dot(3, 4, "FF9AA0")
    return i.image()


def _reoutline(img):
    from PIL import Image
    out = img.copy()
    n = img.width
    for y in range(n):
        for x in range(n):
            if img.getpixel((x, y))[3]:
                continue
            for dx, dy in ((0, 1), (1, 0), (0, -1), (-1, 0)):
                xx, yy = x + dx, y + dy
                if 0 <= xx < n and 0 <= yy < n and img.getpixel((xx, yy))[3] and img.getpixel((xx, yy))[:3] != (11, 19, 22):
                    out.putpixel((x, y), (11, 19, 22, 255))
                    break
    return out


def order_work():
    i = _ui(16)
    i.line(2, 13, 8, 7, WOOD, 2)
    i.poly([(7, 4), (10, 1), (14, 5), (11, 8)], STONE)
    i.line(10, 10, 13, 14, LEAF, 1); i.line(12, 9, 13, 14, LEAF, 1)
    i.ellipse(11.5, 9, 1.3, 2, SAND); i.ellipse(13.5, 8.5, 1.2, 1.8, SAND)
    i.dot(11, 2, "D0D0D6")
    return i.image()


def order_rally():
    i = _ui(16)
    i.line(4, 1, 4, 14, WOOD, 2)                     # standard pole
    i.poly([(6, 1.5), (15, 4), (6, 7)], TEAL)        # pennant
    i.poly([(6, 7), (13, 9), (6, 11)], SAND)
    i.px(4, 0, BONE); i.px(5, 0, BONE)
    return i.image()


def order_defend():
    i = _ui(16)
    i.line(1, 14, 14, 1, WOOD, 1)                    # spear behind
    i.px(14, 0, BONE); i.px(15, 0, BONE); i.px(15, 1, BONE); i.px(13, 1, BONE)
    i.poly([(2, 2), (13, 2), (13, 8), (7.5, 14.5), (2, 8)], HIDE)
    i.poly([(4, 5), (7.5, 7.5), (11, 5), (11, 7.5), (7.5, 10), (4, 7.5)], REDPAINT)
    i.ellipse(7.5, 4.5, 1.3, 1.1, BONE)
    return i.image()


def role_miner():
    i = _ui()
    i.line(1, 8, 6, 3, WOOD, 2)                                   # haft
    i.poly([(2, 2), (5, 0.5), (8.5, 2.5), (8, 4), (5, 2.5), (3, 3.5)], STONE)   # pick head
    i.dot(5, 1, "D0D0D6")
    return i.image()


def role_crier():
    i = _ui()
    i.poly([(1, 3.5), (5, 1.5), (5, 7.5), (1, 5.5)], BONE)       # horn, mouth to the right
    i.rect(0, 4, 1, 5, WOOD)
    i.dot(7, 2, "E9C46A"); i.dot(8, 4, "E9C46A"); i.dot(7, 7, "E9C46A")   # the call going out
    return i.image()


def role_hauler():
    i = _ui()
    i.rect(1, 2, 7, 7, WOOD)                                      # a chest: what it fills
    i.rect(1, 4, 7, 4, WOOD_DARK)
    i.rect(4, 4, 4, 5, SAND)
    i.dot(2, 2, "E2BE8A"); i.dot(3, 2, "E2BE8A")
    return i.image()


def role_scout():
    i = _ui()
    i.ellipse(4.5, 4.5, 3.6, 2.5, TEAL)                           # a watching eye
    i.dot(4, 4, INK); i.dot(4, 3, INK); i.dot(4, 5, INK); i.dot(3, 3, "FFFFFF")
    return i.image()


def role_fisher():
    i = _ui()
    i.ellipse(3.6, 4.5, 2.9, 2.2, TEAL)                           # a fish, head left
    i.rect(6, 4, 6, 4, TEAL); i.rect(7, 3, 7, 5, TEAL); i.rect(8, 2, 8, 6, TEAL)
    i.dot(2, 4, INK); i.dot(4, 3, "FFFFFF")
    return i.image()


def role_earthworks():
    i = _ui()
    i.line(4, 0, 4, 4, WOOD, 2)
    i.poly([(2, 4), (7, 4), (7, 6.5), (4.5, 8.8), (2, 6.5)], STONE)   # a spade
    i.dot(3, 5, "D0D0D6")
    return i.image()


UI_ICONS = {"role_fisher": role_fisher, "role_earthworks": role_earthworks, "role_hauler": role_hauler, "role_scout": role_scout, "role_gatherer": role_gatherer, "role_builder": role_builder, "role_hunter": role_hunter,
            "role_guard": role_guard, "role_trader": role_trader, "role_idle": role_idle, "food": food,
            "role_miner": role_miner, "role_crier": role_crier}
UI_GLYPHS = {"order_work": order_work, "order_rally": order_rally, "order_defend": order_defend}


# Rival tribe glyphs (gui/sprites/tribe/, 16x16)
GOOD = Mat(INK, "3C8C50", "7BD389", "A8E8B0", flat=False)
BAD = Mat(INK, "963828", "E5646B", "F08A80")


def rival_friendly():
    i = _ui(16)
    # an open paw, palm out: four toe pads over a palm pad
    i.ellipse(8.5, 11, 5, 3.6, GOOD)                 # palm pad
    i.rect(3, 3, 5, 5, GOOD); i.rect(7, 1, 9, 4, GOOD); i.rect(11, 3, 13, 5, GOOD)   # toe pads
    return i.image()


def rival_wary():
    i = _ui(16)
    i.poly([(1, 8), (5, 5), (11, 5), (15, 8), (11, 11), (5, 11)], SAND)   # narrowed eye
    i.ellipse(8, 8, 2.4, 2.4, WOOD_DARK)
    i.rect(1, 3, 14, 4, Mat(INK, INK, INK, INK, flat=True))               # lowered brow
    i.dot(7, 7, "FBF6E6")
    return i.image()


def rival_hostile():
    i = _ui(16)
    i.line(1, 14, 12, 3, WOOD); i.line(14, 14, 3, 3, WOOD)
    for pts in ([(11, 4), (12, 1), (15, 0), (14, 3)], [(4, 4), (3, 1), (0, 0), (1, 3)]):
        i.poly(pts, BAD)
    return i.image()


def route_raid():
    i = _ui(16)
    i.line(7, 8, 7, 15, WOOD, 2)                     # torch handle
    i.rect(6, 7, 9, 8, OCHRE)
    i.poly([(4, 7), (5, 3), (7, 4), (8, 0), (10, 3), (11, 2), (12, 7)], BAD)   # flame
    i.ellipse(8, 5.5, 1.6, 1.8, SAND)
    return i.image()


def route_trade():
    i = _ui(16)
    i.ellipse(8, 9, 4.5, 3.8, HIDE)                  # bundle in the middle
    i.rect(4, 8, 12, 8, TEAL)
    i.poly([(1, 2), (9, 2), (9, 0), (13, 3.5), (9, 7), (9, 5), (1, 5)], SAND)          # arrow out
    i.poly([(15, 13), (7, 13), (7, 15.5), (3, 12), (7, 8.5), (7, 11), (15, 11)], GOOD)   # arrow back
    return i.image()


def route_trials():
    i = _ui(16)
    for x0 in (3, 7, 11):                            # three claw marks
        i.line(x0, 6, x0 + 2, 14, SAND, 2)
    i.poly([(6, 0), (10, 0), (11, 3), (8, 5), (5, 3)], FEATHER)   # a feather of respect
    i.px(8, 1, OCHRE)
    return i.image()


def trial_food():
    i = _ui(16)
    i.ellipse(5, 9.5, 3.6, 3.4, BERRY)
    i.ellipse(6, 5, 1.6, 1.1, LEAF)
    i.ellipse(11, 8, 3, 3.6, MEAT)                   # drumstick
    i.line(12, 11, 14, 14, BONE, 2)
    i.dots([(4, 8), (10, 6)], "FFFFFF")
    return i.image()


def trial_alpha():
    i = _ui(16)
    i.line(1, 1, 4, 5, BONE, 2); i.line(14, 1, 11, 5, BONE, 2)    # horns
    i.ellipse(8, 8, 5, 4.6, BONE)                    # skull
    i.rect(5, 12, 10, 13, BONE)                      # jaw
    i.ellipse(5.8, 8, 1.3, 1.5, Mat(INK, INK, INK, INK, flat=True))
    i.ellipse(10.2, 8, 1.3, 1.5, Mat(INK, INK, INK, INK, flat=True))
    i.dots([(6, 13), (8, 13), (10, 13)], "0B1316")
    i.dots([(6, 8), (10, 8)], "E5646B")
    return i.image()


def trial_bluff():
    i = _ui(16)
    i.poly([(1, 3), (9, 3), (9, 9), (5, 14), (1, 9)], HIDE)       # your shield, held
    i.poly([(2, 5.5), (5, 7.5), (8, 5.5), (8, 7.5), (5, 9.5), (2, 7.5)], REDPAINT)
    for (x0, y0, x1, y1) in ((11, 3, 14, 1), (11, 7, 15, 7), (11, 11, 14, 13)):   # impact lines
        i.line(x0, y0, x1, y1, SAND)
    return i.image()


def rival_won():
    i = _ui(16)
    i.rect(2, 2, 8, 13, RIVAL_BONE)                  # their totem
    i.rect(2, 3, 8, 4, REDPAINT)
    i.rect(3, 6, 4, 6, SAND); i.rect(6, 6, 7, 6, SAND)
    i.rect(3, 8, 7, 9, MOUTH)
    i.rect(1, 13, 9, 14, WOOD_DARK)
    i.line(9, 10, 11, 12, GOOD, 2); i.line(11, 12, 14, 5, GOOD, 2)   # tick
    return i.image()


TRIBE_GLYPHS = {"rival_friendly": rival_friendly, "rival_wary": rival_wary, "rival_hostile": rival_hostile,
                "route_raid": route_raid, "route_trade": route_trade, "route_trials": route_trials,
                "trial_food": trial_food, "trial_alpha": trial_alpha, "trial_bluff": trial_bluff,
                "rival_won": rival_won}
