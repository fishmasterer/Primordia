#!/usr/bin/env python3
"""Writes the vehicle editor's parts: data/primordia/vehicle_parts/<id>.json for each part below, and the list of them.

A part's file is a ship module's file (its look, weight, cost, joins and size) with one more object, "vehicle", that
says what it does (core.civ.vehicle.VehiclePartSpec). A cell is a block; boxes are in sixteenths of it, +x right, +y up,
+z ahead. A part for a vehicle's side is drawn as it stands on the right, joined on its left; the editor flips it.

Run: python3 tools/vehicle-parts/make.py
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources')
OUT, LIST = os.path.join(ROOT, 'data/primordia/vehicle_parts'), os.path.join(ROOT, 'primordia/vehicle_parts.txt')
PLANKS, WOOL, LOGS, BANNERS = '#minecraft:planks', '#minecraft:wool', '#minecraft:logs', '#minecraft:banners'
ALL = ['front', 'back', 'left', 'right', 'up', 'down']
IRON = {'hull': 'D8DCE0', 'trim': 'D6D6D6', 'engine': '5A606A', 'glow': 'FFB040'}
STEEL = {'hull': 'D2D8DE', 'trim': 'D6D6D6', 'engine': 'B4BCC4', 'glow': 'FFB040'}
DIAMOND = {'hull': 'D2D8DE', 'trim': 'D6D6D6', 'engine': '5CD6CC', 'glow': '9AFFF4'}
COPPER = {'hull': 'E8E8E2', 'trim': 'D6D6D6', 'engine': 'BC6E48', 'glow': 'FFB040'}
GOLD = {'hull': 'E8E8E2', 'trim': 'D6D6D6', 'engine': 'E6B83C', 'glow': 'FFD65A'}
DARK = {'hull': 'E8E8E2', 'trim': 'D6D6D6', 'engine': '4A3524', 'glow': 'FFB040'}
parts = []


def b(x0, y0, z0, x1, y1, z1, m, *how):
    return [*(round(v, 2) for v in (x0, y0, z0, x1, y1, z1)), m, *how]


def spin(on, axis, at, to, start=0):
    return {'do': 'spin', 'on': on, 'axis': axis, 'at': at, 'from': start, 'to': to}


def swing(on, axis, at, to, start=0):
    return {'do': 'swing', 'on': on, 'axis': axis, 'at': at, 'from': start, 'to': to}


def set_at(axis, at, degrees):
    """Stands a box at an angle: a swing that is the same at both ends."""
    return swing('speed', axis, at, degrees, degrees)


def slide(on, axis, to):
    return {'do': 'slide', 'on': on, 'axis': axis, 'to': to}


def part(id, name, group, mass, says, boxes, cost, join=ALL, size=None, limit=0, open=None, skin=None, joints=None, **does):
    o = {'kind': 'structure', 'name': name, 'description': says, 'mass': mass, 'cost': {k if ':' in k else 'minecraft:' + k: v for k, v in cost.items()},
         'join': join}
    if limit:
        o['limit'] = limit
    if open:
        o['open'] = open
    if size:
        o['size'] = size
    if skin:
        o['skin'] = skin
    o['vehicle'] = {'group': group, **does}
    o['boxes'] = boxes
    if joints:
        o['joints'] = joints
    parts.append(('v_' + id, o))


def wall(side, hide):
    return {'side': [side], 'with': 'joined', 'hide': hide, 'boxes': []}


def wheel(r, tyre, spoke):
    """A wheel on an axle that reaches in to the body: eight sides from two squares, and eight spokes."""
    c, out = [6, 8, 8], []
    turn = spin('speed', 'x', c, 34)
    half = r * 0.42
    for a in (0, 45):
        way = [set_at('x', c, a), turn] if a else [turn]
        for y0, y1, z0, z1 in ((8 + r - 2, 8 + r, 8 - half, 8 + half), (8 - r, 8 - r + 2, 8 - half, 8 + half),
                               (8 - half, 8 + half, 8 + r - 2, 8 + r), (8 - half, 8 + half, 8 - r, 8 - r + 2)):
            out.append(b(4.2, y0, z0, 7.8, y1, z1, tyre, *way))
        out.append(b(5.3, 8 - r + 2, 7.2, 6.7, 8 + r - 2, 8.8, spoke, *way))
        out.append(b(5.3, 7.2, 8 - r + 2, 6.7, 8.8, 8 + r - 2, spoke, *way))
    out.append(b(3.4, 6.2, 6.2, 8.8, 9.8, 9.8, 'engine', turn))
    out.append(b(-4, 7, 7, 4, 9, 9, 'engine'))
    return out


# ---- body -------------------------------------------------------------------------------------------------------
part('beam', 'Frame beam', 'body', 2, 'A light timber frame. Everything else joins on to it.', [
    b(1, 6, 0, 4, 11, 16, 'wood'), b(12, 6, 0, 15, 11, 16, 'wood'), b(4, 7, 2, 12, 10, 5, 'wood'), b(4, 7, 11, 12, 10, 14, 'wood'),
    b(0.5, 11, 0, 15.5, 14, 16, 'hull'), b(1, 14, 0, 15, 16, 16, 'wood')], {PLANKS: 3}, hull=3)
part('deck', 'Deck', 'body', 2, 'A boarded floor. People can walk about on it while you drive.', [
    b(2, 10, 0, 5, 13, 16, 'wood'), b(11, 10, 0, 14, 13, 16, 'wood'), b(0, 13, 0, 16, 16, 16, 'wood')], {PLANKS: 3}, hull=3, deck=True)
part('iron_frame', 'Iron frame', 'body', 3, 'Stronger than a beam, and heavier.', [
    b(0.5, 6, 0, 3.5, 14, 16, 'engine'), b(12.5, 6, 0, 15.5, 14, 16, 'engine'), b(3.5, 8, 1, 12.5, 12, 4, 'engine'), b(3.5, 8, 12, 12.5, 12, 15, 'engine'),
    b(0, 14, 0, 16, 16, 16, 'hull')], {'iron_ingot': 2}, hull=8, skin=IRON)
part('bed', 'Cart bed', 'body', 6, 'A bed with low sides: 8 cargo. One crate can stand on it.', [
    b(0, 7, 0, 16, 10, 16, 'wood'), b(2, 5, 1, 14, 7, 4, 'wood'), b(2, 5, 12, 14, 7, 15, 'wood'),
    b(0, 10, 0, 1.5, 18, 16, 'hull'), b(14.5, 10, 0, 16, 18, 16, 'hull'), b(1.5, 10, 0, 14.5, 18, 1.5, 'hull'), b(1.5, 10, 14.5, 14.5, 18, 16, 'hull'),
    b(-0.5, 16.5, -0.2, 2, 18.6, 16.2, 'trim'), b(14, 16.5, -0.2, 16.5, 18.6, 16.2, 'trim')], {PLANKS: 5, 'stick': 2}, kin='bed', limit=6, hull=6, cargo=8, bed=True,
    joints=[wall('back', [5]), wall('front', [6])])
part('hull', 'Hull section', 'body', 1, 'Planked hull that floats 20 weight.', [
    b(2, 0, 0, 14, 2, 16, 'hull'), b(1, 2, 0, 15, 4, 16, 'hull'), b(0, 4, 0, 2, 16, 16, 'hull'), b(14, 4, 0, 16, 16, 16, 'hull'),
    b(2, 4, 0.2, 14, 5, 15.8, 'wood'), b(2, 4, 0, 14, 16, 1.5, 'hull'), b(2, 4, 14.5, 14, 16, 16, 'hull'),
    b(-0.6, 14.5, -0.1, 2.4, 16.6, 16.1, 'trim'), b(13.6, 14.5, -0.1, 16.6, 16.6, 16.1, 'trim')], {PLANKS: 4}, hull=5, float=20,
    joints=[wall('left', [2, 7]), wall('right', [3, 8]), wall('back', [5]), wall('front', [6])])
part('bow', 'Bow', 'body', 1, 'A pointed hull section that floats 20 weight. Keep the water ahead of it clear.', [
    b(2, 1, 0, 14, 3, 5, 'hull'), b(3.5, 2, 5, 12.5, 4, 9, 'hull'), b(5.5, 3.5, 9, 10.5, 6, 13, 'hull'),
    b(0, 3, 0, 16, 16, 4, 'hull'), b(1.5, 3, 4, 14.5, 16, 7.5, 'hull'), b(3.5, 4, 7.5, 12.5, 16.5, 11, 'hull'), b(5.5, 6, 11, 10.5, 17, 14, 'hull'),
    b(-0.6, 14.5, -0.1, 16.6, 16.7, 4.1, 'trim'), b(0.9, 14.5, 4, 15.1, 16.9, 7.6, 'trim'), b(7, 4, 13, 9, 20, 16.5, 'wood')], {PLANKS: 4},
    join=['back', 'left', 'right', 'up'], open='front', limit=2, hull=5, float=20, ways='along')
part('keel', 'Keel', 'body', 7, 'A deep, coppered hull section. Floats 60 weight.', [
    b(1, 0, 0, 15, 4, 16, 'engine'), b(6.5, -2, 0, 9.5, 0, 16, 'wood'), b(0, 4, 0, 2, 16, 16, 'hull'), b(14, 4, 0, 16, 16, 16, 'hull'),
    b(2, 4, 0.2, 14, 6, 15.8, 'wood'), b(2, 6, 0, 14, 16, 1.5, 'hull'), b(2, 6, 14.5, 14, 16, 16, 'hull'),
    b(-0.6, 14.5, -0.1, 2.4, 16.6, 16.1, 'trim'), b(13.6, 14.5, -0.1, 16.6, 16.6, 16.1, 'trim')], {'copper_ingot': 4, PLANKS: 2}, limit=4, hull=1, float=60, skin=COPPER,
    joints=[wall('left', [2, 7]), wall('right', [3, 8]), wall('back', [5]), wall('front', [6])])
part('bench', 'Bench', 'seats', 4, 'Seats 2. Whoever sits first on the first bench drives.', [
    b(1, 0, 4, 3, 5, 12, 'wood'), b(13, 0, 4, 15, 5, 12, 'wood'), b(0.5, 5, 3, 15.5, 7, 13, 'wood'), b(1, 7, 3.5, 15, 8, 12.5, 'cloth'),
    b(0.5, 7, 2, 15.5, 15, 3.6, 'hull'), b(0.2, 14, 1.6, 15.8, 16, 4, 'trim')], {PLANKS: 5, 'stick': 2}, kin='seat', limit=6, hull=4, seats=2)

# ---- land -------------------------------------------------------------------------------------------------------
part('wheel', 'Wheel', 'wheels', 2, 'Carries 20 weight. Up to 8 speed on roads and 5.2 on rough ground.',
     wheel(9, 'wood', 'wood'), {PLANKS: 2, 'stick': 2}, join=['left'], hull=2, carry=20, top=6, rough=0.5, ways='ahead', soft=True, skin=DARK, on=['land', 'air'], **{'is': 'wheels'})
part('iron_wheel', 'Iron-shod wheel', 'wheels', 3, 'Carries 30 weight. Up to 9 speed on roads and 6.3 on rough ground.',
     wheel(9.6, 'engine', 'wood'), {'iron_ingot': 3, PLANKS: 2}, join=['left'], hull=3, carry=30, top=7, rough=0.6, ways='ahead', soft=True, skin=IRON, on=['land', 'air'], **{'is': 'wheels'})
part('leg', 'Leg', 'wheels', 2, 'Carries 20 weight. Climbs banks 2 blocks high and ignores the ground, at nine-tenths speed.', [
    b(-4, 7, 6.5, 3, 10, 9.5, 'engine'), b(2.5, 6, 5.5, 6.5, 12, 10.5, 'engine', swing('drift', 'x', [4, 9, 8], 22)),
    b(3.2, 0, 6.5, 5.8, 7, 9.5, 'engine', swing('drift', 'x', [4, 9, 8], 22)), b(3, -4, 7, 6, 1, 9, 'hull', swing('drift', 'x', [4, 9, 8], 22)),
    b(2, -5.5, 5.5, 7, -4, 11.5, 'engine', swing('drift', 'x', [4, 9, 8], 22))], {'iron_ingot': 3}, join=['left'], hull=2, carry=20, climb=2, top=6, rough=1, step=True,
    ways='ahead', soft=True, skin=IRON, on=['land', 'air'], **{'is': 'legs'})

# ---- sea --------------------------------------------------------------------------------------------------------
oar = []
for z in (4, 12):
    move = [set_at('z', [0, 15, z], -24), swing('drift', 'y', [0, 15, z], 26)]
    oar += [b(-5, 14.3, z - 0.7, 17, 15.7, z + 0.7, 'wood', *move), b(17, 13.2, z - 1.7, 24, 16.8, z - 0.9, 'hull', *move), b(-1, 13, z - 1.2, 1, 16.6, z + 1.2, 'engine')]
part('oars', 'Oars', 'boat', 2, 'Up to 8 speed on any water. Rowing takes one seat.', oar, {'copper_ingot': 3, 'stick': 2}, join=['left'], kin='oars', limit=2, top=8, row=True,
     ways='ahead', soft=True, skin=COPPER, on=['sea'], **{'is': 'oars'})
part('sail', 'Sail', 'boat', 4, 'Up to 8 speed, and 2 more on open sea. Carries your crest.', [
    b(7, 0, 7, 9, 32, 9, 'wood'), b(-6, 27, 7.4, 22, 28.6, 9.2, 'wood'), b(-4, 8, 7.4, 20, 9.2, 9.2, 'wood'),
    b(-5, 9.2, 9.2, 21, 27, 9.9, 'cloth'), b(4, 14, 9.9, 12, 22, 10.3, 'hull'), b(9, 30, 7.7, 17, 33, 8.3, 'hull', swing('turn', 'y', [8, 31, 8], 20))],
    {WOOL: 6, 'stick': 4}, join=['down'], size=[1, 2, 1], kin='sail', limit=1, top=8, sail=2, ways='ahead', soft=True, on=['sea'], **{'is': 'sail'})
paddle, c = [], [9, 9, 8]
for a in (0, 45, 90, 135):
    paddle += [b(4, 0, 7.4, 14, 18, 8.6, 'wood', *([set_at('x', c, a)] if a else []), spin('speed', 'x', c, 20))]
paddle += [b(3, 7.5, 6.5, 15, 10.5, 9.5, 'engine', spin('speed', 'x', c, 20)), b(-3, 8, 7, 3, 10, 9, 'engine'), b(1.5, 16.5, 0, 16, 18.5, 16, 'hull'),
           b(1.5, 9, 0, 3, 16.5, 16, 'hull')]
part('paddle', 'Paddle wheel', 'boat', 4, 'Up to 9 speed on any water. Needs an engine to turn it.', paddle, {'iron_ingot': 4, PLANKS: 4}, join=['left'], kin='driven_boat', limit=2, top=9,
     driven=True, ways='ahead', soft=True, on=['sea'], skin=IRON)

# ---- air --------------------------------------------------------------------------------------------------------
part('wing', 'Wing', 'air', 2, 'Lifts 20 weight. A plane also needs a propeller and a tail fin.', [
    b(0, 7, 3, 32, 8, 14, 'cloth'), b(0, 6.4, 12.5, 32, 8.8, 14.5, 'wood'), b(0, 6.4, 5, 31, 8.4, 6.2, 'wood'), b(9, 6.2, 3, 10.4, 8.6, 14, 'wood'),
    b(20, 6.2, 3, 21.4, 8.6, 14, 'wood'), b(30.6, 6, 2.6, 32.4, 9, 14.8, 'hull')], {PLANKS: 4, WOOL: 2, 'stick': 4}, join=['left'], size=[2, 1, 1], kin='wing', limit=6, wing=20,
     ways='ahead', soft=True, on=['air'])
part('tail', 'Tail fin', 'air', 2, 'Steadies a plane, and turns it 15 degrees a second faster.', [
    b(-6, 6, 1, 22, 7, 8, 'cloth'), b(-6, 5.6, 7, 22, 7.6, 8.4, 'wood'), b(7.4, 7, 1, 8.6, 21, 9, 'hull'), b(7, 7, 8, 9, 20, 9.6, 'wood'),
    b(7.5, 7.5, -3, 8.5, 20, 1, 'cloth', swing('turn', 'y', [8, 12, 1], 22)), b(6, 3, 6, 10, 8, 16, 'wood')], {PLANKS: 2, WOOL: 1}, join=['front'], kin='tail', limit=1, turn=15,
     ways='ahead', soft=True, on=['air'])
blades, c = [], [8, 8, 11]
for a in (0, 90):
    blades.append(b(6.8, -5, 10.4, 9.2, 21, 11.6, 'wood', *([set_at('z', c, a)] if a else []), spin('speed', 'z', c, 60, 2)))
part('propeller', 'Propeller', 'air', 3, 'Up to 12 speed in the air on wings, or 6 under a gas bag. Needs an engine to turn it.', blades + [
    b(6, 6, 9.5, 10, 10, 13.5, 'engine', spin('speed', 'z', c, 60, 2)), b(5, 5, 0, 11, 11, 9, 'hull')], {'iron_ingot': 3, 'stick': 2}, join=['back'], open='front', kin='propeller', limit=2,
     top=12, driven=True, ways='along', soft=True, on=['air'], skin=IRON)
part('gas_bag', 'Gas bag', 'air', 3, 'Lifts 30 weight once a burner heats it.', [
    b(4, 6, 4, 28, 30, 28, 'cloth'), b(1, 10, 6, 31, 26, 26, 'cloth'), b(6, 10, 1, 26, 26, 31, 'cloth'), b(8, 30, 8, 24, 33, 24, 'cloth'), b(9, 3, 9, 23, 6, 23, 'cloth'),
    b(0.4, 17, 5.4, 31.6, 19, 26.6, 'trim'), b(5.4, 17, 0.4, 26.6, 19, 31.6, 'trim')] + [b(x, 0, z, x + 1, 8, z + 1, 'wood') for x in (6, 25) for z in (6, 25)],
    {WOOL: 12, 'string': 4, 'leather': 2}, join=['down', 'left', 'right', 'front', 'back'], size=[2, 2, 2], kin='gas_bag', limit=3, bag=30, soft=True, on=['air'])
part('burner', 'Burner', 'air', 4, 'Heats gas bags so they lift. Drifts at up to 4 speed by itself.', [
    b(4, 0, 4, 12, 4, 12, 'engine'), b(5, 4, 5, 11, 7, 11, 'trim'), b(6, 7, 6, 10, 13, 10, 'glow', {'do': 'flicker', 'on': 'speed', 'from': 0.5, 'to': 0.9}),
    b(1, 0, 1, 2.4, 16, 2.4, 'wood'), b(13.6, 0, 1, 15, 16, 2.4, 'wood'), b(1, 0, 13.6, 2.4, 16, 15, 'wood'), b(13.6, 0, 13.6, 15, 16, 15, 'wood')],
    {'campfire': 1, 'iron_ingot': 2, 'copper_ingot': 2}, join=['down', 'up'], kin='burner', limit=1, top=4, burner=True, soft=True, on=['air'], skin=COPPER)

# ---- engines ----------------------------------------------------------------------------------------------------
part('spring_engine', 'Spring engine', 'engines', 20, 'Pulls 20 weight and lets any body drive a heavy vehicle.', [
    b(1, 0, 1, 15, 3, 15, 'wood'), b(2, 3, 2, 4, 13, 14, 'engine'), b(12, 3, 2, 14, 13, 14, 'engine'), b(4, 4, 4, 12, 12, 12, 'trim'),
    b(1, 6, 6, 2, 10, 10, 'engine', spin('speed', 'x', [1.5, 8, 8], 12, 1)), b(14, 6, 6, 15, 10, 10, 'engine', spin('speed', 'x', [14.5, 8, 8], 12, 1)),
    b(6, 12, 6, 10, 15, 10, 'engine', spin('speed', 'y', [8, 13, 8], 8, 1))], {'redstone': 12, 'iron_ingot': 4, 'piston': 1}, limit=1, pull=20, skin=COPPER,
    **{'is': 'spring_engine'})
part('boiler', 'Boiler engine', 'engines', 14, 'Pulls 30 weight and lets any body drive a heavy vehicle.', [
    b(2, 0, 1, 14, 2, 15, 'wood'), b(2.5, 2, 2, 13.5, 12, 14, 'engine'), b(2, 3, 5, 14, 11, 6.5, 'trim'), b(2, 3, 10, 14, 11, 11.5, 'trim'),
    b(5, 3.5, 1.4, 11, 8, 2, 'glow', {'do': 'flicker', 'on': 'speed', 'from': 0.2, 'to': 0.5}), b(5.5, 12, 10, 9.5, 21, 14, 'engine'), b(4.8, 20, 9.3, 10.2, 22, 14.7, 'trim')],
    {'furnace': 1, 'iron_ingot': 8, 'copper_ingot': 6, 'redstone': 4}, limit=1, pull=30, skin=COPPER)
part('blast_engine', 'Blast engine', 'engines', 12, 'Pulls 50 weight and lets any body drive a heavy vehicle.', [
    b(1, 0, 1, 15, 3, 15, 'engine'), b(2, 3, 2, 14, 11, 14, 'hull'), b(1.4, 5, 4, 14.6, 8, 12, 'glow', {'do': 'flicker', 'on': 'speed', 'from': 0.2, 'to': 0.5}),
    b(3, 11, 3, 7, 18, 7, 'engine'), b(9, 11, 3, 13, 18, 7, 'engine'), b(4, 11, 9, 12, 14, 13, 'engine')],
    {'blast_furnace': 1, 'diamond': 2, 'redstone': 16, 'piston': 2}, limit=1, pull=50, skin=IRON)

# ---- purpose ----------------------------------------------------------------------------------------------------
part('crate', 'Cargo crate', 'trade', 2, 'Adds 8 cargo. Goes on a cart bed. Crates hold a vehicle to 6 speed.', [
    b(2.5, 0, 2.5, 13.5, 11, 13.5, 'wood'), b(2, -0.2, 2, 4.5, 11.5, 4.5, 'engine'), b(11.5, -0.2, 2, 14, 11.5, 4.5, 'engine'), b(2, -0.2, 11.5, 4.5, 11.5, 14, 'engine'),
    b(11.5, -0.2, 11.5, 14, 11.5, 14, 'engine'), b(4.5, 9.5, 2, 11.5, 11.5, 14, 'engine')], {'chest': 2}, kin='load', limit=6, cargo=8, power=2, on_bed=True, skin=DARK,
    join=['down', 'up'], **{'is': 'cargo_crate'})
part('banner_mast', 'Banner mast', 'sway', 2, 'Parked within 64 blocks of a city, +3 loyalty a day there. Carries your crest.', [
    b(7, 0, 7, 9, 32, 9, 'wood'), b(1, 27, 7.3, 15, 28.4, 8.7, 'wood'), b(2, 10, 8.7, 14, 27, 9.3, 'cloth'), b(5, 16, 9.3, 11, 22, 9.7, 'hull'), b(6.4, 32, 6.4, 9.6, 34, 9.6, 'engine')],
    {'copper_ingot': 4, BANNERS: 1}, join=['down'], size=[1, 2, 1], kin='mast', limit=1, power=3, soft=True, skin=GOLD, **{'is': 'banner_mast'})
hit = slide('spool', 'z', 7)
part('ram', 'Ram', 'fight', 3, 'Breaks a gate open in 30 seconds, stone in 60. A boat can ram the harbour chain.', [
    b(1, 0, 1, 3, 13, 3, 'wood'), b(13, 0, 1, 15, 13, 3, 'wood'), b(1, 0, 19, 3, 13, 21, 'wood'), b(13, 0, 19, 15, 13, 21, 'wood'),
    b(0, 13, 0, 16, 15, 22, 'hull'), b(3, 15, 0, 13, 17, 22, 'hull'), b(5, 4, -4, 11, 10, 25, 'wood', hit), b(4.2, 3.2, 25, 11.8, 10.8, 31, 'engine', hit),
    b(7, 9, 4, 9, 13, 5, 'wood'), b(7, 9, 16, 9, 13, 17, 'wood')], {LOGS: 4, 'iron_ingot': 8}, join=['back', 'down'], size=[1, 1, 2], kin='ram', limit=1, open='front', hull=10, power=6,
    ways='ahead', skin=IRON, on=['land', 'sea'], **{'is': 'ram'})
arm = swing('spool', 'x', [8, 7, 14], 70)
part('catapult', 'Catapult', 'fight', 3, 'Park it with a crew within 16 blocks of a wall: a hit makes a guard duck for 8 seconds.', [
    b(1, 0, 0, 4, 4, 30, 'wood'), b(12, 0, 0, 15, 4, 30, 'wood'), b(2, 4, 16, 4, 16, 19, 'wood'), b(12, 4, 16, 14, 16, 19, 'wood'), b(2, 14, 16, 14, 17, 19, 'wood'),
    b(4, 5.5, 12.5, 12, 8.5, 15.5, 'engine'), b(7, 6, 0, 9, 8, 14, 'wood', arm), b(5, 6, -4, 11, 9.5, 2, 'wood', arm), b(6, 9, -3, 10, 12, 1, 'engine', arm)],
    {LOGS: 4, 'redstone': 8, 'string': 6}, join=['down', 'back', 'front'], size=[1, 1, 2], kin='catapult', limit=1, power=6, ways='ahead', skin=IRON, on=['land'], **{'is': 'catapult'})
aim = swing('aim', 'y', [8, 8, 8], -180, 180)
aim['span'] = [-1, 1]
part('bolt_thrower', 'Bolt thrower', 'fight', 3, 'Its crew shoots guards and enemy vehicles within 20 blocks. Ride along to aim it.', [
    b(5, 0, 5, 11, 2, 11, 'wood'), b(7, 2, 7, 9, 8, 9, 'engine'), b(6.5, 8, -2, 9.5, 11, 18, 'wood'), b(0, 8.5, 13, 16, 10.5, 15, 'engine'), b(7.5, 11, 2, 8.5, 12, 20, 'hull'),
    b(-1, 9, 10, 1, 10, 14, 'engine'), b(15, 9, 10, 17, 10, 14, 'engine')], {LOGS: 2, 'iron_ingot': 6, 'string': 6}, join=['down'], kin='bolt_thrower', limit=1, power=5, ways='ahead', skin=IRON,
    on=['land', 'air'], **{'is': 'bolt_thrower'})
tower = [b(0, 0, 0, 2, 48, 2, 'wood'), b(14, 0, 0, 16, 48, 2, 'wood'), b(0, 0, 14, 2, 48, 16, 'wood'), b(14, 0, 14, 16, 48, 16, 'wood'), b(2, 2, 14.5, 14, 30, 15.5, 'hull')]
tower += [b(2, y, 0, 14, y + 1.5, 14, 'wood') for y in (14, 30)] + [b(5, y, -0.6, 11, y + 1, 0.4, 'wood') for y in range(2, 44, 4)]
tower += [b(1, 32, 14.5, 15, 47, 15.8, 'wood', swing('spool', 'x', [8, 32, 15], 90)), b(0, 47, 0, 16, 49, 2, 'trim')]
part('siege_tower', 'Siege tower', 'fight', 3, 'Park it at a city wall at night and use it to climb over. Needs a heavy vehicle.', tower,
     {LOGS: 12, 'iron_ingot': 4, 'ladder': 8}, join=['down', 'back'], size=[1, 3, 1], kin='siege_tower', limit=1, hull=10, power=6, ways='ahead', soft=True, on=['land'], **{'is': 'siege_tower'})
part('horn', 'Speaking horn', 'sway', 3, 'Park it with a crew within 24 blocks of a rival city to win its people. Not if armed.', [
    b(6, 0, 5, 10, 5, 9, 'wood'), b(6.5, 5, 0, 9.5, 8, 7, 'engine'), b(5.5, 4, 7, 10.5, 9, 11, 'engine'), b(4, 2.5, 11, 12, 10.5, 14, 'engine'), b(2.5, 1, 14, 13.5, 12, 16, 'trim')],
    {'copper_ingot': 6, 'goat_horn': 1}, join=['down'], kin='voice', limit=1, power=3, voice=1, skin=COPPER, **{'is': 'speaking_horn'})
part('stage', 'Song stage', 'sway', 8, 'Park it with a crew within 24 blocks of a rival city to win its people, faster than a small one. Not if armed.', [
    b(0, 0, 0, 32, 3, 32, 'wood'), b(-0.5, 3, -0.5, 32.5, 4.5, 32.5, 'trim'), b(1, 4.5, 1, 3, 24, 3, 'wood'), b(29, 4.5, 1, 31, 24, 3, 'wood'), b(1, 4.5, 29, 3, 24, 31, 'wood'),
    b(29, 4.5, 29, 31, 24, 31, 'wood'), b(-1, 24, -1, 33, 26, 33, 'cloth'), b(4, 26, 4, 28, 28, 28, 'cloth'), b(3, 5, 1.6, 29, 24, 2.4, 'cloth'), b(8, 4.5, 6, 14, 11, 12, 'engine'),
    b(19, 4.5, 6, 24, 14, 11, 'hull')], {PLANKS: 12, WOOL: 4, 'note_block': 2}, join=['down'], size=[2, 1, 2], kin='voice', limit=1, power=6, voice=2, on=['land', 'sea'], skin=DARK, **{'is': 'song_stage'})
part('tap_rig', 'Tap rig', 'harvest', 8, 'Park it within 12 blocks of your town\'s Claim Post: it pays a quarter more. One rig a post.', [
    b(1, 0, 1, 15, 2, 15, 'wood'), b(2, 2, 2, 4, 28, 4, 'engine'), b(12, 2, 2, 14, 28, 4, 'engine'), b(2, 2, 12, 4, 28, 14, 'engine'), b(12, 2, 12, 14, 28, 14, 'engine'),
    b(1.8, 26, 1.8, 14.2, 29, 14.2, 'hull'), b(6.8, 4, 6.8, 9.2, 26, 9.2, 'engine', spin('speed', 'y', [8, 10, 8], 0, 5)), b(5.5, 6, 5.5, 10.5, 9, 10.5, 'trim', spin('speed', 'y', [8, 10, 8], 0, 5)),
    b(4.5, 2, 5, 11.5, 5, 11, 'engine')], {'iron_ingot': 6, 'copper_ingot': 4, 'bucket': 1}, join=['down'], size=[1, 2, 1], limit=1, power=5, on=['land', 'sea'], skin=COPPER,
    **{'is': 'tap_rig'})

face = [24, 24, 8]
part('bore_head', 'Bore head', 'harvest', 16, 'Hold the jump key to dig a tunnel 3 wide ahead. Look up or down to slope it. From the hold it burns a coal for 8 blocks, lays rails and hangs torches.', [
    b(20, 20, 0, 28, 28, 6, 'engine'), b(4, 22, 1, 44, 26, 4, 'hull'), b(22, 4, 1, 26, 44, 4, 'hull')] + [
    q for a in (0, 45, 90, 135) for q in (b(1.5, 22, 6, 46.5, 26, 10, 'engine', set_at('z', face, a), spin('speed', 'z', face, 40)),
                                          b(3, 22.6, 10, 9, 25.4, 13.4, 'trim', set_at('z', face, a), spin('speed', 'z', face, 40)), b(39, 22.6, 10, 45, 25.4, 13.4, 'trim', set_at('z', face, a), spin('speed', 'z', face, 40)),
                                          b(13, 22.6, 10, 18, 25.4, 13.4, 'trim', set_at('z', face, a), spin('speed', 'z', face, 40)), b(30, 22.6, 10, 35, 25.4, 13.4, 'trim', set_at('z', face, a), spin('speed', 'z', face, 40)))] + [
    b(20, 20, 9, 28, 28, 14, 'hull', spin('speed', 'z', face, 40)), b(22, 22, 14, 26, 26, 16, 'trim', spin('speed', 'z', face, 40))],
    {'iron_block': 3, 'diamond': 1, 'redstone': 6}, join=['back'], size=[3, 3, 1], limit=1, open='front', kin='bore_head', driven=True, bore=True, power=5, hull=6, ways='ahead', soft=True, on=['land'], skin=IRON)

# ---- farm and animals: each does its "work" (core.civ.vehicle.Work) while its driver has it on, which the "spool" channel tells
reel = [24, 9, 10]
part('reaper', 'Reaper', 'harvest', 8, 'Tap the jump key to start it. It cuts ripe crops in a strip 3 wide ahead, plants them again and puts the rest in the hold.', [
    b(0, 3, 0, 2, 11, 12, 'wood'), b(46, 3, 0, 48, 11, 12, 'wood'), b(2, 5, 0, 46, 8, 2, 'wood'), b(2, 1, 1, 46, 2.5, 13, 'hull'), b(1, 0.5, 13, 47, 2, 15, 'engine')] + [
    b(x, 0.8, 15, x + 2, 1.7, 18, 'trim') for x in range(3, 45, 5)] + [
    b(1, 8.2, 9.2, 47, 9.8, 10.8, 'engine', spin('spool', 'x', reel, 14))] + [
    q for a in (0, 60, 120) for q in (b(3, 15, 9.3, 45, 16.5, 10.7, 'wood', set_at('x', reel, a), spin('spool', 'x', reel, 14)), b(3, 1.5, 9.3, 45, 3, 10.7, 'wood', set_at('x', reel, a), spin('spool', 'x', reel, 14)),
                                      b(5, 2, 9.4, 6.5, 16, 10.6, 'engine', set_at('x', reel, a), spin('spool', 'x', reel, 14)), b(41.5, 2, 9.4, 43, 16, 10.6, 'engine', set_at('x', reel, a), spin('spool', 'x', reel, 14)))],
    {'copper_ingot': 8, PLANKS: 6}, join=['back'], size=[3, 1, 1], limit=1, open='front', kin='reaper', work='reap', power=4, hull=3, ways='ahead', soft=True, on=['land'], skin=COPPER)
part('seed_drill', 'Seed drill', 'harvest', 6, 'Tap the jump key to start it. It tills the ground behind it and sows seeds from the hold, in a strip 3 wide.', [
    b(2, 7, 13, 46, 10, 16, 'wood'), b(3, 8, 3, 45, 15, 12, 'hull'), b(2.4, 14.5, 2.4, 45.6, 16, 12.6, 'trim'), b(1, 3, 6, 47, 4.5, 7.5, 'engine')] + [
    q for x in (6, 15, 24, 33, 42) for q in (b(x - 1, 2, 7, x + 1, 8, 9, 'engine'), b(x - 0.5, -3, 3.5, x + 0.5, 4, 10.5, 'trim', spin('spool', 'x', [x, 0.5, 7], 12)),
                                             b(x - 0.5, -3, 3.5, x + 0.5, 4, 10.5, 'trim', set_at('x', [x, 0.5, 7], 45), spin('spool', 'x', [x, 0.5, 7], 12)))],
    {PLANKS: 8, 'stick': 8, 'flint': 3}, join=['front'], size=[3, 1, 1], limit=1, kin='seed_drill', work='sow', power=3, hull=3, ways='ahead', soft=True, on=['land'], skin=IRON)
roll = [24, 4, 11]
part('paver', 'Paver', 'harvest', 9, 'Tap the jump key to start it. It lays a road 3 wide of stone, bricks or gravel from the hold, and planks over gaps of up to 8 blocks.', [
    b(0, 3, 0, 2, 9, 12, 'engine'), b(46, 3, 0, 48, 9, 12, 'engine'), b(2, 5, 0, 46, 8, 2, 'engine'), b(1, 9, 1, 47, 16, 3, 'hull'), b(1, 9, 8, 47, 16, 10, 'hull'), b(1, 9, 3, 3, 16, 8, 'hull'), b(45, 9, 3, 47, 16, 8, 'hull'),
    b(3, 8, 3, 45, 10, 8, 'trim'), b(6, 10, 3, 18, 13, 8, 'engine'), b(20, 10, 3, 31, 14, 8, 'trim'), b(33, 10, 3, 43, 12.6, 8, 'engine'), b(3, 0.4, 2, 45, 2, 5, 'trim')] + [
    q for a in (0, 45) for q in (b(3, 0.5, 9.2, 45, 7.5, 12.8, 'hull', set_at('x', roll, a), spin('spool', 'x', roll, 10)), b(3, 2.2, 7.5, 45, 5.8, 14.5, 'hull', set_at('x', roll, a), spin('spool', 'x', roll, 10)))] + [
    b(1.4, 3, 10, 46.6, 5, 12, 'trim', spin('spool', 'x', roll, 10))],
    {'iron_ingot': 10, PLANKS: 2, 'redstone': 2}, join=['back'], size=[3, 1, 1], limit=1, open='front', kin='paver', driven=True, work='pave', power=4, hull=4, ways='ahead', soft=True, on=['land'], skin=IRON)
hub = [8, 6, 13]
part('saw', 'Saw', 'harvest', 8, 'Tap the jump key to start it. It fells the tree it drives into, takes the logs aboard and plants a sapling from the hold.', [
    b(2, 3, 0, 5, 9, 11, 'wood'), b(11, 3, 0, 14, 9, 11, 'wood'), b(5, 7, 2, 11, 10, 9, 'engine'), b(5, 3, 0, 11, 7, 3, 'engine'), b(6.5, 3.5, 11.5, 9.5, 9, 14.5, 'engine')] + [
    q for a in (0, 30, 60) for q in (b(0, 5.4, 9, 16, 6.6, 17, 'hull', set_at('y', hub, a), spin('spool', 'y', hub, 40)), b(4, 5.4, 5, 12, 6.6, 21, 'hull', set_at('y', hub, a), spin('spool', 'y', hub, 40)),
                                     b(-1.5, 5.6, 11, 0, 6.4, 13, 'trim', set_at('y', hub, a), spin('spool', 'y', hub, 40)), b(16, 5.6, 13, 17.5, 6.4, 15, 'trim', set_at('y', hub, a), spin('spool', 'y', hub, 40)),
                                     b(8, 5.6, 21, 10, 6.4, 22.5, 'trim', set_at('y', hub, a), spin('spool', 'y', hub, 40)), b(6, 5.6, 3.5, 8, 6.4, 5, 'trim', set_at('y', hub, a), spin('spool', 'y', hub, 40)))],
    {'copper_ingot': 10, PLANKS: 4, 'flint': 2}, join=['back'], limit=1, open='front', kin='saw', work='saw', power=4, hull=3, ways='ahead', soft=True, on=['land'], skin=COPPER)
haul = swing('drift', 'x', [8, 13, 13], 6)
mesh = [b(x, 2, -7.6, x + 0.7, 12, -7, 'hull', haul) for x in range(1, 15, 3)] + [b(1, y, -7.6, 14.7, y + 0.7, -7, 'hull', haul) for y in (2, 5, 8, 11.4)]
mesh += [b(x, y, -7.4, x + 0.7, y + 0.7, 12, 'hull', haul) for x in (1, 14) for y in (2, 5, 8, 11.4)] + [b(x, 2, z, x + 0.7, 12, z + 0.7, 'hull', haul) for x in (1, 14) for z in (-4, 0, 4, 8)]
mesh += [b(x, 2, -7.4, x + 0.7, 2.7, 12, 'hull', haul) for x in (4, 7, 10)] + [b(1, 2, z, 14.7, 2.7, z + 0.7, 'hull', haul) for z in (-4, 0, 4, 8)]
part('trawl_net', 'Trawl net', 'harvest', 5, 'It fills with fish by itself as the boat goes, and empties into the hold.', [
    b(0.5, 0, 12, 2.5, 18, 14, 'wood'), b(13.5, 0, 12, 15.5, 18, 14, 'wood'), b(-1, 17, 11.5, 17, 19, 14.5, 'wood'), b(3, 13, 12, 13, 16, 14.6, 'engine'), b(1.2, 11.6, -8, 14.8, 12.8, -6.6, 'wood', haul)] + [
    b(x, 1.2, -8.2, x + 1.6, 2.6, -6.6, 'trim', haul) for x in (2, 7.2, 12.4)] + mesh,
    {PLANKS: 4, 'stick': 4, 'string': 12}, join=['front', 'down'], limit=1, kin='trawl_net', work='trawl', power=3, ways='ahead', soft=True, on=['sea'], skin={'hull': 'E6D9B0', 'trim': 'D6D6D6', 'engine': '4A3524', 'glow': 'FFB040'})
# ---- comfort: what a part does for those aboard (core.civ.vehicle.Comfort)
part('bunk', 'Bunk', 'seats', 6, 'Sleeps 2 riders. At night press the power key aboard to sleep till morning, even under way. It never moves where you respawn.', [
    b(x, 0, z, x + 2, 28, z + 2, 'wood') for x in (0, 14) for z in (0, 30)] + [
    q for y in (3, 16) for q in (b(0.5, y, 1, 2, y + 3, 31, 'wood'), b(14, y, 1, 15.5, y + 3, 31, 'wood'), b(2, y, 0.5, 14, y + 4, 2, 'wood'), b(2, y, 30, 14, y + 4, 31.5, 'wood'),
                                 b(2, y, 2, 14, y + 2.6, 30, 'trim'), b(2, y + 2.4, 2, 14, y + 3.4, 21, 'cloth'), b(3, y + 2.6, 23, 13, y + 4, 29, 'trim'))] + [
    b(x, y, -0.8, x + 1, y + 1.2, 0.2, 'engine') for x in (4, 11) for y in (7, 11)] + [b(4, 2, -0.8, 5, 16, 0, 'engine'), b(11, 2, -0.8, 12, 16, 0, 'engine')],
    {PLANKS: 6, '#minecraft:wool': 4, 'copper_ingot': 2}, join=['down'], size=[1, 2, 2], limit=2, kin='bunk', comfort='bunk', hull=2, ways='along', skin=COPPER)
part('galley', 'Galley', 'seats', 7, 'A furnace and a crafting table. Hold the power key aboard to use them. The furnace goes on cooking under way.', [
    b(0, 0, 0, 16, 1.5, 16, 'engine'), b(0.5, 1.5, 1, 9, 12, 15, 'hull'), b(9, 1.5, 1, 15.5, 11, 15, 'wood'), b(0, 12, 0.4, 9.4, 13.4, 15.6, 'engine'), b(9.4, 11, 0.4, 16, 13, 15.6, 'wood'),
    b(2, 3, 14.6, 7.6, 7, 15.4, 'engine'), b(2.8, 3.6, 15, 6.8, 6.4, 15.6, 'glow'), b(3, 9, 15, 6.6, 10, 16, 'trim'), b(2.4, 13.4, 8, 7, 16.4, 13, 'trim'), b(3, 13.4, 1.6, 6, 26, 4.6, 'engine'), b(2.4, 26, 1, 6.6, 27.4, 5.2, 'trim'),
    b(10.4, 13, 3, 15, 13.5, 7, 'trim'), b(11, 13, 9, 14, 15, 12, 'cloth')],
    {'furnace': 1, 'crafting_table': 1, 'iron_ingot': 4}, join=['down'], limit=1, kin='galley', comfort='galley', hull=3, skin=IRON)
rails = [q for y in (5, 11) for q in (b(0.5, y, 1, 2, y + 2, 31, 'wood'), b(46, y, 1, 47.5, y + 2, 31, 'wood'), b(1, y, 29.5, 47, y + 2, 31, 'wood'), b(2, y, 1, 46, y + 2, 2.5, 'hull'))]
part('pen', 'Pen', 'trade', 10, 'Carries 4 animals or village folk. Stop by them and tap the jump key: they board. Tap it again and they walk out.', [
    b(0, 0, 0, 48, 2, 32, 'wood')] + [b(x, 2, z, x + 3, 16, z + 3, 'wood') for x in (0, 15, 30, 45) for z in (0, 29)] + [b(x, 2, 14.5, x + 3, 16, 17.5, 'wood') for x in (0, 45)] + rails + [
    b(20, 4, 0.6, 22, 14, 1.4, 'engine'), b(26, 4, 0.6, 28, 14, 1.4, 'engine'), b(3, 2, 3, 45, 2.6, 29, 'cloth')],
    {PLANKS: 10, 'stick': 8}, join=['down', 'back', 'front'], size=[3, 1, 2], limit=1, kin='pen', work='pen', power=3, hull=4, on=['land', 'sea'], skin={'hull': 'B98A54', 'trim': 'D6D6D6', 'engine': '5A606A', 'glow': 'FFB040'})

# ---- armour -----------------------------------------------------------------------------------------------------
for id, name, hull, pay, skin, says in (('iron_plate', 'Iron plate', 10, {'iron_ingot': 5}, STEEL, 40), ('diamond_plate', 'Diamond plate', 20, {'diamond': 2}, DIAMOND, 60)):
    part(id, name, 'armour', 5, f'Adds {hull} hull. Two facing front, or one on each side, take {says}% off hits from there.', [
        b(0.5, 2, 0, 15.5, 16, 2, 'engine'), b(0, 1, 0.2, 16, 3, 3, 'engine'), b(0, 14.5, 0.2, 16, 16.5, 3, 'engine'), b(2, 5, 1.6, 4, 7, 3, 'engine'), b(12, 5, 1.6, 14, 7, 3, 'engine'),
        b(2, 11, 1.6, 4, 13, 3, 'engine'), b(12, 11, 1.6, 14, 13, 3, 'engine')], pay, join=['back'], open='front', kin='plate', limit=4, hull=hull, armour=says, soft=True, skin=skin,
        **{'is': id.replace('plate', 'plating')})

# ---- looks ------------------------------------------------------------------------------------------------------
part('figurehead', 'Figurehead', 'looks', 0, 'A carved head for the front. Looks only.', [
    b(6, 3, 0, 10, 8, 5, 'wood'), b(5, 6, 4, 11, 12, 9, 'hull'), b(6, 6, 9, 10, 9, 13, 'hull'), b(5, 12, 4, 6.5, 16, 6, 'trim'), b(9.5, 12, 4, 11, 16, 6, 'trim')], {PLANKS: 2},
    join=['back'], soft=True)
part('lantern', 'Lantern', 'lights', 0, 'Lights the way. Looks only.', [
    b(7.3, 9, 0, 8.7, 10.4, 7, 'engine'), b(6, 3, 4.5, 10, 8, 8.5, 'glow'), b(5.5, 8, 4, 10.5, 9, 9, 'engine'), b(5.5, 2, 4, 10.5, 3, 9, 'engine')], {'lantern': 1}, join=['back'],
    soft=True, skin=IRON)
part('awning', 'Awning', 'looks', 0, 'Shade for whoever sits under it. Looks only.', [
    b(0, 0, 0, 1.5, 26, 1.5, 'wood'), b(14.5, 0, 0, 16, 26, 1.5, 'wood'), b(0, 0, 14.5, 1.5, 26, 16, 'wood'), b(14.5, 0, 14.5, 16, 26, 16, 'wood'), b(-1.5, 26, -1.5, 17.5, 28, 17.5, 'cloth')],
    {WOOL: 3}, join=['down'], soft=True)
part('bunting', 'Bunting', 'looks', 0, 'A string of small flags. Looks only.', [
    b(0, 13, 0, 16, 13.7, 0.7, 'wood')] + [b(x, 8 + (x % 2), 0.1, x + 3, 13, 0.6, 'cloth' if i % 2 else 'hull') for i, x in enumerate((0.5, 4.5, 8.5, 12.5))], {WOOL: 2, 'string': 2},
    join=['back', 'down'], soft=True)
part('shields', 'Shield row', 'looks', 0, 'Two round shields. Looks only.', [x for z in (0.4, 8.6) for x in (
    b(z, 6, 0, z + 7, 13, 1.2, 'hull'), b(z - 0.4, 7.6, 0.2, z + 7.4, 11.4, 1, 'engine'), b(z + 1.6, 5.6, 0.2, z + 5.4, 13.4, 1, 'engine'), b(z + 2.5, 8.5, 1, z + 4.5, 10.5, 2.4, 'engine'))],
    {PLANKS: 3, 'iron_nugget': 4}, join=['back'], soft=True, skin=IRON)
part('bell', 'Bell', 'looks', 0, 'Rings as you go. Looks only.', [
    b(3, 0, 7, 4.5, 14, 9, 'wood'), b(11.5, 0, 7, 13, 14, 9, 'wood'), b(3, 14, 7, 13, 15.5, 9, 'wood'), b(6, 7, 6, 10, 13, 10, 'engine', swing('drift', 'x', [8, 14, 8], 18)),
    b(5, 5, 5, 11, 7, 11, 'engine', swing('drift', 'x', [8, 14, 8], 18))], {'gold_ingot': 2}, join=['down', 'back'], soft=True, skin=GOLD)


import families
import sys

families.add(sys.modules[__name__])


def lines(o):
    """A part's file with each box on a line of its own."""
    top = {k: v for k, v in o.items() if k not in ('boxes', 'joints')}
    out = ['  ' + json.dumps(k) + ': ' + json.dumps(v) for k, v in top.items()]
    out.append('  "boxes": [\n' + ',\n'.join('    ' + json.dumps(x) for x in o['boxes']) + '\n  ]')
    if 'joints' in o:
        out.append('  "joints": [\n' + ',\n'.join('    ' + json.dumps(x) for x in o['joints']) + '\n  ]')
    return '{\n' + ',\n'.join(out) + '\n}\n'


def furl(id, boxes):
    """Sails gather to their yard as they are taken in, on the channel a ship folds its gear by: at none of it they are full."""
    left, cloth = 0.12, [x for x in boxes if x[6] == 'cloth']
    up, down = id == 'v_fin_sail', id == 'v_fan_sail'
    for x in boxes:
        pen = any(h['on'] == 'turn' for h in x[7:])
        if x[6] in ('cloth', 'hull') and not pen:
            if up or down:
                axis, at = 'y', min(c[1] for c in cloth)
            else:
                # The cloth it is, or is sewn on; the double sail's two hang from a yard each.
                hung = [c for c in cloth if id != 'v_double_sail' or c[1] <= x[1] and c[4] >= x[4]]
                axis, at = '-y', max(c[4] for c in hung)
            x.insert(7, {'do': 'stretch', 'on': 'gear', 'axis': axis, 'at': [8, at, 8], 'from': 1, 'to': left})
        elif x[6] == 'wood' and not (up or down) and id != 'v_double_sail' and x[3] - x[0] > 10:
            yard = max(c[4] for c in cloth)
            if x[4] < yard - 2:
                x.append(slide('gear', 'y', round((yard - x[4]) * (1 - left), 2)))


for id, o in parts:
    if o['vehicle'].get('kin') == 'sail':
        furl(id, o['boxes'])
os.makedirs(OUT, exist_ok=True)
for f in os.listdir(OUT):
    if f.startswith('v_') and f.endswith('.json') and f[:-5] not in dict(parts):
        os.remove(os.path.join(OUT, f))
for id, o in parts:
    with open(os.path.join(OUT, id + '.json'), 'w') as f:
        f.write(lines(o))
with open(LIST, 'w') as f:
    f.write("# The vehicle editor's parts, in the order it lists them. Written by tools/vehicle-parts/make.py.\n" + '\n'.join(i for i, _ in parts) + '\n')
print(len(parts), 'parts')
