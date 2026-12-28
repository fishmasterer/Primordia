"""The works an army lays before a battle (docs/battlefields.md, "Works"): a row of stakes and a barricade, each three blocks
long, one model to a block. Made of the camp's own textures and by its rules (make_camp.py): boxes square to the grid.
Both face north: the enemy is that way. Writes models and blockstates.
Run from the project's root: python3 tools/art/make_field_works.py
"""
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, 'tools/art')
from make_camp import Model, T, put_json


def slant(m, x, up, out):
    """A stake that leans at the enemy, a step at a time, with a tip of bone."""
    m.box(x, 0, 11 - out, x + 3, 6 + up, 14 - out, 'pole', along='y')
    m.box(x, 4 + up, 8 - out, x + 3, 11 + up, 11 - out, 'pole', along='y')
    m.box(x, 9 + up, 5 - out, x + 3, 16 + up, 8 - out, 'pole', along='y')
    m.box(x + 1, 14 + up, 2 - out, x + 3, 19 + up, 5 - out, 'bone', along='y')
    m.box(x + 1, 18 + up, 1 - out, x + 2, 21 + up, 3 - out, 'bone', along='y')


def stakes(part):
    m = Model()
    # The log they are tied to runs the whole row, with its ends showing.
    a, b = (1 if part == 0 else 0), (15 if part == 2 else 16)
    m.box(a, 0, 7, b, 4, 11, 'bark', end='log_end', along='x')
    for x, up, out in (((2, 0, 0), (10, -2, 1)), ((3, 1, 1), (11, 0, 0)), ((2, -2, 0), (10, 1, 1)))[part]:
        slant(m, x, up, out)
        m.box(x - 1, 0, 6, x + 4, 5, 7, 'rope').box(x - 1, 4, 7, x + 4, 5, 11, 'rope')
    return m


def barricade(part):
    m = Model()
    a, b = (1 if part == 0 else 0), (15 if part == 2 else 16)
    # Sacks of earth along the foot, boards over them, and posts behind.
    m.box(a, 0, 2, b, 5, 7, 'hide' if part != 1 else 'hide_pale')
    if part != 1:
        m.box(a + 2, 5, 3, b - 3, 9, 7, 'hide_pale')
    m.box(a, 1, 7, b, 7, 9, 'wood').box(a, 7, 7, b, 12, 9, 'bark')
    if part == 1:  # lower in the middle, to shoot over
        m.box(0, 12, 7, 16, 16, 9, 'wood')
    else:
        m.box(a, 12, 7, b, 18, 9, 'wood').box(a + (0 if part == 0 else 5), 18, 7, b - (5 if part == 0 else 0), 21, 9, 'bark')
    for x, high in (((3, 24), (11, 20)), ((6, 17),), ((2, 20), (10, 24)))[part]:
        m.box(x, 0, 9, x + 4, high, 13, 'palisade', end='log_end', along='y')
        if high > 20:
            m.box(x + 1, high, 10, x + 3, high + 2, 12, 'bone')
        m.box(x + 1, 0, 13, x + 3, 6, 16, 'pole', along='y')
    if part == 1:
        m.box(3, 4, 6, 13, 13, 7, 'cloth_plain', tint=0).box(6, 6, 5, 10, 11, 6, 'bone')
    return m


def main():
    facing = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    for name, fn, dust in (('field_stakes', stakes, 'pole'), ('field_barricade', barricade, 'wood')):
        for part in range(3):
            fn(part).write(f'{name}_{part}', dust)
        put_json(f'blockstates/{name}.json', {'variants': {f'facing={f},part={p}': {'model': T + f'{name}_{p}', **({'y': y} if y else {})} for f, y in facing.items() for p in range(3)}})


if __name__ == '__main__':
    main()
