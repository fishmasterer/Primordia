#!/usr/bin/env python3
"""Writes the ship modules that come in lines of marks: data/primordia/ship_modules/<id>.json for each row of parts.csv
in phase 1 whose group has shapes below, and the list of them (resources/primordia/ship_lines.txt).

    python3 tools/ship-parts/make.py            write the files
    python3 tools/ship-parts/make.py sheet.png  also draw every mark, to look at (needs Pillow)

parts.csv has each part's numbers. This file has how each line looks, what it says and what it costs. Coordinates are
sixteenths of a cell: x to the right, y up, z to the nose. kit.py is what they are drawn with, and hulls.py has the cockpits, rooms
and hull shapes. PLACES says how many cells a mark fills and where it joins. A row's phase says when it is built: move it to 1 to add that mark.
"""
import csv, json, os, re, sys

import hulls
import marks as dressing
from kit import ALL, Shape, grow

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources')
OUT, LIST = os.path.join(ROOT, 'data/primordia/ship_modules'), os.path.join(ROOT, 'primordia/ship_lines.txt')

HINGE = {'do': 'swing', 'on': 'ramp', 'axis': 'z', 'at': [16, 1.6, 8], 'from': -40, 'to': 90, 'span': [0.05, 1], 'ease': True, 'sided': True}


def level(axis):
    """A glow that shows how full the ship's energy is."""
    return {'do': 'stretch', 'on': 'energy', 'axis': axis, 'from': 0.04, 'to': 1}


# ---- energy cells ------------------------------------------------------------------------------------------------

def gourd(i, n):
    s, r = Shape(skin=('E8DCC0', 'C98A4B', '7A5636', 'FFC46A')), 3.4 + 0.75 * i
    s.add(8 - r, 1.5, 2, 8 + r, 1.5 + 1.7 * r, 8.5, 'engine').add(8 - 0.7 * r, 2, 8.5, 8 + 0.7 * r, 1.5 + 1.25 * r, 14, 'engine')
    s.add(8 - r - 0.4, 1.2, 4.5, 8 + r + 0.4, 1.9 + 1.7 * r, 6, 'trim').add(7, 2.5, 14, 9, 4.5, 15.5, 'trim', side='front')
    s.add(6.8, 1.5 + 1.7 * r, 2.5, 9.2, 2 + 1.7 * r, 8, 'glow', level('z'), side='up')
    return s.add(4, 0, 4, 12, 1.5, 12, 'trim')


def cistern(i, n):
    s, top = Shape(skin=('DDE2E4', '5C8A9A', '4E5A62', '7CE0FF')), 10 + i
    s.add(1.5, 1.5, 1.5, 14.5, top, 14.5, 'engine')
    for k in range(2 + i // 2): s.add(1, 3 + k * (top - 4) / (2 + i // 2), 1, 15, 4 + k * (top - 4) / (2 + i // 2), 15, 'trim')
    s.both(12.5, 0, 1, 15, 1.5, 15, 'trim')
    s.both(14.5, 3.5, 7, 15.4, top - 1.5, 9, 'glow', level('y'), side='right')
    return s.add(5.5, top, 5.5, 10.5, top + 0.9, 10.5, 'hull', side='up')


def flask(i, n):
    s = Shape(skin=('F2F2EE', 'B9A6E0', '5B5478', 'CFA8FF'))
    for k in range(i + 1):
        w = 13.0 / (i + 1); x = 1.5 + k * w
        s.add(x + 0.3, 1.5, 3, x + w - 0.3, 6.5 + i, 13, 'glass').add(x + w / 2 - 0.9, 2, 4, x + w / 2 + 0.9, 5.8 + i, 12, 'glow', level('y'))
        s.add(x + 0.2, 6.5 + i, 5.5, x + w - 0.2, 7.6 + i, 10.5, 'trim')
    return s.add(1, 0, 2, 15, 1.5, 14, 'engine')


def waterskin(i, n):
    s, top = Shape(skin=('D8B58A', '8C5A3C', '6B4A3A', '8AF0C8')), 6 + 1.6 * i
    s.add(2, 1, 2, 14, top, 14, 'engine').add(3.5, top, 3.5, 12.5, top + 1, 12.5, 'engine')
    s.both(14, 2, 3.5, 15, top - 1.2, 12.5, 'engine', side='right')
    for z in (4, 10.5): s.add(1.6, 0.8, z, 14.4, top + 1.3, z + 1.5, 'trim')
    s.add(6.5, 2.2, 14, 9.5, top - 1, 14.8, 'glow', level('y'), side='front')
    return s.add(4, 0, 4, 12, 1, 12, 'trim')


def great_gourd(i, n):
    s, r = Shape(skin=('E4C9A0', 'A8482E', '5E3A2C', 'FF9A5A')), 4.6 + 0.8 * i
    s.add(8 - r, 1.5, 1.5, 8 + r, 2 + 1.75 * r, 14.5, 'engine').add(8 - r - 0.8, 3, 3.5, 8 + r + 0.8, 0.6 + 1.75 * r, 12.5, 'engine')
    s.add(8 - r + 1, 2 + 1.75 * r, 3.5, 8 + r - 1, 2.8 + 1.75 * r, 12.5, 'hull')
    for z in (3.8, 7.5, 11.2): s.add(6.5, 2.8 + 1.75 * r, z - 0.6, 9.5, 3.2 + 1.75 * r, z + 0.6, 'glow', level('x'), side='up')
    s.add(6, 3.5, 14.5, 10, 7.5, 15.3, 'trim', side='front').add(6, 3.5, 0.7, 10, 7.5, 1.5, 'trim', side='back')
    return s.add(2.5, 0, 3, 13.5, 1.5, 13, 'trim')


# ---- holds ---------------------------------------------------------------------------------------------------------

def shell(skin, top=14.0, wide=15.5, roof='trim'):
    """A room's walls, and what closes them against the rooms beside it."""
    s, x = Shape(skin=skin), 16 - wide
    s.add(x, 1, 0, wide, top, 16, 'hull').add(2, top, 1.5, 14, top + 1, 14.5, roof)
    ridge = lambda z0, z1: [[2, top, z0, 14, top + 0.75, z1, 'hull'], [6.5, top + 0.75, z0, 9.5, top + 1.1, z1, 'trim']]
    s.when(ALL, 'joined', ridge(1.5, 14.5), [1]).when(['front'], 'room', ridge(14.5, 16)).when(['back'], 'room', ridge(0, 1.5))
    s.when(['front'], 'open', [[1.5, 1.75, 16, 14.5, top - 1.25, 16.75, 'hull'], [3, 6, 16.75, 13, 8.5, 17.4, 'trim']])
    return s.when(['back'], 'open', [[3, 3, -0.5, 13, top - 3, 0, 'engine']])


def pannier(i, n):  # slung bags, one more for each mark
    s = shell(('D9C7A0', '7E8C5A', '6A5A44', 'FFE08A'))
    for k in range(i + 1):
        w = 13.0 / (i + 1); z = 1.5 + k * w
        s.both(15.5, 3, z + 0.3, 16.6, 10.5, z + w - 0.3, 'engine', side='right').both(15.5, 8.5, z + w / 2 - 0.6, 17, 11.5, z + w / 2 + 0.6, 'trim', side='right')
    return s


def barrow(i, n):  # an open frame round a crate
    s = shell(('CFCFC6', 'D08A3A', '55585E', 'FFD65A'), wide=15)
    for z in [1 + k * 12.6 / (i + 1) for k in range(i + 2)]: s.both(15, 1, z, 16, 14.2, z + 1.4, 'trim', side='right')
    return s.both(15, 1.5, 1, 15.8, 3, 15, 'engine', side='right')


def creel(i, n):  # wicker: ribs along its sides
    s = shell(('E0D2AE', '9A7A4A', '7A6242', 'BFF08A'))
    for k in range(2 + i): s.both(15.5, 2.5 + k * 9.5 / (2 + i), 1, 16.3, 3.6 + k * 9.5 / (2 + i), 15, 'engine' if k % 2 else 'trim', side='right')
    return s


def coffer(i, n):  # a strongbox with lit seams
    s, k = shell(('C9D2DA', '3E6A8C', '39424E', '8AD8FF')), min(i, 6)
    s.both(15.5, 2, 2, 16.4, 13, 14, 'trim', side='right').both(16.4, 6.8, 3, 16.7, 7.8, 5 + 1.2 * k, 'glow', side='right')
    return s.both(16.4, 3, 6 - 0.3 * k, 17, 5 + 0.25 * k, 10 + 0.3 * k, 'engine', side='right').both(16.4, 9.5, 11.5, 17, 12, 13, 'engine', side='right')


def granary(i, n):  # fat round bins
    s = shell(('E6DAC2', 'B5532E', '66564A', 'FFC46A'), top=14.4)
    for k in range(2 + i // 2):
        w = 14.0 / (2 + i // 2); z = 1 + k * w
        s.both(15.5, 2, z + 0.5, 17, 12.5 + 0.3 * i, z + w - 0.5, 'hull', side='right').both(15.5, 4.5 + i, z + 0.2, 17.3, 5.7 + i, z + w - 0.2, 'trim', side='right')
    return s


def pantry(i, n):  # shelves of round lids
    s, across = shell(('F0EDE4', '4FA08A', '4C5A58', 'A0FFE0')), 2 + (i + 1) // 3
    for r in range(1 + min(2, (i + 1) // 2)):
        for k in range(across):
            w = 13.0 / across; z = 1.5 + k * w; y = 2.2 + r * 3.7
            s.both(15.5, y, z + 0.5, 16.3, y + 3, z + w - 0.5, 'trim' if (r + k) % 2 else 'engine', side='right')
    return s


def barrow_vault(i, n):  # the crate under a lead-grey hood
    s = barrow(0, 1)
    s.skin = ('A9ADB2', 'D08A3A', '3E4248', 'FFD65A')
    s.both(15.8, 4, 3, 16.8, 12.5, 13, 'engine', side='right').both(16.8, 7.4, 5, 17.1, 8.6, 11, 'trim', side='right')
    return s.add(3, 14, 3, 13, 15.2, 13, 'engine', side='up')


def pannier_vault(i, n):  # bags buttoned under grey flaps
    s = pannier(i, n)
    s.skin = ('A8A89C', '66704E', '45413A', 'FFE08A')
    s.both(17, 11, 1.5, 17.5, 13.6, 14.5, 'engine', side='right').both(15.5, 13, 1.5, 17, 14, 14.5, 'engine', side='right')
    return s.add(3, 14, 3, 13, 15.2, 13, 'engine', side='up')


def creel_vault(i, n):  # the ribs again, with a slatted grey lid
    s = creel(i, n)
    s.skin = ('AEA995', '6E5E44', '46423A', 'BFF08A')
    for z in (2.5, 6.8, 11.1): s.add(2.5, 14, z, 13.5, 15.2, z + 2.6, 'engine', side='up')
    return s.both(16.3, 5.5, 5.5, 17, 10.5, 10.5, 'engine', side='right').both(17, 7.4, 7.4, 17.3, 8.6, 8.6, 'glow', side='right')


def coffer_vault(i, n):  # the strongbox with a wheel on its door
    s = shell(('8E98A2', '3E6A8C', '2E343E', '8AD8FF'))
    s.both(15.5, 1.5, 1.5, 16.6, 13.5, 14.5, 'engine', side='right').both(16.6, 6.6, 4, 17.2, 8.4, 12, 'trim', side='right').both(16.6, 3.5, 7.1, 17.2, 11.5, 8.9, 'trim', side='right')
    return s.both(16.6, 11.8, 2.5, 16.9, 12.6, 13.5, 'glow', side='right')


# ---- equipment -----------------------------------------------------------------------------------------------------

def baffle(i, n):  # ribbed ears on a drum, a pair for each mark
    s = Shape(['down'], None, ('DADDD8', '4E7A66', '3A4442', '9CFFC8'))
    s.add(3, 0, 3, 13, 2, 13, 'engine').add(5, 2, 5, 11, 5, 11, 'hull').add(6, 5, 6, 10, 5.6, 10, 'glow')
    for k in range(i + 1):
        z = 8 + (k - i / 2) * 4.5
        s.both(11, 2.6, z - 1.4, 12.5, 4.4, z + 1.4, 'engine').both(12.5, 1.6, z - 1.8, 13.6, 7.5, z + 1.8, 'trim').both(13.6, 2.6, z - 1, 14.2, 6.6, z + 1, 'hull')
    return s


def grounding(i, n):  # a copper net over a low back
    s = Shape(['down'], None, ('C8C4BA', 'C87A3E', '4A443C', '8AE0FF'))
    s.add(1.5, 0, 1.5, 14.5, 2, 14.5, 'hull').add(3, 2, 3, 13, 3.2, 13, 'engine')
    for k in range(4):
        a = 2 + k * 3.7
        s.add(a, 2, 1, a + 0.9, 3.9, 15, 'trim').add(1, 2, a, 15, 3.7, a + 0.9, 'trim')
    for x in (1.2, 13.4):
        for z in (1.2, 13.4): s.add(x, 2, z, x + 1.4, 6, z + 1.4, 'engine').add(x + 0.2, 6, z + 0.2, x + 1.2, 6.8, z + 1.2, 'glow')
    return s


def chaff(i, n):  # seed heads in a rack, ready to fly
    s = Shape(['down'], None, ('E6E0CC', 'B8483A', '4C463E', 'FFD88A'))
    s.add(2, 0, 2, 14, 2, 14, 'engine')
    for x in (2.6, 6.4, 10.2):
        for z in (2.6, 6.4, 10.2): s.add(x, 2, z, x + 3.2, 5.5, z + 3.2, 'hull').add(x + 0.5, 5.5, z + 0.5, x + 2.7, 6.6, z + 2.7, 'trim').add(x + 1.2, 6.6, z + 1.2, x + 2, 7.4, z + 2, 'engine')
    return s


def seed_reactor(i, n):  # one bright seed held in a small husk
    s = Shape(FBU + ['down'], None, ('EDE6D2', '7E9A4E', '4A4A3C', 'E6FF7A'))
    s.add(2, 0, 2, 14, 2, 14, 'engine').add(6, 5, 4.5, 10, 10, 11.5, 'core').add(5, 2, 5, 11, 5, 11, 'hull')
    s.both(10.4, 2, 3.5, 12, 11, 12.5, 'hull').both(12, 3, 5, 13, 9, 11, 'trim')
    for z in (1.5, 13): s.add(4, 2, z, 12, 9, z + 1.5, 'trim')
    return s.add(4, 11, 3.5, 12, 12.4, 12.5, 'hull').add(6, 12.4, 6, 10, 16, 10, 'engine')


def outrigger(i, n):  # an open box of struts with a pad on every side
    s = Shape(ALL, None, ('D8D8D2', '5A7FA0', '464A54', '78DCFF'))
    for a in (3, 11):
        for b in (3, 11): s.add(a, b, 3, a + 2, b + 2, 13, 'hull').add(a, 5, b, a + 2, 11, b + 2, 'hull').add(5, a, b, 11, a + 2, b + 2, 'hull')
    s.add(6, 6, 0, 10, 10, 16, 'engine').add(6, 0, 6, 10, 16, 10, 'engine').add(0, 6, 6, 16, 10, 10, 'engine')
    for lo, hi in ((0, 1), (15, 16)): s.add(4, 4, lo, 12, 12, hi, 'trim').add(lo, 4, 4, hi, 12, 12, 'trim').add(4, lo, 4, 12, hi, 12, 'trim')
    return s


# ---- landing gear --------------------------------------------------------------------------------------------------

def stilt(i, n):
    s, r = Shape(['up'], skin=('E8E8E2', '6FA0B8', '464A54', '78DCFF')), 1 + 0.5 * i
    s.add(8 - r, 6.5, 8 - r, 8 + r, 16, 8 + r, 'engine', 'gear').add(8 - 2.2 * r, 5.5, 8 - 2.2 * r, 8 + 2.2 * r, 6.5, 8 + 2.2 * r, 'trim', 'gear')
    return s.add(8 - 2 * r - 1, 14, 8 - 2 * r - 1, 9 + 2 * r, 16, 9 + 2 * r, 'trim')


def cat_paw(i, n):
    s = Shape(['up'], skin=('F0E6D8', 'D07A90', '5A4650', 'FFB0D0'))
    s.add(6, 8, 5, 10, 16, 9, 'engine', 'gear').add(4, 6, 4, 12, 8.5, 11, 'engine', 'gear')
    for x in (4, 6.9, 9.8): s.add(x, 5.6, 11, x + 2.2, 7.6, 13.5, 'trim', 'gear')
    return s.add(4.5, 13.5, 3.5, 11.5, 16, 10.5, 'hull')


def anvil_gear(i, n):
    s, w = Shape(['up'], skin=('B8BCC2', 'C8923A', '3C3F46', 'FFB04A')), 4 + 1.1 * i
    s.add(8 - w / 2, 8, 8 - w / 2, 8 + w / 2, 16, 8 + w / 2, 'engine', 'gear').add(8 - w, 5.5, 8 - w, 8 + w, 8, 8 + w, 'engine', 'gear')
    s.add(8 - w + 0.6, 8, 8 - w + 0.6, 8 + w - 0.6, 8.8, 8 + w - 0.6, 'trim', 'gear')
    return s.add(8 - w * 0.8, 13, 8 - w * 0.8, 8 + w * 0.8, 16, 8 + w * 0.8, 'hull')


def sandpiper(i, n):
    s, out = Shape(['up'], skin=('ECE8DA', '8A9A6A', '6A6A5A', 'E0FF9A')), 2.6 + 0.9 * i
    for sx in (-1, 1):
        x = 8 + sx * out
        s.add(x - 0.7, 6, 7.2, x + 0.7, 15, 8.8, 'engine', 'gear').add(x - 1.2, 5.2, 5 - 0.4 * i, x + 1.2, 6, 11 + 0.4 * i, 'trim', 'gear')
    if i > 1: s.add(8 - out, 10, 7.4, 8 + out, 11, 8.6, 'trim', 'gear')
    return s.add(8 - out - 1.2, 14, 5, 8 + out + 1.2, 16, 11, 'hull')


def pin(i, n):
    s, legs = Shape(['up'], skin=('F2F2F0', '9A8AD0', '50506A', 'C8B0FF')), [(8, 8)] if i == 0 else [(4.5, 8), (11.5, 8)] if i == 1 else [(4, 4), (12, 4), (4, 12), (12, 12)]
    for x, z in legs: s.add(x - 0.8, 7, z - 0.8, x + 0.8, 15, z + 0.8, 'engine', 'gear').add(x - 1.6, 5.4, z - 1.6, x + 1.6, 7, z + 1.6, 'trim', 'gear').add(x - 1, 9.5, z - 1, x + 1, 10.1, z + 1, 'glow', 'gear')
    return s.add(3 if i else 5, 14, 3 if i > 1 else 5, 13 if i else 11, 16, 13 if i > 1 else 11, 'trim')


# ---- bay doors and collars: the way out is on the right ------------------------------------------------------------

SIDES = ['back', 'front', 'left', 'up', 'down']


def door(skin, z0, z1, high, ramp, extra):
    s = shell(skin)
    s.join, s.open = SIDES, 'right'
    s.add(15.5, 2, z0, 16, high, z1, 'engine').add(16, 0.5, z0 + 0.5, 27.5 + ramp, 1.6, z1 - 0.5, 'engine', 'ramp', HINGE)
    extra(s)
    return s


def drawbridge(i, n):
    return door(('D8CFC0', '7A5638', '4A4038', 'FFC87A'), 3, 13, 12.5, 0.8, lambda s: [s.add(15.5, 12.5, 2, 16.6, 13.6, 14, 'trim'), s.add(16, 9, 3.2, 16.4, 12.4, 3.8, 'trim'), s.add(16, 9, 12.2, 16.4, 12.4, 12.8, 'trim')])


def long_tongue(i, n):
    return door(('F0EAEA', 'D05A6A', '5A3A44', 'FF9AB0'), 5, 11, 11, 1.0, lambda s: [s.add(17, 1.6, 7.2, 27.5, 1.9, 8.8, 'glow', 'ramp', HINGE), s.add(15.5, 11, 4, 16.3, 12, 12, 'trim')])


def broad_step(i, n):
    return door(('E4E4DC', '5A8A5A', '4A544A', 'B0FFA0'), 1.5, 14.5, 12, 1.0, lambda s: [s.add(17, 1.6, 2.5, 18, 2, 13.5, 'trim', 'ramp', HINGE), s.add(22, 1.6, 2.5, 23, 2, 13.5, 'trim', 'ramp', HINGE), s.add(15.5, 12, 1, 16.8, 12.8, 15, 'hull')])


def foreman(i, n):
    return door(('C4C8CC', 'E0A030', '3E4248', 'FFD040'), 2.5, 13.5, 12.5, 0.9, lambda s: [s.add(15.5, 1, 0.8, 16.8, 13.6, 2.4, 'trim'), s.add(15.5, 1, 13.6, 16.8, 13.6, 15.2, 'trim'), s.add(15.5, 12.6, 6, 16.6, 13.8, 10, 'glow')])


def velvet(i, n):
    return door(('EFE6D6', '7A2E3E', '4E3038', 'FFD6A0'), 4, 12, 12, 1.0, lambda s: [s.add(16.5, 1.6, 5.5, 28, 1.9, 10.5, 'trim', 'ramp', HINGE), s.add(15.5, 3, 2.6, 16.2, 11, 3.4, 'glow'), s.add(15.5, 3, 12.6, 16.2, 11, 13.4, 'glow')])


def collar(skin, r, depth, reach, sides):
    s, out = shell(skin, wide=14), {'do': 'slide', 'on': 'collar', 'axis': 'x', 'to': reach}
    s.join, s.open = SIDES, 'right'
    s.boxes[0][0] = 0.5
    s.boxes[1][3] = 12.5
    s.add(14, 7.5 - r - 0.5, 8 - r - 0.5, 15.5, 7.5 + r + 0.5, 8 + r + 0.5, 'engine')
    s.add(15.5, 7.5 - r, 8 - r, 15.5 + depth, 7.5 - r + 1.5, 8 + r, 'trim', out).add(15.5, 6 + r, 8 - r, 15.5 + depth, 7.5 + r, 8 + r, 'trim', out)
    s.add(15.5, 9 - r, 8 - r, 15.5 + depth, 6 + r, 9.5 - r, 'trim', out).add(15.5, 9 - r, 6.5 + r, 15.5 + depth, 6 + r, 8 + r, 'trim', out)
    s.add(15.5, 9 - r, 9.5 - r, 15.75, 6 + r, 6.5 + r, 'glow', {'do': 'glow', 'on': 'collar', 'from': 0.5, 'to': 1})
    for z in ([0.6, 13.9] if sides else []): s.add(14, 3, z, 15.3, 12, z + 1.5, 'trim')
    return s


def handclasp(i, n):
    """One that stands on a roof and opens upward."""
    s, out = Shape(['down'], 'up', ('E8E8E2', '5AA0A0', '464A54', '78FFE0')), {'do': 'slide', 'on': 'collar', 'axis': 'y', 'to': 2}
    s.add(1, 0, 1, 15, 2.5, 15, 'trim').add(2, 2.5, 2, 14, 5.5, 14, 'hull').add(3, 5.5, 3, 13, 6, 13, 'engine')
    s.add(3, 6, 3, 13, 7.6, 4.5, 'trim', out).add(3, 6, 11.5, 13, 7.6, 13, 'trim', out).add(3, 6, 4.5, 4.5, 7.6, 11.5, 'trim', out).add(11.5, 6, 4.5, 13, 7.6, 11.5, 'trim', out)
    s.add(4.5, 6, 4.5, 11.5, 6.3, 11.5, 'glow', {'do': 'glow', 'on': 'collar', 'from': 0.5, 'to': 1})
    for x in (3, 7.2, 11.4): s.add(x, 3.2, 14, x + 1.6, 4.8, 14.6, 'glow').add(x, 3.2, 1.4, x + 1.6, 4.8, 2, 'glow')
    return s


# ---- power and flight ------------------------------------------------------------------------------------------------
# These have marks in every class, so they take their mark's class too: 0, 1 or 2.

BURN = {'do': 'pulse', 'on': 'load', 'from': 0.8, 'to': 0.5}


def pulseheart(i, n, c):  # one great beating core in a cage
    s = Shape(skin=('E6E2DA', 'B8503C', '4C4246', 'FF7A5A')).add(3, 2.5, 3, 13, 12.5, 13, 'core', BURN)
    for x in (2, 12.2): s.add(x, 1.5, 1.5, x + 1.8, 13.5, 3.3, 'engine').add(x, 1.5, 12.7, x + 1.8, 13.5, 14.5, 'engine')
    s.add(1.5, 0, 1.5, 14.5, 1.5, 14.5, 'engine').add(1.5, 13.5, 1.5, 14.5, 15, 14.5, 'trim')
    return s.add(5, 15, 5, 11, 15.8, 11, 'hull', side='up')


def knot(i, n, c):  # crossed bars tied round a small light
    s = Shape(skin=('EDE6D0', '6E8E54', '4A5240', 'C8FF8A')).add(5, 5, 5, 11, 11, 11, 'core', BURN)
    s.add(6.4, 1, 1.5, 9.6, 4.6, 14.5, 'engine').add(1.5, 6.4, 6.4, 5, 9.6, 14.6, 'trim').add(11, 6.4, 1.4, 14.5, 9.6, 9.6, 'trim')
    s.add(1.4, 11.4, 6.4, 14.6, 14.5, 9.6, 'engine').add(1.5, 1, 6, 6.4, 6.4, 10, 'engine').add(9.6, 1, 6, 14.5, 6.4, 10, 'engine')
    return s.add(5.5, 4.5, 1, 10.5, 11.5, 4.5, 'trim').add(5.5, 4.5, 11.5, 10.5, 11.5, 15, 'trim').add(3, 0, 3, 13, 1, 13, 'hull')


def lanternwell(i, n, c):  # a glass well with the light at its foot
    s = Shape(skin=('F4F2EA', 'C8A24A', '505A66', 'FFE28A')).add(3.5, 2, 3.5, 12.5, 13, 12.5, 'glass').add(5.5, 2.2, 5.5, 10.5, 9, 10.5, 'core', BURN)
    s.add(1, 0, 1, 15, 2, 15, 'hull').add(1.5, 13, 1.5, 14.5, 15, 14.5, 'hull')
    for x, z in ((1.8, 1.8), (12.4, 1.8), (1.8, 12.4), (12.4, 12.4)): s.add(x, 2, z, x + 1.8, 13, z + 1.8, 'trim')
    return s


def pinlock(i, n, c):  # a closed drum held by pins
    s = Shape(skin=('DDE4E8', '8A78C8', '4A4C66', 'C0A8FF')).add(2.5, 2.5, 1.5, 13.5, 13.5, 14.5, 'engine')
    for z in (3, 7.2, 11.4): s.add(1.5, 5, z, 14.5, 11, z + 1.6, 'core', BURN)
    for x in (4, 10.4): s.add(x, 13.5, 4, x + 1.6, 15.8, 5.6, 'trim', side='up').add(x, 13.5, 10.4, x + 1.6, 15.8, 12, 'trim', side='up')
    return s.add(2, 2, 0.2, 14, 14, 1.5, 'trim').add(2, 2, 14.5, 14, 14, 15.8, 'trim').add(4, 0, 3, 12, 2.5, 13, 'hull')


def longcoil(i, n, c):  # one coil from end to end
    s = Shape(skin=('E8E8EC', '3E8AA8', '3C4A56', '6AE8FF')).add(5.5, 5.5, 0.5, 10.5, 10.5, 15.5, 'core', BURN)
    for k in range(5): s.add(3, 3, 1.2 + 2.8 * k, 13, 13, 2.6 + 2.8 * k, 'engine' if k % 2 else 'trim')
    return s.add(4, 0.5, 1, 12, 3, 15, 'hull').add(6, 13, 2, 10, 14, 14, 'hull')


def stormjar(i, n, c):  # a stout jar with a lid and a storm in its windows
    s = Shape(skin=('E2E0D4', '4A6AB0', '3E4458', '9AB8FF')).add(1.5, 1.5, 1.5, 14.5, 12, 14.5, 'engine').add(3, 12, 3, 13, 14, 13, 'trim').add(5, 14, 5, 11, 15.8, 11, 'hull', side='up')
    s.both(14.5, 3.5, 4, 15.2, 10.5, 12, 'core', BURN, side='right').add(4, 3.5, 14.5, 12, 10.5, 15.2, 'core', BURN, side='front')
    return s.add(1, 0, 1, 15, 1.5, 15, 'trim')


def brightseed(i, n, c):  # an open pod round a bright seed, fed hard
    s = Shape(skin=('F2EAD8', 'E07A3A', '5A4638', 'FFB84A')).add(4, 4, 2.5, 12, 12, 13.5, 'core', BURN)
    s.both(12.5, 2.5, 2, 15.2, 13.5, 14, 'hull', side='right').add(3, 1, 1.5, 13, 3, 14.5, 'engine').add(3, 13, 1.5, 13, 15, 14.5, 'engine')
    for z in (0.6, 13.4): s.add(4.5, 5, z, 11.5, 11, z + 2, 'trim')
    return s


def vice(i, n, c):  # two jaws on a slab of light
    s = Shape(skin=('C2C6CC', 'D0A040', '34383F', 'FFD060')).add(1, 1, 1, 15, 5.5, 15, 'engine').add(1, 10.5, 1, 15, 15, 15, 'engine')
    s.add(2.5, 5.5, 2.5, 13.5, 10.5, 13.5, 'core', BURN).both(13.4, 4.5, 6.2, 15.5, 11.5, 9.8, 'trim', side='right')
    return s.add(6.2, 4.5, 13.4, 9.8, 11.5, 15.5, 'trim', side='front').add(6.2, 4.5, 0.5, 9.8, 11.5, 2.6, 'trim', side='back')


def shearwater(i, n, c):  # a long white hull with lit gills
    s = Shape(skin=('F6F8FA', '3A9A9A', '46525C', '7AFFE8')).add(2, 3, 0.5, 14, 13, 15.5, 'hull').add(4, 1, 1.5, 12, 15, 14.5, 'engine')
    for z in (2.5, 5.6, 8.7, 11.8): s.both(14, 4.5, z, 14.9, 11.5, z + 1.6, 'core', BURN, side='right')
    return s.add(3, 15, 4, 13, 15.8, 12, 'trim', side='up')


def vice_heavy(i, n, c):  # the vice, armoured
    s = vice(i, n, c)
    s.skin = ('A8ACB2', 'B04030', '2C2F36', 'FF9A50')
    for z in (0.4, 13.2): s.both(12.6, 0.4, z, 15.6, 15.6, z + 2.4, 'hull')
    return s.add(4, 15, 4, 12, 16.2, 12, 'hull', side='up')


def bell(x, y, r, z0, z1, wall, mat, corners):
    """One ring of a nozzle, eight-sided on a big one."""
    c, w = (0.3 * r if corners else 0), wall
    out = [[x - r + c, y + r - w, x + r - c, y + r], [x - r + c, y - r, x + r - c, y - r + w], [x - r, y - r + max(c, w), x - r + w, y + r - max(c, w)], [x + r - w, y - r + max(c, w), x + r, y + r - max(c, w)]]
    if corners:
        for sx in (-1, 1):
            for sy in (-1, 1):
                a, b = sorted((x + sx * (r - 0.36 * c), x + sx * (r - c - 0.3 * w))), sorted((y + sy * (r - 0.36 * c), y + sy * (r - c - 0.3 * w)))
                out.append([a[0], b[0], a[1], b[1]])
    return [[a, b, z0, d, e, z1, mat] for a, b, d, e in out]


def nozzles(s, at):
    """Closes an engine's back when something is behind it, and gives it bells and flames when nothing is: at has (x, y, radius)."""
    s.join, s.open, s.jets = ['front', 'left', 'right', 'up', 'down'], 'back', at
    return s


def burning(s, long_):
    """The nozzles of an engine this many cells long: on a longer one they stand clear of the casing, inside the first cell."""
    bells, back = [], 0 if long_ == 1 else 7.5
    if back:  # the casing starts where the nozzles end
        draw = lambda v: back + v * (16 * long_ - back) / (16 * long_)
        for b in s.boxes: b[2], b[5] = round(draw(b[2]), 2), round(draw(b[5]), 2)
    throttle = lambda a, b: {'do': 'glow', 'on': 'throttle', 'from': a, 'to': b}
    for x, y, r in s.jets:
        big, wall = r >= 3.5, 0.8 if r < 3.5 else 1
        s.add(x - r + 1, y - r + 1, back, x + r - 1, y + r - 1, back + 1, 'glow', throttle(0.55, 1))
        if back:  # throat, gimbal ring, three widening rings and a lip
            for f, z0, z1, m in ((0.66, 5.6, 7.5, 'engine'), (0.8, 5, 5.6, 'trim'), (0.78, 3.4, 5, 'engine'), (0.89, 1.6, 3.4, 'engine'), (1, 0, 1.6, 'engine'), (1.04, -0.6, 0, 'trim')): bells += bell(x, y, r * f, z0, z1, wall, m, big)
            for dx, dy in ((r, 0), (-r, 0), (0, r), (0, -r)): bells.append([x + dx - (0.4 if dx <= 0 else 0) - (0.4 if dx < 0 else 0), y + dy - (0.4 if dy <= 0 else 0) - (0.4 if dy < 0 else 0), 0.4, x + dx + (0.4 if dx >= 0 else 0) + (0.4 if dx > 0 else 0), y + dy + (0.4 if dy >= 0 else 0) + (0.4 if dy > 0 else 0), 5.4, 'trim'])
        else:
            for f, z0, z1, m in ((0.88, 0.2, 1.5, 'engine'), (1, -1.1, 0.2, 'engine'), (1.04, -1.5, -1.1, 'trim')): bells += bell(x, y, r * f, z0, z1, wall, m, big)
        w, tail = r - 0.35, 0 if back else -1.5
        bells.append([x - 0.35, y - r + 1, tail, x + 0.35, y + r - 1, tail + 1.4, 'engine', {'do': 'swing', 'on': 'turn', 'axis': 'y', 'at': [x, y, tail + 1.4], 'to': 28}])
        for q, on, z, a, b in ((0.62, 'throttle', -4.6 * r - 3, 0.35, 0.5), (0.34, 'throttle', -2.7 * r - 1.5, 0.66, 0.95), (0.5, 'boost', -8 * r - 6, 0.42, 0.6)):
            bells.append([x - w * q, y - w * q, round(z, 2), x + w * q, y + w * q, back + 0.1, 'flame', {'do': 'stretch', 'on': on, 'axis': '-z', 'to': 1},
                          {'do': 'glow', 'on': on, 'from': a, 'to': b}, {'do': 'flicker', 'on': 'throttle' if on == 'throttle' else 'boost', 'to': 0.3}])
    return s.when(['back'], 'open', [[round(v, 3) if isinstance(v, float) else v for v in b] for b in bells])


def skimmer(i, n, c):  # one flat wide nozzle under a low back
    s = Shape(skin=('EDEDE6', '4A8AC0', '464E5A', '7ACCFF')).add(1, 3, 3.5, 15, 11.5 + c, 16, 'hull').add(1.8, 4, 1, 14.2, 10.5, 3.5, 'engine')
    s.add(4, 11.5 + c, 6, 12, 13 + c, 15, 'trim', side='up')
    for k in range(1 + c): s.both(15, 5 + 2.2 * k, 5, 15.8, 6.2 + 2.2 * k, 14, 'trim', side='right')
    return nozzles(s, [(4.8, 7.2, 2.9), (11.2, 7.2, 2.9)])


def marlin(i, n, c):  # one big bell with fins, all push
    s, r = Shape(skin=('E2DED6', 'B83A34', '3E3E46', 'FFA060')), 4.6 + 0.9 * c
    s.add(8 - r - 0.6, 8 - r - 0.6, 5, 8 + r + 0.6, 8 + r + 0.6, 16, 'engine').add(8 - r, 8 - r, 1, 8 + r, 8 + r, 5, 'engine')
    s.add(7, 8 + r + 0.6, 3, 9, 15.8, 14, 'trim', side='up').both(8 + r + 0.6, 7, 3, 15.8, 9, 14, 'trim', side='right')
    return nozzles(s.add(8 - r - 1, 8 - r - 1, 10, 9 + r, 9 + r, 13, 'hull'), [(8, 8, r)])


def dayfly(i, n, c):  # small swivelling nozzles on a light frame
    s = Shape(skin=('F2F2EC', '8AB04A', '56604E', 'D0FF7A')).add(6, 5.5, 3, 10, 10.5, 16, 'hull').add(3, 7, 6, 13, 9, 13, 'trim')
    at = [(3.6, 8), (12.4, 8)] if c < 1 else [(3.4, 3.8), (12.6, 3.8), (3.4, 12.2), (12.6, 12.2)]
    r = 2.6
    for x, y in at: s.add(x - r, y - r, 1, x + r, y + r, 11, 'engine').add(x - r + 0.6, y - r + 0.6, 11, x + r - 0.6, y + r - 0.6, 13, 'hull')
    if c: s.both(2.6, 5, 5, 4.2, 11, 9, 'trim')
    return nozzles(s, [(x, y, r) for x, y in at])


def pearl(i, n, c):  # smooth white shells, no fins
    s, r = Shape(skin=('FAF8F4', 'D8C4B0', '7A7078', 'FFD0E8')), 4 + 0.6 * c
    s.add(2.5 - 0.6 * c, 2.5 - 0.6 * c, 4, 13.5 + 0.6 * c, 13.5 + 0.6 * c, 14, 'hull').add(3.5, 3.5, 14, 12.5, 12.5, 16, 'hull').add(8 - r - 0.5, 8 - r - 0.5, 1, 8.5 + r, 8.5 + r, 4, 'trim')
    s.add(4.5, 13.5 + 0.6 * c, 6, 11.5, 14.3 + 0.6 * c, 12, 'glow', {'do': 'glow', 'on': 'throttle', 'from': 0.4, 'to': 1}, side='up')
    return nozzles(s, [(8, 8, r)])


def harrier(i, n, c):  # three nozzles in a claw
    s = Shape(skin=('B4BAC0', 'E0A030', '363C44', '9ADCFF')).add(2, 2, 5, 14, 14, 16, 'engine').add(1, 9, 3, 15, 15, 12, 'hull').both(12, 1, 3, 15.2, 9, 12, 'trim', side='right')
    return nozzles(s.add(5, 5, 1, 11, 13, 5, 'engine'), [(4.4, 5, 3), (11.6, 5, 3), (8, 11.4, 3)])


SPOOL = {'do': 'glow', 'on': 'spool', 'from': 0.6, 'to': 1}
WHIRL = {'do': 'spin', 'on': 'spool', 'to': 24}


def slipstone(i, n, c):  # a polished stone held in a slim cradle
    s, r = Shape(skin=('EAF0F2', '4A7A9A', '3C4854', '8AF0FF')), 3.6 + 0.8 * c
    s.add(8 - r, 8 - r, 2, 8 + r, 8 + r, 14, 'glow', SPOOL, WHIRL).add(8 - r * 0.7, 8 - r * 0.7, 0.5, 8 + r * 0.7, 8 + r * 0.7, 15.5, 'engine')
    for z in (3, 11): s.add(1.5, 1.5, z, 14.5, 3, z + 2, 'trim').both(13, 3, z, 14.5, 13, z + 2, 'trim').add(1.5, 13, z, 14.5, 14.5, z + 2, 'trim')
    return s.add(3, 0.3, 2, 13, 1.5, 14, 'hull')


def farstep(i, n, c):  # a stair of plates, each wider than the last
    s = Shape(skin=('DCD6C8', '7A5AA8', '444050', 'C89AFF'))
    for k in range(3 + c): s.add(5 - 1.1 * k * 3 / (3 + c), 5 - 1.1 * k * 3 / (3 + c), 1 + 12.0 * k / (3 + c), 11 + 1.1 * k * 3 / (3 + c), 11 + 1.1 * k * 3 / (3 + c), 1 + 12.0 * (k + 0.6) / (3 + c), 'trim' if k % 2 else 'hull')
    return s.add(6, 6, 0.4, 10, 10, 15.6, 'glow', SPOOL, WHIRL).add(2, 2, 13, 14, 14, 15, 'engine').add(4, 0.3, 3, 12, 2, 13, 'engine')


def bellows(i, n, c):  # folded leather that fills
    s = Shape(skin=('E4D4B8', 'A0603A', '5C4032', 'FFC070'))
    for k in range(4 + c):
        w = 12.0 / (4 + c); z = 2 + k * w
        s.add(2, 2, z, 14, 14, z + w * 0.55, 'engine').add(3.2, 3.2, z + w * 0.55, 12.8, 12.8, z + w, 'glow', SPOOL)
    return s.add(1.4, 1.4, 0.4, 14.6, 14.6, 2, 'trim').add(1.4, 1.4, 14, 14.6, 14.6, 15.6, 'trim').add(6, 14, 4, 10, 15.4, 12, 'hull', side='up')


def thimble(i, n, c):  # as small as a drive gets
    s, r = Shape(skin=('F0EEE8', '5AA880', '4A5852', '9AFFC8')), 3 + 0.7 * c
    s.add(8 - r - 0.8, 2, 8 - r - 0.8, 8.8 + r, 4, 8.8 + r, 'engine').add(8 - r, 4, 8 - r, 8 + r, 10 + c, 8 + r, 'hull').add(8 - r - 0.3, 6, 8 - r - 0.3, 8.3 + r, 7.6, 8.3 + r, 'glow', SPOOL)
    return s.add(8 - r + 1, 10 + c, 8 - r + 1, 7 + r, 11.5 + c, 7 + r, 'trim').add(4, 0, 4, 12, 2, 12, 'trim')


def vigil_drive(i, n, c):  # a watch lamp in a guard's frame
    s = Shape(skin=('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0')).add(4.5, 4.5, 2, 11.5, 11.5, 14, 'glow', SPOOL, WHIRL)
    for x in (1.5, 12.5):
        for y in (1.5, 12.5): s.add(x, y, 0.5, x + 2, y + 2, 15.5, 'hull')
    for z in (0.8, 13.6): s.add(1.5, 1.5, z, 14.5, 14.5, z + 1.4, 'trim')
    return s.add(3.5, 3.5, 6.5, 12.5, 12.5, 9.5, 'engine')


LIT = {'do': 'glow', 'on': 'shield', 'from': 0.45, 'to': 1}
TURNS = {'do': 'spin', 'on': 'shield', 'axis': 'y', 'to': 5}


def dish(skin):
    return Shape(['back', 'front', 'left', 'right', 'down'], skin=skin)


def palisade(i, n, c):  # a ring of stakes round a light
    s, h = dish(('E6E2D6', '8A6A44', '564A3E', 'A8E0FF')).add(1.5, 0, 1.5, 14.5, 2, 14.5, 'engine'), 7 + 1.6 * c
    for x, z in ((2, 2), (7, 2), (12, 2), (2, 7), (12, 7), (2, 12), (7, 12), (12, 12)): s.add(x, 2, z, x + 2, h if (x + z) % 2 else h + 1.4, z + 2, 'trim')
    return s.add(5, 2, 5, 11, h - 0.5, 11, 'glow', LIT)


def tortoise(i, n, c):  # a stepped shell
    s = dish(('8E9A6E', '5E6A44', '40463A', 'C8FF9A')).add(0.8, 0, 0.8, 15.2, 2.5, 15.2, 'engine').add(1.6, 2.5, 1.6, 14.4, 5 + c, 14.4, 'hull')
    s.add(3.4, 5 + c, 3.4, 12.6, 7.4 + 1.6 * c, 12.6, 'hull').add(5.4, 7.4 + 1.6 * c, 5.4, 10.6, 9 + 2 * c, 10.6, 'trim')
    for x in (3, 7.2, 11.4): s.add(x, 3, 14.4, x + 1.6, 4.6, 15, 'glow', LIT, side='front')
    return s.both(14.4, 3, 4, 15, 4.6, 12, 'glow', LIT, side='right')


def glance(i, n, c):  # a thin tilted mirror on a stalk
    s = dish(('F4F6F8', '9AB4C4', '55606A', '9AF4FF')).add(5, 0, 5, 11, 1.5, 11, 'trim').add(7, 1.5, 7, 9, 6 + c, 9, 'engine')
    for k in range(2 + c): s.add(3 + 0.8 * k, 5 + c + 1.8 * k, 7 - 0.6 * k, 13 - 0.8 * k, 6 + c + 1.8 * k, 9 + 0.6 * k, 'glow' if k % 2 else 'hull', *([LIT] if k % 2 else []), TURNS)
    return s


def moonshell(i, n, c):  # a round pearl in an open shell
    s, r = dish(('F0EAF4', 'B09AD0', '5A5268', 'E8C8FF')), 3 + 0.6 * c
    s.add(2, 0, 2, 14, 1.6, 14, 'trim').add(8 - r, 2.4, 8 - r, 8 + r, 2.4 + 2 * r, 8 + r, 'glow', LIT, TURNS).add(5, 1.6, 5, 11, 2.4, 11, 'engine')
    s.both(12, 1.6, 3, 13.6, 7 + c, 13, 'hull').both(13.6, 1.6, 5, 14.8, 5 + c, 11, 'hull', side='right')
    return s.add(4, 1.6, 2, 12, 8 + c, 3.4, 'hull')


def greenshell(i, n, c):  # a leaf-green plate over its light
    s = dish(('DCE8D0', '4A9A5A', '3E5244', '8AFFA0')).add(1.5, 0, 1.5, 14.5, 2.5, 14.5, 'engine').add(3.5, 2.5, 3.5, 12.5, 6, 12.5, 'glow', LIT)
    s.add(2, 6, 2, 14, 7.6, 14, 'trim').add(4, 7.6, 4, 12, 9, 12, 'trim').add(7, 9, 3, 9, 9.8, 13, 'hull')
    for x, z in ((2, 2), (12, 2), (2, 12), (12, 12)): s.add(x, 2.5, z, x + 2, 6, z + 2, 'hull')
    return s


def vigil_ward(i, n, c):  # a guard's lamp between two shields
    s = dish(('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0')).add(2, 0, 2, 14, 2, 14, 'engine').add(5.5, 2, 5.5, 10.5, 9, 10.5, 'glow', LIT).add(5, 9, 5, 11, 10.5, 11, 'trim')
    return s.both(12, 2, 3, 13.6, 10, 13, 'trim').both(13.6, 3, 4.5, 14.4, 8.5, 11.5, 'hull', side='right')


# ---- weapons -------------------------------------------------------------------------------------------------------
# A maker has a skin and a housing, and each style of gun its barrels, so a gun reads as both. What is marked "gun" turns
# after its pilot's eye. The housing stays inside z 11, the barrels run out of the open front.

FLASH = {'do': 'glow', 'on': 'fire', 'from': 0.55, 'to': 1}
GUN = ['back', 'left', 'right', 'up', 'down']


def housing(line, c):
    s, w = Shape(GUN, 'front', GUNS[line][0]), 0.5 * c
    x0, x1 = 3.5 - w, 12.5 + w
    s.add(6, 1, 3, 10, 14, 8, 'engine')  # the post it hangs or stands on
    form = GUNS[line][1]
    if form == 'long': s.add(x0 + 1, 4, 0.5, x1 - 1, 10, 11, 'hull').add(x0, 5.5, 1.5, x1, 8.5, 9, 'trim')
    elif form == 'block': s.add(x0 - 1, 2.5, 1, x1 + 1, 11.5, 10, 'engine').add(x0 - 1.6, 8.5, 2, x1 + 1.6, 11, 8, 'hull')
    elif form == 'rib':
        s.add(x0, 3.5, 1, x1, 10.5, 10, 'engine')
        for z in (1.6, 4.6, 7.6): s.add(x0 - 0.8, 2.8, z, x1 + 0.8, 11.2, z + 1.4, 'trim')
    elif form == 'fin': s.add(x0, 4, 1, x1, 10, 10.5, 'hull').both(x1, 6, 1, x1 + 2, 8, 7, 'trim').add(7, 10, 1, 9, 13.5, 7, 'trim')
    elif form == 'pod': s.add(x0, 3, 2, x1, 11, 9, 'hull').add(x0 + 1.4, 4, 0.6, x1 - 1.4, 10, 10.8, 'hull').add(x0 - 0.4, 6.4, 3, x1 + 0.4, 7.6, 8, 'glow')
    elif form == 'cage':
        s.add(5, 4.5, 1.5, 11, 9.5, 10, 'glow')
        for y in (3, 9.6): s.both(x1 - 2, y, 0.8, x1, y + 1.4, 10.8, 'trim')
        s.add(x0, 3, 0.8, x1, 11, 2.2, 'hull').add(x0, 3, 9, x1, 11, 10.6, 'hull')
    elif form == 'shell': s.add(x0 - 0.5, 3, 1, x1 + 0.5, 8, 10, 'hull').add(x0 + 1, 8, 1.8, x1 - 1, 10.4, 9.4, 'hull').add(x0 + 2.4, 10.4, 3, x1 - 2.4, 11.6, 8, 'trim')
    else: s.add(x0, 3.5, 1, x1, 10.5, 10.5, 'hull').add(x0 - 0.6, 3, 3, x1 + 0.6, 11, 5, 'trim').add(x0 - 0.6, 3, 7.4, x1 + 0.6, 11, 9.4, 'trim')
    return s


def barrels(s, style, c):
    f, end = 0.35 * c, 15.4 + 0.7 * c
    tube = lambda x, y, r, z1, tip='trim': s.add(x - r, y - r, 9, x + r, y + r, z1 - 1, 'engine', 'gun').add(x - r - 0.3, y - r - 0.3, z1 - 1, x + r + 0.3, y + r + 0.3, z1, tip, 'gun')
    if style == 'cannon': tube(8, 7, 1.9 + f, end)
    elif style == 'repeater':
        for x in (6, 10): tube(x, 7, 1.1 + 0.5 * f, end)
        s.add(5.6, 8.6, 5, 10.4, 10.2 + f, 12, 'trim', 'gun')
    elif style == 'scattergun': s.add(4, 4.8, 9, 12, 9.2, 12.5, 'engine', 'gun').add(3, 4, 12.5, 13, 10, 14.6, 'trim', 'gun').add(4, 5, 14.6, 12, 9, 14.8, 'glow', FLASH, 'gun')
    elif style in ('rail', 'rapid rail'):
        two = style == 'rapid rail'
        for y in (4.8, 7.8): s.add(6.2 - f, y, 8, 9.8 + f, y + 1.4, 17 if not two else 15.6, 'hull', 'gun')
        s.add(7.2, 6.2, 8.5, 8.8, 7.8, 16 if not two else 14.8, 'glow', FLASH, 'gun')
        for z in ((10.5, 13.5) if not two else (9.6, 11.4, 13.2)): s.add(5.4 - f, 4.2, z, 10.6 + f, 9.8, z + 0.9, 'engine', 'gun')
    elif style == 'lance': s.add(6.9 - f, 5.9 - f, 9, 9.1 + f, 8.1 + f, end, 'glass', 'gun').add(7.5, 6.5, 9, 8.5, 7.5, end - 0.4, 'glow', FLASH, 'gun').add(6 - f, 5 - f, 11.5, 10 + f, 9 + f, 12.7, 'trim', 'gun')
    elif style == 'flicker':
        for x, y in ((6, 5.6), (10, 5.6), (8, 9)): s.add(x - 0.9, y - 0.9, 9, x + 0.9, y + 0.9, end - 1.4, 'glass', 'gun').add(x - 0.5, y - 0.5, end - 1.4, x + 0.5, y + 0.5, end - 0.6, 'glow', FLASH, 'gun')
        s.add(5, 4.6, 10, 11, 9.9, 11, 'trim', 'gun')
    elif style == 'beam':
        s.add(7, 6, 9, 9, 8, end, 'glow', FLASH, 'gun')
        for z in (10, 12.4, 14.8): s.add(5.4 - f, 4.4 - f, z, 10.6 + f, 5.8, z + 1, 'trim', 'gun').add(5.4 - f, 8.2, z, 10.6 + f, 9.6 + f, z + 1, 'trim', 'gun')
    elif style == 'stream':
        for x in (5.6, 10.4): s.add(x - 0.7, 6.3, 9, x + 0.7, 7.7, end - 0.6, 'glow', FLASH, 'gun').add(x - 1.4, 5.4, 11, x + 1.4, 8.6, 12.2, 'engine', 'gun').add(x - 1.4, 5.4, 13.6, x + 1.4, 8.6, 14.6, 'engine', 'gun')
    elif style == 'launcher':
        n = 2 + c
        s.add(2.6, 4, 9, 13.4, 10, 13.6, 'engine', 'gun')
        for k in range(n):
            w = 10.0 / n; x = 3 + k * w
            s.add(x + 0.4, 5, 13.6, x + w - 0.4, 9, 14.6, 'glow', FLASH, 'gun')
        s.add(2.2, 10, 9.5, 13.8, 11, 13.2, 'trim', 'gun')
    elif style == 'static lance':
        s.add(7.2, 6.2, 9, 8.8, 7.8, 12.5, 'engine', 'gun')
        for x, y in ((8, 9.8 + f), (5.4 - f, 5), (10.6 + f, 5)): s.add(x - 0.6, y - 0.6, 9, x + 0.6, y + 0.6, end, 'trim', 'gun')
        s.add(6.7, 5.7, 12.5, 9.3, 8.3, 14.6, 'glow', FLASH, 'gun')
    return s


def turret(line, c):
    """A gun that fires by itself, on a ring on top of a ship."""
    kind, w = GUNS[line][2], 0.5 * c
    s = Shape(['down', 'back', 'left', 'right', 'front'], 'up', GUNS[line][0])
    s.add(2 - w, 0, 2 - w, 14 + w, 3, 14 + w, 'hull').add(3.4, 3, 3.4, 12.6, 4, 12.6, 'trim')
    form = GUNS[line][1]
    if form == 'block': s.add(3, 4, 3, 13, 9.5, 11.5, 'engine').add(2.4, 8, 4, 13.6, 10.5, 9.5, 'hull')
    elif form == 'cage': s.add(5, 4, 4, 11, 9, 11, 'glow').both(11, 4, 3.5, 12.6, 10, 11.5, 'trim').add(3.4, 9, 3.5, 12.6, 10.4, 11.5, 'hull')
    else: s.add(4, 4, 4, 12, 9, 12, 'hull').add(5, 9, 5, 11, 10.4, 10, 'trim')
    if kind == 'ballistic':
        for x in (6, 10): s.add(x - 0.9, 5.8, 11.5, x + 0.9, 7.6, 17, 'engine')
    elif kind == 'laser': s.add(7, 5.8, 11.5, 9, 7.8, 16, 'glass').add(7.5, 6.3, 16, 8.5, 7.3, 16.8, 'glow')
    else: s.add(7.2, 6, 11.5, 8.8, 7.6, 17, 'glow').add(5.8, 4.8, 13, 10.2, 8.8, 14.2, 'trim').add(5.8, 4.8, 15.4, 10.2, 8.8, 16.4, 'trim')
    return s


def weapon(line, style):
    return lambda i, n, c: turret(line, c) if style == 'turret' else barrels(housing(line, c), style, c)


# Each maker's skin, housing and what its turrets fire, and what the maker's guns are like.
GUNS = {
    'Longthorn': (('E9E4D6', '7C8A52', '4C5044', 'FFD27A'), 'long', 'ballistic', 'Reaches the farthest of its kind, and hits a little softer for it.'),
    'Hammerfall': (('B9B4AC', 'C24A2E', '3A3836', 'FF8A4A'), 'block', 'ballistic', 'Hits hardest up close. Heavy and short.'),
    'Burr': (('D8CFC0', 'A86A3C', '574A40', 'FFC07A'), 'rib', 'ballistic', 'Light, plain and even.'),
    'Vigil': (('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0'), 'banded', 'ballistic', 'A guard\'s gun: strong for how early it opens, heavy and thirsty.'),
    'Cinder': (('E8DCD0', 'B8402E', '4A3632', 'FF6A4A'), 'fin', 'laser', 'An even, steady light.'),
    'Farlight': (('F0F0F4', '5A7AC8', '444C62', '8AB8FF'), 'long', 'laser', 'Reaches farther than other lasers, a little weaker.'),
    'Quickglass': (('EAF4EE', '4AA88A', '42544E', '8AFFD0'), 'pod', 'laser', 'Light and frugal, for work up close.'),
    'Undertow': (('DCE6EC', '2E6A8A', '32424E', '5AD8FF'), 'shell', 'particle', 'Reaches the edge of sight.'),
    'Ghostwire': (('F0EEF6', '9A8AC8', '504A62', 'D8B8FF'), 'cage', 'particle', 'A bare frame round a bright wire, sparing with energy.'),
    'Riptide': (('D4DED8', '2E8A7A', '30443E', '5AFFC8'), 'block', 'particle', 'Hard and short for its kind, and very thirsty.'),
    'Longwing': (('E6E0D2', 'C8963A', '50493E', 'FFC85A'), 'fin', 'missile', 'A heavy round that hits hard.'),
    'Wasp': (('F0DC8A', '3A3A3A', '46423A', 'FFAA3A'), 'rib', 'missile', 'Plain, dependable rounds.'),
    'Lurker': (('8A9286', '4E5A48', '2E332C', 'B8FF7A'), 'shell', 'missile', 'The lightest there is, and cheap to fire.'),
    'Barb': (('E4D8E0', 'A84A7A', '4C3E48', 'FF8AC0'), 'pod', 'missile', 'A slim round that reaches a little farther.'),
    'Hush': (('E4E8F0', '6A7AA8', '3E4658', 'A8C8FF'), 'pod', 'em', 'Even and quiet.'),
    'Numbfin': (('DCE8E4', '3A7AA0', '34485A', '7AE8FF'), 'fin', 'em', 'Reaches farther, for more energy.'),
    'Stillwater': (('E8ECE4', '5A9A9A', '3E4E50', '9AFFF0'), 'cage', 'em', 'Short and light, and sparing with energy.'),
}
WAYS = {
    'cannon': 'Hold attack to fire heavy slugs.', 'repeater': 'Hold attack for a quick run of slugs.', 'scattergun': 'Hold attack for a wide, short blast.',
    'rail': 'Hold attack to throw one slow, very hard slug.', 'rapid rail': 'Hold attack to throw slugs down a rail, fast.',
    'lance': 'Hold attack to burn with one strong ray.', 'flicker': 'Hold attack to burn with quick, small rays.',
    'beam': 'Hold attack for a slow, hard beam, as good on a shield as on a hull.', 'stream': 'Hold attack for quick beams, as good on a shield as on a hull.',
    'launcher': 'Locks what you aim at and sends a missile after it.', 'static lance': 'Use to knock power out of a system. It harms no hull and no shield.',
    'turret': 'Fires by itself at the ship\'s mark, all round and overhead. Needs someone at the helm or the gunner\'s seat.',
}


SHAPES = {
    'Gourd cell': gourd, 'Cistern cell': cistern, 'Flask cell': flask, 'Waterskin cell': waterskin, 'Great gourd cell': great_gourd,
    'Pannier hold': pannier, 'Barrow hold': barrow, 'Creel hold': creel, 'Coffer hold': coffer, 'Granary hold': granary, 'Pantry hold': pantry,
    'Barrow vault': barrow_vault, 'Coffer vault': coffer_vault, 'Pannier vault': pannier_vault, 'Creel vault': creel_vault, 'Baffle': baffle, 'Grounding mesh': grounding, 'Chaff pods': chaff, 'Seed reactor': seed_reactor, 'Outrigger mount': outrigger,
    'Stilt gear': stilt, 'Cat paw gear': cat_paw, 'Anvil gear': anvil_gear, 'Sandpiper gear': sandpiper, 'Pin gear': pin,
    'Drawbridge bay door': drawbridge, 'Long tongue bay door': long_tongue, 'Broad step bay door': broad_step, 'Foreman bay door': foreman, 'Velvet bay door': velvet,
    'Handclasp collar': handclasp,
    'Handclasp slim collar': lambda i, n: collar(('F0F0EC', '8AB0C0', '5A606A', 'A0E8FF'), 4, 1.4, 1.5, False),
    'Crossing collar': lambda i, n: collar(('E2DCD0', 'B07A3A', '54483C', 'FFC870'), 5.8, 1.6, 2, True),
    'Reach collar': lambda i, n: collar(('E8E4F0', '7A6AC0', '4A4660', 'C0A8FF'), 4.6, 2, 3.5, False),
    'Anvil collar': lambda i, n: collar(('B8BCC2', 'C8923A', '3C3F46', 'FFB04A'), 6, 2, 1.5, True),
}
# The lines whose shape grows with the mark's class.
BY_CLASS = {
    'Pulseheart reactor': pulseheart, 'Knot reactor': knot, 'Lanternwell reactor': lanternwell, 'Pinlock reactor': pinlock, 'Longcoil reactor': longcoil,
    'Stormjar reactor': stormjar, 'Brightseed reactor': brightseed, 'Vice reactor': vice, 'Shearwater reactor': shearwater, 'Vice Heavy reactor': vice_heavy,
    'Skimmer engine': skimmer, 'Marlin engine': marlin, 'Dayfly engine': dayfly, 'Pearl engine': pearl, 'Harrier engine': harrier,
    'Slipstone drive': slipstone, 'Farstep drive': farstep, 'Bellows drive': bellows, 'Thimble drive': thimble, 'Vigil drive': vigil_drive,
    'Palisade ward shield': palisade, 'Tortoise ward shield': tortoise, 'Glance ward shield': glance, 'Moonshell ward shield': moonshell,
    'Greenshell ward shield': greenshell, 'Vigil ward shield': vigil_ward,
}

BY_CLASS.update({f'{line} {style}': weapon(line, style) for line in GUNS for style in WAYS})

SAYS = {
    'Gourd cell': 'A ripe, round cell. Plain work, and light for what it holds.',
    'Cistern cell': 'A banded tank in a thick wall: it holds the most and adds hull, and it is heavy.',
    'Flask cell': 'Glass flasks, the lightest cells there are for their energy. They want power and break easily.',
    'Waterskin cell': 'A soft, strapped cell. Cheap and light, with next to no hull.',
    'Great gourd cell': 'A pressed double gourd: light and tough together, for some power.',
    'Pannier hold': 'Bags slung on a strong frame. Heavier than most, with more hull.',
    'Barrow hold': 'A crate in an open frame: the lightest way to carry a load, and the thinnest wall.',
    'Barrow vault': 'A crate under a grey hood that no scanner sees into: Corsairs find you a little less.',
    'Coffer vault': 'A strongbox no scanner sees into. Corsairs find you less.',
    'Pannier vault': 'Bags under grey flaps that hide them from a scanner. Corsairs find you less.',
    'Creel vault': 'A ribbed hold under a lid no scanner sees through. Corsairs find you less.',
    'Baffle': 'Ribbed ears that muddle a scanner. Corsairs find you a good deal less. Only the best such part aboard counts.',
    'Grounding mesh': 'A copper net. What an EM weapon stuns is back in half the time, and a Ward shield refills a little faster.',
    'Chaff pods': 'Bright seed heads that muddle missiles. Other crews need half as long again to lock onto you.',
    'Seed reactor': 'A small second reactor for a little more power. It goes beside the ship\'s own.',
    'Outrigger mount': 'A frame with a pad on every side, to hang guns and tools from. One more slot on the tool belt.',
    'Creel hold': 'A ribbed hold, a little of everything.',
    'Coffer hold': 'A strongbox that packs itself. Light for its room, and it wants power.',
    'Granary hold': 'Great round bins for long hauls, with a wall to match.',
    'Pantry hold': 'Shelves behind round lids. Sturdy, and well laid out in its later marks.',
    'Stilt gear': 'One plain leg and a round foot.',
    'Cat paw gear': 'A soft paw that carries more than its size says.',
    'Anvil gear': 'A block of a leg: hull as much as gear.',
    'Sandpiper gear': 'Two thin legs on long feet.',
    'Pin gear': 'Needle legs, light and lit, with no hull to speak of.',
    'Drawbridge bay door': 'A door on chains. The plain way in.',
    'Long tongue bay door': 'A narrow door with a lit ramp, the lightest there is.',
    'Broad step bay door': 'A door nearly as wide as its room.',
    'Foreman bay door': 'A yard door in a striped steel frame, with the most hull.',
    'Velvet bay door': 'A lit door with a carpet, for guests.',
    'Handclasp collar': 'Joins two ships so their crews can cross.',
    'Handclasp slim collar': 'A light collar, only just wide enough to cross by.',
    'Crossing collar': 'A framed collar that also shields its door.',
    'Reach collar': 'A collar that reaches out further to meet the other ship.',
    'Anvil collar': 'A collar built like a wall.',
    'Pulseheart reactor': 'One great core in a cage. Plain and dependable.',
    'Knot reactor': 'Light, and its ship shakes off knocked-out systems sooner, for a little less power.',
    'Lanternwell reactor': 'A glass well in a thick frame: a steady light with more hull than most.',
    'Pinlock reactor': 'A drum held by pins. Knocked-out systems come back fast.',
    'Longcoil reactor': 'One coil from end to end, the lightest of its class.',
    'Stormjar reactor': 'A storm in a stout jar, with hull to spare.',
    'Brightseed reactor': 'A bright seed fed hard: the most power of its class, and the most mass. Systems mend slowly.',
    'Vice reactor': 'Two jaws on a slab of light. Light for a class C reactor.',
    'Shearwater reactor': 'A smooth hull with lit gills. Nothing mends a big ship\'s systems faster.',
    'Vice Heavy reactor': 'The vice in armour, for a ship that means to be hit.',
    'Skimmer engine': 'A low, light engine that asks little power.',
    'Marlin engine': 'One big bell: strong, quick to turn and thirsty.',
    'Dayfly engine': 'Small nozzles that swivel. The quickest turn there is, on a frail frame.',
    'Pearl engine': 'Smooth, tough shells. All push and no turn, and easy on the reactor.',
    'Harrier engine': 'Three nozzles in a claw, made to give chase.',
    'Slipstone drive': 'A polished stone that spins up fast. It throws a little less mass.',
    'Farstep drive': 'A stair of plates, sturdy and a touch slow to charge.',
    'Bellows drive': 'Folds that fill: it throws the heaviest ships their whole range, and is heavy itself.',
    'Thimble drive': 'As small as a drive gets, for a light ship.',
    'Vigil drive': 'A guard\'s drive: quick to charge and strong for its class.',
    'Palisade ward shield': 'A ring of stakes round a light. An even balance of pool and refill.',
    'Tortoise ward shield': 'A stepped shell: the deepest pools there are, and the slowest to refill.',
    'Glance ward shield': 'A thin mirror: a small pool that is soon full again, and light.',
    'Moonshell ward shield': 'A pearl in an open shell. A deep pool for more power.',
    'Greenshell ward shield': 'A plate over its light, which adds hull of its own.',
    'Vigil ward shield': 'A guard\'s ward: a deep, quick pool that is heavy and wants power.',
}

SAYS.update(hulls.SAYS)
BY_CLASS.update(hulls.COCKPITS)
SHAPES.update({name: hulls.room(name.split()[0], wide, long_) for name, (_, _, wide, long_) in hulls.ROOMS.items()})
SHAPES.update({name: draw for name, (draw, _, _) in hulls.HULLS.items()})

SAYS.update({f'{line} {style}': f'{says} {GUNS[line][3]}' for line in GUNS for style, says in WAYS.items()})


def cost(kind, line, m):
    """Items for a mark: more for what it gives, and the line's own extra."""
    iron, copper, amethyst = 'minecraft:iron_ingot', 'minecraft:copper_ingot', 'minecraft:amethyst_shard'
    if kind == 'cell':
        e = m['energy']
        c = {copper: 2 * e + max(0, e - 2) * 2}
        c.update({'Flask': {'minecraft:glass': 2 * e, amethyst: 1}, 'Waterskin': {'minecraft:leather': e}, 'Cistern': {iron: 2 * e}, 'Great gourd': {iron: e, amethyst: 1}}.get(line, {}))
        return c
    if kind == 'hold':
        rows = m['cargo'] // 9
        c = {iron: 1 + 2 * (rows - 1) + m['hull'] // 4}
        if rows > 1: c['minecraft:chest'] = rows - 1
        c.update({'Coffer': {'minecraft:redstone': 2 * rows}, 'Creel': {'minecraft:stick': 4 * rows}, 'Pannier': {'minecraft:leather': rows}}.get(line, {}))
        return c
    if kind == 'gear': return {iron: max(1, round(m['carry'] / 55)) + (m['hull'] // 4)}
    if kind == 'bay_door': return {iron: 1 + m['hull'] // 5, 'minecraft:copper_ingot': 1} if line != 'Velvet' else {iron: 3, 'minecraft:red_wool': 2, 'minecraft:glowstone_dust': 2}
    if kind == 'collar': return {iron: 3 + m['hull'] // 2, copper: 4}
    # Class A in iron and copper, B with blaze rods and diamonds, C in blocks: as the plain ones of each class.
    c, blaze, diamond = m['class'], 'minecraft:blaze_rod', 'minecraft:diamond'
    if kind == 'reactor':
        k = m['make']
        out = [{iron: 2 + max(0, k - 10), copper: 4 + max(0, k - 10)}, {iron: k // 2, copper: k // 2, diamond: (k - 12) // 2}, {'minecraft:iron_block': k // 6, 'minecraft:copper_block': k // 6, blaze: k // 3, diamond: k // 5}][c]
        out.update({'Lanternwell': {'minecraft:glowstone': 2}, 'Knot': {amethyst: 4}, 'Stormjar': {'minecraft:lightning_rod': 2}, 'Pinlock': {amethyst: 4}, 'Shearwater': {'minecraft:prismarine_crystals': 8}}.get(line, {}))
        return out
    if kind == 'engine':
        k = m['thrust']
        out = [{iron: 1 + 2 * (k - 5), copper: 3 + (k - 5)}, {iron: k + 2, copper: k - 2, blaze: k // 2 - 1}, {'minecraft:iron_block': k // 5, 'minecraft:copper_block': k // 8, blaze: k // 2}][c]
        if m['turn'] >= 10 and c == 0: out[blaze] = 2
        out.update({'Pearl': {'minecraft:quartz': 4 * (c + 1)}, 'Dayfly': {'minecraft:feather': 4 * (c + 1)}}.get(line, {}))
        return out
    if kind == 'drive':
        out = [{}, {iron: 6, blaze: 2}, {'minecraft:ender_pearl': 4, diamond: 2}, {'minecraft:ender_eye': 4, diamond: 4}][m['ring'] if m['ring'] > 1 else 1]
        if c: out[iron if c == 1 else 'minecraft:iron_block'] = 6 if c == 1 else 3
        out.update({'Slipstone': {amethyst: 4 * (c + 1)}, 'Bellows': {'minecraft:leather': 4 * (c + 1)}, 'Vigil': {'minecraft:lapis_lazuli': 8}}.get(line, {}))
        return out
    if kind == 'shield':
        out = {amethyst: 6 + 4 * c + max(0, m['shield'] - 50) // 3, iron: 6 + 2 * c}
        if c: out[diamond] = 2 * c
        out.update({'Tortoise': {'minecraft:turtle_scute' if c > 1 else 'minecraft:obsidian': 2}, 'Moonshell': {'minecraft:nautilus_shell': 1}, 'Glance': {'minecraft:glass_pane': 8}, 'Greenshell': {'minecraft:emerald': 2}}.get(line, {}))
        return out
    if kind == 'hardpoint':
        g, more = m['gun'], [0, 1, 2][c] + int(m['rank']) // 5
        out = [{iron: 8 + 2 * more}, {iron: 14 + 2 * more, diamond: 1}, {'minecraft:iron_block': 3 + more, diamond: 3}][c]
        for item, n in {'pulse_cannon': {blaze: 4, 'minecraft:redstone': 4}, 'beam': {amethyst: 8, 'minecraft:redstone': 8}, 'particle_beam': {amethyst: 8, 'minecraft:redstone': 12, diamond: 2},
                        'seeker': {'minecraft:gunpowder': 8, 'minecraft:ender_pearl': 1}, 'static_lance': {copper: 10, 'minecraft:lightning_rod': 2, amethyst: 6}}[g['tool']].items(): out[item] = out.get(item, 0) + n * (2 + c) // 2
        if m.get('turret'): out['minecraft:observer'] = 1
        return out
    if kind == 'cockpit':
        k = m['hull'] // 8
        return [{iron: 2 + 2 * k, 'minecraft:glass': 8}, {iron: 12 + 2 * k, 'minecraft:glass': 16, diamond: 2}, {'minecraft:iron_block': 2 + k, 'minecraft:glass': 24, diamond: 4}][c]
    if kind == 'tool_mount': return {iron: 2}
    if kind == 'fitting':
        if m.get('make'): return {iron: 6, copper: 6, blaze: 2, diamond: 1}
        if m.get('em'): return {copper: 12, amethyst: 4, diamond: 1}
        if m.get('lock'): return {iron: 4, 'minecraft:paper': 8, 'minecraft:gunpowder': 4}
        return {iron: 4, amethyst: 2 * int(m['rank']) // 2}
    if kind == 'structure': return {iron: 1 + m['hull'] // 2}
    raise KeyError(kind)


# How many cells a mark fills, across, up and along, and the sides it joins on, for each one that isn't a single cell that joins as
# its line does. They go by the parts of other games that players will want to build the ships of. Most sizes are judged by eye.
FBU, FBD = ['front', 'back', 'up'], ['front', 'back', 'down']
PLACES = {
    'Pulseheart reactor 1': (1, 1, FBU), 'Knot reactor 4': (1, 1, FBU), 'Lanternwell reactor 7': (1, 1, FBU + ['down']), 'Pinlock reactor 1': (1, 2, FBU), 'Brightseed reactor 5': (1, 2, FBU),
    'Longcoil reactor 2': (1, 2, FBU), 'Stormjar reactor 4': (1, 2, FBU + ['down']), 'Vice reactor 1': (2, 2, FBU + ['down']), 'Shearwater reactor 3': (2, 2, FBU + ['down']), 'Vice Heavy reactor 4': (2, 2, FBU + ['down']),
    'Skimmer engine 1': (1, 1, ['front', 'up', 'down']), 'Marlin engine 3': (1, 2, ['front', 'left', 'right']), 'Dayfly engine 2': (1, 1, ['front', 'left', 'right']), 'Pearl engine 5': (1, 2, ['front', 'left']),
    'Skimmer engine 10': (1, 2, ['front', 'up', 'down']), 'Pearl engine 13': (1, 2, ['front', 'left']), 'Dayfly engine 9': (1, 2, ['front', 'left', 'right']), 'Marlin engine 15': (1, 3, ['front', 'left', 'right']),
    'Pearl engine 20': (1, 3, ['front', 'left']), 'Harrier engine 1': (1, 2, ['front', 'left', 'right']),
    'Slipstone drive 1': (1, 1, FBD), 'Bellows drive 3': (1, 1, FBD), 'Vigil drive 1': (1, 1, FBD), 'Farstep drive 5': (1, 2, FBD), 'Bellows drive 7': (1, 2, FBD), 'Thimble drive 5': (1, 1, FBD + ['up']),
    'Slipstone drive 10': (2, 2, FBD), 'Farstep drive 7': (2, 2, FBD),
    'Cistern cell 5': (1, 2, ALL),
    'Palisade ward shield 3': (1, 1, ['down']), 'Tortoise ward shield 2': (1, 1, ['down']), 'Glance ward shield 1': (1, 1, ['down']), 'Palisade ward shield 11': (1, 1, ['down']), 'Greenshell ward shield 2': (1, 1, ['down']),
    'Vigil ward shield 1': (1, 1, ['down']), 'Glance ward shield 9': (1, 1, ['down']), 'Tortoise ward shield 11': (2, 1, ['down']), 'Moonshell ward shield 5': (2, 1, ['down']),
    'Creel hold 3': (1, 2, ALL), 'Granary hold 4': (2, 2, ALL), 'Coffer hold 5': (1, 2, ALL), 'Coffer vault 2': (1, 2, ALL), 'Pantry hold 4': (1, 2, ALL),
    'Drawbridge bay door': (1, 1, ['up']), 'Foreman bay door': (1, 2, ['up']), 'Reach collar': (1, 1, ['left']),
    'Anvil gear 3': (1, 2, ['up']), 'Sandpiper gear 3': (1, 1, ['up', 'left']),
    # The second wave.
    'Pulseheart reactor 4': (1, 1, FBU), 'Brightseed reactor 1': (1, 1, FBU), 'Pinlock reactor 4': (1, 2, FBU), 'Brightseed reactor 7': (2, 2, FBU + ['down']), 'Vice reactor 5': (2, 2, FBU + ['down']),
    'Skimmer engine 17': (1, 3, ['front', 'up', 'down']), 'Marlin engine 9': (1, 2, ['front', 'left', 'right']), 'Marlin engine 17': (1, 2, ['front', 'left', 'right']),
    'Dayfly engine 13': (1, 3, ['front', 'left', 'right']), 'Harrier engine 3': (1, 2, ['front', 'left', 'right']),
    'Slipstone drive 6': (1, 2, FBD), 'Farstep drive 2': (1, 1, FBD), 'Bellows drive 10': (2, 2, FBD), 'Thimble drive 3': (1, 1, FBD + ['up']), 'Thimble drive 9': (1, 2, FBD + ['up']),
    'Palisade ward shield 15': (2, 1, ['down']), 'Tortoise ward shield 7': (1, 1, ['down']), 'Glance ward shield 14': (2, 1, ['down']), 'Moonshell ward shield 4': (1, 1, ['down']), 'Greenshell ward shield 1': (1, 1, ['down']),
    'Pannier vault 2': (1, 2, ALL), 'Creel vault 2': (1, 2, ALL),
    'Handclasp slim collar': (1, 1, ['down']), 'Crossing collar': (1, 1, ['down', 'left']), 'Anvil collar': (1, 1, ['back', 'left']),
    # The third wave.
    'Cistern cell 3': (1, 1, ALL), 'Gourd cell 4': (1, 2, ALL),
    'Anvil gear 1': (1, 1, ['up']), 'Anvil gear 2': (1, 1, ['up']), 'Sandpiper gear 1': (1, 1, ['up', 'left']), 'Sandpiper gear 2': (1, 1, ['up', 'left']), 'Sandpiper gear 4': (2, 1, ['up', 'left']),
    'Long tongue bay door': (1, 1, ['up']), 'Broad step bay door': (1, 2, ['up']), 'Velvet bay door': (1, 1, ['up']),
}
# The marks of power and flight are the size of the others of their line and class.
AS_ITS_CLASS = {
    **{(line + ' reactor', 'A'): (1, 1, FBU) for line in ('Pulseheart', 'Knot', 'Brightseed')}, ('Lanternwell reactor', 'A'): (1, 1, FBU + ['down']),
    **{(line + ' reactor', 'B'): (1, 2, FBU) for line in ('Pinlock', 'Brightseed', 'Longcoil')}, ('Stormjar reactor', 'B'): (1, 2, FBU + ['down']),
    **{(line + ' reactor', 'C'): (2, 2, FBU + ['down']) for line in ('Brightseed', 'Vice', 'Shearwater', 'Vice Heavy')},
    **{('Skimmer engine', c): (1, n, ['front', 'up', 'down']) for c, n in (('A', 1), ('B', 2), ('C', 3))}, **{('Pearl engine', c): (1, n, ['front', 'left']) for c, n in (('A', 2), ('B', 2), ('C', 3))},
    **{(line + ' engine', c): (1, n, ['front', 'left', 'right']) for line, c, n in (('Marlin', 'A', 2), ('Marlin', 'B', 2), ('Marlin', 'C', 3), ('Dayfly', 'A', 1), ('Dayfly', 'B', 2), ('Dayfly', 'C', 3), ('Harrier', 'B', 2))},
    **{(line + ' drive', c): (w, n, FBD) for line in ('Slipstone', 'Farstep', 'Bellows') for c, w, n in (('A', 1, 1), ('B', 1, 2), ('C', 2, 2))}, **{('Thimble drive', c): (1, n, FBD + ['up']) for c, n in (('A', 1), ('B', 1), ('C', 2))},
    **{(line + ' ward shield', c): (w, 1, ['down']) for line in ('Palisade', 'Tortoise', 'Glance', 'Moonshell', 'Greenshell') for c, w in (('A', 1), ('B', 1), ('C', 2))},
}
# Lines made of the same thing over and over: a longer one has more of it.
REPEATS = ('Pinlock reactor', 'Longcoil reactor', 'Shearwater reactor', 'Bellows drive', 'Creel hold', 'Creel vault', 'Pantry hold', 'Anvil gear')


GROUPS = {**{'Weapons: ' + k: 'hardpoint' for k in ('ballistic', 'laser', 'particle', 'missile', 'em')}, 'Reactors': 'reactor', 'Engines': 'engine', 'Star drives': 'drive', 'Cockpits': 'cockpit', 'Rooms': 'cabin', 'Structure': 'structure', 'Ward shields': 'shield', 'Energy cells': 'cell', 'Holds': 'hold', 'Landing gear': 'gear', 'Bay doors': 'bay_door', 'Docking collars': 'collar', 'Equipment': 'fitting'}
GIVES = ['thrust', 'turn', 'seats', 'cargo', 'pens', 'hull', 'energy', 'make', 'ring', 'belt', 'carry', 'shield', 'turret', 'mend', 'throw', 'spool', 'refill', 'stations', 'found', 'em', 'lock']
SINGLE = ('collar', 'reactor', 'drive', 'shield', 'cockpit')


def parts():
    """Every mark there are shapes for, a line's together and in order: (id, file)."""
    rows = [r for r in csv.DictReader(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'parts.csv')))]
    lines = {}
    for r in rows:
        design = re.sub(r' \d+$', '', r['name'])
        if r['group'] in GROUPS and (design in SHAPES or design in BY_CLASS): lines.setdefault(design, []).append(r)
    out = []
    for design, marks in lines.items():
        built = sum(r['phase'] == '1' for r in marks)
        for i, r in enumerate(marks):
            if r['phase'] != '1': continue
            kind, room = GROUPS[r['group']], {}
            if design == 'Outrigger mount': kind = 'tool_mount'
            if kind == 'cabin':  # as its plain one, but for its mass
                room = json.load(open(os.path.join(OUT, hulls.ROOMS[design][0] + '.json')))
                m = {**room['gives'], 'mass': room['mass'] + hulls.ROOMS[design][1], 'power': room.get('power', 0)}
            elif kind == 'structure': m = hulls.weight(design, i, SHAPES[design](i, len(marks)).size)
            else: m = dict(f.split('=') for f in r['numbers'].split(';'))
            if kind == 'cockpit': m['stations'] = m['seats']
            finds, gun = [m.pop('needs')] if 'needs' in m else [], None
            if kind == 'hardpoint':
                gun = {'tool': m.pop('tool'), **{k: int(m.pop(k)) for k in ('energy', 'cooldown', 'range')}, 'damage': float(m.pop('damage'))}
                m['turret' if m.pop('style') == 'turret' else 'belt'] = 1
            m = {k: int(v) for k, v in m.items()}
            m['class'], m['rank'], m['gun'] = 'ABC'.index(r['class']), r['rank'], gun
            id_ = (r['name'] if len(marks) > 1 else design).lower().replace(' ', '_')  # for good: ships are saved with it
            name = r['name'] if built > 1 else design
            d = {'kind': kind, 'name': name, 'description': SAYS[design], 'class': r['class'], 'mass': m['mass']}
            if len(marks) > 1: d['line'] = design.lower().replace(' ', '_')
            if m.get('power'): d['power'] = m['power']
            d['gives'] = {k: m[k] for k in GIVES if m.get(k) and (m[k] != 100 or k not in ('mend', 'spool', 'refill'))}
            if gun: d['gun'] = gun
            d['cost'] = room.get('cost') or cost(kind, r['line'], m)
            if room: d['room'] = room['room']
            if room.get('unlock'): finds.append(room['unlock'])
            elif not room and int(r['rank']) > 1: finds.append('rank' + r['rank'])
            if finds: d['unlock'] = '+'.join(finds)
            if kind in SINGLE or kind == 'fitting': d['limit'] = 1
            shape = BY_CLASS[design](i, len(marks), m['class']) if design in BY_CLASS else SHAPES[design](i, len(marks))
            if design in dressing.DRESS:
                same = [x['name'] for x in marks if x['class'] == r['class']]
                dressing.DRESS[design](shape, same.index(r['name']), len(same), m['class'])
            wide, long_, join = PLACES.get(r['name']) or AS_ITS_CLASS.get((design, r['class'])) or (1, 2 if kind == 'hardpoint' and m['class'] == 2 and 'turret' not in m else 1, shape.join)
            if (wide, long_) != (1, 1): grow(shape, (wide, 1, long_), design in REPEATS)
            if hasattr(shape, 'jets'): burning(shape, long_)
            shape.join = list(join)
            d.update(shape.json())
            out.append((id_, d))
    return out


def write():
    old = [l.strip() for l in open(LIST)] if os.path.exists(LIST) else []
    all_ = parts()
    for id_ in old:
        if id_ and not id_.startswith('#') and id_ not in dict(all_): os.remove(os.path.join(OUT, id_ + '.json'))
    for id_, d in all_:
        lines = ',\n'.join(f'  {json.dumps(k)}: ' + ('[\n' + ',\n'.join('    ' + json.dumps(b) for b in v) + '\n  ]' if k in ('boxes', 'joints') else json.dumps(v)) for k, v in d.items())
        with open(os.path.join(OUT, id_ + '.json'), 'w') as f: f.write('{\n' + lines + '\n}\n')
    with open(LIST, 'w') as f: f.write('# Written by tools/ship-parts/make.py: every mark of every line, in the order the Shipyard lists them.\n' + '\n'.join(i for i, _ in all_) + '\n')
    return all_


def sheet(all_, path, across=8, size=170):
    """Every mark from its front right, on its own."""
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (across * size, -(-len(all_) // across) * (size + 16)), (30, 40, 48)); g = ImageDraw.Draw(im)
    plain = {'hull': 'E8E8E2', 'trim': 'D6D6D6', 'engine': '464A54', 'glow': '78DCFF', 'glass': '96D6F0', 'core': 'FFD65A', 'flame': '78DCFF'}
    for n, (id_, d) in enumerate(all_):
        ox, oy, k = n % across * size + size / 2, n // across * (size + 16) + size * 0.62, size / 34
        at = lambda x, y, z: (ox + ((x - 8) * 0.86 - (z - 8) * 0.86) * k, oy + ((x - 8) * 0.42 + (z - 8) * 0.42 - (y - 6)) * k)
        own = d.get('skin', {})
        tint, faces = {**plain, **own, **({'core': own['glow']} if own else {})}, []
        for b in d['boxes']:
            x0, y0, z0, x1, y1, z1 = b[:6]; c = tint[b[6]]; c = [int(c[i:i + 2], 16) for i in (0, 2, 4)]
            faces += [([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], c, 1.0), ([(x1, y0, z0), (x1, y1, z0), (x1, y1, z1), (x1, y0, z1)], c, 0.8), ([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], c, 0.62)]
        # Small tiles sorted by depth: long boxes cross each other, so whole faces can't be sorted.
        tiles = []
        for p, c, s in faces:
            u, v = 5, 5
            for a in range(u):
                for e in range(v):
                    q = lambda s_, t: tuple(p[0][j] + (p[1][j] - p[0][j]) * s_ + (p[3][j] - p[0][j]) * t for j in range(3))
                    t = [q(a / u, e / v), q((a + 1) / u, e / v), q((a + 1) / u, (e + 1) / v), q(a / u, (e + 1) / v)]
                    tiles.append((sum(x + y * 0.95 + z for x, y, z in t) / 4, [at(*w) for w in t], tuple(int(w * s) for w in c)))
        for _, p, c in sorted(tiles, key=lambda t: t[0]): g.polygon(p, fill=c)
        g.text((n % across * size + 4, (n // across + 1) * (size + 16) - 14), d['name'], fill=(230, 230, 220))
    im.save(path)


if __name__ == '__main__':
    done = write()
    print(len(done), 'modules')
    if len(sys.argv) > 1: sheet(done, sys.argv[1])
