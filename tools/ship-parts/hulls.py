"""What the cockpits, rooms and hull shapes say of themselves and weigh."""
import plates

# ---- rooms and hull shapes ---------------------------------------------------------------------------------------------------------


# What every maker makes: the plain module it does the work of, its cells across and along, and what it says after how the maker builds.
KINDS = {
    'berth': ('quarters', 1, 2, 'the Ship\'s Nest and two bunks, with a corner to sit in.'),
    'quarters': ('quarters', 1, 2, 'the Ship\'s Nest, two bunks and a long desk.'),
    'bunk room': ('bunk_room', 1, 2, 'two bunks for crew. A ship may have two.'),
    'galley': ('galley', 2, 3, 'a mess hall two cells wide and three long, with a larder and a stove. Food eaten aboard fills 20% more.'),
    'workshop': ('workshop', 1, 2, 'the Fitter\'s bench: a crafting grid aboard, and near it the hull mends slowly from iron in the hold, out of a fight and never past 60%.'),
    'lab': ('lab', 1, 2, 'the study bench. Surveys made while this is your ship pay 25% more DNA.'),
    'sick bay': ('sick_bay', 1, 2, 'the medic\'s station. Everyone aboard mends 1 health every 2 seconds, out of a fight.'),
    'engine room': ('engine_room', 1, 3, 'the engine board, three cells long. Knocked-out systems mend twice as fast.'),
    'chart room': ('chart_room', 1, 2, 'the chart table, where anyone aboard can read the galaxy map.'),
    'helm room': ('engine_station', 1, 2, 'a seat at the ship\'s power. Whoever sits here shares it out while the pilot flies.'),
    'gunnery room': ('gunnery', 2, 2, 'the gunner\'s desk, two cells wide and long. It fires the belt\'s weapons and points the turrets.'),
    'armoury': ('cabin', 1, 2, 'racks and cases for what a crew fights with. Nine cargo slots.'),
    'pen': ('pen', 2, 2, 'a pen with bars, two cells wide and long, for one large creature or three small ones.'),
    'store': ('hold', 1, 1, 'a small hold you can walk into. Nine cargo slots.'),
    'cargo hall': ('deep_hold', 2, 2, 'a hold two cells wide and long that you can walk into. Twenty-seven cargo slots.'),
    'stair': ('cabin', 1, 1, 'a landing between two decks. Join a room above or below it and a ladder leads there.'),
}
# How each builds, and the mass of its rooms beside the plain ones.
BUILT = {'Iron': ('Behind thick armour', 3), 'Works': ('Between pipes and rails', 2), 'Dome': ('In a soft white shell', 0), 'Parlour': ('In wood and brass', -1), 'Lantern': ('Slim and brightly lit', -3)}
# Each room's plain one, its mass beside it, and its cells across and along.
ROOMS = {f'{maker} {kind}': (plain, mass, wide, long_) for maker, (_, mass) in BUILT.items() for kind, (plain, wide, long_, _) in KINDS.items()}
# What these give in place of their plain one's, and cost.
OWN = {'armoury': ({'cargo': 9, 'hull': 5}, {'minecraft:iron_ingot': 8, 'minecraft:chest': 1}), 'stair': ({'hull': 4}, {'minecraft:iron_ingot': 4, 'minecraft:ladder': 4})}
# Hull and mass.
HULLS = {'Iron cowl': (None, 5, 9), 'Iron keel': (None, 5, 10), 'Iron wing': (None, 5, 10), 'Dome window': (None, 2, 3), 'Dome top fins': (None, 2, 3), 'Dome nose cone': (None, 4, 6),
         'Parlour brace': (None, 4, 7), 'Parlour nose': (None, None, None), 'Lantern slope': (None, None, None), 'Works lamp mast': (None, 2, 3), 'Works pipes': (None, 3, 5)}
SAYS = {
    'Finch cockpit': 'A small round shell with a framed canopy. Light, and yours from the start.',
    'Curlew cockpit': 'Cream and brass round one tall window.',
    'Kestrel cockpit': 'Ribbed armour and a slit of glass under a heavy brow.',
    'Mantis cockpit': 'A smooth pebble with the glass flush in its brow.',
    'Puffin cockpit': 'A long, low working cab with a chiselled bow, and room for three.',
    'Curlew bridge': 'A great cut gem of cream and brass, three cells wide, drawn to an edge at the bow.',
    'Puffin bridge': 'One wide band of window under a jutting visor, and five seats.',
    'Finch bridge': 'A boxy wheelhouse on a narrow keel, with tall windows that lean out over the bow.',
    'Mantis command bridge': 'A narrow glazed spine two cells high, falling to the bow between two fat pods.',
    'Kestrel bridge': 'A broad armoured head on a narrower neck, with one long slit of glass.',
    'Mantis bridge': 'The smooth pebble drawn out long, with windows in its crown and a dark band round its brow.',
    'Heron bridge': 'A long faceted boat of a bridge: its cut bow is all window, and a pod hangs on an arm at either side.',
    'Iron cowl': 'A full-height bow that slopes down to a blunt lip.', 'Iron keel': 'A deep blade under the hull.', 'Iron wing': 'A thick armoured wing with a mount on its back. Flip it for the other side.',
    'Dome window': 'A round eye of glass, for a roof or a flank.', 'Dome top fins': 'Cooling fins for the top of the ship.', 'Dome nose cone': 'A round nose for the front of a room.', 'Parlour brace': 'A strut that holds two parts a cell apart.',
    'Parlour nose': 'A long nose banded in brass, two cells from stern to bow. Five makes.', 'Lantern slope': 'A clean slope from a roof down to a deck, three cells wide and two long.', 'Works lamp mast': 'A lamp on a tall splayed frame, two cells high, to be seen by.', 'Works pipes': 'An open rack of pipes that runs along a roof.',
}

SAYS.update({f'{maker} {kind}': f'{how}: {says}' for maker, (how, _) in BUILT.items() for kind, (_, _, _, says) in KINDS.items()})

# The rest of the hull shapes. Their hull and mass go by how many cells they fill.
HULLS.update({name: (draw, None, None) for name, (draw, _) in plates.PLATES.items()})
SAYS.update({name: says for name, (_, says) in plates.PLATES.items()})


def weight(design, i, size):
    """Hull and mass of a mark: two and three for one cell, and never more than five and ten."""
    _, hull, mass = HULLS[design]
    if hull is not None and i == 0: return {'hull': hull, 'mass': mass}
    cells = size[0] * size[1] * size[2]
    return {'hull': min(5, 1 + cells), 'mass': min(10, 1 + 2 * cells)}
