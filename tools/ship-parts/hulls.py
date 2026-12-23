"""What the cockpits, rooms and hull shapes say of themselves and weigh, and the one bridge still drawn the old way, thirty-two units
a cell. Nothing shows what the Heron's counterpart looks like, so its shape is our own."""
from kit import Kit
import plates

BACK, DOWN = 'back', 'down'


# ---- cockpits and bridges: the pilot sits in the middle of the heart cell, and has to have hull or glass all over them -----


def heron_bridge(i, n):  # a fortress: ribbed armour, a tower over it, a mast on top
    k = Kit('Iron', (3, 2, 3), [BACK, DOWN], 'front', (1, 1, 2))
    k.b(2, 2, 0, 94, 32, 74, 'plain'); k.taper(2, 2, 74, 94, 32, 96, 'plain', n=3, dx=.3, top=.25)
    k.b(-1.5, 8, 6, 2, 26, 70, 'trim'); k.b(94, 8, 6, 97.5, 26, 70, 'trim')
    for z in (12, 26, 40, 54): k.b(-2.2, 10, z, -1.5, 24, z + 3, 'dark'); k.b(97.5, 10, z, 98.2, 24, z + 3, 'dark')
    k.b(14, 32, 26, 82, 60, 72, 'plain'); k.b(14, 32, 72, 82, 43, 95, 'dark'); k.b(12, 60, 24, 84, 63, 90, 'trim')
    k.canopy(18, 44, 72, 78, 56, 93.5, nx=6, nz=2); k.b(16, 56.6, 72, 80, 60, 96, 'dark')
    for x in (13.7, 82.3): k.portholes(x, 46, 30, 70, 8)
    for x in (1.7, 94.3): k.portholes(x, 27.5, 10, 66, 9)
    k.b(40, 63, 32, 56, 67, 52, 'trim'); k.b(47, 67, 36, 49, 80, 38, 'steel'); k.b(36, 78, 36.5, 60, 80, 37.5, 'steel'); k.b(40, 80, 36.5, 56, 81, 37.5, 'bronze')
    k.dish(24, 63, 62, 7); k.dome(70, 63, 62, 6); k.dome(26, 63, 38, 4); k.antenna(76, 63, 36, 16); k.antenna(72, 63, 32, 10); k.antenna(20, 63, 70, 8)
    k.b(20, 32, 6, 44, 35, 20, 'dark'); k.b(52, 32, 6, 76, 35, 20, 'dark')
    k.headlights((24, 40, 56, 72), 10, 97); k.lamps(-1.5, 97.5, 20, 60); k.b(42, 4, 96, 54, 8, 98, 'dark'); k.b(45, 5, 98, 51, 7, 98.6, 'glow')
    return k.done()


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
    'Mantis command bridge': 'The smooth pebble three cells across, light for a bridge of its class.',
    'Kestrel bridge': 'A broad armoured head on a narrower neck, with one long slit of glass.',
    'Mantis bridge': 'The smooth pebble at full size, three cells wide and three long, with glass from cheek to cheek.',
    'Heron bridge': 'A fortress: ribbed walls, a tower over them and a mast on top. The helm is at the head of the tower.',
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
