"""What the cockpits, rooms and hull shapes say of themselves and weigh."""
import plates

# ---- hull shapes ---------------------------------------------------------------------------------------------------------


# Each room's plain one, which it does the work of, and its mass beside it; then its cells.
ROOMS = {'Iron quarters': ('quarters', 3, 1, 1), 'Dome quarters': ('quarters', 0, 1, 1), 'Parlour quarters': ('quarters', -1, 1, 1), 'Works galley': ('galley', 2, 2, 3), 'Parlour galley': ('galley', -1, 2, 3),
         'Works workshop': ('workshop', 2, 1, 2), 'Dome bunk room': ('bunk_room', 0, 1, 2), 'Lantern bunk room': ('bunk_room', -3, 1, 2)}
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
    'Iron quarters': 'The ship\'s home behind armour: the Ship\'s Nest and two bunks.', 'Dome quarters': 'The ship\'s home in a round white shell: the Ship\'s Nest and two bunks.',
    'Parlour quarters': 'The ship\'s home in wood and brass: the Ship\'s Nest and two bunks.', 'Works galley': 'A mess hall two cells wide and three long, with a larder and a stove. Food eaten aboard fills 20% more.',
    'Parlour galley': 'A dining room two cells wide and three long, with a larder and a stove. Food eaten aboard fills 20% more.', 'Works workshop': 'A long room with the Fitter\'s bench: a crafting grid aboard, and near it the hull mends slowly from iron in the hold, out of a fight and never past 60%.',
    'Dome bunk room': 'A long round room with two bunks for crew. A ship may have two.', 'Lantern bunk room': 'A slim, lit room with two bunks for crew. A ship may have two.',
    'Iron cowl': 'A full-height bow that slopes down to a blunt lip.', 'Iron keel': 'A deep blade under the hull.', 'Iron wing': 'A thick armoured wing with a mount on its back. Flip it for the other side.',
    'Dome window': 'A round eye of glass, for a roof or a flank.', 'Dome top fins': 'Cooling fins for the top of the ship.', 'Dome nose cone': 'A round nose for the front of a room.', 'Parlour brace': 'A strut that holds two parts a cell apart.',
    'Parlour nose': 'A long nose banded in brass, two cells from stern to bow. Five makes.', 'Lantern slope': 'A clean slope from a roof down to a deck, three cells wide and two long.', 'Works lamp mast': 'A lamp on a tall splayed frame, two cells high, to be seen by.', 'Works pipes': 'An open rack of pipes that runs along a roof.',
}

# The rest of the hull shapes. Their hull and mass go by how many cells they fill.
HULLS.update({name: (draw, None, None) for name, (draw, _) in plates.PLATES.items()})
SAYS.update({name: says for name, (_, says) in plates.PLATES.items()})


def weight(design, i, size):
    """Hull and mass of a mark: two and three for one cell, and never more than five and ten."""
    _, hull, mass = HULLS[design]
    if hull is not None and i == 0: return {'hull': hull, 'mass': mass}
    cells = size[0] * size[1] * size[2]
    return {'hull': min(5, 1 + cells), 'mass': min(10, 1 + 2 * cells)}
