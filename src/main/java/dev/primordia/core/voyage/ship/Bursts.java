package dev.primordia.core.voyage.ship;

import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Damage inside a ship: while a hit keeps power out of a system, a wall panel in the room nearest that system stands burst. Someone
 * may fix it by hand to have the power back at once. It is never needed: the power comes back in its own time and the panel closes.
 */
public final class Bursts {
    private Bursts() {}

    /** How long Use is held on a panel, and the iron ingots that takes. */
    public static final int FIX_TICKS = 60, INGOTS = 1;
    /** Panels at least this many blocks apart, where there is room for it, so that two can be told apart. */
    private static final int APART = 2;

    /**
     * The wall block whose panel bursts for a system: at eye height, looking into a room, with nothing before it, and as near the
     * system as can be. A bare wall comes before one that has a shelf or a locker on it. Never a screen or the rim of a hatch.
     *
     * @param taken panels that are burst already
     * @param clear whether a place in a room has nothing of a player's in it that would hide the panel
     */
    public static Optional<Rooms.Spot> panel(ShipLayout ship, Rooms.Shell shell, PowerSystem system, Collection<Rooms.Spot> taken, Predicate<Rooms.Spot> clear) {
        double[] at = middle(ship, system);
        return shell.looks().entrySet().stream()
                .filter(e -> shell.pieces().get(e.getKey()) == Rooms.Piece.WALL && may(e.getValue().detail()) && !taken.contains(e.getKey()))
                .filter(e -> {
                    Rooms.Spot before = before(e.getKey(), e.getValue().facing());
                    return e.getValue().facing().y == 0 && shell.pieces().get(before) == Rooms.Piece.FREE && clear.test(before);
                })
                .min(Comparator.<java.util.Map.Entry<Rooms.Spot, Inside.Look>>comparingInt(e -> taken.stream().anyMatch(t -> apart(t, e.getKey()) < APART) ? 1 : 0)
                        .thenComparingDouble(e -> far(e.getKey(), at) + (e.getValue().detail() == Inside.Detail.NONE ? 0 : Rooms.ACROSS))
                        .thenComparingInt(e -> e.getKey().x()).thenComparingInt(e -> e.getKey().y()).thenComparingInt(e -> e.getKey().z()))
                .map(java.util.Map.Entry::getKey);
    }

    /** The place in the room that a wall block looks at. */
    public static Rooms.Spot before(Rooms.Spot wall, Side facing) {
        return new Rooms.Spot(wall.x() + facing.x, wall.y(), wall.z() + facing.z);
    }

    private static boolean may(Inside.Detail d) {
        return !d.live() && d != Inside.Detail.RIM_LEFT && d != Inside.Detail.RIM_RIGHT;
    }

    private static int apart(Rooms.Spot a, Rooms.Spot b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
    }

    private static double far(Rooms.Spot s, double[] at) {
        return Math.sqrt((s.x() - at[0]) * (s.x() - at[0]) + (s.y() - at[1]) * (s.y() - at[1]) + (s.z() - at[2]) * (s.z() - at[2]));
    }

    /** The middle of a system's first module, counted as the rooms are; the ship's own first cell if it has none. */
    private static double[] middle(ShipLayout ship, PowerSystem system) {
        var cells = ship.modules().stream().filter(p -> p.variant().flatMap(PowerSystem::of).filter(system::equals).isPresent()).findFirst()
                .or(() -> ship.modules().stream().findFirst()).map(ShipLayout.Placed::cells).orElseThrow();
        double x = 0, y = 0, z = 0;
        for (ShipLayout.Cell c : cells) {
            x += (c.x() - Rooms.CELL_X + 0.5) * Rooms.ACROSS / cells.size();
            y += (c.y() * Rooms.UP + 2.0) / cells.size();
            z += (c.z() - Rooms.CELL_Z + 0.5) * Rooms.ACROSS / cells.size();
        }
        return new double[]{x, y, z};
    }
}
