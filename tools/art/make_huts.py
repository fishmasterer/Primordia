"""The eight sculpted huts of a tribe (docs/camp-look.md): their blocks' models and block states, and their blueprints.
Shares its materials with make_camp.py, which must have run first. Run from the project's root: python3 tools/art/make_huts.py

Every model faces north. Tint 0 is the tribe's own colour and tint 1 its second one."""
import json
import random

import make_camp
from make_camp import LANDS, MODELS, T, Model, art, grain, mix, noise, own_model, paint, put_json, rgb, speck, states

TURN = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


# ---- roof -------------------------------------------------------------------------------------------------------------
ROOFS = ('thatch', 'moss', 'hide', 'bark')
COVER = {'thatch': 'thatch', 'moss': 'moss', 'hide': 'hide_roof', 'bark': 'bark_roof'}


def roof_paint():
    """Old straw, the same grown over with moss, and sewn hides."""
    tones = [rgb(c) for c in ('7a6430', '8d7439', 'a58a49', 'b99f5e', 'cdb673')]
    r, straws = random.Random(152), {}
    for x in range(16):  # loose straws hanging down, each a few pixels long with a dark end
        y = r.randrange(5)
        while y < 21:
            n, tone = r.randrange(3, 7), r.randrange(1, 5)
            for k in range(n):
                straws[x, (y + k) % 16] = tones[0] if k == n - 1 and r.random() < .8 else tones[tone]
            y += n
    straw = lambda x, y: straws.get((x, y), tones[1])
    green, n = speck([rgb(c) for c in ('4a5a2a', '5f7234', '768a42', '8fa152')], 153, 4, .5), noise(154)
    paint('thatch', straw)
    paint('moss', lambda x, y: green(x, y) if n(x, y) > .33 else straw(x, y))
    hide = speck([rgb(c) for c in ('8a6240', 'a37850', 'b98d62', 'cba378')], 155, 8, .3)
    paint('hide_roof', lambda x, y: mix(hide(x, y), (60, 40, 24), .35) if x == (4 if y < 8 else 11) else hide(x, y))
    paint('bark_roof', grain(make_camp.BARK, 3))
    paint('thatch_dark', lambda x, y: mix(straw(x, y), (52, 44, 30), .45))
    paint('hide_pale', lambda x, y, f=speck([rgb(c) for c in ('b7ab92', 'c9bea6', 'd8cfba', 'e6dfcd')], 156, 8, .35): f(x, y))
    # The painted edge of a roof: the tribe's colour, with its second one in points. The lower half block shows it.
    art('eave', [' ' * 16] * 13 + ['aaaaaaaaaaaaaaaa', 'aAbbAaaAbbAaaAba', 'AbBBbAAbBBbAAbBb'], half=False)
    art('hide_stripe', [' ' * 16] * 3 + ['aaaaaaaaaaaaaaaa', 'aAaAaAaAaAaAaAaA'] + [' ' * 16] * 6 + ['bbbbbbbbbbbbbbbb', 'BbBbBbBbBbBbBbBb'] + [' ' * 16] * 3, half=False)


def roof(corner, look):
    """A roof's side is a step like any stair, and its corner like a stair's outer corner."""
    m, stuff = Model(), COVER[look]
    low, high = (0, 0, 0, 16, 8, 16), (0, 8, 8, 8 if corner else 16, 16, 16)
    m.box(*low, stuff).box(*high, stuff)
    sides = 'north east' if corner else 'north'
    m.carved('eave', sides, low)
    if look == 'hide':
        m.carved('hide_stripe', sides, high)
    return m


def flat(look):
    """The top of a wide roof: a half block."""
    return Model().box(0, 0, 0, 16, 8, 16, COVER[look])


def peak(look):
    """The top of a pointed roof: a block of the same, and the end of the pole that holds it up."""
    m = Model()
    return m.box(0, 0, 0, 16, 16, 16, COVER[look]).box(6, 16, 6, 10, 26, 10, 'bark', end='log_end').box(5, 18, 5, 11, 20, 11, 'cloth_plain', tint=0)


def post():
    """A log with the tribe's colours painted round it."""
    return Model().box(0, 0, 0, 16, 16, 16, 'bark', end='log_end', along='y').carved('post_bands', 'north east south west')


# ---- walls ------------------------------------------------------------------------------------------------------------
def pictures():
    paint('wall', speck([rgb(c) for c in ('8a6240', 'a37850', 'b98d62', 'cba378')], 21, 8, .22))
    paint('wall_pale', speck([rgb(c) for c in ('c9bb95', 'd6caa8', 'e2d8bb', 'efe6cc')], 24, 8, .22))
    art('post_bands', [' ' * 16] * 6 + ['bBbBbBbBbBbBbBbB', 'aaaaaaaaaaaaaaaa', 'aAaAaAaAaAaAaAaA', 'bBbBbBbBbBbBbBbB'] + [' ' * 16] * 6, half=False)
    frame = lambda mid: ['KKKKKKKK', 'KMMMMMMM', 'Kk......'] + mid + ['Kk......', 'KMMMMMMM', 'KKKKKKKK']
    art('wall_0', frame(['Ky......', 'Kk..aaaa', 'Ky.aaAAA', 'Kk.aAbbb', 'Ky.aAbBk', 'Ky.aAbBk', 'Kk.aAbbb', 'Ky.aaAAA', 'Kk..aaaa', 'Ky......']))
    art('wall_1', frame(['Ky......', 'Kk......', 'Ky.a..a.', 'Kk.a..a.', 'Kyaaaaaa', 'KkAAAAAA', 'Kybbbbbb', 'KkBBBBBB', 'Kyaaaaaa', 'KkAAAAAA']))
    art('wall_2', frame(['Ky......', 'Kk......', 'Ky......', 'Kk......', 'Ky......', 'Kk......', 'Ky......', 'Kk......', 'Ky......', 'Kk......']))
    f = [r + r[::-1] for r in frame(['Ky......'] * 10)]
    hand = ['....RR......', '.RR.RR.RR...', '.RR.RR.RR.RR', '.RR.RR.RR.RR', '.RR.RR.RR.RR', '.RRRRRRRRRRR', '.RRRRRRRRRR.', 'RRRRRRRRRR..', '.RRRRRRRR...', '...RRRRR....']
    art('wall_3', f[:3] + [f[3][:2] + h + f[3][14:] for h in hand] + f[13:], half=False)
    # The carved block over each way in.
    rim = lambda mid: ['mmmmmmmm', 'mMMMMMMM'] + mid + ['mMMMMMMM', 'mmmmmmmm']
    art('sign_den', rim(['mM......', 'mMw.....', 'mMw.aaaa', 'mMwwaAaA', 'mM.waaaa', 'mM......', 'mM.kkk..', 'mM..kkk.', 'mM......', 'mM.....b', 'mMw...bB', 'mMwkkkkk']))
    full = lambda mid: ['m' * 16, 'm' + 'M' * 14 + 'm'] + ['mM' + r + 'Mm' for r in mid] + ['m' + 'M' * 14 + 'm', 'm' * 16]
    art('sign_larder', full(['............', '....fffff...', 'F..fFFFFFf..', 'FfffFaFaFFf.', '.FffFaFaFkFf', '.FffFaFaFFFF', 'FfffFaFaFFf.', 'F..fFFFFFf..', '....fffff...', '............', '.RR.OO.GG.RR', '.rr.oo.gg.rr']), half=False)
    art('sign_watch', rim(['mM......', 'mM.b..b.', 'mM..b..b', 'mM......', 'mM...kkk', 'mM.kkwww', 'mMkwwwaa', 'mMkwwaAk', 'mM.kwwaa', 'mM..kkww', 'mM....kk', 'mM......']))
    art('sign_mender', rim(['mM.....g', 'mM..g.gG', 'mM.gG.gG', 'mM..gGgG', 'mM.g.gGG', 'mMgGg.gG', 'mM.gGGGG', 'mM..gggG', 'mMaaaaaa', 'mM.aAAAA', 'mM..aaaa', 'mM......']))
    art('sign_drums', rim(['mM......', 'mM..HHHH', 'mM..wwww', 'mM.wwwww', 'mM.wwwWW', 'mM.WWWWW', 'mM.abbab', 'mM.aAbBa', 'mM.abbab', 'mM.yyyyy', 'mM..mmmm', 'mM......']))
    art('sign_armoury', full(['.kKk....sS..', 'wKKKw..sSSw.', 'kKKKk..MsSSw', 'wKKKw.M..sSw', '.kMkaaaM..s.', '...MaAAaM...', '..aaMAMaa...', '..aAAMAAa...', '...aMAMa....', '...MaaaM....', '..M.....M...', '.M.......M..']), half=False)
    art('drum_side', ['YyYyYyYy', 'aaaaaaaa', 'aAAAAAAA', 'aabbaabb', 'aabbaabb', 'aAAAAAAA', 'aaaaaaaa', 'yYyYyYyY', 'w......w', '.w....w.', '..w..w..', '...ww...', '..w..w..', '.w....w.', 'yYyYyYyY', 'KKKKKKKK'])


def wall(look):
    """A whole block of hide sewn into a frame: 0 painted with the tribe's eye, 1 with a painted band, 2 plain, 3 pale with a healer's hand."""
    return Model().box(0, 0, 0, 16, 16, 16, 'wall_pale' if look == 3 else 'wall', end='bark', along='y').carved(f'wall_{look}', 'north east south west')


# ---- what each hut is -------------------------------------------------------------------------------------------------
SIGNS = ['den', 'larder', 'watch', 'mender', 'drums', 'armoury', 'smoke']


def rail():
    """The game's own fence, of the land's wood."""
    for part in ('post', 'side'):
        MODELS['hut_rail_' + part] = {'texture': T + 'wood'}
        put_json(f'models/block/camp/hut_rail_{part}.json', {'parent': f'minecraft:block/fence_{part}', 'textures': {'texture': T + 'wood'}})
    parts = []
    for land in ('plains', *LANDS):
        parts.append({'when': {'land': land}, 'apply': {'model': T + own_model('hut_rail_post', land)}})
        for d, y in TURN.items():
            parts.append({'when': {'land': land, d: 'true'}, 'apply': {'model': T + own_model('hut_rail_side', land), 'uvlock': True, **({'y': y} if y else {})}})
    put_json('blockstates/hut_rail.json', {'multipart': parts})


def sign(kind):
    """The carved block over a hut's way in, set in the edge of its roof as a carved pumpkin might be."""
    return Model().box(0, 0, 0, 16, 16, 16, 'wood').carved('sign_' + kind)


def hanging(look):
    """Hung from a roof's edge: 0 herbs, 1 fish and meat, 2 bones and feathers, 3 skins and gourds."""
    return Model().picture(8, ('herbs_hung', 'food_hung', 'bones_hung', 'skins_hung')[look])


def drum(look):
    """0 the great hide drum, 1 the reed flutes on their stand, 2 the tusk horn on its rest."""
    m = Model()
    if look == 0:
        return m.box(0, 0, 0, 16, 16, 16, 'wood', end='hide', along='y').carved('drum_side', 'north east south west').box(2, 16, 5, 12, 17, 6, 'wood').box(4, 16, 9, 14, 17, 10, 'wood')
    m.box(0, 0, 6, 2, 16, 10, 'bark').box(14, 0, 6, 16, 16, 10, 'bark').box(2, 3, 7, 14, 5, 9, 'wood')
    return m.picture(8, 'flutes' if look == 1 else 'horn', y=2 if look == 1 else 1)


def weapons(kind):
    """One bay of the Armoury's wall: boards, with the weapons hung on them as in an item frame. With nothing made yet only its pegs show."""
    m = Model().box(0, 0, 8, 16, 16, 16, 'wood').carved('wall_1', 'south').box(3, 12, 6, 4, 13, 8, 'bone').box(11, 12, 6, 12, 13, 8, 'bone')
    return m if kind == 'none' else m.picture(7, {'club': 'clubs', 'axe': 'axes', 'spear': 'spears'}[kind])


def brazier(lit):
    """The Watch Post's beacon: a campfire's flame in a stone bowl."""
    m = Model()
    m.box(5, 0, 5, 11, 4, 11, 'minecraft:block/cobblestone').box(2, 4, 2, 14, 9, 14, 'minecraft:block/cobblestone').box(3, 9, 3, 13, 10, 13, 'embers' if lit else 'ash', glow=lit, only=('up', 'north', 'east', 'south', 'west'))
    if lit:
        m.cross(9, 'minecraft:block/campfire_fire', glow=True)
    return m


def smoker():
    """The Smoke Rack: two posts and a bar over the smoker, hung with fish and hides."""
    m = Model()
    for x in (-12, 24):
        m.box(x, -16, 6, x + 4, 16, 10, 'bark', end='log_end')
    m.box(-8, 12, 6, 24, 16, 10, 'wood')
    m.picture(8, 'food_hung', x=-8, y=-3).picture(8, 'skins_hung', x=8, y=-3)
    return m


# ---- blueprints -------------------------------------------------------------------------------------------------------
P = 'primordia:'
KEY = {'.': 'minecraft:air', 'L': P + 'hut_post', 'T': P + 'hut_roof_top[look=thatch]', '^': P + 'hut_peak[look=thatch]', 'M': P + 'straw_bed', 'B': 'minecraft:barrel[facing=up]', 'X': 'minecraft:crafting_table', 'N': P + 'tribe_pennant'}
for c, f in zip('nesw', TURN):
    KEY[c] = P + f'hut_roof[facing={f},look=thatch]'
for c, f in zip('1234', TURN):  # north-east, south-east, south-west, north-west
    KEY[c] = P + f'hut_roof_corner[facing={f},look=thatch]'


def walls(look, chars):
    return {c: P + f'hut_wall[facing={f},look={look}]' for c, f in zip(chars, TURN)}


def plan(name, title, layers, extra=None, look='thatch'):
    key = {c: v.replace('look=thatch', 'look=' + look) for c, v in {**KEY, **(extra or {})}.items()}
    used = {ch for l in layers for row in l for ch in row if ch != ' '}
    j = {'name': title, 'palette': {c: key[c] for c in sorted(used)}, 'layers': layers}
    with open(f'src/main/resources/data/primordia/blueprints/{name}.json', 'w') as f:
        json.dump(j, f, indent=2)
        f.write('\n')


ROOF = ['4nGn1', 'w...e', 'w...e', 'w...e', '3sss2']


TOP = ['     ', ' 4n1 ', ' w^e ', ' 3s2 ', '     ']


def blueprints():
    s = lambda k: P + f'hut_emblem[facing=north,kind={k}]'
    hang = lambda f, l: P + f'hut_hanging[facing={f},look={l}]'
    a, b = walls(0, 'QRSU'), walls(1, 'qrtu')
    plan('den_camp', 'Den', [
        ['LQ.QL', 'UM.XR', 'UMMMR', 'U..BR', 'LSSSL'],
        ['Lq.qL', 'u...r', 'u...r', 'u...r', 'LtttL'],
        ROOF, TOP], {**a, **b, 'G': s('den')}, 'hide')
    low = {c: P + 'hut_rail' for c in 'QRSU'}
    plan('larder_camp', 'Larder', [
        ['LK.KL', 'KB..R', 'U...R', 'KBKBR', 'LSSSL'],
        ['Lf.fL', 'h...g', 'h...g', 'h...g', 'LtttL'],
        ROOF, TOP],
        {'G': s('larder'), **low, **b, 'K': P + 'food_basket[facing=north]', 'f': hang('north', 1), 'g': hang('east', 3), 'h': hang('west', 1)})
    leg = ['     ', ' LAL ', ' .P. ', ' L.L ', '     ']
    plan('watch_post_camp', 'Watch Post', [leg, leg, leg, leg,
        ['PPPPP', 'PLAPP', 'PPPPP', 'PPPLP', 'PPPPP'],
        ['QQGQQ', 'UQ.QR', 'U...R', 'UQ.QR', 'SSSSS'],
        ['V...N', '.Q.Q.', '.....', '.Q.Q.', 'N...V'],
        ['     '] + ['.4n1.', '.w^e.', '.3s2.'] + ['     ']],
        {**low, 'G': s('watch'), 'A': 'minecraft:ladder[facing=north]', 'P': P + 'hut_floor', 'V': P + 'hut_brazier[lit=true]'})
    pale = walls(3, 'QRSU')
    plan('mender_camp', "Mender's Hut", [
        ['LQ.QL', 'U...R', 'UM.MR', 'UM.MR', 'LSSSL'],
        ['Lf.fL', 'h...g', 'h...g', 'h...g', 'LtttL'],
        ROOF, TOP],
        {'G': s('mender'), **pale, **b, 'f': hang('north', 0), 'g': hang('east', 0), 'h': hang('west', 0)}, 'moss')
    d = lambda f, l: P + f'hut_drum[facing={f},look={l}]'
    plan('drum_circle_camp', 'Drum Circle', [
        ['L...L', '..D..', 'F.C.H', '..D..', 'L...L'],
        ['L...L', '.....', '.....', '.....', 'L...L'],
        ['Lj.jL', 'k...l', '.....', 'k...l', 'Lj.jL'],
        ROOF],
        {'G': s('drums'), 'C': 'minecraft:campfire', 'D': d('north', 0), 'F': d('west', 1), 'H': d('east', 2), 'j': hang('north', 2), 'k': hang('west', 2), 'l': hang('east', 2)})
    w = lambda k: P + f'weapon_wall[kind={k},facing=north]'
    plan('armoury', 'Armoury', [
        ['L...L', '.....', 'LCASL'],
        ['L...L', '.....', 'LcazL'],
        ['4nGn1', 'w...e', '3sss2'], ['     ', ' TTT ', '     ']],
        {'G': s('armoury'), 'C': w('club'), 'A': w('axe'), 'S': w('spear'), 'c': w('club'), 'a': w('axe'), 'z': w('spear')}, 'bark')
    plan('smoke_rack_camp', 'Smoke Rack', [['.S.', '...'], ['.R.', '   ']], {'S': 'minecraft:smoker[facing=south]', 'R': P + 'hut_smoker[facing=north]'})


def main():
    def turned(model, y):
        return {'model': T + model, **({'y': y} if y else {})}

    def simple(name, m, particle):
        m.write(name, particle)
        states(f'{name}', {'': turned(name, 0)})
    make_camp.pictures()
    pictures()
    roof_paint()
    for name, fn in (('hut_roof_top', flat), ('hut_peak', peak)):
        for k in ROOFS:
            fn(k).write(f'{name}_{k}', COVER[k])
        states(f'{name}', {f'look={k}': turned(f'{name}_{k}', 0) for k in ROOFS})
    for name, c in (('hut_roof', 0), ('hut_roof_corner', 1)):
        for k in ROOFS:
            roof(c, k).write(f'{name}_{k}', COVER[k])
        states(f'{name}', {f'facing={d},look={k}': turned(f'{name}_{k}', y) for d, y in TURN.items() for k in ROOFS})
    simple('hut_post', post(), 'bark')
    simple('hut_floor', Model().box(0, 0, 0, 16, 16, 16, 'wood'), 'wood')
    rail()
    for name, m in (('hut_smoker', smoker()),):
        m.write(name, 'bark')
        states(f'{name}', {f'facing={d}': turned(name, y) for d, y in TURN.items()})
    for name, fn, n in (('hut_wall', wall, 4), ('hut_hanging', hanging, 4), ('hut_drum', drum, 3)):
        for i in range(n):
            fn(i).write(f'{name}_{i}', 'hide')
        states(f'{name}', {f'facing={d},look={i}': turned(f'{name}_{i}', y) for d, y in TURN.items() for i in range(n)})
    for k in SIGNS[:-1]:
        sign(k).write(f'hut_emblem_{k}', 'wood')
    states(f'hut_emblem', {f'facing={d},kind={k}': turned(f'hut_emblem_{k}', y) for d, y in TURN.items() for k in SIGNS[:-1]})
    for k in ('none', 'club', 'axe', 'spear'):
        weapons(k).write(f'weapon_wall_{k}', 'wood')
    states(f'weapon_wall', {f'facing={d},kind={k},made={str(v).lower()}': turned(f'weapon_wall_{k if v else "none"}', y) for d, y in TURN.items() for k in ('club', 'axe', 'spear') for v in (True, False)})
    for lit in (True, False):
        brazier(lit).write('hut_brazier' + ('' if lit else '_out'), 'stone_dark')
    states(f'hut_brazier', {'lit=true': turned('hut_brazier', 0), 'lit=false': turned('hut_brazier_out', 0)})
    blueprints()


if __name__ == '__main__':
    main()
