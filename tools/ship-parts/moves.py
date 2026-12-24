"""What moves on parts whose drawing doesn't say so itself: a cell's gauge, a braking engine's fire, a turret that turns after the
crew's eye, side jets that puff in a turn, and the beat of a Vice reactor. Boxes are in sixteenths of a cell here."""
from stores import BURN

LEVEL = {'do': 'stretch', 'on': 'energy', 'axis': 'z', 'from': 0.04, 'to': 1}
MOUTHS = {  # each braking engine's mouths, on its bow side: (x, y, half width, half height) in metres, and how far ahead they open
    'Iron retro': ([(-0.82, 1, 0.5, 0.45), (0.82, 1, 0.5, 0.45), (-0.82, 2.5, 0.5, 0.45), (0.82, 2.5, 0.5, 0.45)], 5.16),
    'Dome retro': ([(0, 1.75, 1, 1)], 7.3),
    'Parlour retro': ([(-2.3, 1.55, 0.5, 0.6), (2.3, 1.55, 0.5, 0.6)], 7.14),
    'Lantern retro': ([(-2.47, 1.05, 0.27, 0.3), (2.47, 1.05, 0.27, 0.3)], 7.25),
    'Lantern side retro': ([(-1.9, 3.25, 0.8, 0.55)], 8.16),
}


def gauge(s):
    """A lit strip along the top of the longest stretch of roof, near the middle, that shrinks as the energy goes."""
    wide, long_ = 16 * s.size[0], 16 * s.size[2]
    tops = [b for b in s.boxes if b[6] != 'glow' and b[5] - b[2] > 3 and b[3] - b[0] > 1.6]
    best = None
    for b in tops:
        for k in (3, 4, 5):
            x = b[0] + (b[3] - b[0]) * k / 8
            if b[2] < 0 or b[5] > long_: continue
            over = max(o[4] for o in s.boxes if o[0] < x + 0.7 and o[3] > x - 0.7 and o[2] < b[5] - 0.5 and o[5] > b[2] + 0.5)
            score = b[5] - b[2] + over * 2 - abs(x - wide / 2) * 0.5 - (over - b[4]) * 3
            if best is None or score > best[0]: best = (score, x, over, b)
    _, x, y, b = best
    z0, z1 = b[2] + 0.5, b[5] - 0.5
    s.boxes += [[round(x - 0.7, 2), b[4], round(z0 - 0.25, 2), round(x + 0.7, 2), round(y + 0.12, 2), round(z1 + 0.25, 2), 'engine'],
                [round(x - 0.4, 2), round(y + 0.02, 2), round(z0, 2), round(x + 0.4, 2), round(y + 0.35, 2), round(z1, 2), 'glow', LEVEL]]


def brakes(s, name):
    """Fire out ahead of a braking engine while the ship slows; nothing burns when a part stands before it."""
    mouths, z = MOUTHS[name]
    mid, fire = 8 * s.size[0], []
    at = lambda x, y, w, h, z0, z1: [round(v, 2) for v in ((x - w) * 2 + mid, (y - h) * 32 / 7, z0 * 2, (x + w) * 2 + mid, (y + h) * 32 / 7, z1 * 2)]
    for x, y, w, h in mouths:
        s.boxes.append(at(x, y, w, h, z - 0.02, z + 0.06) + ['glow', {'do': 'glow', 'on': 'brake', 'from': 0.3, 'to': 1}])
        for q, long_, lo, hi in ((0.85, 1.6 * max(w, h) + 1, 0.35, 0.6), (0.5, 0.8 * max(w, h) + 0.5, 0.6, 0.95)):
            fire.append(at(x, y, w * q, h * q, z, z + long_) + ['flame', {'do': 'stretch', 'on': 'brake', 'axis': 'z', 'to': 1}, {'do': 'glow', 'on': 'brake', 'from': lo, 'to': hi}, {'do': 'flicker', 'on': 'brake', 'to': 0.3}])
    s.when(['front'], 'open', fire)


def turret(s, deck):
    """All of it but its foot turns after the eye of whoever flies, and the gun itself tilts: far up, and a little down."""
    gun = s.boxes[deck:]
    y = round((min(b[1] for b in gun) + max(b[4] for b in gun)) / 2, 2)
    turn = {'do': 'swing', 'on': 'aim', 'axis': 'y', 'at': [8, 0, 8], 'from': 180, 'to': -180, 'span': [-1, 1]}
    tilt = {'do': 'swing', 'on': 'tilt', 'axis': 'x', 'at': [8, y, 8], 'from': -80, 'to': 10, 'span': [-0.8889, 0.1111]}
    for i, b in enumerate(s.boxes):
        if i >= deck: b += [tilt, turn]
        elif i >= 3: b.append(turn)  # the first three are the ring it stands on


def animate(kind, name, design, s):
    if kind == 'cell': gauge(s)
    if name in MOUTHS: brakes(s, name)
    if design == 'Dome jets':
        for b in s.boxes:
            if b[6] == 'glow': b.append({'do': 'glow', 'on': 'turn', 'from': 0.35, 'to': 1})
    if design == 'Vice reactor':
        for b in s.boxes:
            if b[6] == 'core': b.append(BURN)
    if design == 'Seed reactor':
        for b in s.boxes:
            if b[6] == 'core' and len(b) == 7: b.append(BURN)
    return s
