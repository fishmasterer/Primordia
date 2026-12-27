"""The eight sculpted huts of a tribe (docs/camp-look.md): their blocks' models and block states, and their blueprints.
Shares its materials with make_camp.py, which must have run first. Run from the project's root: python3 tools/art/make_huts.py

Every model faces north. Tint 0 is the tribe's own colour and tint 1 its second one."""
import json
import random

from make_camp import T, Model, grain, noise, paint, put_json, rgb, speck

TURN = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


# ---- roof -------------------------------------------------------------------------------------------------------------
ROOFS = ('thatch', 'moss', 'hide', 'bark')


def roof_paint():
    """Old straw, and the same grown over with moss."""
    straw = grain([rgb(c) for c in ('6f5a2c', '8d7439', 'a58a49', 'b99f5e')], 152)
    green, n = speck([rgb(c) for c in ('4a5a2a', '5f7234', '768a42', '8fa152')], 153, 4, .5), noise(154)
    paint('thatch', straw)
    paint('moss', lambda x, y: green(x, y) if n(x, y) > .33 else straw(x, y))


def fringe(m, r, y, z, x0, x1, side='north', stuff='thatch'):
    """Ragged ends along an eave."""
    x = x0
    while x < x1 - .5:
        w, l = 1.6 + r.random() * 1.8, 1.2 + r.random() * 2.4
        a, b = x, min(x1, x + w)
        if side == 'north':
            m.box(a, y - l, z - .3, b, y + 1, z + .9, stuff)
        else:
            m.box(16 - z - .9, y - l, a, 16 - z + .3, y + 1, b, stuff)
        x += w + .3


def valance(m, side='north'):
    """The painted cloth under the eave: the tribe's colour, with its second one in points."""
    for a, y0, tint in ((0, -3.2, 0), (4, -4.6, 1), (8, -3.2, 0), (12, -4.6, 1)):
        if side == 'north':
            m.box(a, y0, -1.2, a + 4, .8, -.7, 'hide_grey', tint=tint)
        else:
            m.box(16.7, y0, a, 17.2, .8, a + 4, 'hide_grey', tint=tint)


def roof(corner, stuff):
    m, r = Model(), random.Random(3 + corner)
    for i in range(4):
        y, z = i * 4, i * 4 - 2
        x1 = 18 - i * 4 if corner else 16
        m.box(0, y, z, x1, y + 4, 16, stuff)
        if stuff == 'hide':  # every other hide is painted
            for x in (1, 9):
                m.box(x, y + .6, z - .3, min(x1, x + 6), y + 3.4, z, 'hide_grey', tint=0 if i % 2 else 1)
                if corner:
                    m.box(x1, y + .6, x, x1 + .3, y + 3.4, min(16, x + 6), 'hide_grey', tint=0 if i % 2 else 1) if x >= z else None
        fringe(m, r, y + .2, z, 0, x1, stuff=stuff)
        if corner:
            fringe(m, r, y + .2, 16 - x1, z, 16, 'east', stuff)
        if i in (1, 3):  # a rope that ties the layer down
            m.box(0, y + 2, z - .4, x1 + (.4 if corner else 0), y + 2.8, z, 'rope')
            if corner:
                m.box(x1, y + 2, z, x1 + .4, y + 2.8, 16, 'rope')
    valance(m)
    if corner:
        valance(m, 'east')
    return m


def flat(stuff):
    """The top of a wide roof, tied down."""
    m = Model()
    m.box(0, 0, 0, 16, 3, 16, stuff)
    for z in (3, 11):
        m.box(0, 3, z, 16, 3.7, z + 1.4, 'wood')
    return m


def peak(stuff):
    """The knot of a pointed roof: the last thatch, the ends of its poles, and a painted band."""
    m = Model()
    for i in range(4):
        m.box(1 + i * 1.7, i * 3 - 1, 1 + i * 1.7, 15 - i * 1.7, i * 3 + 2.4, 15 - i * 1.7, stuff, ('y', 45 if i % 2 else 0))
    m.box(4.6, 8.6, 4.6, 11.4, 10.6, 11.4, 'rope').box(4.9, 10.6, 4.9, 11.1, 12.6, 11.1, 'hide_grey', tint=0)
    for ax, ang, x, z in (('z', 22.5, 7, 5.4), ('z', -22.5, 7, 9), ('x', 22.5, 5.4, 7), ('x', -22.5, 9, 7)):
        m.box(x, 9, z, x + 1.6, 25, z + 1.6, 'bark', (ax, ang, [8, 10, 8])).box(x + .3, 25, z + .3, x + 1.3, 28, z + 1.3, 'wood', (ax, ang, [8, 10, 8]))
    return m


def post():
    m = Model()
    for ang in (0, 45):
        m.box(4.6, 0, 4.6, 11.4, 16, 11.4, 'bark', ('y', ang, [8, 0, 8]), end='log_end')
    for ang in (0, 45):
        m.box(4.2, 1.2, 4.2, 11.8, 3, 11.8, 'rope', ('y', ang, [8, 0, 8])).box(4.3, 9, 4.3, 11.7, 11, 11.7, 'hide_grey', ('y', ang, [8, 0, 8]), tint=0)
        m.box(4.35, 11, 4.35, 11.65, 11.9, 11.65, 'hide_grey', ('y', ang, [8, 0, 8]), tint=1)
    return m


# ---- walls ------------------------------------------------------------------------------------------------------------
def wall(look):
    """0 a hide painted with the tribe's eye, 1 a plain hide over a painted band, 2 a low wall of woven sticks, 3 pale hide with a healer's hand."""
    m = Model()
    if look == 2:
        for x in (.6, 5.2, 9.8, 14):
            m.box(x, 0, 6.6, x + 1.6, 12.4, 8.2, 'bark')
        for i in range(4):
            m.box(-.4, 1 + i * 2.5, 6.1 if i % 2 else 7.5, 16.4, 3.2 + i * 2.5, 7.3 if i % 2 else 8.7, 'wicker')
        m.box(-.6, 11, 6, 16.6, 12.4, 8.8, 'wood')
        for x in (1, 5, 9, 13):
            m.box(x, 4.6, 5.7, x + 2, 9.4, 6.1, 'hide_grey', tint=0 if x in (1, 9) else 1)
        return m
    m.box(0, 0, 5, 1.8, 16, 7.4, 'bark').box(14.2, 0, 5, 16, 16, 7.4, 'bark')
    m.box(0, 13.8, 4.8, 16, 15.2, 7.2, 'wood').box(0, .4, 4.8, 16, 1.8, 7.2, 'wood')
    skin = 'hide_grey' if look == 3 else 'hide'
    m.box(2.2, 2.6, 5.7, 13.8, 13, 6.6, skin)
    for i in range(3):  # laced to its frame
        m.box(1.4, 4 + i * 3.6, 5.4, 2.8, 4.7 + i * 3.6, 6.9, 'rope').box(13.2, 4 + i * 3.6, 5.4, 14.6, 4.7 + i * 3.6, 6.9, 'rope')
        m.box(4 + i * 3.4, 12.4, 5.4, 4.7 + i * 3.4, 14, 6.9, 'rope')
    if look == 0:
        m.box(3, 3.4, 5.4, 13, 12.2, 5.7, 'hide_grey', tint=0)
        for a in ((5, 9.4, 11, 10.6), (5, 5, 11, 6.2), (4, 6.2, 5.2, 9.4), (10.8, 6.2, 12, 9.4), (7, 6.9, 9, 8.8)):
            m.box(a[0], a[1], 5.1, a[2], a[3], 5.4, 'hide_grey', tint=1)
    elif look == 1:
        m.box(2.4, 2.8, 5.4, 13.6, 6, 5.7, 'hide_grey', tint=0)
        for x in (3, 6.8, 10.6):
            m.box(x, 6, 5.4, x + 2.4, 7.2, 5.7, 'hide_grey', tint=0).box(x + .6, 3.8, 5.1, x + 1.8, 5, 5.4, 'hide_grey', tint=1)
    else:
        m.box(5.4, 4, 5.4, 10.6, 8, 5.7, 'meat').box(3.8, 6, 5.4, 5.4, 8.8, 5.7, 'meat')
        for i, h in enumerate((11, 11.8, 11.4, 10.4)):
            m.box(5.4 + i * 1.35, 8, 5.4, 6.4 + i * 1.35, h, 5.7, 'meat')
    return m


# ---- what each hut is -------------------------------------------------------------------------------------------------
SIGNS = ['den', 'larder', 'watch', 'mender', 'drums', 'armoury', 'smoke']


def tusks(m, y=0):
    """Two tusks that curve up from a bar, one each side."""
    for s in (0, 1):
        x = lambda a: 16 - a if s else a
        ang = 1 if s else -1
        m.box(x(-3), y + 2, 1, x(0), y + 9, 4, 'bone', ('z', ang * -22.5, [x(-1.5), y + 2, 2.5]))
        m.box(x(-5.8), y + 8.4, 1.4, x(-3.6), y + 15, 3.6, 'bone').box(x(-5.3), y + 14.6, 1.8, x(-3.9), y + 19, 3.2, 'bone', ('z', ang * 22.5, [x(-4.6), y + 14.6, 2.5]))


def sign(kind):
    """The carved sign over a hut's way in, a block and a half wide: what the hut is, at a glance."""
    m = Model()
    m.box(-6, 1, 1.6, 22, 3.6, 4.2, 'bark', end='log_end')
    for x in (-4, 18.6):
        m.box(x, .6, 1.2, x + 1.6, 4, 4.6, 'rope').box(x, -13, 2, x + 1.6, 1, 3.8, 'bark')  # its legs go down into the thatch
    if kind == 'den':  # a sleeping face between tusks
        tusks(m)
        m.box(1, 3, -.4, 15, 14, 2.4, 'wood').box(2, 14, 0, 14, 16, 2.2, 'wood')
        m.box(2.4, 8, -1, 6.6, 9.2, -.4, 'bark').box(9.4, 8, -1, 13.6, 9.2, -.4, 'bark')
        for x in (2.4, 4.4, 9.4, 11.6):
            m.box(x, 6.8, -1, x + 1, 8, -.4, 'bark')
        m.box(6, 4, -2.4, 10, 7, -.4, 'hide_grey', tint=0).box(1.6, 11, -.8, 14.4, 12.6, -.4, 'hide_grey', tint=0)
        for x in (3, 7.3, 11.6):
            m.box(x, 12.6, -.8, x + 1.4, 14, -.4, 'hide_grey', tint=1)
    elif kind == 'larder':  # a great fish over a heap of fruit
        m.box(0, 6.4, .6, 14, 13, 3.4, 'fish').box(-3, 7.6, 1, 0, 11.8, 3, 'fish').box(-4.4, 8.6, 1.3, -3, 10.8, 2.7, 'bone')
        m.box(14, 8.4, 1.2, 17, 11, 2.8, 'fish').box(16.4, 5.4, 1.4, 19.4, 9.6, 2.6, 'fish', ('z', -22.5)).box(16.4, 10, 1.4, 19.4, 14, 2.6, 'fish', ('z', 22.5))
        m.box(5, 13, 1.4, 11, 15.6, 2.6, 'hide_grey', tint=0).box(-1.6, 10, .4, -.2, 11.4, 3.6, 'bark').box(3, 9, 0, 6, 11, .6, 'hide_grey', tint=1)
        for i, x in enumerate((1, 4.6, 8, 11.4)):
            m.box(x, 3.6, .8, x + 3, 6.2, 3.8, 'food', ('y', 22.5 if i % 2 else -22.5))
    elif kind == 'watch':  # an eye that never shuts
        m.box(-2, 5, .8, 18, 13, 2.6, 'wood').box(1, 13, 1, 15, 15.4, 2.4, 'wood').box(1, 3.4, 1, 15, 5, 2.4, 'wood')
        m.box(1, 6.4, .2, 15, 12, .8, 'bone').box(5, 5.6, -.4, 11, 12.8, .2, 'hide_grey', tint=0).box(6.8, 7, -.8, 9.2, 11.4, -.4, 'embers', glow=True)
        for x, a in ((-1, 22.5), (4, 0), (10.6, 0), (15.6, -22.5)):
            m.box(x, 14, 1.2, x + 1.4, 21, 2.2, 'hide_grey', ('z', a), tint=1)
    elif kind == 'mender':  # a bowl of leaves
        m.box(1, 3.6, -.6, 15, 6, 4, 'wood').box(-.6, 6, -2, 16.6, 9, 5, 'wood').box(-.2, 7, -2.3, 16.2, 8, -2, 'hide_grey', tint=0)
        for i, (x, a) in enumerate(((0, 22.5), (4, 0), (8, 0), (11.6, -22.5))):
            m.box(x, 8.6, 0, x + 4, 15 + i % 2 * 2.4, 3.2, 'leaves', ('z', a))
        m.box(7, 15, .8, 9, 19, 2.2, 'leaves').box(6.6, 18.6, .4, 9.4, 21, 2.6, 'meat')
    elif kind == 'drums':
        m.box(1, 3.6, -1, 15, 15, 3.4, 'wood').box(0, 5, -1.8, 16, 14, -1, 'hide').box(3, 7, -2.1, 13, 12, -1.8, 'hide_grey', tint=0).box(6, 8.4, -2.4, 10, 10.6, -2.1, 'hide_grey', tint=1)
        for x, a in ((-2, -45), (16, 45)):
            m.box(x, 4, .4, x + 1.6, 19, 2, 'wood', ('z', a, [8, 9.6, 1])).box(x - .7, 18, -.3, x + 2.3, 21, 2.7, 'hide', ('z', a, [8, 9.6, 1]))
    elif kind == 'armoury':  # an axe and a club, crossed over a shield
        m.box(2, 4, .8, 14, 16, 2.4, 'hide_grey', tint=0).box(5, 7, .3, 11, 13, .8, 'hide_grey', tint=1).box(7, 9, -.4, 9, 11, .3, 'bone')
        for a, head in ((45, 'axe'), (-45, 'club')):
            o = [8, 10, 0]
            m.box(7.2, -1, -1.2, 8.8, 21, .2, 'wood', ('z', a, o))
            if head == 'axe':
                m.box(7.8, 14.6, -1.8, 13, 20.6, .6, 'stone', ('z', a, o)).box(13, 13.6, -1.2, 14.4, 21.6, 0, 'bone', ('z', a, o))
            else:
                m.box(5.8, 14, -2.2, 10.2, 22, 1, 'bark', ('z', a, o)).box(4.6, 15.6, -1.2, 11.4, 16.8, 0, 'bone', ('z', a, o)).box(4.6, 19, -1.2, 11.4, 20.2, 0, 'bone', ('z', a, o))
    return m


def hanging(look):
    """Hung from a roof's edge: 0 herbs, 1 fish, 2 bones and feathers, 3 skins and gourds."""
    m, r = Model(), random.Random(20 + look)
    m.box(-.5, 14.4, 7.2, 16.5, 15.8, 8.8, 'wood')
    for i, x in enumerate((1, 4.8, 8.6, 12.4)):
        l = 3 + r.random() * 3
        m.box(x + 1, 14.4 - l, 7.8, x + 1.4, 14.4, 8.2, 'rope')
        y = 14.4 - l
        if look == 0:
            m.box(x, y - 5, 6.8, x + 2.6, y - .6, 9.2, 'leaves').box(x + .6, y - 1, 7.3, x + 1.9, y + .4, 8.7, 'rope').box(x + .4, y - 6.4, 7.3, x + 2.2, y - 5, 8.7, 'meat' if i % 2 else 'leaves')
        elif look == 1:
            m.box(x + .3, y - 1.2, 7.6, x + 2.2, y, 8.4, 'fish').box(x, y - 6, 7.3, x + 2.5, y - 1.2, 8.7, 'fish')
        elif look == 2:
            m.box(x + .6, y - 4, 7.4, x + 1.9, y, 8.6, 'bone').box(x + .7, y - 8, 7.8, x + 1.8, y - 4, 8.2, 'hide_grey', tint=i % 2)
        else:
            m.box(x - .2, y - 3.6, 6.6, x + 2.8, y, 9.4, 'hide' if i % 2 else 'food').box(x + .5, y, 7.4, x + 1.9, y + .8, 8.6, 'rope')
    return m


def drum(look):
    """0 the great hide drum, 1 the reed flutes on their stand, 2 the tusk horn on its rest."""
    m = Model()
    if look == 0:
        for a in (0, 45):
            m.box(-1, 2, -1, 17, 15, 17, 'wood', ('y', a, [8, 0, 8]), only=('north', 'south', 'east', 'west', 'down')) if a == 0 else m.box(.4, 2.2, .4, 15.6, 14.8, 15.6, 'wood', ('y', a, [8, 0, 8]))
            m.box(-1.4 + a / 30, 13.4, -1.4 + a / 30, 17.4 - a / 30, 15.8 + a / 200, 17.4 - a / 30, 'hide', ('y', a, [8, 0, 8]))
        m.box(-1.6, 6, -1.6, 17.6, 9.6, 17.6, 'hide_grey', tint=0)
        for x in (1, 6, 11):
            for z0, z1 in ((-2, -1.6), (17.6, 18)):
                m.box(x + .6, 6.8, z0, x + 3, 9, z1, 'hide_grey', tint=1).box(z0, 6.8, x + .6, z1, 9, x + 3, 'hide_grey', tint=1)
        for x, z in ((0, 0), (13, 0), (0, 13), (13, 13)):
            m.box(x, 0, z, x + 3, 2.4, z + 3, 'bark')
        m.box(2, 16, 5, 13, 17, 6, 'wood', ('y', 22.5)).box(1, 15.7, 4.6, 3.4, 17.4, 6.6, 'hide', ('y', 22.5, [7.5, 16, 5.5]))
    elif look == 1:
        m.box(1, 0, 6.6, 3, 15, 9.4, 'bark').box(13, 0, 6.6, 15, 15, 9.4, 'bark').box(-.6, 12, 7, 16.6, 13.6, 9, 'wood').box(-.6, 5, 7, 16.6, 6.4, 9, 'wood')
        for i, h in enumerate((17, 15.4, 14, 12.8, 11.8)):
            m.box(3.8 + i * 1.8, 16 - h * .8, 5.4, 5.2 + i * 1.8, 18 + h * .25, 6.8, 'straw')
        m.box(3.4, 10, 5, 13.2, 11.6, 7.2, 'hide_grey', tint=0).box(3.4, 14.4, 5, 13.2, 15.4, 7.2, 'rope')
    else:
        m.box(2, 0, 6.4, 4.6, 9, 9.6, 'bark').box(11.4, 0, 6.4, 14, 13, 9.6, 'bark')
        m.box(-3, 8, 6.4, 3, 10.4, 9.6, 'bone', ('z', -22.5)).box(2, 8.6, 6, 10, 12, 10, 'bone').box(9, 9.6, 5, 16, 15.4, 11, 'bone', ('z', 22.5)).box(14.6, 12.4, 3.6, 20, 21, 12.4, 'bone', ('z', 22.5))
        m.box(5, 8.2, 5.6, 7, 12.4, 10.4, 'hide_grey', tint=0).box(14.8, 15, 3, 17, 16.4, 13, 'hide_grey', ('z', 22.5), tint=1)
    return m


def weapons(kind):
    """One bay of the Armoury's wall. With nothing made yet only its pegs show."""
    m = Model()
    m.box(0, 0, 11, 16, 16, 12.6, 'wood').box(0, 2, 10.2, 16, 3.4, 11, 'bark').box(0, 12, 10.2, 16, 13.4, 11, 'bark')
    for x in (3, 12):
        m.box(x, 12.2, 8.4, x + 1, 13.2, 10.2, 'bone')
    if kind == 'club':
        for x, y in ((2, 1), (9, 2.4)):
            m.box(x + 1.6, y, 8, x + 3, y + 8, 9.4, 'wood').box(x + .4, y + 7, 6.8, x + 4.2, y + 14, 10.2, 'bark').box(x - .6, y + 8.6, 7.8, x + 5.2, y + 9.8, 9.2, 'bone').box(x - .6, y + 11.4, 7.8, x + 5.2, y + 12.6, 9.2, 'bone')
            m.box(x + 1.3, y + 3, 7.7, x + 3.3, y + 4.6, 9.7, 'hide_grey', tint=0)
    if kind == 'axe':
        for x, y in ((2, 0), (9, 1.6)):
            m.box(x + 1.6, y, 8, x + 3, y + 14, 9.4, 'wood').box(x + 1, y + 9, 7.4, x + 5, y + 13.4, 10, 'stone').box(x + 5, y + 8, 8, x + 6.2, y + 14.4, 9.4, 'bone')
            m.box(x + 1.2, y + 8, 7.3, x + 3.4, y + 9.4, 10.1, 'rope').box(x + 1.3, y + 3, 7.7, x + 3.3, y + 4.6, 9.7, 'hide_grey', tint=0)
    if kind == 'spear':
        for x in (2, 7.2, 12.4):
            m.box(x, -8, 8.2, x + 1.2, 18, 9.4, 'wood').box(x - .7, 18, 8, x + 1.9, 22, 9.6, 'stone').box(x - .1, 22, 8.3, x + 1.3, 25, 9.3, 'stone').box(x - .4, 16.4, 7.8, x + 1.6, 18, 9.8, 'rope')
            m.box(x - .3, 12.6, 7.4, x + 1.5, 16, 7.9, 'hide_grey', tint=0 if x != 7.2 else 1)
    return m


def brazier(lit):
    """The Watch Post's beacon: a clay bowl of embers held up by three tusks."""
    m = Model()
    m.box(4, 5, 4, 12, 7, 12, 'stone_dark').box(2.4, 7, 2.4, 13.6, 10, 13.6, 'stone_dark').box(2, 9, 2, 14, 10.4, 14, 'rope', only=('north', 'south', 'east', 'west', 'down'))
    m.box(3, 10, 3, 13, 10.6, 13, 'embers' if lit else 'ash', glow=lit, only=('up',))
    for ax, a, x, z in (('z', 22.5, 2, 7), ('z', -22.5, 12, 7), ('x', -22.5, 7, 2), ('x', 22.5, 7, 12)):
        m.box(x, -5, z, x + 2, 13, z + 2, 'bone', (ax, a, [x + 1, 0, z + 1]))
    if lit:
        m.flame(8, 9.6, 8, 15, 17)
    return m


def smoker():
    """The Smoke Rack: three poles over a smoulder, hung with fish and hides, its smoke going up between them."""
    m = Model()
    for s in (0, 1):
        x = lambda a: 16 - a if s else a
        m.box(x(-12), -16, 6.8, x(-9.6), 32, 9.2, 'bark', ('z', (22.5 if s else -22.5), [x(-10.8), 8, 8]))
    for y, z in ((12, 6), (12, 10), (21, 7.4)):
        m.box(-10 + (y - 12) * .4, y, z, 26 - (y - 12) * .4, y + 1.4, z + 1.4, 'wood')
    r = random.Random(5)
    for z in (6.2, 10.2):
        for i in range(6):
            x = -7 + i * 5.2
            if (i + (z > 7)) % 2:
                m.box(x + .3, 10.4, z, x + 2.6, 12, z + 1, 'fish').box(x, 4.6, z - .2, x + 2.9, 10.4, z + 1.2, 'fish')
            else:
                m.box(x, 5.4 + r.random() * 2, z - .1, x + 2.8, 12.4, z + 1.1, 'meat')
    for i, x in enumerate((-3, 3.4, 9.8)):
        m.box(x, 13.6 + i % 2, 7.6, x + 5.6, 21.6, 8.6, 'hide' if i % 2 else 'fur')
    m.box(-1, 24, 7.2, 17, 27, 8.8, 'hide_grey', tint=0).box(5, 24.6, 6.9, 11, 26.4, 9.1, 'hide_grey', tint=1)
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


ROOF = ['4nnn1', 'w...e', 'w...e', 'w...e', '3sss2']


def top():
    """The point of a roof, with the hut's sign standing before it."""
    return ['  G  ', ' 4n1 ', ' w^e ', ' 3s2 ', '     ']


def blueprints():
    s = lambda k: P + f'hut_emblem[facing=north,kind={k}]'
    hang = lambda f, l: P + f'hut_hanging[facing={f},look={l}]'
    a, b = walls(0, 'QRSU'), walls(1, 'qrtu')
    plan('den_camp', 'Den', [
        ['LQ.QL', 'UM.XR', 'UMMMR', 'U..BR', 'LSSSL'],
        ['Lq.qL', 'u...r', 'u...r', 'u...r', 'LtttL'],
        ROOF, ['  G  ', ' 4n1 ', ' w.e ', ' 3s2 ', '     '], ['     ', '     ', '  ^  ', '     ', '     ']], {**a, **b, 'G': s('den')}, 'hide')
    low = walls(2, 'QRSU')
    plan('larder_camp', 'Larder', [
        ['LK.KL', 'KB..R', 'U...R', 'KBKBR', 'LSSSL'],
        ['Lf.fL', 'h...g', 'h...g', 'h...g', 'LtttL'],
        ROOF, top()],
        {'G': s('larder'), **low, **b, 'K': P + 'food_basket[facing=north]', 'f': hang('north', 1), 'g': hang('east', 3), 'h': hang('west', 1)})
    leg = ['     ', ' LAL ', ' .P. ', ' L.L ', '     ']
    plan('watch_post_camp', 'Watch Post', [leg, leg, leg, leg,
        ['PPPPP', 'PLAPP', 'PPPPP', 'PPPLP', 'PPPPP'],
        ['QQQQQ', 'U...R', 'U...R', 'U...R', 'SSSSS'],
        ['VLGLN', '.....', '.....', '.L.L.', 'N...V'],
        ['     '] + ['.4n1.', '.w^e.', '.3s2.'] + ['     ']],
        {**low, 'G': s('watch'), 'A': 'minecraft:ladder[facing=north]', 'P': 'minecraft:oak_planks', 'V': P + 'hut_brazier[lit=true]'})
    pale = walls(3, 'QRSU')
    plan('mender_camp', "Mender's Hut", [
        ['LQ.QL', 'U...R', 'UM.MR', 'UM.MR', 'LSSSL'],
        ['Lf.fL', 'h...g', 'h...g', 'h...g', 'LtttL'],
        ROOF, top()],
        {'G': s('mender'), **pale, **b, 'f': hang('north', 0), 'g': hang('east', 0), 'h': hang('west', 0)}, 'moss')
    d = lambda f, l: P + f'hut_drum[facing={f},look={l}]'
    plan('drum_circle_camp', 'Drum Circle', [
        ['L...L', '..D..', 'F.C.H', '..D..', 'L...L'],
        ['L...L', '.....', '.....', '.....', 'L...L'],
        ['Lj.jL', 'k...l', '.....', 'k...l', 'Lj.jL'],
        ROOF, ['  G  '] + ['     '] * 4],
        {'G': s('drums'), 'C': 'minecraft:campfire', 'D': d('north', 0), 'F': d('west', 1), 'H': d('east', 2), 'j': hang('north', 2), 'k': hang('west', 2), 'l': hang('east', 2)})
    w = lambda k: P + f'weapon_wall[kind={k},facing=north]'
    plan('armoury', 'Armoury', [
        ['L...L', '.....', 'LCASL'],
        ['L...L', '.....', 'LcasL'],
        ['4nnn1', 'w...e', '3sss2'], ['  G  ', ' T^T ', '     ']],
        {'G': s('armoury'), 'C': w('club'), 'A': w('axe'), 'S': w('spear'), 'c': w('club'), 'a': w('axe'), 's': KEY['s']}, 'bark')
    plan('smoke_rack_camp', 'Smoke Rack', [['.S.', '...'], ['.R.', '   ']], {'S': 'minecraft:smoker[facing=south]', 'R': P + 'hut_smoker[facing=north]'})


def main():
    def turned(model, y):
        return {'model': T + model, **({'y': y} if y else {})}

    def simple(name, m, particle):
        m.write(name, particle)
        put_json(f'blockstates/{name}.json', {'variants': {'': turned(name, 0)}})
    roof_paint()
    for name, fn in (('hut_roof_top', flat), ('hut_peak', peak)):
        for k in ROOFS:
            fn(k).write(f'{name}_{k}', k)
        put_json(f'blockstates/{name}.json', {'variants': {f'look={k}': turned(f'{name}_{k}', 0) for k in ROOFS}})
    for name, c in (('hut_roof', 0), ('hut_roof_corner', 1)):
        for k in ROOFS:
            roof(c, k).write(f'{name}_{k}', k)
        put_json(f'blockstates/{name}.json', {'variants': {f'facing={d},look={k}': turned(f'{name}_{k}', y) for d, y in TURN.items() for k in ROOFS}})
    simple('hut_post', post(), 'bark')
    for name, m in (('hut_smoker', smoker()),):
        m.write(name, 'bark')
        put_json(f'blockstates/{name}.json', {'variants': {f'facing={d}': turned(name, y) for d, y in TURN.items()}})
    for name, fn, n in (('hut_wall', wall, 4), ('hut_hanging', hanging, 4), ('hut_drum', drum, 3)):
        for i in range(n):
            fn(i).write(f'{name}_{i}', 'hide')
        put_json(f'blockstates/{name}.json', {'variants': {f'facing={d},look={i}': turned(f'{name}_{i}', y) for d, y in TURN.items() for i in range(n)}})
    for k in SIGNS[:-1]:
        sign(k).write(f'hut_emblem_{k}', 'wood')
    put_json('blockstates/hut_emblem.json', {'variants': {f'facing={d},kind={k}': turned(f'hut_emblem_{k}', y) for d, y in TURN.items() for k in SIGNS[:-1]}})
    for k in ('none', 'club', 'axe', 'spear'):
        weapons(k).write(f'weapon_wall_{k}', 'wood')
    put_json('blockstates/weapon_wall.json', {'variants': {f'facing={d},kind={k},made={str(v).lower()}': turned(f'weapon_wall_{k if v else "none"}', y) for d, y in TURN.items() for k in ('club', 'axe', 'spear') for v in (True, False)}})
    for lit in (True, False):
        brazier(lit).write('hut_brazier' + ('' if lit else '_out'), 'stone_dark')
    put_json('blockstates/hut_brazier.json', {'variants': {'lit=true': turned('hut_brazier', 0), 'lit=false': turned('hut_brazier_out', 0)}})
    blueprints()


if __name__ == '__main__':
    main()
