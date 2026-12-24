"""What stands inside single parts, each laid out by hand after pictures of the part it matches (Fit.java). make.py runs this.

A part's inside is a list of [piece, x, y, z, side]: blocks from its left, bottom and back corner, walls counted in, so a cell's
first free place is 1, 1, 1 and it has 4 across, 3 up and 4 along. The side is the wall a thing has its back to, or where whoever
sits at it looks. What would stand in a doorway is left out by the game, so nothing a room can't do without stands at 2 or 3 of
a side that joins."""
import functools

SIDES = {'left': 'right', 'right': 'left', 'front': 'front', 'back': 'back'}


class Fit:
    def __init__(self, wide, high, long):
        self.w, self.h, self.l, self.all = wide * 5, high * 4, long * 5, []

    def put(self, piece, x, z, to='front', y=1):
        self.all.append([piece, x, y, z, to]); return self

    def both(self, piece, x, z, to='front', y=1):
        """The same on both sides of the middle."""
        return self.put(piece, x, z, to, y).put(piece, self.w - x, z, SIDES[to], y)

    def desk(self, x, z, to='front', y=1, both=True):
        """A crew's station: a dashboard with its seat before it."""
        dx, dz = {'front': (0, -1), 'back': (0, 1), 'left': (1, 0), 'right': (-1, 0)}[to]
        f = self.both if both else self.put
        f('dash', x, z, to, y); return f('seat', x + dx, z + dz, to, y)

    def pilot(self, x, z, y=1, wing=1):
        """The helm and its seat, with the map in the same console beside it."""
        self.put('helm', x, z, 'front', y).put('seat', x, z - 1, 'front', y)
        return self.put('dash', x + wing, z, 'front', y)

    def tall(self, piece, x, z, to='front', y=1, up=3, both=True):
        for i in range(up): (self.both if both else self.put)(piece, x, z, to, y + i)
        return self

    def stair(self, xs, z, way, y=1):
        """Four steps from z, up towards the front (1) or the back (-1), the deck over them and just before them open."""
        to = 'front' if way > 0 else 'back'
        for x in xs:
            self.put('free', x, z - way, to, y + 3)  # and before them, for the tallest head
            for i in range(4):
                self.put('step', x, z + way * i, to, y + i)
                if i < 3: self.put('free', x, z + way * i, to, y + 3)
        return self


def armstrong():
    """The pilot in the nose between two drums; two crew behind, each before a bank of screens; a panel for the hold."""
    return (Fit(1, 1, 1).pilot(2, 4).tall('pillar', 1, 3).desk(1, 2).both('screens', 1, 2, 'front', 2)
            .put('screens', 4, 1, 'right', 2))


def commander():
    """The same rooms in a bridge of two decks."""
    f = Fit(1, 2, 1).pilot(2, 4).tall('pillar', 1, 3)
    f.put('dash', 1, 2).put('seat', 1, 1).put('screens', 1, 2, 'front', 2)
    for y in (1, 2, 3, 4): f.put('ladder', 4, 1, 'back', y)
    f.desk(1, 4, 'front', 5).both('screens', 1, 2, 'left', 6).both('counter', 1, 2, 'left', 5)
    return f.put('screens', 4, 2, 'front', 2).put('counter', 4, 2, 'front')


def phobos():
    """One seat behind a great pale console, and a workshop of an entrance: cabinets, racks, red benches, a desk on the left."""
    f = Fit(1, 1, 2).pilot(2, 9).desk(1, 5, 'left', both=False)
    f.both('couch', 1, 1, 'left').put('couch', 1, 2, 'left').put('couch', 4, 2, 'right')
    f.tall('cabinet', 1, 4, 'left', up=2, both=False).tall('cabinet', 4, 5, 'right', up=2, both=False).tall('cabinet', 1, 6, 'left', up=2)
    f.put('counter', 4, 4, 'right').put('screens', 4, 4, 'right', 2)
    for z in (2, 4): f.both('overhead', 1, z, 'left', 3)
    return f.both('rail', 1, 7, 'front')


def samurai():
    """Open and pale: the pilot in the middle, a crew chair to each side a step behind, lockers along the walls."""
    return (Fit(1, 1, 1).pilot(2, 4).desk(1, 3).both('counter', 1, 1, 'left').both('screens', 1, 1, 'left', 2)
            .put('overhead', 2, 3, 'front', 3).put('overhead', 3, 3, 'front', 3))


def viking():
    """A gangway between walls of screens, an arch, and beyond it four crew desks, two to a side, before the pilot's."""
    f = Fit(1, 1, 2).pilot(2, 9).desk(1, 8).desk(1, 6).tall('pillar', 1, 4)
    for z in (1, 2, 3): f.both('counter', 1, z, 'left').both('screens', 1, z, 'left', 2)
    for x in (1, 2, 3, 4): f.put('overhead', x, 7, 'front', 3)
    return f


def magellan_1():
    """White cupboards by the hatch, slanted struts, two crew chairs with a screen on an arm each, the pilot far forward."""
    f = Fit(1, 1, 2).pilot(2, 9).desk(1, 6).both('counter', 1, 7, 'left').tall('pillar', 1, 4)
    for z in (1, 2): f.both('counter', 1, z, 'left')
    for x in (2, 3): f.put('overhead', x, 4, 'front', 3).put('overhead', x, 8, 'front', 3)
    return f.both('overhead', 1, 7, 'front', 3)


def magellan_2():
    """Two crew chairs turned to the walls in a wide round room; from there a neck leads to the pilot."""
    f = Fit(1, 1, 2).pilot(2, 9).desk(1, 2, 'left', both=False).desk(4, 4, 'right', both=False).both('counter', 1, 1, 'left').put('screens', 1, 2, 'left', 2)
    f.put('screens', 1, 4, 'left', 2).put('counter', 1, 4, 'left')  # the chairs stand one past the other, so that the biggest body gets by
    f.tall('pillar', 1, 5)
    for z in (6, 7): f.tall('cabinet', 1, z, 'left')
    return f.put('screens', 4, 4, 'right', 2).put('overhead', 2, 6, 'front', 3).put('overhead', 3, 6, 'front', 3)


def overseer():
    """A ring of windows: the pilot at the front, a crew chair at each side wall before red screens, a rail round the hatch."""
    return (Fit(1, 1, 1).pilot(2, 4).both('seat', 1, 2, 'left').both('screens', 1, 2, 'left', 2).both('screens', 1, 1, 'left', 2)
            .both('counter', 1, 1, 'left').both('rail', 1, 3, 'front'))


def himeji():
    """The Samurai's, larger: arms to every chair, a console along the whole front."""
    return (Fit(1, 1, 1).pilot(2, 4).both('counter', 1, 4).desk(1, 3).both('screens', 1, 3, 'left', 2)
            .tall('cabinet', 1, 1, 'left', up=2).put('overhead', 2, 4, 'front', 3).put('overhead', 3, 4, 'front', 3))


def cabot():
    """Two decks: the pilot raised in the middle of a wide bow, a crew chair far out on each side, stairs down along both walls."""
    f = Fit(3, 2, 2).pilot(7, 9, 5).desk(2, 9, 'front', 5)
    f.both('rail', 5, 6, 'front', 5).both('rail', 4, 6, 'front', 5)
    f.stair((1, 2, 13, 14), 5, -1)
    for z in (2, 3, 4, 5, 6): f.both('rail', 3, z, 'left', 5)
    f.both('rail', 1, 7, 'back', 5).both('rail', 2, 7, 'back', 5)
    f.both('counter', 5, 1, 'back', 5).both('screens', 5, 1, 'back', 6).both('counter', 6, 1, 'back', 5).both('screens', 6, 1, 'back', 6)
    for x in (4, 7): f.both('overhead', x, 7, 'front', 7)
    return f.tall('pillar', 4, 5).tall('cabinet', 1, 8, 'left', up=2)


def drake():
    """Two decks: two chairs out ahead of the pilot, a lit table in a railed square behind them, desks along both walls under long
    banks of screens, more screens in the room behind, and a wide stair down."""
    f = Fit(3, 2, 4).pilot(7, 16, 5).desk(4, 19, 'front', 5)
    for x in (7, 8):
        for z in (11, 12): f.put('table', x, z, 'front', 5)
    for z in (10, 11, 12): f.both('rail', 5, z, 'left', 5)
    f.both('rail', 6, 13, 'front', 5)
    for z in (8, 10): f.desk(1, z, 'left', 5)
    for z in (7, 9, 11): f.both('counter', 1, z, 'left', 5)
    for z in (7, 8, 9, 10, 11): f.both('screens', 1, z, 'left', 6)
    for z in (1, 2, 3, 4): f.both('counter', 1, z, 'left', 5).both('screens', 1, z, 'left', 6)
    f.stair((6, 7, 8, 9), 3, 1)
    for z in (2, 3, 4, 5, 6): f.both('rail', 5, z, 'right', 5)
    for x in (5, 7): f.both('overhead', x, 15, 'front', 7)
    f.both('counter', 1, 9, 'left').tall('cabinet', 1, 11, 'left', up=2)
    return f.both('rail', 5, 7, 'front')


def ares():
    """Two pilots side by side at the glass, a rail behind them; a lit table between banded pillars; green lockers at the back."""
    f = Fit(1, 1, 2).put('helm', 2, 9).put('seat', 2, 8).desk(3, 9, both=False).both('rail', 1, 7)
    f.tall('pillar', 1, 5, both=False).tall('pillar', 1, 2, both=False)
    for x in (1, 2):
        for z in (3, 4): f.put('table', x, z)
    f.put('overhead', 1, 6, 'front', 3).put('overhead', 2, 6, 'front', 3).tall('cabinet', 4, 1, 'right', up=2, both=False)
    return f.desk(4, 6, 'right', both=False).put('screens', 4, 6, 'right', 2)


def kon_tiki_1():
    """Four chairs behind the pilot's, two to a side, under rows of screens; more of them on the back wall."""
    f = Fit(1, 1, 2).pilot(2, 9)
    for z in (7, 5): f.both('seat', 1, z)
    for x in (1, 2, 3, 4): f.put('overhead', x, 8, 'front', 3)
    return f.both('screens', 1, 1, 'back', 2).both('counter', 1, 1, 'back').both('rail', 1, 3, 'left').both('overhead', 1, 5, 'left', 3)


def kon_tiki_2():
    """Wider: six chairs in a half ring round the pilot's, a console in the middle behind them, railed steps along the sides."""
    f = Fit(2, 1, 2).put('helm', 5, 9).put('seat', 5, 8).both('dash', 4, 9)
    f.both('seat', 3, 7).both('seat', 2, 8).both('seat', 1, 5)
    for x in (4, 5, 6): f.put('dash', x, 4)
    for z in (2, 3, 4): f.both('rail', 2, z, 'left')
    for x in (1, 4): f.both('counter', x, 1, 'back').both('screens', x, 1, 'back', 2)
    return f.put('counter', 5, 1, 'back').put('screens', 5, 1, 'back', 2).both('overhead', 1, 6, 'left', 3).both('overhead', 1, 7, 'left', 3)


def captain():
    """A long pale desk along the wall, the bunk past it, tall cases on the other side."""
    f = Fit(1, 1, 1).put('nest', 1, 1, 'left').put('counter', 1, 2, 'left').put('counter', 1, 3, 'left')
    f.put('bunk', 1, 4, 'left').put('bunk', 1, 4, 'left', 2)
    return f.tall('cabinet', 4, 1, 'right', up=2, both=False)


def workshop():
    """A gangway between benches: shelves and a long counter on one side, the great workbench on the other."""
    f = Fit(1, 1, 2).put('bench', 4, 6, 'right').put('bench', 4, 5, 'right').put('counter', 4, 7, 'right').put('screens', 4, 6, 'right', 2)
    f.tall('cabinet', 1, 1, 'left', up=2, both=False).tall('cabinet', 1, 9, 'left', up=2, both=False).put('counter', 4, 1, 'right')
    for z in (3, 4, 5, 6): f.put('counter', 1, z, 'left')
    return f.put('screens', 1, 4, 'left', 2).put('overhead', 2, 5, 'left', 3).put('overhead', 3, 5, 'left', 3)


def deimos_bay():
    """A long low locker down one wall under a case of gas bottles, a rail over its end; pipes in a recess across from it."""
    f = Fit(1, 1, 2).tall('pillar', 4, 6, both=False).tall('pillar', 4, 7, both=False).put('rail', 4, 5, 'right')
    for z in (2, 3, 4): f.put('counter', 1, z, 'left')
    for z in (3, 4): f.put('cabinet', 1, z, 'left', 2)
    return f.put('screens', 1, 2, 'left', 2).put('rail', 1, 5, 'left').put('overhead', 1, 7, 'left', 3).put('overhead', 4, 3, 'right', 3)


def nova_bay():
    """Shelves between the ribs of the back wall with crates before them, and a braced girder on either side of the way out."""
    f = Fit(1, 1, 2).tall('cabinet', 1, 1, 'back', up=2).both('couch', 1, 2, 'left').both('couch', 1, 3, 'left')
    f.put('counter', 1, 4, 'left').put('screens', 1, 4, 'left', 2)
    return f.tall('pillar', 1, 6).both('rail', 1, 7, 'left').both('rail', 1, 8, 'left').both('overhead', 1, 3, 'left', 3)


def taiyo_bay():
    """A steel bottle upright in a pale wall beside the hold's screen, a great strut at the ramp, nets under the roof."""
    f = Fit(1, 1, 1).put('counter', 1, 1, 'left').put('screens', 1, 1, 'left', 2).tall('pillar', 1, 2, both=False).tall('pillar', 1, 4, both=False)
    return f.tall('cabinet', 4, 1, 'right', up=2, both=False).put('overhead', 1, 3, 'left', 3).put('overhead', 4, 2, 'right', 3)


def hope_bay():
    """Dark cupboards from end to end, two fat bottles in a frame by the floor, a kit on the wall, thick ribs before the hatch."""
    f = Fit(1, 1, 2).tall('cabinet', 4, 1, 'right', both=False).put('counter', 4, 2, 'right').put('screens', 4, 2, 'right', 2)
    f.tall('cabinet', 4, 3, 'right', up=2, both=False).put('larder', 4, 5, 'right').tall('pillar', 1, 6)
    f.tall('cabinet', 1, 1, 'left', both=False).tall('cabinet', 1, 3, 'left', up=2, both=False).put('couch', 1, 2, 'left')
    return f.both('rail', 1, 7, 'left')


def stroud_bay():
    """Two boxes on the wall with a pipe up from them, a little screen by the hold's, flat cupboards round the corner."""
    f = Fit(1, 1, 1).tall('cabinet', 1, 2, 'left', up=2, both=False).tall('cabinet', 1, 3, 'left', up=2, both=False).put('pillar', 1, 3, 'left', 3)
    return f.put('counter', 1, 1, 'back').put('screens', 1, 1, 'back', 2).put('counter', 2, 1, 'back').put('screens', 2, 1, 'back', 2).tall('cabinet', 4, 1, 'back', both=False)


PARTS = {**{f'finch_cockpit_{i}': armstrong for i in range(1, 6)}, 'mantis_command_bridge': commander, **{f'kestrel_cockpit_{i}': phobos for i in range(1, 7)},
         **{f'mantis_cockpit_{i}': samurai for i in range(1, 7)}, **{f'puffin_cockpit_{i}': viking for i in range(1, 6)},
         'curlew_cockpit_1': magellan_1, 'curlew_cockpit_2': magellan_1, **{f'curlew_cockpit_{i}': magellan_2 for i in (3, 4, 5)},
         **{f'finch_bridge_{i}': overseer for i in (1, 2, 3)}, 'mantis_bridge_1': himeji, 'mantis_bridge_2': himeji,
         **{f'curlew_bridge_{i}': cabot for i in (1, 2, 3)}, 'heron_bridge_1': drake, 'heron_bridge_2': drake, **{f'kestrel_bridge_{i}': ares for i in range(1, 5)},
         'puffin_bridge_1': kon_tiki_1, 'puffin_bridge_2': kon_tiki_1, **{f'puffin_bridge_{i}': kon_tiki_2 for i in (3, 4, 5)},
         'iron_quarters': captain, 'parlour_quarters': captain, 'works_workshop': workshop,
         'long_tongue_bay_door': deimos_bay, 'drawbridge_bay_door': nova_bay, 'broad_step_bay_door': taiyo_bay, 'foreman_bay_door': hope_bay, 'velvet_bay_door': stroud_bay}


@functools.lru_cache(None)
def _of(make): return make().all


def fit(id_):
    """What stands in this part, or None for what every part of its kind has."""
    return _of(PARTS[id_]) if id_ in PARTS else None
