#!/usr/bin/env python3
"""Writes the ship modules that come in lines of marks: data/primordia/ship_modules/<id>.json for each row of parts.csv
in phase 1 whose group has shapes below, and the list of them (resources/primordia/ship_lines.txt).

    python3 tools/ship-parts/make.py            write the files
    python3 tools/ship-parts/make.py sheet.png  also draw every mark, to look at (needs Pillow)

parts.csv has each part's numbers, and its price in iron ingots, which bill() makes items of. This file has how each line looks, what it says and what it costs. Coordinates are
sixteenths of a cell: x to the right, y up, z to the nose. kit.py is what they are drawn with, and hulls.py has the cockpits, rooms
and hull shapes. The shapes are in files of their own (whole_part says which), each a part drawn in its true size with the sides it joins on. A row's phase says when it is built: move it to 1 to add that mark.
"""
import csv, json, os, re, sys

import arms
import blocks
import cabs_and_rooms
import drives
import engines
import from_pictures
import hulls
import insides
import iron_and_dome
import parlour_lantern_works
import stores
import the_rest
import landers
import moves

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources')
OUT, LIST = os.path.join(ROOT, 'data/primordia/ship_modules'), os.path.join(ROOT, 'primordia/ship_lines.txt')


WARDS = {  # each maker's skin
    'Palisade': ('E6E2D6', '8A6A44', '564A3E', 'A8E0FF'), 'Tortoise': ('8E9A6E', '5E6A44', '40463A', 'C8FF9A'), 'Glance': ('F4F6F8', '9AB4C4', '55606A', '9AF4FF'),
    'Moonshell': ('F0EAF4', 'B09AD0', '5A5268', 'E8C8FF'), 'Greenshell': ('DCE8D0', '4A9A5A', '3E5244', '8AFFA0'), 'Vigil': ('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0'),
}


# Each maker's skin, housing and what its turrets fire, and what the maker's guns are like.
GUNS = {
    'Longthorn': (('E9E4D6', '7C8A52', '4C5044', 'FFD27A'), 'long', 'ballistic', 'Reaches the farthest of its kind, and is priced like it.'),
    'Hammerfall': (('B9B4AC', 'C24A2E', '3A3836', 'FF8A4A'), 'block', 'ballistic', 'Short and heavy, for work up close.'),
    'Burr': (('D8CFC0', 'A86A3C', '574A40', 'FFC07A'), 'rib', 'ballistic', 'Light, plain and even.'),
    'Vigil': (('D8DCE0', '2E4A7A', '2E343E', 'FFF0A0'), 'banded', 'ballistic', 'A guard\'s gun: strong for how early it opens, heavy and thirsty.'),
    'Cinder': (('E8DCD0', 'B8402E', '4A3632', 'FF6A4A'), 'fin', 'laser', 'An even, steady light.'),
    'Farlight': (('F0F0F4', '5A7AC8', '444C62', '8AB8FF'), 'long', 'laser', 'Reaches farther than other lasers.'),
    'Quickglass': (('EAF4EE', '4AA88A', '42544E', '8AFFD0'), 'pod', 'laser', 'Light and hard, for work up close.'),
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


# What is still drawn here or in hulls.py, in one cell and drawn out over more. Every other part is drawn whole: see whole_part.
SHAPES = {}
# Held back: nothing shows what their counterparts look like, and they are not to be guessed. Take one out of here once it is drawn from a picture.
WITHHELD = {'Stilt gear 1', 'Anvil gear 1', 'Seed reactor', 'Vigil flicker', 'Parlour brace', 'Lantern nose', 'Puffin bridge 3', 'Waterskin cell 5'}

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
    'Baffle': 'A lidded drum with little aerials that muddle a scanner. Corsairs find you a good deal less. Only the best such part aboard counts.',
    'Grounding mesh': 'A riveted dome under a net of copper cables. What an EM weapon stuns is back in half the time, and a Ward shield refills a little faster.',
    'Hunch': 'A hooded box that guesses where a mark will be. Your missiles lock on in three quarters of the time. Only the best such part aboard counts.',
    'Chaff pods': 'Bright seed heads that muddle missiles. Other crews need half as long again to lock onto you.',
    'Seed reactor': 'A small second reactor for a little more power. It goes beside the ship\'s own.',
    'Outrigger mount': 'Something outside the hull to hang a tool from, with an arm to whatever is hung on it. One more slot on the tool belt.',
    'Creel hold': 'A ribbed hold, a little of everything.',
    'Coffer hold': 'A strongbox that packs itself. Light for its room, and it wants power.',
    'Granary hold': 'Great round bins for long hauls, with a wall to match.',
    'Pantry hold': 'Shelves behind round lids. Sturdy, and well laid out in its later marks.',
    'Stilt gear': 'Struts that reach out from a slab to a broad foot.',
    'Cat paw gear': 'A soft paw that carries more than its size says.',
    'Anvil walker gear': 'A barrel-shouldered leg on a hub at the flank. It reaches two storeys down.',
    'Anvil gear': 'A heavy tank or deck on short, thick legs: hull as much as gear.',
    'Sandpiper gear': 'A round-shouldered pod or keel with its feet tucked under it.',
    'Pin gear': 'A smooth pod with small nozzles under it, light and lit.',
    'Drawbridge bay door': 'A door on chains. The plain way in.',
    'Long tongue bay door': 'A narrow door with a lit ramp, the lightest there is.',
    'Broad step bay door': 'A door nearly as wide as its room.',
    'Foreman bay door': 'A yard door in a striped steel frame, with the most hull.',
    'Velvet bay door': 'A lit door with a carpet, for guests.',
    'Handclasp collar': 'Joins two ships so their crews can cross.',
    'Handclasp slim collar': 'A light collar that lies low on a roof.',
    'Crossing collar': 'A framed collar that also shields its door.',
    'Crossing hatch': 'The framed collar laid flat on a roof, for a ship that is boarded from above.',
    'Reach collar': 'A low rim, flat against a flank, that reaches out to meet the other ship.',
    'Anvil collar': 'A collar built like a wall.',
    'Pulseheart reactor': 'One great core in a cage. Plain and dependable.',
    'Knot reactor': 'Light, and its ship shakes off knocked-out systems sooner, for a little less power than some.',
    'Lanternwell reactor': 'A fat ring in a cage of thin ribs, with a line of light round it: steady, with more hull than most.',
    'Pinlock reactor': 'A drum held by pins. Knocked-out systems come back fast.',
    'Longcoil reactor': 'One coil from end to end, the lightest of its class.',
    'Stormjar reactor': 'A storm in a stout jar, with hull to spare.',
    'Brightseed reactor': 'A bright seed fed hard: much power, and much mass. Systems mend slowly.',
    'Vice reactor': 'Two jaws on a slab of light. Light for a class C reactor.',
    'Shearwater reactor': 'A smooth hull with lit gills. Nothing mends a big ship\'s systems faster.',
    'Vice Heavy reactor': 'The vice in armour, for a ship that means to be hit.',
    'Skimmer engine': 'A low, light engine with an even push.',
    'Marlin engine': 'One big bell. The heaviest of them swing a big ship round like nothing else.',
    'Dayfly engine': 'Small nozzles that swivel: quick to turn for their size, on a frail frame.',
    'Pearl engine': 'Smooth, tough shells with a strong push for the price.',
    'Harrier engine': 'A flat dark box under a pale lid, three nozzles in a row: made to give chase.',
    'Slipstone drive': 'A polished stone that spins up fast.',
    'Farstep drive': 'A stair of plates, sturdy and a touch slow to charge.',
    'Bellows drive': 'Two thick halves round a hub: a strong throw behind a stout wall, and heavy itself.',
    'Thimble drive': 'As small as a drive gets, for a light ship.',
    'Vigil drive': 'A guard\'s drive: quick to charge, with a middling throw.',
    'Palisade ward shield': 'A ring of stakes round a light. An even balance of pool and refill.',
    'Tortoise ward shield': 'A stepped shell with an even pool, light to carry and the slowest to refill.',
    'Glance ward shield': 'A thin mirror, light and soon full again. The best of them hold as much as any.',
    'Moonshell ward shield': 'A pearl in an open shell, with a deep pool.',
    'Greenshell ward shield': 'A plate over its light, which adds hull of its own.',
    'Vigil ward shield': 'A guard\'s ward: a deep, quick pool that is heavy and wants power.',
}

SAYS.update(hulls.SAYS)
SHAPES.update({name: draw for name, (draw, _, _) in hulls.HULLS.items() if draw})

SAYS.update({f'{line} {style}': f'{says} {GUNS[line][3]}' for line in GUNS for style, says in WAYS.items()})


WORTH = {'iron_ingot': 1, 'copper_ingot': 0.4, 'iron_block': 9, 'copper_block': 3.6, 'diamond': 12, 'blaze_rod': 4, 'ender_pearl': 5, 'ender_eye': 8, 'glass': 0.25, 'chest': 2, 'lightning_rod': 1.2}
# What a kind is built of besides iron: (item, share of its price).
MADE_OF = {
    'reactor': [('copper_ingot', 0.25)], 'engine': [('copper_ingot', 0.2), ('blaze_rod', 0.1)], 'drive': [('ender_pearl', 0.25), ('blaze_rod', 0.1)], 'shield': [('amethyst_shard', 0.4)],
    'cell': [('copper_ingot', 0.6)], 'hold': [('chest', 0.3)], 'cockpit': [('glass', 0.25)],
    'pulse_cannon': [('redstone', 0.1), ('blaze_rod', 0.15)], 'beam': [('amethyst_shard', 0.2), ('redstone', 0.1)], 'particle_beam': [('amethyst_shard', 0.2), ('redstone', 0.15)],
    'seeker': [('gunpowder', 0.2), ('ender_pearl', 0.1)], 'static_lance': [('copper_ingot', 0.15), ('amethyst_shard', 0.15), ('lightning_rod', 0.05)],
}
EXTRA = {  # the line's own, one for each 25 of the price
    'Flask cell': 'glass', 'Waterskin cell': 'leather', 'Coffer hold': 'redstone', 'Pannier hold': 'leather', 'Lanternwell reactor': 'glowstone', 'Knot reactor': 'amethyst_shard', 'Pinlock reactor': 'amethyst_shard',
    'Stormjar reactor': 'lightning_rod', 'Shearwater reactor': 'prismarine_crystals', 'Pearl engine': 'quartz', 'Dayfly engine': 'feather', 'Slipstone drive': 'amethyst_shard', 'Bellows drive': 'leather',
    'Vigil drive': 'lapis_lazuli', 'Tortoise ward shield': 'obsidian', 'Glance ward shield': 'glass_pane', 'Greenshell ward shield': 'emerald',
}


def bill(kind, design, m, worth):
    """Items worth as much as a mark's price, which is in iron ingots: iron, what its kind is built of, and diamonds in a dear one."""
    out, left = {}, worth
    def add(item, n):
        nonlocal left
        n = min(int(n), int(left / WORTH.get(item, 1)))
        if n > 0: out['minecraft:' + item] = out.get('minecraft:' + item, 0) + n; left -= n * WORTH.get(item, 1)
    of = MADE_OF.get(m['gun']['tool'] if kind == 'hardpoint' else kind, [])
    if worth >= 5 and design in EXTRA: add(EXTRA[design], round(worth / 25) or 1)
    if worth >= 40 and kind not in ('cell', 'hold'): add('diamond', worth * 0.3 / 12)
    for item, share in of:
        n = round(worth * share / WORTH.get(item, 1))
        if item == 'glass': n = min(n, 8 + 8 * m['class'])
        if item == 'copper_ingot' and n > 36: add('copper_block', n // 9); n %= 9
        add(item, n)
    left = round(left)
    if left >= 18: add('iron_block', left // 9 if m['class'] == 2 else (left - 32) // 9 if left > 64 else 0)
    add('iron_ingot', left)
    return out


def cost(kind, line, m):
    """Items for a mark without a price of its own: more for what it gives, and the line's own extra."""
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
        if m.get('lock') or m.get('aim'): return {iron: 4, 'minecraft:paper': 8, 'minecraft:gunpowder': 4}
        return {iron: 4, amethyst: 2 * int(m['rank']) // 2}
    if kind == 'structure': return {iron: 1 + m['hull'] // 2}
    raise KeyError(kind)


GROUPS = {**{'Weapons: ' + k: 'hardpoint' for k in ('ballistic', 'laser', 'particle', 'missile', 'em')}, 'Reactors': 'reactor', 'Engines': 'engine', 'Star drives': 'drive', 'Cockpits': 'cockpit', 'Rooms': 'cabin', 'Structure': 'structure', 'Ward shields': 'shield', 'Energy cells': 'cell', 'Holds': 'hold', 'Landing gear': 'gear', 'Bay doors': 'bay_door', 'Docking collars': 'collar', 'Equipment': 'fitting'}
GIVES = ['thrust', 'turn', 'seats', 'cargo', 'pens', 'hull', 'energy', 'make', 'ring', 'belt', 'carry', 'shield', 'turret', 'mend', 'throw', 'spool', 'refill', 'stations', 'found', 'em', 'lock', 'aim']
# Whose rooms each line with an inside has (Inside.java): the maker its real one is from. The rest are fitted out as the cockpit is.
INSIDE = {**dict.fromkeys(('Kestrel cockpit', 'Kestrel bridge', 'Long tongue bay door', 'Handclasp slim collar'), 'iron'),
          **dict.fromkeys(('Curlew cockpit', 'Curlew bridge', 'Heron bridge', 'Drawbridge bay door', 'Handclasp collar'), 'dome'),
          **dict.fromkeys(('Puffin cockpit', 'Puffin bridge', 'Velvet bay door', 'Crossing collar', 'Crossing hatch'), 'parlour'),
          **dict.fromkeys(('Mantis cockpit', 'Mantis bridge', 'Broad step bay door', 'Reach collar'), 'lantern'),
          **dict.fromkeys(('Finch cockpit', 'Finch bridge', 'Mantis command bridge', 'Foreman bay door', 'Anvil collar'), 'works')}
CARRIED = ('hardpoint', 'fitting', 'gear', 'shield')  # small: built from finer cubes
SINGLE = ('collar', 'reactor', 'drive', 'shield', 'cockpit')


def whole_part(name, design, class_, k):
    """The k-th mark, from nought, of a line and class that is drawn whole, in its true size; None if this one isn't yet."""
    seen = from_pictures.part(name, design, class_, k)
    if seen: return seen
    if (design, class_) in engines.SERIES: return engines.engine(design, class_, k)
    if name in landers.SERIES: return landers.lander(name)
    if (design, class_) in drives.SERIES: return drives.drive(design, class_, k)
    for of in (iron_and_dome, parlour_lantern_works):
        if name in of.SHAPES: return of.SHAPES[name]().s
    line, _, style = design.partition(' ')
    if line in GUNS and style in WAYS: return arms.gun(GUNS[line][0], line, style, class_, k)
    if style == 'ward shield': return arms.ward(WARDS[line], line, class_)
    if design in hulls.ROOMS: return cabs_and_rooms.room(design.split()[0], *hulls.ROOMS[design][2:])
    return cabs_and_rooms.cab_or_room(name, design, k) or stores.store(name, design, class_, k) or the_rest.part(name, design, class_, k)


def parts():
    """Every mark there are shapes for, a line's together and in order: (id, file)."""
    rows = [r for r in csv.DictReader(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'parts.csv')))]
    lines = {}
    for r in rows:
        design = re.sub(r' \d+$', '', r['name'])
        if r['group'] in GROUPS and design in SAYS: lines.setdefault(design, []).append(r)
    out = []
    for design, marks in lines.items():
        built = sum(r['phase'] == '1' for r in marks)
        for i, r in enumerate(marks):
            if r['phase'] != '1': continue
            kind, room = GROUPS[r['group']], {}
            same = [x['name'] for x in marks if x['class'] == r['class']]
            whole = whole_part(r['name'], design, r['class'], same.index(r['name'])) or SHAPES[design](i, len(marks))
            moves.animate(kind, r['name'], design, whole)
            if design == 'Outrigger mount': kind = 'tool_mount'
            if kind == 'cabin':  # as its plain one, whatever kind of module that is, but for its mass
                room = json.load(open(os.path.join(OUT, hulls.ROOMS[design][0] + '.json')))
                kind = room['kind']
                if design.split(' ', 1)[1] in hulls.OWN: room['gives'], room['cost'] = hulls.OWN[design.split(' ', 1)[1]]
                m = {**room['gives'], 'mass': room['mass'] + hulls.ROOMS[design][1], 'power': room.get('power', 0)}
            elif kind == 'structure': m = hulls.weight(design, i, whole.size)
            else: m = dict(f.split('=') for f in r['numbers'].split(';'))
            if kind == 'cockpit': m.setdefault('stations', m['seats'])
            finds, gun = [m.pop('needs')] if 'needs' in m else [], None
            if kind == 'hardpoint':
                gun = {'tool': m.pop('tool'), **{k: int(m.pop(k)) for k in ('energy', 'cooldown', 'range')}, 'damage': float(m.pop('damage'))}
                m['turret' if m.pop('style') == 'turret' else 'belt'] = 1
            m = {k: int(v) for k, v in m.items()}
            m['class'], m['rank'], m['gun'] = 'ABC'.index(r['class']), r['rank'], gun
            id_ = (r['name'] if len(marks) > 1 else design).lower().replace(' ', '_')  # for good: ships are saved with it
            name = (r['name'] if built > 1 else design).replace('Dome high', 'Dome long')  # two cells long; its id is older
            d = {'kind': kind, 'name': name, 'description': SAYS[design], 'class': r['class'], 'mass': m['mass']}
            if len(marks) > 1: d['line'] = design.lower().replace(' ', '_')
            if m.get('power'): d['power'] = m['power']
            d['gives'] = {k: m[k] for k in GIVES if m.get(k) and (m[k] != 100 or k not in ('mend', 'spool', 'refill'))}
            if gun: d['gun'] = gun
            d['cost'] = room.get('cost') or (bill(kind, design, m, m['price']) if m.get('price') else cost(kind, r['line'], m))
            if 'room' in room: d['room'] = room['room']
            if room.get('unlock'): finds.append(room['unlock'])
            elif not room and int(r['rank']) > 1: finds.append('rank' + r['rank'])
            if name in WITHHELD: finds.insert(0, 'withheld')
            if finds: d['unlock'] = '+'.join(finds)
            inside = design.split()[0].lower() if room else INSIDE.get(design)
            if inside: d['inside'] = inside
            if insides.fit(id_): d['fit'] = insides.fit(id_)
            if kind in SINGLE or kind == 'fitting' or room.get('limit'): d['limit'] = 1
            d.update(blocks.rebuild(whole.json(), kind in CARRIED))
            if kind == 'bay_door': landers.frame(d, r['line'])
            out.append((id_, d))
    return out


def write():
    old = [l.strip() for l in open(LIST)] if os.path.exists(LIST) else []
    all_ = parts()
    for id_ in old:
        if id_ and not id_.startswith('#') and id_ not in dict(all_): os.remove(os.path.join(OUT, id_ + '.json'))
    for id_, d in all_:
        lines = ',\n'.join(f'  {json.dumps(k)}: ' + ('[\n' + ',\n'.join('    ' + json.dumps(b) for b in v) + '\n  ]' if k in ('boxes', 'joints', 'fit') else json.dumps(v)) for k, v in d.items())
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
