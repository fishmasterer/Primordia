"""The rest of the vehicle editor's parts, in families: so that every list is at least as long as the one in Spore's vehicle
editors (60 bodies, 32 seats, 28 land, 20 sea and 32 air movers, 20 weapons, 16 for trade, 16 to sway, 32 lights, 48 trims).
A family shares a shape or a job; each of its parts has its own look, and its own trade of weight, hull and cost.
make.py runs this. Shapes and names are ours.
"""
import math


def add(m):
    part, b, spin, swing, set_at, slide = m.part, m.b, m.spin, m.swing, m.set_at, m.slide
    P, W, L, BN = m.PLANKS, m.WOOL, m.LOGS, m.BANNERS
    IRON, STEEL, COPPER, GOLD, DARK = m.IRON, m.STEEL, m.COPPER, m.GOLD, m.DARK
    ALL = m.ALL

    def drum(axis, c, r, lo, hi, mat, *how, sides=4):
        """Something round along an axis, between two places on it: a few boxes, each turned a little further."""
        k, out = 'xyz'.index(axis), []
        i, j = [n for n in range(3) if n != k]
        for n in range(sides):
            f, a = [0, 0, 0], [0, 0, 0]
            wide, thin = r * math.cos(math.pi / (2 * sides)), r * math.sin(math.pi / (2 * sides))
            f[k], a[k] = lo - n * 0.02, hi + n * 0.02
            f[i], a[i], f[j], a[j] = c[i] - wide, c[i] + wide, c[j] - thin, c[j] + thin
            out.append(b(*f, *a, mat, *([set_at(axis, c, 180 / sides * n)] if n else []), *how))
        return out

    def ball(c, r, mat):
        """Something round every way, in layers."""
        out = []
        for lo, hi, k in ((-1, -0.72, 0.5), (-0.72, -0.3, 0.86), (-0.3, 0.3, 1), (0.3, 0.72, 0.86), (0.72, 1, 0.5)):
            w = r * k
            out.append(b(c[0] - w, c[1] + lo * r, c[2] - w, c[0] + w, c[1] + hi * r, c[2] + w, mat))
        return out

    def steps(n, y0, y1, z0, z1, mat, x0=0, x1=16, least=0.15):
        """A slope down to the front, in steps."""
        d, out = (z1 - z0) / n, []
        for i in range(n):
            top = y0 + (y1 - y0) * (least + (1 - least) * (1 - (i + 0.5) / n))
            out.append(b(x0, y0, z0 + i * d, x1, top, z0 + (i + 1) * d, mat))
        return out

    # ---- bodies: eighteen shapes, each in timber and in iron ---------------------------------------------------
    floor = [b(1, 5, 0.2, 4, 8, 15.8, 'wood'), b(12, 5, 0.2, 15, 8, 15.8, 'wood')]
    def stripe(y=11, z0=0.0, z1=16):
        return [b(-0.3, y, z0 - 0.2, 16.3, y + 1.5, z1 + 0.2, 'trim')]
    shapes = [
        ('block', 'Block', 'side panel', 1, floor + [b(0, 8, 0, 16, 16, 16, 'hull')] + stripe(), 'back', None),
        ('low', 'Low', 'body', 0, [b(0, 5, 0, 16, 11, 16, 'hull'), b(2, 11, 0, 14, 12, 16, 'wood')] + stripe(8), None, None),
        ('nose', 'Sloped', 'nose', 0, floor + steps(5, 6, 16, 0, 16, 'hull', 0, 16, 0.3) + stripe(6.5), 'front', 'front'),
        ('snub', 'Snub', 'nose', 1, floor + [b(0, 7, 0, 16, 16, 9, 'hull'), b(1, 7, 9, 15, 14, 13, 'hull'), b(3, 7, 13, 13, 12, 16, 'hull')] + stripe(9.5, 0, 9), 'front', 'front'),
        ('wedge', 'Wedge', 'nose', 0, [b(0, 5, 0, 16, 13, 4, 'hull'), b(1.5, 5, 4, 14.5, 12, 8, 'hull'), b(3.5, 5, 8, 12.5, 11, 12, 'hull'), b(6, 5, 12, 10, 10, 16, 'hull'), b(7, 10, 2, 9, 14, 13, 'trim')], 'front', 'front'),
        ('tail', 'Swept', 'tail', 0, floor + [b(0, 6, 9, 16, 16, 16, 'hull'), b(1, 7, 4, 15, 15, 9, 'hull'), b(3, 8, 0, 13, 13.5, 4, 'hull'), b(6.5, 13, 0, 9.5, 19, 7, 'trim')], 'back', 'back'),
        ('barrel', 'Barrel', 'body', 1, drum('z', [8, 8, 8], 8.2, 0, 16, 'hull') + drum('z', [8, 8, 8], 8.7, 3, 4.5, 'trim') + drum('z', [8, 8, 8], 8.7, 11.5, 13, 'trim'), None, None),
        ('cone', 'Cone', 'nose', 0, [x for i, r in enumerate((8.2, 7, 5.4, 3.4)) for x in drum('z', [8, 8, 8], r, i * 4, i * 4 + 4, 'hull')] + drum('z', [8, 8, 8], 1.6, 16, 19, 'trim'), 'front', 'front'),
        ('cab', 'Windowed', 'cab', 1, floor + [b(0, 6, 0, 16, 9, 16, 'hull'), b(0, 14, 0, 16, 16, 16, 'hull')] + [b(x, 9, z, x + 2, 14, z + 2, 'trim') for x in (0, 14) for z in (0, 14)] + [b(0.6, 9, 0.6, 15.4, 14, 15.4, 'glass')], None, None),
        ('ribbed', 'Ribbed', 'body', 1, floor + [b(1, 7, 0, 15, 15, 16, 'hull')] + [b(-0.2, 6.5, z, 16.2, 16, z + 1.6, 'trim') for z in (1, 5.4, 9.8, 13.6)], None, None),
        ('arch', 'Arched', 'body', 0, floor + [b(0, 7, 0, 16, 11, 16, 'hull'), b(1.5, 11, 0, 14.5, 14, 16, 'hull'), b(4, 14, 0, 12, 16, 16, 'hull')] + stripe(9), None, None),
        ('panel', 'Panelled', 'body', 1, floor + [b(0.8, 7, 0.8, 15.2, 16, 15.2, 'hull')] + [b(0, 7, z, 16, 16, z + 1.6, 'wood') for z in (0, 14.4)] + [b(0, 14.6, 0.4, 16, 16.1, 15.6, 'wood'), b(0, 7, 0.4, 16, 8.5, 15.6, 'wood')], None, None),
        ('vent', 'Vented', 'body', 0, floor + [b(1, 7, 0, 15, 16, 16, 'engine')] + [b(0, y, 0.5, 16, y + 1.4, 15.5, 'hull') for y in (7, 9.6, 12.2, 14.8)], None, None),
        ('grille', 'Grilled', 'nose', 1, floor + [b(0, 6, 0, 16, 16, 13, 'hull'), b(1, 7, 13, 15, 15, 14, 'engine')] + [b(x, 7, 13.5, x + 1.2, 15, 15.4, 'trim') for x in (1.5, 4.4, 7.4, 10.3, 13.2)], 'front', 'front'),
        ('finned', 'Finned', 'tail', 0, floor + [b(1, 7, 0, 15, 14, 16, 'hull')] + [b(x, 12, 0, x + 1.6, 16 + i, 9 - i * 2, 'trim') for x in (0.4, 14) for i in (0, 3)], 'back', None),
        ('dome', 'Domed', 'top', 0, [b(0, 0, 0, 16, 5, 16, 'hull'), b(1.5, 5, 1.5, 14.5, 9, 14.5, 'hull'), b(3.5, 9, 3.5, 12.5, 12, 12.5, 'hull'), b(-0.3, 1, -0.3, 16.3, 2.6, 16.3, 'trim')], 'up', None),
        ('long', 'Long', 'body', 2, [b(1, 5, 0, 4, 8, 32, 'wood'), b(12, 5, 0, 15, 8, 32, 'wood'), b(0, 8, 0, 16, 16, 32, 'hull'), b(-0.3, 11, -0.2, 16.3, 12.5, 32.2, 'trim')], None, None),
        ('prow', 'Long', 'nose', 2, floor + steps(8, 5, 16, 0, 32, 'hull', 0.5, 15.5, 0.25) + [b(7, 6, 1, 9, 17, 14, 'trim'), b(7, 6, 14, 9, 12, 25, 'trim')], 'front', 'front'),
    ]
    def made(mat, iron):
        """An iron part is iron where a timber one is boards or painted trim."""
        return ('engine' if mat in ('wood', 'trim') else mat) if iron else ('wood' if mat == 'engine' else mat)
    def rivets(boxes):
        """Bolt heads up both sides of the biggest plate."""
        q = max((x for x in boxes if x[6] in ('hull', 'engine') and len(x) == 7), key=lambda x: (x[4] - x[1]) * (x[5] - x[2]), default=None)
        if q is None:
            return []
        return [b(q[0] - 0.7, y, z, q[3] + 0.7, y + 1.2, z + 1.2, 'engine') for y in (q[1] + 1, q[4] - 2) for z in (q[2] + 0.8, q[5] - 2)]
    metals = {'timber': (P, '#minecraft:planks', None), 'iron': ('iron_ingot', 'minecraft:iron_ingot', IRON)}
    for id, first, noun, more, boxes, shut, clear in shapes:
        big = id in ('long', 'prow')
        for metal, (pay, _, skin) in metals.items():
            iron = metal == 'iron'
            mass, hull = (3 + more if iron else 2 + more // 2) * (2 if big else 1), (7 + 2 * more if iron else 3 + more) * (2 if big else 1)
            look = [[*x[:6], made(x[6], iron), *x[7:]] for x in boxes] + (rivets(boxes) if iron else [])
            part(f'{id}_{metal}', f'{first} {metal} {noun}', 'body', mass, f"{'Iron: tougher than timber, but heavier' if iron else 'Timber: light, so it keeps your speed'}.", look,
                 {pay: (2 if iron else 3) * (2 if big else 1) + more % 2}, join=[s for s in ALL if s != shut], open=clear if clear == 'front' else None,
                 size=[1, 1, 2] if big else None, hull=hull, skin=skin, ways='ahead' if clear else 'any')

    # ---- boats, floors and beds
    rail = [b(-0.6, 14.5, -0.1, 2.4, 16.6, 16.1, 'trim'), b(13.6, 14.5, -0.1, 16.6, 16.6, 16.1, 'trim')]
    side = [b(0, 4, 0, 2, 16, 16, 'hull'), b(14, 4, 0, 16, 16, 16, 'hull'), b(2, 4, 0.2, 14, 5, 15.8, 'wood')]
    boats = [
        ('round_bow', 'Round bow', [b(1, 1, 0, 15, 4, 8, 'hull'), b(0, 4, 0, 16, 16, 6, 'hull'), b(1.2, 4, 6, 14.8, 16, 10, 'hull'), b(3.4, 4.5, 10, 12.6, 16, 13, 'hull'), b(6, 6, 13, 10, 16, 15, 'hull'), b(-0.6, 14.6, 0, 16.6, 16.6, 6.2, 'trim')], 'front', 1, 5, 20, {P: 4}, None),
        ('high_bow', 'High bow', [b(2, 0, 0, 14, 4, 6, 'hull'), b(0, 4, 0, 16, 16, 5, 'hull'), b(2, 5, 5, 14, 18, 9, 'hull'), b(4.5, 7, 9, 11.5, 21, 12, 'hull'), b(6.8, 8, 12, 9.2, 26, 15, 'trim')], 'front', 2, 7, 20, {P: 5}, None),
        ('iron_bow', 'Iron bow', [b(1, 0, 0, 15, 4, 7, 'engine'), b(0, 4, 0, 16, 16, 5, 'hull'), b(1.8, 4, 5, 14.2, 16, 9, 'hull'), b(4.4, 3, 9, 11.6, 15, 13, 'hull'), b(7, 0, 12, 9, 14, 16.5, 'engine')], 'front', 3, 12, 30, {'iron_ingot': 4}, IRON),
        ('stern', 'Stern', [b(2, 0, 3, 14, 4, 16, 'hull'), *side, b(0, 4, -0.2, 16, 19, 2, 'hull'), b(-0.6, 18.5, -0.6, 16.6, 20.5, 2.6, 'trim'), b(3, 9, -0.8, 6, 14, 0, 'glass'), b(10, 9, -0.8, 13, 14, 0, 'glass'), *rail], 'back', 2, 7, 20, {P: 5}, None),
        ('iron_hull', 'Iron hull section', [b(2, 0, 0, 14, 4, 16, 'engine'), b(0, 4, 0, 2, 16, 16, 'hull'), b(14, 4, 0, 16, 16, 16, 'hull'), b(2, 4, 0.2, 14, 6, 15.8, 'engine')] + rail, None, 3, 12, 30, {'iron_ingot': 4}, IRON),
        ('pontoon', 'Twin floats', drum('z', [3, 4, 8], 3.6, 0, 16, 'hull') + drum('z', [13, 4, 8], 3.6, 0, 16, 'hull') + [b(0, 12, 0, 16, 15, 16, 'wood'), b(2, 7, 2, 4, 12, 4, 'engine'), b(12, 7, 2, 14, 12, 4, 'engine'), b(2, 7, 12, 4, 12, 14, 'engine'), b(12, 7, 12, 14, 12, 14, 'engine')], None, 2, 3, 30, {P: 5, 'iron_ingot': 1}, IRON),
        ('raft', 'Log raft', [x for i in range(4) for x in drum('z', [2 + i * 4, 6, 8], 2.1, 0, 16, 'wood')] + [b(0, 7.6, 2, 16, 9, 4, 'cloth'), b(0, 7.6, 12, 16, 9, 14, 'cloth')], None, 1, 2, 20, {L: 1, 'string': 1}, None),
        ('barrel_float', 'Barrel float', drum('x', [8, 5, 4], 4, 0, 16, 'wood') + drum('x', [8, 5, 12], 4, 0, 16, 'wood') + [b(1, 9, 0, 3, 11, 16, 'engine'), b(13, 9, 0, 15, 11, 16, 'engine'), b(0, 11, 0, 16, 13, 16, 'hull')], None, 3, 3, 40, {P: 6, 'iron_ingot': 1}, IRON),
        ('planked_hull', 'Lapped hull section', [b(3, 0, 0, 13, 2, 16, 'wood')] + [b(2.4 - i * 0.8, 2 + i * 3.5, 0, 13.6 + i * 0.8, 5.5 + i * 3.5, 16, 'hull' if i % 2 else 'wood') for i in range(4)] + rail, None, 2, 8, 20, {P: 5}, None),
        ('reed_hull', 'Reed hull section', [x for y, xs in ((3, (4, 12)), (8, (1.5, 14.5)), (13, (1, 15))) for q in xs for x in drum('z', [q, y, 8], 3, 0, 16, 'cloth')] + [b(4, 3, 0, 12, 6, 16, 'cloth')], None, 1, 3, 30, {'wheat': 4, 'string': 1}, None),
    ]
    for id, name, boxes, clear, mass, hull, floats, cost, skin in boats:
        part(id, name, 'body', mass, f'Floats {floats} weight and adds {hull} hull.', boxes, cost, join=[s for s in ALL if s != clear], open='front' if clear == 'front' else None,
             hull=hull, float=floats, skin=skin, ways='ahead' if clear else 'along')
    decks = [
        ('iron_deck', 'Iron deck', [b(0, 12.5, 0, 16, 16, 16, 'hull')] + [b(x, 9, 0, x + 2, 12.5, 16, 'engine') for x in (1, 7, 13)], 3, 8, {'iron_ingot': 2}, IRON),
        ('grating', 'Grating', [b(0, 13, 0, 16, 16, 1.5, 'engine'), b(0, 13, 14.5, 16, 16, 16, 'engine')] + [b(x, 14, 1.5, x + 1.2, 15.8, 14.5, 'engine') for x in (0, 3, 6, 8.8, 11.8, 14.8)] + [b(0, 13, 7, 16, 14, 9, 'engine')], 1, 2, {'iron_nugget': 6}, IRON),
        ('checked_deck', 'Checked deck', [b(0, 12, 0, 16, 15.4, 16, 'wood')] + [b(x, 15, z, x + 8, 16, z + 8, 'hull' if x == z else 'trim') for x in (0, 8) for z in (0, 8)], 2, 3, {P: 3}, None),
        ('carpet_deck', 'Carpeted deck', [b(0, 12, 0, 16, 15, 16, 'wood'), b(1, 15, 0, 15, 16, 16, 'cloth')], 2, 3, {P: 3, W: 1}, None),
    ]
    for id, name, boxes, mass, hull, cost, skin in decks:
        part(id, name, 'body', mass, 'A flat floor. People can walk about on it while you drive.', boxes, cost, hull=hull, deck=True, skin=skin)
    beds = [
        ('stake_bed', 'Stake bed', [b(0, 7, 0, 16, 10, 16, 'wood')] + [b(x, 10, z, x + 1.2, 20, z + 1.6, 'wood') for x in (0, 14.8) for z in (0.5, 5, 9.5, 14)] + [b(x, y, 0, x + 0.8, y + 1.6, 16, 'hull') for x in (0.2, 15) for y in (12, 16)], 5, 5, {P: 4, 'stick': 4}, None),
        ('iron_bed', 'Iron bed', [b(0, 7, 0, 16, 10, 16, 'engine'), b(0, 10, 0, 1.5, 17, 16, 'hull'), b(14.5, 10, 0, 16, 17, 16, 'hull'), b(-0.4, 16, -0.1, 2, 18, 16.1, 'trim'), b(14, 16, -0.1, 16.4, 18, 16.1, 'trim')], 7, 10, {'iron_ingot': 4}, IRON),
        ('flat_bed', 'Flat bed', [b(0, 11, 0, 16, 14, 16, 'wood'), b(2, 8, 0, 5, 11, 16, 'engine'), b(11, 8, 0, 14, 11, 16, 'engine'), b(-0.3, 13, 0, 0.7, 16, 16, 'hull'), b(15.3, 13, 0, 16.3, 16, 16, 'hull')], 4, 3, {P: 4}, DARK),
    ]
    for id, name, boxes, mass, hull, cost, skin in beds:
        part(id, name, 'body', mass, f'8 cargo, and one load can stand on it. {hull} hull.', boxes, cost, kin='bed', limit=6, hull=hull, cargo=8, bed=True, skin=skin)

    # ---- seats: sixteen open, sixteen under glass ---------------------------------------------------------------
    legs = [b(2, 0, 3, 3.6, 5, 4.6, 'wood'), b(12.4, 0, 3, 14, 5, 4.6, 'wood'), b(2, 0, 10.4, 3.6, 5, 12, 'wood'), b(12.4, 0, 10.4, 14, 5, 12, 'wood'), b(1.5, 5, 2.5, 14.5, 7, 12.5, 'wood')]
    box = [b(1.5, 0, 2.5, 14.5, 7, 12.5, 'hull'), b(1.2, 0, 2.2, 14.8, 1.5, 12.8, 'trim')]
    post = [b(4, 0, 4, 12, 1.5, 12, 'engine'), b(6.8, 1.5, 6.8, 9.2, 5, 9.2, 'engine'), b(3, 5, 3, 13, 7, 13, 'hull')]
    pad = [b(3, 7, 3.4, 13, 8.2, 12.4, 'cloth')]
    low = [b(2.5, 7, 2, 13.5, 11.5, 3.6, 'hull')]
    tall = [b(2.5, 7, 1.6, 13.5, 20, 3.4, 'hull'), b(3.4, 9, 3.4, 12.6, 18.5, 4.2, 'cloth')]
    fan = [b(2.5, 7, 2, 13.5, 13, 3.4, 'hull'), b(4, 13, 2, 12, 16, 3.4, 'hull'), b(6, 16, 2, 10, 18, 3.4, 'trim')]
    arms = [b(1.2, 7, 3, 3, 11, 12, 'wood'), b(13, 7, 3, 14.8, 11, 12, 'wood')]
    seats = [
        ('stool', 'Stool', post + pad, 1, 1, 1, {P: 2}, None), ('box_seat', "Driver's box", box + pad + low, 2, 1, 4, {P: 3}, None),
        ('chair', 'Chair', legs + pad + tall, 2, 1, 2, {P: 3}, None), ('armchair', 'Armchair', box + pad + low + arms, 3, 1, 5, {P: 3, W: 1}, None),
        ('throne', 'Throne', box + pad + tall + arms + [b(2, 20, 1.4, 4, 23, 3.6, 'engine'), b(12, 20, 1.4, 14, 23, 3.6, 'engine'), b(7, 20, 1.4, 9, 24, 3.6, 'engine')], 5, 1, 8, {P: 4, 'gold_ingot': 2}, GOLD),
        ('fan_seat', 'Shell seat', post + pad + fan, 2, 1, 3, {P: 3}, IRON),
        ('saddle', 'Saddle', [b(4, 0, 1, 12, 3, 15, 'wood'), b(3, 3, 3, 13, 6, 13, 'hull'), b(4.5, 6, 4.5, 11.5, 7, 11.5, 'cloth'), b(5, 6, 1.6, 11, 10, 3.6, 'hull'), b(6.6, 6, 12.4, 9.4, 11, 14, 'engine'), b(1.8, 0, 7, 3, 5, 9, 'engine'), b(13, 0, 7, 14.2, 5, 9, 'engine')], 1, 1, 1, {'leather': 2}, IRON),
        ('long_saddle', 'Long saddle', [b(4, 0, 0, 12, 3, 32, 'wood'), b(3, 3, 2, 13, 6, 30, 'hull'), b(4.5, 6, 4, 11.5, 7, 28, 'cloth'), b(5, 6, 1, 11, 11, 3, 'hull'), b(6.6, 6, 29, 9.4, 12, 31, 'engine')], 2, 2, 2, {'leather': 4}, IRON),
        ('pew', 'Pew', [b(0.5, 0, 3, 2.5, 14, 13, 'hull'), b(13.5, 0, 3, 15.5, 14, 13, 'hull'), b(2.5, 5, 3, 13.5, 7, 13, 'wood'), b(2.5, 7, 3, 13.5, 16, 4.6, 'wood')], 4, 2, 5, {P: 5}, None),
        ('sofa', 'Sofa', [b(0, 0, 2, 16, 6, 14, 'hull'), b(2, 6, 4, 14, 8.6, 14, 'cloth'), b(0, 6, 1, 16, 15, 4, 'cloth'), b(0, 6, 4, 2.4, 11, 14, 'cloth'), b(13.6, 6, 4, 16, 11, 14, 'cloth')], 5, 2, 5, {P: 3, W: 3}, None),
        ('basket', 'Basket', [b(1, 0, 1, 15, 2, 15, 'wood'), b(1, 2, 1, 15, 11, 2.4, 'wood'), b(1, 2, 13.6, 15, 11, 15, 'wood'), b(1, 2, 2.4, 2.4, 11, 13.6, 'wood'), b(13.6, 2, 2.4, 15, 11, 13.6, 'wood'), b(0.4, 10.6, 0.4, 15.6, 12.4, 2.6, 'cloth'), b(0.4, 10.6, 13.4, 15.6, 12.4, 15.6, 'cloth'), b(0.4, 10.6, 2.6, 2.6, 12.4, 13.4, 'cloth'), b(13.4, 10.6, 2.6, 15.6, 12.4, 13.4, 'cloth'), b(4, 2, 4, 12, 5, 9, 'wood')], 2, 2, 3, {'stick': 8, 'string': 2}, None),
        ('nest', 'Lookout', [b(6.5, 0, 6.5, 9.5, 12, 9.5, 'wood'), b(2, 12, 2, 14, 13.5, 14, 'wood')] + [b(x, 13.5, z, x + 1.4, 20, z + 1.4, 'wood') for x in (2, 12.6) for z in (2, 12.6)] + [b(1.6, 19, 1.6, 14.4, 20.6, 3.6, 'trim'), b(1.6, 19, 12.4, 14.4, 20.6, 14.4, 'trim'), b(1.6, 19, 3.6, 3.6, 20.6, 12.4, 'trim'), b(12.4, 19, 3.6, 14.4, 20.6, 12.4, 'trim')], 2, 1, 2, {P: 3, 'stick': 2}, None),
        ('parasol_seat', 'Shaded seat', legs + pad + low + [b(7.4, 7, 1.6, 8.6, 28, 2.8, 'wood'), b(1, 26, 0, 15, 27.5, 14, 'cloth'), b(4, 27.5, 3, 12, 29, 11, 'cloth')], 3, 1, 2, {P: 3, W: 2}, None),
        ('stirrup', 'Standing perch', [b(2, 0, 2, 14, 2, 14, 'engine'), b(3, 2, 12.4, 4.4, 15, 13.8, 'engine'), b(11.6, 2, 12.4, 13, 15, 13.8, 'engine'), b(2, 14, 12, 14, 16, 14.2, 'trim')], 1, 1, 1, {'iron_ingot': 1}, IRON),
        ('cushions', 'Cushions', [b(0.5, 0, 0.5, 15.5, 1.5, 15.5, 'cloth'), b(2, 1.5, 2, 9, 4.5, 9, 'hull'), b(8, 1.5, 7, 14.5, 4, 13.5, 'cloth'), b(3, 1.5, 10, 7.5, 4, 14, 'trim')], 1, 2, 0, {W: 3}, None),
    ]
    for id, name, boxes, mass, seat, hull, cost, skin in seats:
        size = [1, 1, 2] if id == 'long_saddle' else None
        part(id, name, 'seats', mass, f"Seats {seat}{f', and adds {hull} hull' if hull else ''}.", boxes, cost, kin='seat', limit=6, size=size, hull=hull, seats=seat, skin=skin, ways='any' if id != 'long_saddle' else 'along')
    tub = [b(0.5, 0, 0.5, 15.5, 2, 15.5, 'engine'), b(0.5, 2, 0.5, 15.5, 7, 2, 'hull'), b(0.5, 2, 14, 15.5, 7, 15.5, 'hull'), b(0.5, 2, 2, 2, 7, 14, 'hull'), b(14, 2, 2, 15.5, 7, 14, 'hull'), b(4, 2, 3, 12, 5, 9, 'cloth')]
    frame = [b(x, 7, z, x + 1.2, 16, z + 1.2, 'trim') for x in (0.8, 14) for z in (0.8, 14)]
    glass = {
        'bubble': ('Bubble', [b(1, 7, 1, 15, 12, 15, 'glass'), b(2.4, 12, 2.4, 13.6, 15.5, 13.6, 'glass'), b(5, 15.5, 5, 11, 17, 11, 'glass')], 0),
        'glasshouse': ('Glasshouse', frame + [b(1.2, 7, 1.2, 14.8, 16, 14.8, 'glass'), b(0.4, 16, 0.4, 15.6, 17.4, 15.6, 'trim')], 1),
        'raked': ('Raked', [b(1, 7, 1, 15, 16, 6, 'hull'), b(1.4, 7, 6, 14.6, 14, 9, 'glass'), b(1.4, 7, 9, 14.6, 11.5, 12, 'glass'), b(1.4, 7, 12, 14.6, 9, 14.6, 'glass')], 1),
        'slit': ('Armoured', [b(0.6, 7, 0.6, 15.4, 10, 15.4, 'hull'), b(1.2, 10, 1.2, 14.8, 12, 14.8, 'glass'), b(0.6, 12, 0.6, 15.4, 17, 15.4, 'hull'), b(3, 17, 3, 13, 18.5, 13, 'trim')], 3),
        'lantern': ('Lantern', [b(2, 7, 2, 14, 18, 14, 'glass'), b(0.6, 18, 0.6, 15.4, 19.5, 15.4, 'hull'), b(3, 19.5, 3, 13, 22, 13, 'hull'), b(6.6, 22, 6.6, 9.4, 25, 9.4, 'trim')], 1),
        'wheelhouse': ('Wheelhouse', [b(0.6, 7, 0.6, 15.4, 10, 15.4, 'wood')] + [b(x, 10, z, x + 1.4, 17, z + 1.4, 'wood') for x in (0.6, 14) for z in (0.6, 14)] + [b(1.2, 10, 1.2, 14.8, 17, 14.8, 'glass'), b(-1, 17, -1, 17, 19, 17, 'hull')], 2),
        'half_dome': ('Hooded', [b(1, 7, 0.8, 15, 18, 5, 'hull'), b(1, 15, 5, 15, 18, 10, 'hull'), b(1.6, 7, 5, 3, 15, 13, 'glass'), b(13, 7, 5, 14.4, 15, 13, 'glass'), b(3, 7, 13, 13, 12, 14.4, 'glass')], 1),
        'ribs': ('Ribbed', [b(1.4, 7, 1.4, 14.6, 14, 14.6, 'glass')] + [b(0.8, 7, z, 15.2, 15, z + 1.4, 'trim') for z in (1, 5.4, 9.6, 13.6)], 1),
    }
    for id, (first, boxes, more) in glass.items():
        for metal, (pay, _, skin) in metals.items():
            iron, hull = metal == 'iron', (7 if metal == 'iron' else 4) + more
            part(f'{id}_{metal}', f'{first} {metal} cabin', 'seats', 5 if iron else 4, ('Seats 2 in a closed cabin that mobs can\'t hit through: it takes the blow. The front seat drives.' if iron and id != 'half_dome' else 'Seats 2 behind glass. The front seat drives.'),
                 [[*x[:6], made(x[6], iron), *x[7:]] for x in tub + boxes] + ([b(0, y, 0, 16, y + 1.3, 16, 'engine') for y in (2.4, 6)] if iron else []), {pay: 4, 'minecraft:glass': 3},
                 kin='seat', limit=6, hull=hull, seats=2, skin=skin, **({'comfort': 'cabin'} if iron and id != 'half_dome' else {}))

    # ---- seats in sizes: a pod for a small body, and broad ones for a big one (docs/vehicles.md, "Built around your body") ------
    part('pod', "Pilot's pod", 'seats', 1, 'Seats 1 small body, snug, under glass. Hardly weighs a thing.', [
        b(3, 0, 1, 13, 1.5, 13, 'engine'), b(1.5, 1.5, 0.6, 14.5, 5, 14, 'hull'), b(3, 2, 14, 13, 4.6, 15.6, 'trim'), b(4, 5, 3, 12, 6, 11, 'cloth'), b(3, 5, 0.6, 13, 13, 2.6, 'hull'), b(4, 6, 2.6, 12, 11.6, 3.4, 'cloth'),
        b(2, 5, 2.6, 14, 13, 9, 'glass'), b(3, 13, 2, 13, 16, 8, 'glass'), b(2.6, 5, 9, 13.4, 10.5, 13.4, 'glass'), b(1.4, 4.4, 0.4, 14.6, 5.6, 14.2, 'trim'), b(7.4, 15.4, 1, 8.6, 17, 8.4, 'engine')],
        {'copper_ingot': 2, 'minecraft:glass': 2}, kin='seat', limit=6, hull=2, seats=1, skin=COPPER)
    wide_arms = [b(0.6, 7, 3, 3, 12, 13, 'wood'), b(29, 7, 3, 31.4, 12, 13, 'wood'), b(0.2, 12, 2.6, 3.4, 13, 13.4, 'trim'), b(28.6, 12, 2.6, 31.8, 13, 13.4, 'trim')]
    part('broad_seat', 'Broad seat', 'seats', 5, 'Seats 1 body of any breadth. Hold it to your size: a smaller seat weighs less.', [
        b(1, 0, 2.4, 4, 5, 5.4, 'wood'), b(28, 0, 2.4, 31, 5, 5.4, 'wood'), b(1, 0, 10, 4, 5, 13, 'wood'), b(28, 0, 10, 31, 5, 13, 'wood'), b(14, 0, 3, 18, 5, 12, 'wood'), b(0.6, 5, 2, 31.4, 7, 13, 'wood'),
        b(3, 7, 3.6, 29, 8.4, 12.8, 'cloth'), b(1, 7, 1, 31, 19, 3, 'hull'), b(3, 9, 3, 29, 17.5, 3.9, 'cloth'), b(0.6, 18.6, 0.6, 31.4, 20.4, 3.4, 'trim')] + wide_arms,
        {P: 7, W: 2}, kin='seat', limit=6, size=[2, 1, 1], hull=6, seats=1, ways='along')
    part('howdah', 'Great seat', 'seats', 9, 'Seats 1 of the biggest bodies, with a floor for its legs and a rail round it.', [
        b(0, 0, 0, 32, 2, 32, 'wood'), b(2, 2, 6, 30, 6, 21, 'hull'), b(3, 6, 7, 29, 7.6, 20.6, 'cloth'), b(1.6, 2, 3, 30.4, 22, 6, 'hull'), b(4, 8, 6, 28, 20, 7, 'cloth'), b(1, 21.4, 2.4, 31, 23.6, 6.6, 'trim')] + [
        b(x, 2, z, x + 2, 12, z + 2, 'wood') for x in (0, 30) for z in (0, 15, 30)] + [b(x, 11, 0, x + 2, 13, 32, 'trim') for x in (0, 30)] + [b(2, 9, 30.4, 10, 11, 31.6, 'trim'), b(22, 9, 30.4, 30, 11, 31.6, 'trim'),
        b(-0.4, 3, 8, 0.2, 9, 24, 'cloth'), b(31.8, 3, 8, 32.4, 9, 24, 'cloth')], {P: 12, W: 4}, kin='seat', limit=6, size=[2, 1, 2], hull=12, seats=1, ways='along')
    part('great_cabin', 'Great cabin', 'seats', 18, 'Seats 1 body of any size in a closed cabin that mobs can\'t hit through: it takes the blow.', [
        b(0, 0, 0, 48, 2, 32, 'engine'), b(0, 2, 0, 48, 10, 2.4, 'hull'), b(0, 2, 29.6, 48, 10, 32, 'hull'), b(0, 2, 2.4, 2.4, 10, 29.6, 'hull'), b(45.6, 2, 2.4, 48, 10, 29.6, 'hull'), b(-0.6, 8.6, -0.6, 48.6, 10.6, 32.6, 'engine'),
        b(10, 2, 6, 38, 6, 20, 'hull'), b(11, 6, 7, 37, 7.6, 20, 'cloth'), b(10, 7, 4, 38, 24, 6.4, 'hull'), b(1.2, 10, 1.2, 46.8, 30, 30.8, 'glass')] + [b(x, 10, z, x + 2.6, 30, z + 2.6, 'engine') for x in (0.4, 45) for z in (0.4, 29)] + [
        b(-0.8, 30, -0.8, 48.8, 32.4, 32.8, 'hull'), b(6, 32.4, 4, 42, 34.4, 28, 'hull'), b(22.8, 10, 30.2, 25.2, 30, 31.6, 'engine'), b(9, 3.6, 32, 15, 7, 32.8, 'glow'), b(33, 3.6, 32, 39, 7, 32.8, 'glow')],
        {'iron_ingot': 14, 'minecraft:glass': 8, W: 2}, kin='seat', limit=6, size=[3, 2, 2], hull=26, seats=1, comfort='cabin', ways='along', skin=IRON)

    part('harness', 'Harness', 'engines', 2, 'Seats 1, who walks ahead and pulls: 14 more weight at full speed, and up to half more again for a tall body.', [
        b(0.4, 7, 0, 2, 8.6, 30, 'wood'), b(14, 7, 0, 15.6, 8.6, 30, 'wood'), b(0, 6.4, 0, 2.4, 9.2, 2, 'engine'), b(13.6, 6.4, 0, 16, 9.2, 2, 'engine'), b(0.2, 6.6, 20, 2.2, 9, 22, 'cloth'), b(13.8, 6.6, 20, 15.8, 9, 22, 'cloth'),
        b(0.4, 7, 29, 15.6, 8.8, 31, 'wood'), b(5, 6.4, 28.6, 11, 9.4, 31.4, 'cloth'), b(0.6, 8.6, 27, 1.8, 11.4, 28.2, 'trim'), b(14.2, 8.6, 27, 15.4, 11.4, 28.2, 'trim')],
        {P: 3, 'leather': 2}, join=['back'], kin='harness', limit=2, size=[1, 1, 2], hull=1, seats=1, pull=14, ways='ahead', on=['land'], soft=True)

    # ---- wheels, legs and tracks ---------------------------------------------------------------------------------
    c = [6, 8, 8]
    roll = spin('speed', 'x', c, 34)
    axle = [b(-4, 7, 7, 4, 9, 9, 'engine')]
    def rim(r, x0, x1, mat, thick=2, sides=4):
        """A tyre: the outside of something round."""
        out, half = [], r * math.tan(math.pi / (2 * sides))
        for n in range(sides):
            how = ([set_at('x', c, 180 / sides * n)] if n else []) + [roll]
            out += [b(x0, 8 + r - thick, 8 - half, x1, 8 + r, 8 + half, mat, *how), b(x0, 8 - r, 8 - half, x1, 8 - r + thick, 8 + half, mat, *how)]
        return out
    def spokes(r, n, mat, x0=5.3, x1=6.7, wide=0.8):
        return [b(x0, 8 - r, 8 - wide, x1, 8 + r, 8 + wide, mat, *([set_at('x', c, 180 / n * i)] if i else []), roll) for i in range(n)]
    def hub(r=1.8, mat='engine', x1=8.8):
        return [b(3.4, 8 - r, 8 - r, x1, 8 + r, 8 + r, mat, roll)]
    def studs(r, n, mat, x0=3.6, x1=8.4):
        return [b(x0, 8 - r - 1, 7.2, x1, 8 + r + 1, 8.8, mat, *([set_at('x', c, 180 / n * i)] if i else []), roll) for i in range(n)]
    wheels = [
        ('disc_wheel', 'Solid wheel', drum('x', c, 9, 4, 8, 'wood', roll) + [b(3.8, 4, 6.8, 8.2, 12, 9.2, 'hull', roll)] + hub(), 3, 4, 25, 6, 0.5, {P: 3}, DARK),
        ('painted_wheel', 'Painted wheel', rim(9, 4.2, 7.8, 'trim') + spokes(7.4, 4, 'hull') + hub(2.4, 'trim'), 2, 2, 20, 6, 0.5, {P: 2, 'stick': 2}, None),
        ('light_wheel', 'Racing wheel', rim(9, 5, 7, 'engine', 1.2) + spokes(8, 6, 'trim', 5.7, 6.3, 0.3) + hub(1.2), 1, 1, 15, 8, 0.4, {'iron_ingot': 1, 'stick': 2}, IRON),
        ('small_wheel', 'Small wheel', [[*x[:7], *x[7:]] for x in rim(6, 4.2, 7.8, 'wood')] + spokes(4.4, 2, 'wood') + hub(), 1, 1, 15, 6, 0.4, {P: 1, 'stick': 1}, DARK),
        ('great_wheel', 'Great wheel', rim(12, 4, 8, 'wood', 2.4) + spokes(10, 6, 'wood') + hub(2.6), 4, 4, 35, 6, 0.7, {P: 4, 'stick': 4}, DARK),
        ('wide_wheel', 'Wide wheel', rim(9, 2.6, 9.4, 'engine', 3) + drum('x', c, 6.4, 4, 8.6, 'hull', roll) + hub(1.6, 'trim', 10), 4, 4, 30, 6, 0.8, {'leather': 2, 'iron_ingot': 2}, IRON),
        ('studded_wheel', 'Studded wheel', drum('x', c, 8.4, 4, 8, 'engine', roll) + studs(8.2, 6, 'engine') + hub(2, 'trim', 9.4), 4, 5, 30, 6, 0.8, {'iron_ingot': 4}, IRON),
        ('copper_wheel', 'Copper wheel', rim(9, 4.2, 7.8, 'engine') + spokes(7.6, 3, 'engine', 5, 7, 1.4) + hub(2.4, 'trim'), 3, 3, 25, 7, 0.5, {'copper_ingot': 3}, COPPER),
        ('gold_wheel', 'Gilded wheel', rim(9, 4.2, 7.8, 'engine') + spokes(7.6, 6, 'hull') + hub(3), 3, 2, 20, 7, 0.5, {'gold_ingot': 2, P: 2}, GOLD),
        ('twin_wheel', 'Twin wheel', rim(9, 2.6, 5, 'wood') + rim(9, 7.4, 9.8, 'wood') + spokes(7.6, 4, 'wood', 5, 7.4) + hub(1.8, 'engine', 10.6), 4, 4, 40, 5, 0.6, {P: 4, 'stick': 4}, DARK),
        ('gear_wheel', 'Cog wheel', drum('x', c, 7.6, 4.4, 7.6, 'engine', roll) + studs(8, 4, 'engine', 4.4, 7.6) + hub(2.6, 'trim'), 4, 6, 30, 5, 0.9, {'iron_ingot': 4}, COPPER),
        ('covered_wheel', 'Covered wheel', rim(8.4, 4.4, 7.6, 'engine') + spokes(7, 3, 'trim') + hub() + [b(2.6, 11, -1.6, 9.6, 18.4, 0, 'hull'), b(2.6, 11, 16, 9.6, 18.4, 17.6, 'hull'), b(2.6, 17, 0, 9.6, 18.4, 16, 'hull')], 4, 7, 25, 7, 0.5, {'iron_ingot': 3, P: 1}, IRON),
        ('sun_wheel', 'Sun wheel', rim(9, 4.6, 7.4, 'trim', 1.4) + drum('x', c, 4.4, 5, 8, 'hull', roll) + spokes(8, 8, 'hull', 5.6, 6.4, 0.5), 2, 2, 20, 6, 0.5, {P: 3}, None),
        ('roller', 'Roller', drum('x', c, 7, -1, 11, 'engine', roll) + [b(11, 6, 6, 12.4, 10, 10, 'trim', roll)], 6, 8, 45, 5, 0.9, {'iron_ingot': 5}, IRON),
    ]
    for id, name, boxes, mass, hull, carry, top, rough, cost, skin in wheels:
        part(id, name, 'wheels', mass, f'Carries {carry} weight. Up to {top + 2} speed on roads and {round(top * (0.75 + 0.25 * rough), 1):g} on rough ground.' + (' Climbs banks 2 blocks high.' if id == 'great_wheel' else ''), boxes + axle, cost, join=['left'], hull=hull, carry=carry,
             **({'climb': 2} if id == 'great_wheel' else {}), top=top, rough=rough, ways='ahead', soft=True, skin=skin, on=['land', 'air'], **{'is': 'wheels'})
    hip = [4, 9, 8]
    def stride(k=22):
        return swing('drift', 'x', hip, k)
    legs_ = [
        ('hoof_leg', 'Hoofed leg', [b(2.4, 4, 5, 7, 13, 11, 'hull', stride()), b(3.2, -3, 6.4, 6, 4, 9.4, 'hull', stride()), b(2.6, -5.5, 5.6, 6.6, -3, 11, 'engine', stride())], 2, 2, 20, 6, {P: 2, 'leather': 1}, DARK),
        ('claw_leg', 'Clawed leg', [b(2.4, 5, 5, 7, 13, 11, 'hull', stride()), b(3.4, -3, 5, 6, 6, 8, 'trim', stride())] + [b(2 + i * 2, -5.5, 4 + i % 2, 3.4 + i * 2, -3, 13 + i % 2, 'engine', stride()) for i in range(3)], 3, 4, 20, 7, {'iron_ingot': 3}, DARK),
        ('spider_leg', 'Jointed leg', [b(0, 9, 7, 13, 11, 9, 'engine', set_at('z', [0, 10, 8], 24), stride(16)), b(11, -5.5, 7.2, 13, 15.4, 8.8, 'engine', stride(16)), b(10.4, 13, 6.4, 13.6, 16.4, 9.6, 'trim', stride(16))], 2, 1, 20, 7, {'iron_ingot': 3}, IRON),
        ('post_leg', 'Pillar leg', [b(1.4, 3, 3.6, 9, 14, 12.4, 'hull', stride(14)), b(2.2, -4, 4.4, 8.2, 3, 11.6, 'hull', stride(14)), b(1.4, -5.5, 3.6, 9, -4, 12.6, 'engine', stride(14))], 5, 8, 35, 5, {'iron_ingot': 5}, IRON),
        ('spring_leg', 'Spring leg', [b(2.6, 9, 5.6, 7, 13, 10.4, 'engine', stride())] + [b(2.6 + i % 2 * 0.6, -3 + i * 3, 6 + i % 2 * 0.6, 7 - i % 2 * 0.6, -1.4 + i * 3, 10 - i % 2 * 0.6, 'engine', stride()) for i in range(4)] + [b(4, -4, 7.2, 5.6, 9, 8.8, 'trim', stride()), b(2, -5.5, 5, 7.6, -4, 11, 'hull', stride())], 2, 2, 20, 8, {'iron_ingot': 2, 'redstone': 2}, COPPER),
    ]
    SPRY = ('spider_leg', 'spring_leg')  # the long one and the one that jumps
    for id, name, boxes, mass, hull, carry, top, cost, skin in legs_:
        part(id, name, 'wheels', mass, f'Carries {carry} weight. Climbs banks {3 if id in SPRY else 2} blocks high and ignores the ground, at nine tenths of {top} speed.', [b(-4, 8, 6.5, 3, 11, 9.5, 'engine')] + boxes, cost, join=['left'], hull=hull,
             carry=carry, climb=3 if id in SPRY else 2, top=top, rough=1, step=True, ways='ahead', soft=True, skin=skin, on=['land', 'air'], **{'is': 'legs'})
    def track(r, n, x0, x1, mat):
        z = [r + i * (32 - 2 * r) / (n - 1) for i in range(n)]
        out = [q for k in z for q in drum('x', [6, r - 1, k], r - 1.2, x0 + 1, x1 - 0.6, 'trim', spin('speed', 'x', [6, r - 1, k], 40), sides=2)]
        return out + [b(x0, -1, r, x1, 0.6, 32 - r, mat), b(x0, 2 * r - 2.6, r - 1, x1, 2 * r - 1, 33 - r, mat), b(x0, 1, 0, x1, 2 * r - 3, 1.6, mat), b(x0, 1, 30.4, x1, 2 * r - 3, 32, mat),
                      b(x0, -0.4, 1, x1, 1.6, r, mat), b(x0, -0.4, 32 - r, x1, 1.6, 31, mat), b(-4, r - 2, 8, 4, r, 10, 'engine'), b(-4, r - 2, 22, 4, r, 24, 'engine')]
    tracks = [
        ('track', 'Crawler track', track(6, 4, 2, 10, 'engine'), 8, 8, 60, 5, 0.8, {'iron_ingot': 8}, IRON),
        ('wood_track', 'Plank track', track(6, 3, 2.6, 9.4, 'wood'), 6, 5, 45, 5, 0.7, {P: 8, 'iron_ingot': 2}, DARK),
        ('tall_track', 'Tall track', track(8, 3, 2, 10, 'engine'), 10, 12, 70, 4, 0.9, {'iron_ingot': 10}, IRON),
        ('light_track', 'Light track', track(5, 5, 3, 8, 'engine'), 5, 4, 45, 6, 0.7, {'iron_ingot': 5}, COPPER),
        ('skirted_track', 'Skirted track', track(6, 4, 2, 9, 'engine') + [b(9, 5, 1, 10.4, 12.4, 31, 'hull'), b(1.6, 11, 0, 10.4, 12.6, 32, 'hull')], 10, 16, 60, 4, 0.8, {'iron_ingot': 10}, IRON),
        ('runner', 'Sledge runner', [b(4, -1, 2, 7, 1, 26, 'engine'), b(4, 0, 25, 7, 3, 29, 'engine'), b(4, 2, 28, 7, 7, 31, 'engine')] + [b(4.6, 1, z, 6.4, 8, z + 2, 'wood') for z in (4, 13, 22)] + [b(-3, 7, 3, 6.4, 9, 24.5, 'wood')], 3, 2, 40, 5, 0.9, {P: 3, 'iron_ingot': 1}, IRON),
    ]
    for id, name, boxes, mass, hull, carry, top, rough, cost, skin in tracks:
        part(id, name, 'wheels', mass, f'Carries {carry} weight. Up to {top + 2} speed on roads and {round(top * (0.75 + 0.25 * rough), 1):g} on rough ground.' + (' Climbs banks 2 blocks high.' if id != 'runner' else ''), boxes, cost, join=['left'], size=[1, 1, 2], hull=hull, carry=carry,
             **({'climb': 2} if id != 'runner' else {}), top=top, rough=rough, ways='ahead', soft=True, skin=skin, on=['land', 'air'], **{'is': 'wheels'})

    # Two axles in a frame, on the gauge of the game's rails.
    axles = [q for k in (6, 26) for q in drum('x', [8, 3, k], 3, 1.6, 3.2, 'engine', spin('speed', 'x', [8, 3, k], 60)) + drum('x', [8, 3, k], 3, 12.8, 14.4, 'engine', spin('speed', 'x', [8, 3, k], 60))
                    + [b(3, 2.3, k - 0.7, 13, 3.7, k + 0.7, 'trim', spin('speed', 'x', [8, 3, k], 60))]]
    part('rail_truck', 'Rail truck', 'wheels', 4, 'Carries 60 weight at up to 9 speed on rails, crates or not. Off rails it crawls at 2.', axles + [
        b(0.4, 3, 2, 1.6, 6, 30, 'hull'), b(14.4, 3, 2, 15.6, 6, 30, 'hull'), b(0.4, 4, 13, 15.6, 8, 19, 'hull'), b(3, 8, 11, 13, 22, 21, 'wood'),
        b(1, 6, 9, 3, 9, 23, 'trim'), b(13, 6, 9, 15, 9, 23, 'trim')], {'iron_ingot': 6, 'rail': 4}, join=['up', 'front', 'back'], size=[1, 1, 2], hull=6, carry=60, top=9, rough=1,
         rail=True, ways='along', soft=True, skin=IRON, on=['land'], **{'is': 'wheels'})

    # ---- boats' movers
    def oars(zs, long, blade, mat='wood'):
        out = []
        for z in zs:
            move = [set_at('z', [0, 15, z], -24), swing('drift', 'y', [0, 15, z], 26)]
            out += [b(-5, 14.3, z - 0.7, long, 15.7, z + 0.7, mat, *move), b(long, 15 - blade, z - 1.7, long + 7, 15 + blade, z - 0.9, 'hull', *move), b(-1, 13, z - 1.2, 1, 16.6, z + 1.2, 'engine')]
        return out
    for id, name, boxes, mass, top, cost, skin in (
            ('long_oar', 'Long oar', oars([8], 22, 2.4), 2, 7, {P: 1, 'stick': 3}, DARK), ('triple_oars', 'Bank of oars', oars([2.5, 8, 13.5], 17, 1.6), 3, 9, {'copper_ingot': 4, 'stick': 4}, COPPER),
            ('leaf_oars', 'Leaf oars', oars([4, 12], 14, 3), 1, 7, {P: 1, 'stick': 2}, IRON)):
        part(id, name, 'boat', mass, f'Up to {top} speed on any water. Rowing takes one seat.', boxes, cost, join=['left'], kin='oars', limit=2, top=top, row=True, ways='ahead', soft=True, skin=skin, on=['sea'], **{'is': 'oars'})
    mast = [b(7, 0, 7, 9, 32, 9, 'wood')]
    crest = [b(4.5, 15, 9.9, 11.5, 22, 10.3, 'hull')]
    pen = [b(9, 30, 7.7, 17, 33, 8.3, 'hull', swing('turn', 'y', [8, 31, 8], 20))]
    sails = [
        ('striped_sail', 'Striped sail', mast + pen + [b(-6, 27, 7.4, 22, 28.6, 9.2, 'wood')] + [b(-5 + i * 5.2, 9, 9.2, 0.2 + i * 5.2, 27, 9.9, 'cloth' if i % 2 else 'hull') for i in range(5)], 4, 8, 2, {W: 6, 'stick': 4}),
        ('fin_sail', 'Slant sail', mast + pen + [b(7.6, 6, -14 + i * 3, 8.4, 10 + i * 3, -11 + i * 3, 'cloth') for i in range(7)] + [b(7.2, 5, -14, 8.8, 6.4, 8, 'wood')], 3, 9, 1, {W: 4, 'stick': 4}),
        ('ribbed_sail', 'Batten sail', mast + pen + [b(-5, 7, 9, 21, 28, 9.6, 'cloth')] + [b(-6, y, 9.4, 22, y + 1.2, 10.4, 'wood') for y in (7, 12, 17, 22, 27)], 5, 8, 3, {W: 6, 'stick': 6}),
        ('double_sail', 'Double sail', mast + [b(-5, 8, 9.2, 21, 18, 9.9, 'cloth'), b(-6, 18, 7.6, 22, 19.4, 9.4, 'wood'), b(-2, 20, 9.2, 18, 29, 9.9, 'cloth'), b(-3, 29, 7.6, 19, 30.4, 9.4, 'wood')] + pen, 5, 9, 2, {W: 8, 'stick': 5}),
        ('fan_sail', 'Fan sail', [b(7, 0, 7, 9, 12, 9, 'wood')] + [b(7.4, 8, 8 + 0.2 * abs(a) / 20, 8.6, 34, 9 + 0.2 * abs(a) / 20, 'wood', set_at('z', [8, 8, 8], a)) for a in (-60, -30, 0, 30, 60)] + [b(4.2, 14, 9.3 + abs(a) / 200, 11.8, 32, 9.6 + abs(a) / 200, 'cloth' if a % 30 else 'hull', set_at('z', [8, 8, 8], a)) for a in (-45, -15, 15, 45)], 4, 8, 3, {W: 6, 'stick': 6}),
        ('round_sail', 'Billowing sail', mast + pen + crest + [b(-6, 27, 7.4, 22, 28.6, 9.2, 'wood'), b(-5, 9, 7.4, 21, 10.2, 9.2, 'wood'), b(-5, 23, 9.2, 21, 27, 10.4, 'cloth'), b(-5.4, 14, 9.6, 21.4, 23, 11.6, 'cloth'), b(-5, 10, 9.2, 21, 14, 10.4, 'cloth'), b(4.5, 15, 11.6, 11.5, 22, 12, 'hull')], 4, 8, 3, {W: 8, 'stick': 4}),
        ('small_sail', 'Small sail', [b(7.2, 0, 7.2, 8.8, 24, 8.8, 'wood'), b(-1, 21, 7.4, 17, 22.4, 9, 'wood'), b(0, 9, 9, 16, 21, 9.6, 'cloth'), b(5, 12, 9.6, 11, 18, 10, 'hull')], 2, 7, 2, {W: 3, 'stick': 3}),
    ]
    for id, name, boxes, mass, top, more, cost in sails:
        part(id, name, 'boat', mass, f'Up to {top} speed, and {more} more on open sea.', boxes, cost, join=['down'], size=[1, 2, 1], kin='sail', limit=1, top=top, sail=more, ways='ahead', soft=True, on=['sea'], **{'is': 'sail'})
    pc = [9, 9, 8]
    churn = spin('speed', 'x', pc, 20)
    def blades(n, r, mat, x0=4, x1=14):
        return [b(x0, 9 - r, 7.4, x1, 9 + r, 8.6, mat, *([set_at('x', pc, 180 / n * i)] if i else []), churn) for i in range(n)]
    shaft = [b(-3, 8, 7, 3, 10, 9, 'engine'), b(3, 7.5, 6.5, 15, 10.5, 9.5, 'engine', churn)]
    sc = [8, 4, 4]
    def screw(n, r, mat):
        turn = spin('speed', 'z', sc, 50)
        return [b(7, 4 - r, 3 + i * 0.05, 9, 4 + r, 4.4 + i * 0.05, mat, *([set_at('z', sc, 180 / n * i)] if i else []), turn) for i in range(n)] + [b(6.4, 2.4, 2, 9.6, 5.6, 6, mat, turn), b(7, 3, 6, 9, 5, 16, 'engine'), b(6, 5, 11, 10, 9, 16, 'hull')]
    drives = [
        ('great_paddle', 'Great paddle wheel', blades(6, 12, 'wood') + shaft, ['left'], 6, 9, {'iron_ingot': 4, P: 6}, IRON), ('iron_paddle', 'Iron paddle wheel', blades(4, 9, 'engine') + shaft + [b(14.6, 1, 7, 16, 17, 9, 'trim', churn), b(14.6, 8, 0, 16, 10, 16, 'trim', churn)], ['left'], 5, 10, {'iron_ingot': 7}, IRON),
        ('open_paddle', 'Open paddle wheel', blades(4, 9, 'wood', 6, 12) + shaft, ['left'], 3, 8, {'iron_ingot': 2, P: 4}, IRON),
        ('screw', 'Screw', screw(2, 6, 'engine'), ['front'], 3, 10, {'copper_ingot': 4}, COPPER), ('triple_screw', 'Broad screw', screw(3, 6.6, 'engine'), ['front'], 4, 11, {'copper_ingot': 6}, COPPER),
        ('ringed_screw', 'Ringed screw', screw(3, 5.4, 'engine') + [b(1, 10, 1, 15, 12, 7, 'hull'), b(1, -4, 1, 15, -2, 7, 'hull'), b(0, -3, 1, 2, 11, 7, 'hull'), b(14, -3, 1, 16, 11, 7, 'hull')], ['front'], 5, 11, {'iron_ingot': 6}, IRON),
        ('wide_screw', 'Gilded screw', screw(4, 6.4, 'engine'), ['front'], 4, 12, {'gold_ingot': 4, 'iron_ingot': 2}, GOLD)]
    for id, name, boxes, join, mass, top, cost, skin in drives:
        part(id, name, 'boat', mass, f'Up to {top} speed on any water. Needs an engine to turn it.', boxes, cost, join=join, kin='driven_boat', limit=2, top=top, driven=True, ways='ahead', soft=True, skin=skin, on=['sea'])

    # ---- the air
    def flap(k=18):
        return swing('drift', 'z', [0, 8, 8], k)
    def plank(x0, x1, z0, z1, mat='cloth', y=7.0, how=()):
        return b(x0, y, z0, x1, y + 1, z1, mat, *how)
    spar = b(0, 6.4, 11.5, 31, 8.4, 13, 'wood')
    wings = [
        ('swept_wing', 'Swept wing', [plank(i * 5.4, i * 5.4 + 5.4, 6 - i * 1.6, 15 - i * 1.6) for i in range(6)] + [b(i * 5.4, 6.6, 14 - i * 1.6, i * 5.4 + 5.4, 8.6, 15.4 - i * 1.6, 'trim') for i in range(6)], 2, 20, {P: 3, W: 3}, None, 0),
        ('long_wing', 'Tapered wing', [plank(i * 8, i * 8 + 8, 4 + i * 1.4, 14 - i * 0.8, 'hull') for i in range(4)] + [spar], 3, 25, {P: 5, W: 2}, None, 1),
        ('stub_wing', 'Stub wing', [plank(0, 16, 2, 14, 'hull'), b(15, 5, 1.6, 17, 10, 14.4, 'trim')], 1, 10, {P: 3}, None, 1),
        ('iron_wing', 'Iron wing', [plank(0, 30, 3, 14, 'hull'), b(0, 6.4, 13, 31, 8.8, 15, 'engine'), b(29.6, 5.6, 2.6, 32, 9.6, 15.2, 'trim')], 5, 25, {'iron_ingot': 5}, IRON, 5),
        ('double_wing', 'Double wing', [plank(0, 30, 3, 13, 'cloth', 1), plank(0, 30, 3, 13, 'cloth', 14)] + [b(x, 2, z, x + 1, 14, z + 1, 'wood') for x in (8, 18, 28) for z in (4, 11)], 4, 30, {P: 6, W: 4}, None, 0),
        ('ribbed_wing', 'Webbed wing', [plank(0, 30, 2, 12.8)] + [b(x, 6.2, 0, x + 1.2, 8.6, 14 - i, 'wood', flap()) for i, x in enumerate((6, 14, 22, 29))] + [spar], 2, 20, {'leather': 4, 'stick': 4}, None, 0),
        ('feather_wing', 'Feathered wing', [b(0, 6.4, 11, 30, 8.6, 14, 'hull', flap())] + [b(i * 3.8, 6.8 + i % 2 * 0.3, 1 + abs(4 - i) * 0.7, i * 3.8 + 3.4, 7.8 + i % 2 * 0.3, 11, 'cloth' if i % 2 else 'trim', flap()) for i in range(8)], 2, 20, {'feather': 6, 'stick': 4}, None, 0),
        ('bat_wing', 'Scalloped wing', [b(i * 10, 6.8, 3 + i, i * 10 + 10, 7.8, 13, 'cloth', flap(24)) for i in range(3)] + [b(i * 10 + 9, 6.4, -1 + i * 2, i * 10 + 10.4, 8.4, 14, 'engine', flap(24)) for i in range(3)] + [b(0, 6.2, 12.5, 30.4, 8.4, 14, 'engine', flap(24))], 2, 20, {'leather': 4, 'iron_ingot': 1}, DARK, 0),
        ('insect_wing', 'Gauze wing', [b(0, 7.6, 7, 31, 8.2, 14, 'glass', flap(26)), b(0, 6.4, 0, 24, 7, 6, 'glass', flap(20)), b(0, 7.2, 13.5, 31.4, 8.8, 14.6, 'trim', flap(26)), b(0, 6, 5.6, 24.4, 7.4, 6.6, 'trim', flap(20))], 1, 15, {'glass_pane': 4, 'string': 2}, None, 0),
        ('round_wing', 'Round-tipped wing', [plank(0, 22, 3, 14, 'hull'), plank(22, 27, 4, 13, 'hull'), plank(27, 31, 6, 11, 'hull'), b(0, 8, 6, 24, 9, 8, 'trim')], 2, 20, {P: 5, W: 1}, None, 1),
        ('fan_wing', 'Slatted wing', [b(0, 6 + i % 2, 1 + i * 2.8, 30, 7 + i % 2, 3.4 + i * 2.8, 'wood') for i in range(5)] + [b(x, 5.6, 1, x + 1.4, 8.6, 15, 'engine') for x in (3, 15, 28)], 2, 20, {P: 5, 'stick': 2}, IRON, 1),
        ('banner_wing', 'Sailcloth wing', [plank(0, 30, 2, 14), b(0, 6.4, 13, 31, 8.6, 14.6, 'wood'), b(10, 8, 4, 20, 8.5, 12, 'hull')], 2, 20, {W: 4, 'stick': 4}, None, 0),
    ]
    for id, name, boxes, mass, lift, cost, skin, hull in wings:
        big = id != 'stub_wing'
        part(id, name, 'air', mass, f'Lifts {lift} weight. A plane also needs a propeller and a tail fin.', boxes, cost, join=['left'], size=[2, 1, 1] if big else None, kin='wing', limit=6, wing=lift, hull=hull,
             ways='ahead', soft=True, skin=skin, on=['air'])
    boom = b(6, 3, 6, 10, 8, 16, 'wood')
    def rudder(x=7.5, y0=7.5, y1=20):
        return b(x, y0, -3, x + 1, y1, 1, 'cloth', swing('turn', 'y', [x + 0.5, 12, 1], 22))
    tails = [
        ('twin_tail', 'Twin tail', [boom, b(-6, 6, 1, 22, 7, 8, 'hull'), b(-6.6, 4, 0, -5.4, 16, 8, 'trim'), b(21.4, 4, 0, 22.6, 16, 8, 'trim'), rudder(-6.5, 5, 15), rudder(21.5, 5, 15)], 3, 20, {P: 3, W: 1}, None),
        ('high_tail', 'High tail', [boom, b(7.2, 7, 1, 8.8, 20, 9, 'hull'), b(-5, 20, 0, 21, 21.2, 7, 'hull'), rudder()], 2, 15, {P: 3}, None),
        ('fan_tail', 'Fan tail', [boom] + [b(6.4, 6 + abs(a) / 200, -8, 9.6, 7 + abs(a) / 200, 7, 'cloth' if a % 40 else 'trim', set_at('y', [8, 6, 7], a)) for a in (-60, -40, -20, 0, 20, 40, 60)], 1, 10, {'feather': 4}, None),
        ('box_tail', 'Box tail', [boom, b(-2, 6, 0, 18, 7, 8, 'cloth'), b(-2, 17, 0, 18, 18, 8, 'cloth'), b(-2, 7, 0, -1, 17, 8, 'cloth'), b(17, 7, 0, 18, 17, 8, 'cloth'), rudder(7.5, 7.5, 17)], 3, 20, {P: 2, W: 2}, None),
    ]
    for id, name, boxes, mass, turn, cost, skin in tails:
        part(id, name, 'air', mass, f'Steadies a plane, and turns it {turn} degrees a second faster.', boxes, cost, join=['front'], kin='tail', limit=1, turn=turn, ways='ahead', soft=True, skin=skin, on=['air'])
    fc = [8, 8, 11]
    def prop(n, r, mat, w=1.2):
        return [b(8 - w, 8 - r, 10.4 + i * 0.05, 8 + w, 8 + r, 11.6 + i * 0.05, mat, *([set_at('z', fc, 180 / n * i)] if i else []), spin('speed', 'z', fc, 60, 2)) for i in range(n)] + [b(6, 6, 9.5, 10, 10, 13.5, 'engine', spin('speed', 'z', fc, 60, 2)), b(5, 5, 0, 11, 11, 9, 'hull')]
    props = [
        ('two_blade', 'Two-blade propeller', prop(1, 13, 'wood', 1.4), 2, 11, {'iron_ingot': 2, 'stick': 2}, IRON), ('six_blade', 'Six-blade propeller', prop(3, 11, 'trim', 1), 4, 13, {'iron_ingot': 4, 'copper_ingot': 2}, IRON),
        ('ringed_propeller', 'Ringed propeller', prop(3, 9, 'engine') + [b(-3, 17, 8, 19, 19, 14, 'hull'), b(-3, -3, 8, 19, -1, 14, 'hull'), b(-3, -1, 8, -1, 17, 14, 'hull'), b(17, -1, 8, 19, 17, 14, 'hull')], 5, 13, {'iron_ingot': 6}, IRON),
        ('gilded_propeller', 'Gilded propeller', prop(2, 12, 'engine', 1.6), 3, 12, {'gold_ingot': 3, 'iron_ingot': 1}, GOLD),
        ('blast_pipe', 'Blast pipe', drum('z', fc, 6, 0, 12, 'hull') + drum('z', fc, 6.8, 12, 15, 'trim') + drum('z', fc, 4.6, 14, 15.6, 'glow', {'do': 'flicker', 'on': 'speed', 'from': 0.1, 'to': 0.7}, sides=2), 6, 14, {'iron_ingot': 6, 'blaze_powder': 1}, IRON),
        ('twin_pipe', 'Twin blast pipes', [q for x in (4, 12) for q in drum('z', [x, 8, 8], 3.6, 0, 13, 'hull') + drum('z', [x, 8, 8], 4, 13, 15, 'trim') + [b(x - 2, 6, 14, x + 2, 10, 15.6, 'glow', {'do': 'flicker', 'on': 'speed', 'from': 0.1, 'to': 0.7})]], 7, 15, {'iron_ingot': 8, 'blaze_powder': 2}, IRON),
    ]
    for id, name, boxes, mass, top, cost, skin in props:
        part(id, name, 'air', mass, f'Up to {top} speed in the air on wings, or 6 under a gas bag. Needs an engine.', boxes, cost, join=['back'], open='front', kin='propeller', limit=2, top=top, driven=True,
             ways='along', soft=True, skin=skin, on=['air'])
    ropes = [b(x, 0, z, x + 1, 8, z + 1, 'wood') for x in (6, 25) for z in (6, 25)]
    gores = lambda mats: [b(3 + i * 26 / len(mats), 8, 3, 3 + (i + 1) * 26 / len(mats), 29, 29, q) for i, q in enumerate(mats)]
    bags = [
        ('striped_bag', 'Striped gas bag', gores(['cloth', 'hull', 'cloth', 'hull', 'cloth']) + [b(6, 29, 6, 26, 32, 26, 'cloth'), b(8, 5, 8, 24, 8, 24, 'hull')] + ropes, [2, 2, 2], 3, 30, {W: 12, 'string': 4}, None),
        ('small_bag', 'Small gas bag', ball([8, 14, 8], 9.5, 'cloth') + [b(-0.4, 13, -0.4, 16.4, 14.4, 16.4, 'trim')] + [b(x, 0, z, x + 1, 5, z + 1, 'wood') for x in (4, 11) for z in (4, 11)], [1, 2, 1], 1, 12, {W: 5, 'string': 2}, None),
        ('long_bag', 'Long gas bag', drum('z', [16, 14, 24], 12.5, 4, 44, 'cloth') + drum('z', [16, 14, 24], 8.5, 0, 48, 'cloth') + drum('z', [16, 14, 24], 12.9, 13, 14.5, 'trim') + drum('z', [16, 14, 24], 12.9, 33.5, 35, 'trim') + [b(x, 0, z, x + 1, 6, z + 1, 'wood') for x in (10, 21) for z in (10, 37)], [2, 2, 3], 5, 50, {W: 18, 'string': 6, 'leather': 4}, None),
        ('tufted_bag', 'Quilted gas bag', [b(x, y, z, x + 8.4, y + 8.4, z + 8.4, 'cloth' if (x + y + z) % 2 < 1 else 'hull') for x in (3, 11.8, 20.6) for y in (6, 14.8, 23.6) for z in (3, 11.8, 20.6) if (x, y, z) != (11.8, 14.8, 11.8)] + ropes, [2, 2, 2], 4, 36, {W: 14, 'string': 6}, None),
        ('iron_ribbed_bag', 'Ribbed gas bag', [b(4, 7, 4, 28, 30, 28, 'cloth')] + [b(3, 7, z, 29, 31, z + 1.6, 'engine') for z in (3.7, 11, 19, 26.7)] + ropes, [2, 2, 2], 6, 40, {W: 12, 'iron_ingot': 4}, IRON),
    ]
    for id, name, boxes, size, mass, lift, cost, skin in bags:
        part(id, name, 'air', mass, f'Lifts {lift} weight once a burner heats it.', boxes, cost, join=[s for s in ALL if s != 'up'], size=size, kin='gas_bag', limit=3, bag=lift, soft=True, skin=skin, on=['air'], ways='any')
    flame = {'do': 'flicker', 'on': 'speed', 'from': 0.5, 'to': 0.9}
    for id, name, boxes, mass, top, cost, skin in (
            ('twin_burner', 'Twin burner', [b(2, 0, 4, 14, 3, 12, 'engine')] + [q for x in (3, 9.4) for q in (b(x, 3, 6, x + 3.6, 7, 10, 'trim'), b(x + 0.6, 7, 6.6, x + 3, 13, 9.4, 'glow', flame))] + [b(x, 0, z, x + 1.2, 16, z + 1.2, 'wood') for x in (0.6, 14.2) for z in (0.6, 14.2)], 6, 5, {'campfire': 2, 'iron_ingot': 3}, IRON),
            ('brazier', 'Brazier', [b(5, 0, 5, 11, 2, 11, 'engine'), b(7, 2, 7, 9, 6, 9, 'engine'), b(3, 6, 3, 13, 9, 13, 'engine'), b(4.4, 9, 4.4, 11.6, 13, 11.6, 'glow', flame), b(6.4, 13, 6.4, 9.6, 16, 9.6, 'glow', flame)], 3, 3, {'campfire': 1, 'gold_ingot': 1}, GOLD)):
        part(id, name, 'air', mass, f'Heats gas bags so they lift. Drifts at up to {top} speed by itself.', boxes, cost, join=['down', 'up'], kin='burner', limit=1, top=top, burner=True, soft=True, skin=skin, on=['air'])

    # ---- weapons, in strengths: a stronger one is tougher, weighs more and costs more ------------------------------
    strong = ['', 'Plain', 'Banded', 'Heavy', 'Great']
    hit = slide('spool', 'z', 7)
    def ram(head, roof, beam=3):
        out = [b(x, 0, z, x + 2, 13, z + 2, 'wood') for x in (1, 13) for z in (1, 19)] + [b(8 - beam, 7 - beam, -4, 8 + beam, 7 + beam, 25, 'wood', hit)]
        return out + roof + [[*q, hit] for q in head]
    flat = [b(0, 13, 0, 16, 15, 22, 'hull')]
    for id, name, boxes, n, on, pay in (
            ('log_ram', 'Log ram', ram([b(4.6, 3.6, 22, 11.4, 10.4, 26, 'engine')], []), 1, ['land', 'sea'], {L: 4, 'iron_ingot': 4}),
            ('horned_ram', 'Horned ram', ram([b(3, 2, 25, 13, 12, 29, 'hull'), b(1, 9, 26, 4, 12, 35, 'engine'), b(12, 9, 26, 15, 12, 35, 'engine')], flat, 3.4), 3, ['land', 'sea'], {L: 5, 'iron_ingot': 12}),
            ('great_ram', 'Great ram', ram([b(2.6, 1.6, 25, 13.4, 12.4, 30, 'engine'), b(5, 4, 30, 11, 10, 34, 'engine')], flat + [b(2, 15, 0, 14, 17.5, 22, 'hull'), b(5, 17.5, 0, 11, 19, 22, 'trim'), b(-0.4, 3, 0, 1, 13, 22, 'hull'), b(15, 3, 0, 16.4, 13, 22, 'hull')], 4), 4, ['land', 'sea'], {L: 8, 'iron_ingot': 16}),
            ('beak_ram', 'Beak ram', [b(3, 0, 0, 13, 9, 8, 'hull'), b(4.5, 0.6, 8, 11.5, 8, 18, 'engine', hit), b(6, 1.4, 18, 10, 6.6, 27, 'engine', hit), b(7, 2.4, 27, 9, 5, 33, 'engine', hit), b(5.6, 9, 0, 10.4, 11, 12, 'trim')], 2, ['sea'], {'copper_ingot': 10, P: 4})):
        hull, mass = (0, 6, 10, 14, 18)[n], (0, 2, 3, 5, 7)[n]
        part(id, name, 'fight', mass, "Breaks a city gate, a blow every 2 seconds. A stone gate takes twice as many as a palisade's. Drive it against the gate.", boxes, pay, join=['back', 'down'], size=[1, 1, 2], open='front', kin='ram', limit=1, hull=hull,
             power=n + 3, ways='ahead', skin=COPPER if id == 'beak_ram' else IRON, on=on, **{'is': 'ram'})
    def thrower(beam, bucket, mat='wood', high=16):
        arm = swing('spool', 'x', [8, 7, 14], 70)
        return [b(1, 0, 0, 4, 4, 30, 'wood'), b(12, 0, 0, 15, 4, 30, 'wood'), b(2, 4, 16, 4, high, 19, mat), b(12, 4, 16, 14, high, 19, mat), b(2, high - 2, 16, 14, high + 1, 19, mat), b(4, 5.5, 12.5, 12, 8.5, 15.5, 'engine'),
                b(8 - beam, 6, 0, 8 + beam, 8, 14, 'wood', arm)] + [[*q, arm] for q in bucket]
    for id, name, boxes, n, pay in (
            ('sling', 'Sling catapult', thrower(0.7, [b(5, 5, -6, 11, 6, 0, 'cloth'), b(6.4, 6, -5, 9.6, 9, -2, 'engine')]), 1, {L: 3, 'redstone': 4, 'string': 6}),
            ('twin_catapult', 'Twin catapult', thrower(4, [b(1.6, 6, -4, 7, 9.5, 1, 'hull'), b(9, 6, -4, 14.4, 9.5, 1, 'hull'), b(2.8, 9, -3, 5.8, 12, 0, 'engine'), b(10.2, 9, -3, 13.2, 12, 0, 'engine')]), 3, {L: 5, 'redstone': 10, 'string': 8, 'iron_ingot': 2}),
            ('great_catapult', 'Great catapult', thrower(1.6, [b(3.6, 6, -7, 12.4, 10, 1, 'hull'), b(5, 9, -6, 11, 14, 0, 'engine')], 'engine', 20) + [b(3, 9, 19, 13, 17, 25, 'engine')], 4, {L: 8, 'redstone': 12, 'string': 8, 'iron_ingot': 6}),
            ('scoop_catapult', 'Scoop catapult', thrower(1.2, [b(3.4, 5.6, -7, 12.6, 6.6, 2, 'engine'), b(3.4, 6.6, -7, 4.6, 10, 2, 'engine'), b(11.4, 6.6, -7, 12.6, 10, 2, 'engine')], 'hull'), 2, {L: 4, 'redstone': 8, 'string': 6, 'copper_ingot': 2})):
        hull, mass = (0, 0, 2, 5, 9)[n], (0, 2, 3, 5, 7)[n]
        part(id, name, 'fight', mass, 'Park it with a crew within 16 blocks of a wall: its stones make the guards duck.', boxes, pay, join=['down', 'back', 'front'], size=[1, 1, 2], kin='catapult', limit=1, hull=hull,
             power=n + 3, ways='ahead', skin=IRON, on=['land'], **{'is': 'catapult'})
    foot = [b(5, 0, 5, 11, 2, 11, 'wood'), b(7, 2, 7, 9, 8, 9, 'engine')]
    for id, name, boxes, n, pay, skin in (
            ('hand_bow', 'Swivel bow', foot + [b(7.2, 8, 2, 8.8, 9.6, 16, 'wood'), b(2, 8.4, 12, 14, 9.6, 13.4, 'wood')], 1, {L: 1, 'iron_ingot': 3, 'string': 4}, IRON),
            ('twin_bolt', 'Twin bolt thrower', foot + [b(x, 8, -2, x + 2.6, 11, 18, 'wood') for x in (3, 10.4)] + [b(-1, 8.6, 13, 17, 10.6, 15, 'engine')], 3, {L: 3, 'iron_ingot': 9, 'string': 8}, IRON),
            ('shielded_bolt', 'Shielded bolt thrower', foot + [b(6.5, 8, -2, 9.5, 11, 18, 'wood'), b(0, 8.5, 13, 16, 10.5, 15, 'engine'), b(0, 3, 9, 6, 17, 10.4, 'hull'), b(10, 3, 9, 16, 17, 10.4, 'hull'), b(6, 12, 9, 10, 17, 10.4, 'hull')], 4, {L: 3, 'iron_ingot': 12, 'string': 6}, IRON),
            ('dart_rack', 'Dart rack', foot + [b(3, 7, 2, 13, 15, 12, 'hull')] + [b(4 + i % 3 * 3, 8.5 + i // 3 * 3.4, 12, 6 + i % 3 * 3, 10.5 + i // 3 * 3.4, 17, 'engine') for i in range(6)], 3, {P: 4, 'iron_ingot': 8, 'string': 6}, COPPER),
            ('long_bolt', 'Long bolt thrower', foot + [b(7, 8, -6, 9, 10.6, 22, 'engine'), b(-2, 8.4, 16, 18, 10, 17.6, 'engine'), b(6, 10.6, -4, 10, 12, 4, 'hull')], 2, {L: 2, 'iron_ingot': 6, 'string': 6}, COPPER)):
        hull, mass = (0, 0, 2, 5, 9)[n], (0, 2, 3, 4, 6)[n]
        part(id, name, 'fight', mass, 'Its crew shoots guards and enemy vehicles within 20 blocks. Ride along to aim it.', boxes, pay, join=['down'], kin='bolt_thrower', limit=1, hull=hull, power=n + 2, ways='ahead', skin=skin,
             on=['land', 'air'], **{'is': 'bolt_thrower'})
    def tower(post, front, floors, more=()):
        out = [b(x, 0, z, x + 2, 48, z + 2, post) for x in (0, 14) for z in (0, 14)] + [b(2, y, 0, 14, y + 1.5, 14, 'wood') for y in floors] + [b(5, y, -0.6, 11, y + 1, 0.4, post) for y in range(2, 44, 4)]
        return out + front + list(more) + [b(1, 32, 14.5, 15, 47, 15.8, 'wood', swing('spool', 'x', [8, 32, 15], 90)), b(0, 47, 0, 16, 49, 2, 'trim')]
    for id, name, boxes, n, pay, skin in (
            ('open_tower', 'Open siege tower', tower('wood', [b(2, 14, 14.5, 14, 15.5, 15.5, 'wood')], (30,)), 1, {L: 8, 'ladder': 6}, None),
            ('hide_tower', 'Hide siege tower', tower('wood', [b(1.4, 1, 14.6, 14.6, 31, 16.4, 'cloth'), b(-0.6, 4, 2, 0.4, 30, 14, 'cloth'), b(15.6, 4, 2, 16.6, 30, 14, 'cloth')], (14, 30)), 3, {L: 12, 'leather': 8, 'ladder': 8}, None),
            ('iron_tower', 'Iron siege tower', tower('engine', [b(1.4, 1, 14.6, 14.6, 31, 16.4, 'hull'), b(-0.6, 2, 2, 0.4, 31, 14, 'hull'), b(15.6, 2, 2, 16.6, 31, 14, 'hull')], (14, 30), [b(2, 10, 16.2, 14, 11.5, 17, 'trim'), b(2, 22, 16.2, 14, 23.5, 17, 'trim')]), 4, {L: 10, 'iron_ingot': 14, 'ladder': 8}, IRON)):
        hull, mass = (0, 6, 10, 14, 20)[n], (0, 2, 3, 5, 8)[n]
        part(id, name, 'fight', mass, 'Park it at a city wall at night and use it to climb over. Needs a heavy vehicle.', boxes, pay, join=['down', 'back'], size=[1, 3, 1], kin='siege_tower', limit=1, hull=hull,
             power=n + 3, ways='ahead', soft=True, skin=skin, on=['land'], **{'is': 'siege_tower'})

    # ---- trade: loads in four sizes ------------------------------------------------------------------------------
    size_ = {1: (4, 1, 1), 2: (8, 2, 2), 3: (12, 4, 4), 4: (16, 6, 6)}
    def keg(x, y, z, r, h, band='engine'):
        return drum('y', [x, 0, z], r, y, y + h, 'wood') + drum('y', [x, 0, z], r + 0.4, y + h * 0.2, y + h * 0.32, band) + drum('y', [x, 0, z], r + 0.4, y + h * 0.7, y + h * 0.82, band)
    def crate(x0, y0, z0, s, h):
        return [b(x0 + 0.4, y0 + 0.2, z0 + 0.4, x0 + s - 0.4, y0 + h - 0.2, z0 + s - 0.4, 'wood')] + [b(x, y0, z, x + 1.4, y0 + h, z + 1.4, 'engine') for x in (x0, x0 + s - 1.4) for z in (z0, z0 + s - 1.4)] + [b(x0, y0 + h - 1.4, z0, x0 + s, y0 + h, z0 + 1.4, 'engine'), b(x0, y0 + h - 1.4, z0 + s - 1.4, x0 + s, y0 + h, z0 + s, 'engine')]
    def sack(x, y, z, r, mat='cloth'):
        return [b(x - r, y, z - r, x + r, y + r * 1.5, z + r, mat), b(x - r * 0.7, y + r * 1.5, z - r * 0.7, x + r * 0.7, y + r * 2, z + r * 0.7, mat), b(x - r * 0.3, y + r * 2, z - r * 0.3, x + r * 0.3, y + r * 2.5, z + r * 0.3, 'wood')]
    chest = lambda x, y, z, w, h, d: [b(x, y, z, x + w, y + h * 0.62, z + d, 'hull'), b(x - 0.3, y + h * 0.62, z - 0.3, x + w + 0.3, y + h, z + d + 0.3, 'hull'), b(x + w / 2 - 1, y + h * 0.4, z + d, x + w / 2 + 1, y + h * 0.75, z + d + 0.9, 'engine'), b(x + 1.5, y, z - 0.5, x + 3, y + h + 0.2, z + d + 0.5, 'engine'), b(x + w - 3, y, z - 0.5, x + w - 1.5, y + h + 0.2, z + d + 0.5, 'engine')]
    loads = [
        ('small_crate', 'Small crate', crate(4, 0, 4, 8, 7), 1, {P: 4}, DARK), ('stacked_crates', 'Stacked crates', crate(1, 0, 1, 14, 9) + crate(3, 9, 3, 9, 7), 3, {'chest': 3}, DARK),
        ('great_crate', 'Great crate', crate(0, 0, 0, 16, 16) + [b(-0.3, 6, 2, 16.3, 9, 14, 'hull')], 4, {'chest': 4}, DARK),
        ('keg', 'Keg', keg(8, 0, 8, 4.4, 9), 1, {P: 3}, IRON), ('barrel_load', 'Barrel', keg(8, 0, 8, 6.4, 13), 2, {'barrel': 2}, IRON),
        ('barrels', 'Four barrels', [q for x in (4, 12) for z in (4, 12) for q in keg(x, 0, z, 3.7, 12)], 3, {'barrel': 3}, IRON), ('great_barrel', 'Great barrel', keg(8, 0, 8, 7.8, 16, 'trim') + [b(6.8, 4, 15.4, 9.2, 6, 18, 'engine')], 4, {'barrel': 4}, COPPER),
        ('sack_load', 'Sack', sack(8, 0, 8, 4), 1, {W: 2, 'string': 1}, None), ('sacks', 'Pile of sacks', sack(4.6, 0, 5, 3.4) + sack(11.4, 0, 6, 3.4, 'hull') + sack(8, 0, 11.6, 3.4) + sack(8, 6, 7, 3), 2, {W: 4, 'string': 2}, None),
        ('net_load', 'Netted load', [b(2, 0, 2, 14, 10, 14, 'cloth'), b(4, 10, 4, 12, 13, 12, 'cloth')] + [b(x, -0.1, 1.6, x + 0.8, 10.5, 14.4, 'wood') for x in (2.6, 6, 9.4, 12.6)] + [b(1.6, 4 * i + 1, 1.6, 14.4, 4 * i + 1.8, 14.4, 'wood') for i in range(3)], 3, {W: 6, 'string': 4}, None),
        ('bale', 'Great bale', drum('x', [8, 8, 8], 8, 0, 16, 'cloth') + drum('x', [8, 8, 8], 8.4, 3, 4.4, 'trim') + drum('x', [8, 8, 8], 8.4, 11.6, 13, 'trim'), 4, {'hay_block': 6, 'string': 4}, None),
        ('strongbox', 'Strongbox', chest(4, 0, 5, 8, 6, 6), 1, {'iron_ingot': 2, P: 2}, GOLD), ('sea_chest', 'Sea chest', chest(1.6, 0, 3, 12.8, 9, 10), 2, {'chest': 2, 'copper_ingot': 1}, COPPER),
        ('chests', 'Stacked chests', chest(1, 0, 2, 14, 8, 12) + chest(3, 8, 4, 10, 6, 8), 3, {'chest': 3, 'iron_ingot': 1}, IRON), ('treasure', 'Great chest', chest(0.4, 0, 1, 15.2, 13, 14) + [b(2, 13, 3, 14, 14.4, 13, 'trim')], 4, {'chest': 4, 'gold_ingot': 2}, GOLD),
    ]
    for id, name, boxes, n, cost, skin in loads:
        cargo, mass, power = size_[n]
        part(id, name, 'trade', mass, 'Goods to trade or haul. Stands on a cart bed, and holds the vehicle to 6 speed, or 10 on a road.', boxes, cost, kin='load', limit=6, cargo=cargo, power=power, on_bed=True, skin=skin, join=['down', 'up'],
             **{'is': 'cargo_crate'})

    # ---- sway: masts, horns, drums and strings ---------------------------------------------------------------------
    pole = [b(7, 0, 7, 9, 32, 9, 'wood'), b(6.4, 32, 6.4, 9.6, 34, 9.6, 'engine')]
    for id, name, boxes, n, cost in (
            ('long_banner', 'Long banner', pole + [b(8.6, 4, 7.5, 16, 30, 8.5, 'cloth'), b(10, 18, 7.2, 14.6, 25, 8.8, 'hull')], 1, {'copper_ingot': 2, BN: 1}),
            ('twin_banner', 'Twin banner', pole + [b(-3, 28, 7.3, 19, 29.4, 8.7, 'wood'), b(-2, 9, 8.7, 6, 28, 9.3, 'cloth'), b(10, 9, 8.7, 18, 28, 9.3, 'hull')], 3, {'copper_ingot': 5, BN: 2}),
            ('ringed_banner', 'Crown banner', pole + [b(1, 26, 1, 15, 28, 3, 'engine'), b(1, 26, 13, 15, 28, 15, 'engine'), b(1, 26, 3, 3, 28, 13, 'engine'), b(13, 26, 3, 15, 28, 13, 'engine'), b(3, 12, 1.6, 13, 26, 2.4, 'cloth'), b(3, 12, 13.6, 13, 26, 14.4, 'cloth'), b(1.6, 14, 3, 2.4, 26, 13, 'hull'), b(13.6, 14, 3, 14.4, 26, 13, 'hull')], 4, {'gold_ingot': 4, BN: 2})):
        part(id, name, 'sway', n, 'Park it within 64 blocks of a city: +3 loyalty a day there.', boxes, cost, join=['down'], size=[1, 2, 1], kin='mast', limit=1, power=2 + n, soft=True, skin=GOLD, **{'is': 'banner_mast'})
    stand = [b(6, 0, 5, 10, 5, 9, 'wood')]
    beat = swing('drift', 'x', [8, 14, 8], 10)
    def harp(x0, x1, h, n):
        return [b(x0, 0, 6, x1, 2.4, 10, 'engine'), b(x0, 2.4, 6.6, x0 + 2, h, 9.4, 'engine'), b(x1 - 2, 2.4, 6.6, x1, h * 0.7, 9.4, 'engine'), b(x0, h, 6.6, x1 - 2, h + 2, 9.4, 'engine'), b(x1 - 3, h * 0.7, 6.6, x1, h * 0.7 + 2, 9.4, 'engine')] + [b(x0 + 2.6 + i * (x1 - x0 - 5) / n, 2.4, 7.8, x0 + 3 + i * (x1 - x0 - 5) / n, h, 8.2, 'trim') for i in range(n)]
    voices = [
        ('shell_horn', 'Shell horn', stand + [b(5, 5, 2, 11, 10, 8, 'hull'), b(4, 4, 8, 12, 11, 12, 'hull'), b(3, 3, 12, 13, 12, 15, 'trim'), b(6.4, 6.4, 0, 9.6, 9, 2, 'engine')], 1, {'copper_ingot': 3, 'goat_horn': 1}, COPPER),
        ('triple_horn', 'Triple horn', stand + [b(6, 5, 1, 10, 9, 8, 'engine')] + [q for x, y in ((3, 6), (13, 6), (8, 13)) for q in (b(x - 1.4, y - 1.4, 6, x + 1.4, y + 1.4, 11, 'engine'), b(x - 2.8, y - 2.8, 11, x + 2.8, y + 2.8, 15, 'trim'))], 3, {'copper_ingot': 9, 'goat_horn': 1}, COPPER),
        ('great_horn', 'Great horn', [b(4, 0, 2, 12, 3, 10, 'wood'), b(6, 3, 0, 10, 8, 4, 'engine')] + [b(6 - i * 1.6, 5 - i * 1.4, 4 + i * 3, 10 + i * 1.6, 9 + i * 1.4, 7 + i * 3, 'engine') for i in range(4)] + [b(-0.4, -0.6, 15.6, 16.4, 14.6, 17.4, 'trim')], 4, {'gold_ingot': 6, 'goat_horn': 1}, GOLD),
        ('hand_drum', 'Drum', drum('y', [8, 0, 8], 5.4, 0, 8, 'hull') + drum('y', [8, 0, 8], 5.6, 8, 9.4, 'cloth') + drum('y', [8, 0, 8], 5.8, 3, 4.2, 'trim'), 1, {P: 3, 'leather': 1}, None),
        ('drums', 'Pair of drums', drum('y', [4.4, 0, 8], 4, 0, 10, 'hull') + drum('y', [4.4, 0, 8], 4.2, 10, 11.4, 'cloth') + drum('y', [12, 0, 8], 3.6, 0, 7, 'trim') + drum('y', [12, 0, 8], 3.8, 7, 8.4, 'cloth'), 2, {P: 5, 'leather': 2}, None),
        ('gong', 'Gong', [b(0.4, 0, 6.6, 2.4, 17, 9.4, 'wood'), b(13.6, 0, 6.6, 15.6, 17, 9.4, 'wood'), b(-0.6, 17, 6.4, 16.6, 19, 9.6, 'wood')] + drum('z', [8, 9, 8], 5.4, 7.2, 8.6, 'engine', beat) + drum('z', [8, 9, 8], 2, 8.6, 9.6, 'engine', beat, sides=2), 3, {'gold_ingot': 5, P: 2}, GOLD),
        ('great_bell', 'Great bell', [b(0, 0, 6, 2, 19, 10, 'wood'), b(14, 0, 6, 16, 19, 10, 'wood'), b(-0.6, 19, 5.6, 16.6, 21.5, 10.4, 'wood'), b(5, 11, 5, 11, 18, 11, 'engine', beat), b(4, 6, 4, 12, 11, 12, 'engine', beat), b(3, 3.6, 3, 13, 6, 13, 'engine', beat), b(7, 1.6, 7, 9, 3.6, 9, 'trim', beat)], 4, {'bell': 1, 'gold_ingot': 2}, GOLD),
        ('lyre', 'Lyre', harp(4, 12, 11, 4), 1, {'stick': 3, 'string': 4}, DARK), ('harp', 'Harp', harp(2, 14, 17, 7), 2, {P: 3, 'string': 7}, GOLD),
        ('chimes', 'Chimes', [b(0.6, 0, 7, 2.2, 18, 9, 'wood'), b(13.8, 0, 7, 15.4, 18, 9, 'wood'), b(0, 18, 6.6, 16, 20, 9.4, 'wood')] + [b(3 + i * 2, 5 + i * 1.4, 7.4, 4.3 + i * 2, 17.4, 8.6, 'engine', swing('drift', 'x', [8, 18, 8], 12)) for i in range(5)], 3, {'copper_ingot': 6, 'stick': 4}, COPPER),
        ('organ', 'Pipe organ', [b(0, 0, 2, 16, 7, 14, 'wood'), b(2, 7, 9, 14, 8, 14, 'trim')] + [b(0.6 + i * 2.2, 7, 3, 2.2 + i * 2.2, 14 + 6 * math.sin((i + 0.5) / 7 * math.pi), 6, 'engine') for i in range(7)], 4, {'copper_ingot': 10, 'note_block': 1}, COPPER),
    ]
    for id, name, boxes, n, cost, skin in voices:
        voice, mass = (0, 1, 1, 2, 2)[n], (0, 3, 4, 8, 9)[n]
        part(id, name, 'sway', mass, f"Park it with a crew within 24 blocks of a rival city to win its people{', faster than a small one' if voice > 1 else ''}. Not if armed.", boxes, cost, join=['down'], kin='voice', limit=1,
             power=2 + n, voice=voice, skin=skin)

    # ---- lights: looks only, each on a side (its back joins) or on top ----------------------------------------------
    def looks(id, name, group, says, boxes, cost, join, skin=None, size=None):
        part(id, name, group, 0, says + ' Looks only.', boxes, cost, join=join, soft=True, skin=skin, size=size)
    LIT = {'iron': IRON, 'copper': COPPER, 'gilded': GOLD}
    PAY = {'iron': 'iron_nugget', 'copper': 'copper_ingot', 'gilded': 'gold_nugget'}
    lamps = {
        'spot': ('spot lamp', 'Points the way.', lambda: drum('z', [8, 8, 0], 4.4, 1, 5, 'engine') + drum('z', [8, 8, 0], 3.4, 5, 5.8, 'glow') + [b(7, 7, -0.4, 9, 9, 1, 'engine')], ['back']),
        'porthole': ('porthole', 'A round window with a light behind it.', lambda: drum('z', [8, 8, 0], 5, 0, 1.6, 'engine') + drum('z', [8, 8, 0], 3.6, 1.4, 2, 'glow'), ['back']),
        'post_lamp': ('post lamp', 'Stands up over everyone.', lambda: [b(7, 0, 7, 9, 12, 9, 'engine'), b(5.6, 0, 5.6, 10.4, 1.6, 10.4, 'engine'), b(5.4, 12, 5.4, 10.6, 17, 10.6, 'glow'), b(4.8, 17, 4.8, 11.2, 18.4, 11.2, 'engine')], ['down']),
        'strip': ('light strip', 'A long low glow.', lambda: [b(0, 6.6, 0, 16, 9.4, 0.8, 'engine'), b(0.8, 7.3, 0.6, 15.2, 8.7, 1.4, 'glow')], ['back']),
        'ring': ('light ring', 'A ring of light.', lambda: [b(2, 12, 0, 14, 14, 1.4, 'glow'), b(2, 2, 0, 14, 4, 1.4, 'glow'), b(2, 4, 0, 4, 12, 1.4, 'glow'), b(12, 4, 0, 14, 12, 1.4, 'glow'), b(1.4, 1.4, 0, 14.6, 14.6, 0.5, 'engine')], ['back']),
        'orb': ('glow orb', 'A round light on a cup.', lambda: ball([8, 7, 8], 4.6, 'glow') + [b(5, 0, 5, 11, 1.6, 11, 'engine'), b(6.6, 1.6, 6.6, 9.4, 2.8, 9.4, 'engine')], ['down']),
        'slats': ('slatted light', 'Light through slats.', lambda: [b(2, 2, 0, 14, 14, 0.8, 'glow')] + [b(1.4, 1.6 + i * 3, 0.4, 14.6, 3.2 + i * 3, 2, 'engine') for i in range(5)], ['back']),
        'eyes': ('pair of lamps', 'Two small lights side by side.', lambda: [q for x in (4, 12) for q in drum('z', [x, 8, 0], 2.8, 0, 2.6, 'engine') + drum('z', [x, 8, 0], 2, 2.5, 3.2, 'glow', sides=2)], ['back']),
        'candle': ('candlestick', 'Three candles.', lambda: [b(6, 0, 6, 10, 1.4, 10, 'engine'), b(7.2, 1.4, 7.2, 8.8, 7, 8.8, 'engine'), b(2, 6, 7.2, 14, 7.4, 8.8, 'engine')] + [q for x, y in ((3, 7.4), (8, 9), (13, 7.4)) for q in (b(x - 1, y - 2, 7, x + 1, y + 3, 9, 'cloth'), b(x - 0.5, y + 3, 7.5, x + 0.5, y + 5, 8.5, 'glow'))], ['down']),
        'beacon': ('beacon', 'A slow turning light.', lambda: [b(4, 0, 4, 12, 2, 12, 'engine'), b(5, 2, 5, 11, 9, 11, 'glass'), b(6.4, 3, 6.4, 9.6, 8, 9.6, 'glow', spin('speed', 'y', [8, 5, 8], 6, 3)), b(4, 9, 4, 12, 10.6, 12, 'engine')], ['down']),
    }
    for id, (noun, says, make, join) in lamps.items():
        for metal, skin in LIT.items():
            looks(f'{id}_{metal}', f'{metal.capitalize()} {noun}', 'lights', says, make(), {PAY[metal]: 2, 'glowstone_dust': 1}, join, skin)
    looks('torch', 'Torch', 'lights', 'A torch in a bracket.', [b(6.6, 3, 0, 9.4, 5, 5, 'engine'), b(7, 2, 3, 9, 10, 5, 'wood'), b(6.6, 10, 2.6, 9.4, 14, 5.4, 'glow', flame)], {'torch': 1}, ['back'], IRON)

    # ---- trims: looks only ------------------------------------------------------------------------------------------
    def trim(id, name, says, boxes, cost, join=('back',), skin=None):
        looks(id, name, 'looks', says, boxes, cost, list(join), skin)
    up = ('down',)
    stick, ingot, plank_, wool = {'stick': 2}, {'iron_ingot': 1}, {P: 2}, {W: 1}
    # horns and the like
    trim('curled_horns', 'Curled horns', 'A pair of horns.', [q for s in (0, 1) for q in (b(1 + s * 10, 6, 0, 5 + s * 8, 10, 4, 'trim'), b(-1 + s * 14, 8, 2, 3 + s * 12, 14, 6, 'trim'), b(0 + s * 13.6, 13, 5, 2.4 + s * 13.6, 15.4, 11, 'trim'))], {'bone': 2})
    trim('straight_horn', 'Single horn', 'One long horn.', [b(6, 6, 0, 10, 10, 4, 'trim'), b(6.6, 6.8, 4, 9.4, 9.6, 9, 'trim'), b(7.2, 7.6, 9, 8.8, 9.2, 15, 'trim')], {'bone': 1})
    trim('antlers', 'Antlers', 'Branching antlers.', [q for s in (1, -1) for q in (b(*sorted((8 + s * 2, 8 + s * 3.4))[:1], 0, 7, sorted((8 + s * 2, 8 + s * 3.4))[1], 9, 9, 'wood'), b(min(8 + s * 2, 8 + s * 8), 8, 7, max(8 + s * 2, 8 + s * 8), 9.4, 9, 'wood'), b(min(8 + s * 6.6, 8 + s * 8), 9, 7, max(8 + s * 6.6, 8 + s * 8), 16, 9, 'wood'), b(min(8 + s * 4, 8 + s * 5.2), 9, 7.4, max(8 + s * 4, 8 + s * 5.2), 13, 8.8, 'wood'))], stick, up)
    trim('tusks', 'Tusks', 'Two tusks, curving up.', [q for x in (2, 11.6) for q in (b(x, 3, 0, x + 2.4, 5.4, 6, 'trim'), b(x + 0.2, 4, 6, x + 2.2, 7, 9, 'trim'), b(x + 0.4, 6, 8.4, x + 2, 11, 10.4, 'trim'))], {'bone': 2})
    # fins and spoilers
    trim('low_spoiler', 'Low spoiler', 'A plank across the tail.', [b(3, 0, 6, 4.6, 5, 9, 'engine'), b(11.4, 0, 6, 13, 5, 9, 'engine'), b(-1, 5, 4, 17, 6.4, 10, 'hull')], plank_, up, IRON)
    trim('high_spoiler', 'High spoiler', 'A tall wing for the tail.', [b(3, 0, 6, 4.6, 11, 9, 'engine'), b(11.4, 0, 6, 13, 11, 9, 'engine'), b(-2, 11, 3, 18, 12.4, 10, 'hull'), b(-2.8, 9, 2.6, -1.6, 15, 10.4, 'trim'), b(17.6, 9, 2.6, 18.8, 15, 10.4, 'trim')], plank_, up, IRON)
    trim('back_fin', 'Back fin', 'A fin to stand on top.', [b(7, 0, 1, 9, 4, 15, 'hull'), b(7.2, 4, 1, 8.8, 8, 12, 'hull'), b(7.4, 8, 1, 8.6, 12, 8, 'hull'), b(7.6, 12, 1, 8.4, 15, 5, 'trim')], plank_, up)
    trim('side_fin', 'Side fin', 'A fin for a side.', [b(4, 7, 0, 14, 8.4, 3, 'hull'), b(5, 7.1, 3, 13, 8.3, 6, 'hull'), b(7, 7.2, 6, 12, 8.2, 9, 'trim')], plank_)
    trim('spine_ridge', 'Ridge of spines', 'Small spines in a row.', [b(7, 0, 0.4 + i * 3.2, 9, 5 + (i % 2) * 3, 2.4 + i * 3.2, 'trim' if i % 2 else 'hull') for i in range(5)], {'bone': 2}, up)
    # grilles and faces
    trim('bar_grille', 'Bar grille', 'Upright bars in a frame.', [b(1, 2, 0, 15, 14, 0.8, 'engine')] + [b(2 + i * 2.6, 3, 0.6, 3.4 + i * 2.6, 13, 2, 'trim') for i in range(5)] + [b(0.6, 13, 0, 15.4, 14.6, 2.2, 'hull'), b(0.6, 1.4, 0, 15.4, 3, 2.2, 'hull')], ingot, skin=IRON)
    trim('mesh_grille', 'Lattice grille', 'A crossed lattice.', [b(1, 2, 0, 15, 14, 0.6, 'engine')] + [b(1 + i * 4, 2, 0.4, 2.2 + i * 4, 14, 1.6, 'trim') for i in range(4)] + [b(1, 2.4 + i * 3.4, 0.6, 15, 3.6 + i * 3.4, 1.8, 'trim') for i in range(4)], ingot, skin=IRON)
    trim('teeth', 'Row of teeth', 'A toothy grin.', [b(0.6, 9, 0, 15.4, 11, 2.4, 'hull'), b(0.6, 3, 0, 15.4, 5, 2.4, 'hull'), b(1, 5, 0, 15, 9, 0.8, 'engine')] + [b(1.4 + i * 2.8, 6.8, 0.6, 3.4 + i * 2.8, 9, 2, 'trim') for i in range(5)] + [b(2.8 + i * 2.8, 5, 0.6, 4.6 + i * 2.8, 7, 2, 'trim') for i in range(4)], {'bone': 2}, skin=DARK)
    trim('beak', 'Beak', 'A hooked beak.', [b(4, 5, 0, 12, 11, 4, 'trim'), b(5, 5.4, 4, 11, 10.4, 8, 'trim'), b(6, 5, 8, 10, 9.4, 11, 'trim'), b(6.8, 2.6, 10, 9.2, 8, 12.6, 'trim')], {'bone': 1})
    trim('painted_eye', 'Painted eye', 'It sees where you are going.', drum('z', [8, 8, 0], 5, 0, 1, 'cloth') + drum('z', [8, 8, 0], 3, 0.9, 1.6, 'hull') + [b(7, 7, 1.4, 9, 9, 2.2, 'engine')], {W: 1})
    trim('ears', 'Pair of ears', 'Two upright ears.', [q for x in (2, 10.4) for q in (b(x, 0, 7, x + 3.6, 7, 9, 'hull'), b(x + 0.8, 7, 7.2, x + 2.8, 10.6, 8.8, 'hull'), b(x + 0.9, 1, 9, x + 2.7, 6.4, 9.5, 'trim'))], {'leather': 1}, up)
    # pipes
    trim('stack_pipe', 'Chimney', 'A tall pipe.', drum('y', [8, 0, 8], 2.6, 0, 15, 'engine') + drum('y', [8, 0, 8], 3.4, 13, 16, 'trim'), ingot, up, COPPER)
    trim('twin_stack', 'Twin chimneys', 'Two pipes side by side.', [q for x in (4.6, 11.4) for q in drum('y', [x, 0, 8], 2, 0, 12, 'engine') + drum('y', [x, 0, 8], 2.6, 10.6, 13, 'trim')], ingot, up, COPPER)
    trim('side_pipes', 'Side pipes', 'Three pipes along a side.', [q for i in range(3) for q in (b(1, 4 + i * 3, 0.4, 14, 6 + i * 3, 2.6, 'engine'), b(14, 3.6 + i * 3, 0, 16, 6.4 + i * 3, 3, 'trim'))], ingot, skin=COPPER)
    trim('bent_pipe', 'Bent pipe', 'A pipe that turns up.', [b(6.4, 5, 0, 9.6, 8.2, 6, 'engine'), b(6.2, 5, 5, 9.8, 13, 8.6, 'engine'), b(5.6, 13, 4.4, 10.4, 15, 9.2, 'trim')], ingot, skin=COPPER)
    trim('valve', 'Valve wheel', 'A wheel that turns nothing.', drum('z', [8, 8, 0], 1.6, 0, 4, 'engine', sides=2) + [b(3, 7.3, 3, 13, 8.7, 4.2, 'engine'), b(7.3, 3, 3, 8.7, 13, 4.2, 'engine'), b(4, 11.6, 3, 12, 13, 4.2, 'engine'), b(4, 3, 3, 12, 4.4, 4.2, 'engine'), b(3, 4, 3, 4.4, 12, 4.2, 'engine'), b(11.6, 4, 3, 13, 12, 4.2, 'engine')], ingot, skin=COPPER)
    # flags
    wave = swing('drift', 'y', [8, 10, 8], 14)
    trim('pennant', 'Pennant', 'A long pointed flag.', [b(7.4, 0, 7.4, 8.6, 18, 8.6, 'wood')] + [b(7.7, 12 + i * 0.8, 4.4 - i * 3, 8.3, 17 - i * 0.8, 7.4 - i * 3, 'cloth', wave) for i in range(3)], {W: 1, 'stick': 1}, up)
    trim('square_flag', 'Square flag', 'A flag on a short pole.', [b(7.4, 0, 7.4, 8.6, 20, 8.6, 'wood'), b(7.7, 11, -2, 8.3, 19, 7.4, 'hull', wave), b(7.6, 13.6, -2, 8.4, 16.4, 7.4, 'cloth', wave)], {W: 1, 'stick': 1}, up)
    trim('streamers', 'Streamers', 'Ribbons that trail behind.', [b(5.6, 6, 0, 10.4, 10, 1.4, 'engine')] + [b(5.8 + i * 1.6, 6.6 + i % 2 * 1.4, 1.2, 6.8 + i * 1.6, 7.6 + i % 2 * 1.4, 13 - i * 2, 'cloth' if i % 2 else 'hull', swing('drift', 'y', [8, 8, 0], 16)) for i in range(3)], {W: 1, 'string': 2}, skin=GOLD)
    trim('hanging_cloth', 'Hanging cloth', 'A cloth with a fringe for a side.', [b(0.6, 13, 0, 15.4, 14.6, 1.4, 'wood'), b(1.4, 3, 0.2, 14.6, 13, 0.9, 'cloth'), b(4.6, 5.6, 0.8, 11.4, 11.4, 1.3, 'hull')] + [b(1.8 + i * 2.6, 1, 0.2, 3.2 + i * 2.6, 3, 0.8, 'trim') for i in range(5)], {W: 2})
    trim('round_badge', 'Round badge', 'A badge in your colours.', drum('z', [8, 8, 0], 5.6, 0, 1.2, 'trim') + drum('z', [8, 8, 0], 4.2, 1.1, 1.8, 'hull') + [b(7, 5, 1.6, 9, 11, 2.4, 'trim'), b(5, 7, 1.6, 11, 9, 2.4, 'trim')], plank_)
    # struts and plates
    trim('strut', 'Strut', 'A cross of beams.', [b(-2, 7, 0, 18, 9, 1.6, 'wood', set_at('z', [8, 8, 0], 45)), b(-2, 7, 0.1, 18, 9, 1.8, 'wood', set_at('z', [8, 8, 0], -45))], stick)
    trim('riveted_patch', 'Riveted patch', 'A mended spot.', [b(2, 3, 0, 14, 13, 1, 'hull')] + [b(x, y, 0.8, x + 1.4, y + 1.4, 1.8, 'engine') for x in (2.8, 7.3, 11.8) for y in (3.8, 10.8)], ingot, skin=IRON)
    trim('panel_star', 'Star plate', 'An eight-pointed plate.', [b(3, 3, 0, 13, 13, 1, 'trim'), b(3, 3, 0.1, 13, 13, 1.2, 'trim', set_at('z', [8, 8, 0], 45)), b(6, 6, 1, 10, 10, 2, 'hull')], plank_)
    trim('scales', 'Scales', 'Rows of round scales.', [b(1 + c_ * 5 + r_ % 2 * 2, 1.4 + r_ * 4, 1.6 - r_ * 0.4, 5 + c_ * 5 + r_ % 2 * 2, 5.8 + r_ * 4, 2.6 - r_ * 0.4, 'hull' if (r_ + c_) % 2 else 'trim') for r_ in range(3) for c_ in range(3 - r_ % 2)] + [b(0.8, 1, 0, 15.2, 14.4, 0.8, 'hull')], plank_)
    trim('step_ladder', 'Ladder', 'Rungs up a side.', [b(3, 0, 0.4, 4.4, 16, 2, 'wood'), b(11.6, 0, 0.4, 13, 16, 2, 'wood')] + [b(4.4, 2 + i * 4, 0.8, 11.6, 3.2 + i * 4, 1.8, 'wood') for i in range(4)], stick)
    trim('railing', 'Railing', 'Something to hold on to.', [b(x, 0, 0.2, x + 1.2, 11, 1.4, 'engine') for x in (0, 7.4, 14.8)] + [b(0, 11, 0, 16, 12.6, 1.6, 'trim'), b(0, 5.6, 0.4, 16, 6.6, 1.2, 'engine')], stick, up, IRON)
    # things aboard
    trim('anchor', 'Anchor', 'An anchor on a hook.', [b(7.2, 3, 0.6, 8.8, 13, 2, 'engine'), b(5, 11, 0.6, 11, 12.4, 2, 'engine'), b(3, 2, 0.6, 13, 3.6, 2, 'engine'), b(3, 3.6, 0.6, 4.6, 6.4, 2, 'engine'), b(11.4, 3.6, 0.6, 13, 6.4, 2, 'engine'), b(6.8, 13, 0, 9.2, 15, 2.2, 'engine')], ingot, skin=IRON)
    trim('rope_coil', 'Coil of rope', 'Neatly wound.', [q for i in range(3) for q in drum('y', [8, 0, 8], 5.4 - i * 0.5, i * 1.5, i * 1.5 + 1.3, 'cloth')], {'string': 3}, up)
    trim('spare_wheel', 'Spare wheel', 'Just in case.', drum('z', [8, 8, 0], 6.4, 0, 2.4, 'engine') + drum('z', [8, 8, 0], 3.4, 2.3, 3, 'wood') + [b(7, 7, 2.8, 9, 9, 4, 'engine')], plank_, skin=DARK)
    trim('potted_plant', 'Potted plant', 'A little green.', [b(5, 0, 5, 11, 5, 11, 'engine'), b(4.4, 4, 4.4, 11.6, 5.6, 11.6, 'engine'), b(7.4, 5.6, 7.4, 8.6, 10, 8.6, 'wood'), b(5, 9, 5, 11, 14, 11, 'hull'), b(6.4, 14, 6.4, 9.6, 16, 9.6, 'hull')], {'flower_pot': 1}, up, COPPER)
    trim('wind_vane', 'Weather vane', 'Swings as you turn.', [b(7.4, 0, 7.4, 8.6, 13, 8.6, 'engine'), b(7.6, 12, 1, 8.4, 13.4, 15, 'engine', swing('turn', 'y', [8, 12, 8], 40)), b(7.5, 10.6, 0, 8.5, 15, 3, 'trim', swing('turn', 'y', [8, 12, 8], 40)), b(6.6, 12, 14, 9.4, 13.4, 16, 'trim', swing('turn', 'y', [8, 12, 8], 40))], ingot, up, IRON)
    trim('pinwheel', 'Pinwheel', 'Spins as you go.', [b(7.3, 7.3, 0, 8.7, 8.7, 3, 'engine')] + [b(6.4, 8, 3 + i * 0.05, 9.6, 14.4, 3.6 + i * 0.05, 'cloth' if i % 2 else 'hull', *([set_at('z', [8, 8, 3], 90 * i)] if i else []), spin('speed', 'z', [8, 8, 3], 30, 2)) for i in range(4)], {W: 1, 'stick': 1}, skin=GOLD)
    trim('feelers', 'Feelers', 'Two springy feelers.', [q for x, a in ((5.4, 12), (9.8, -12)) for q in (b(x, 0, 7.5, x + 0.8, 14, 8.5, 'engine', set_at('z', [x, 0, 8], a), swing('drift', 'x', [8, 0, 8], 10)), b(x - 0.9, 13, 6.7, x + 1.7, 15.6, 9.3, 'trim', set_at('z', [x, 0, 8], a), swing('drift', 'x', [8, 0, 8], 10)))], stick, up, DARK)
    trim('kite_tail', 'String of charms', 'Charms on a string.', [b(1, 13, 0, 15, 14, 1, 'wood')] + [q for i in range(4) for q in (b(2.4 + i * 3.4, 8 - i % 2 * 3, 0.4, 2.8 + i * 3.4, 13, 0.8, 'wood'), b(1.6 + i * 3.4, 6 - i % 2 * 3, 0, 3.6 + i * 3.4, 8 - i % 2 * 3, 1.4, 'trim' if i % 2 else 'hull'))], {'string': 2, 'bone': 1})
    # plain shapes, for building with
    trim('cube', 'Cube', 'A plain shape.', [b(4, 0, 4, 12, 8, 12, 'hull')], plank_, up)
    trim('ball', 'Ball', 'A plain shape.', ball([8, 5, 8], 5, 'hull'), plank_, up)
    trim('cylinder', 'Cylinder', 'A plain shape.', drum('y', [8, 0, 8], 4.6, 0, 9, 'hull'), plank_, up)
    trim('spire', 'Spire', 'A plain shape.', [b(3 + i, i * 3, 3 + i, 13 - i, i * 3 + 3, 13 - i, 'hull' if i < 4 else 'trim') for i in range(5)], plank_, up)
