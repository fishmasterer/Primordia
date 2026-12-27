package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ship.ShipLayout.Cell;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Where a ship's rooms go in a refit, so that what players put in them can go along. A room is known by its module; places in it are
 * counted from the module's first cell as its file has it, whichever way it is turned on the ship.
 */
public final class Moves {
    private Moves() {}

    /** The middle of a cell in blocks from its first corner, for the blocks 0 to {@link Rooms#ACROSS} it takes up. */
    private static final double MIDDLE = Rooms.ACROSS / 2.0;

    /**
     * Which room of the new design each room of the old one is. The same part in the same place is itself, and so is another of its
     * kind that takes its very place; then the nearest of the same part that is left, then the nearest of its kind. One with no entry
     * is gone. Passages through trusses and the like are rooms here too, for things can stand in them.
     */
    public static Map<Placed, Placed> of(ShipLayout from, ShipLayout to) {
        List<Placed> old = new ArrayList<>(Rooms.walked(from, false)), now = new ArrayList<>(Rooms.walked(to, false));
        Map<Placed, Placed> out = new LinkedHashMap<>();
        pair(old, now, out, Placed::equals);
        pair(old, now, out, (a, b) -> !a.id().equals(b.id()) && alike(a, b) && Set.copyOf(a.cells()).equals(Set.copyOf(b.cells())));
        pair(old, now, out, (a, b) -> a.id().equals(b.id()));
        pair(old, now, out, Moves::alike);
        return out;
    }

    /** Pairs rooms off that go together, the two nearest to each other first. */
    private static void pair(List<Placed> old, List<Placed> now, Map<Placed, Placed> out, BiPredicate<Placed, Placed> same) {
        record Two(Placed a, Placed b, double far) {}
        List<Two> all = new ArrayList<>();
        for (Placed a : old) for (Placed b : now) if (same.test(a, b)) all.add(new Two(a, b, Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z()) + (a.turn() == b.turn() && a.flip() == b.flip() ? 0 : 0.5)));
        all.sort(Comparator.comparingDouble(Two::far)); // which keeps the order of the designs among equals
        for (Two t : all) if (old.contains(t.a) && now.contains(t.b)) {
            old.remove(t.a);
            now.remove(t.b);
            out.put(t.a, t.b);
        }
    }

    /** Whether two parts are the same kind of room. */
    public static boolean alike(Placed a, Placed b) {
        return kind(a.id()).isPresent() && kind(a.id()).equals(kind(b.id()));
    }

    /** What kind of room a part is, as a word that is kept in saves: what it is to live aboard for, or else what the part is. */
    public static Optional<String> kind(String part) {
        return Modules.get(part).map(v -> v.room() == null ? v.kind().id() : "room/" + v.room().id());
    }

    /** Whether what stands in a room can be left where it is: the same place is in the same room as before, turned the same way. */
    public static boolean stays(Placed a, Placed b) {
        if (b == null || a.equals(b)) return b != null;
        // Another part, or the same one turned where it stands, if that is all the same inside.
        return Set.copyOf(a.cells()).equals(Set.copyOf(b.cells())) && (!a.id().equals(b.id()) || !turns(a));
    }

    /**
     * Whether a room's inside turns as the module does. Of one with nothing of its own in its file, and one cell large, the inside is
     * furnished by where its walls are, so there furniture is only carried and never turned.
     */
    static boolean turns(Placed p) {
        return p.cells().size() > 1 || p.variant().map(v -> !v.fit().isEmpty()).orElse(false);
    }

    /** How often its inside is turned to the right. */
    public static int turn(Placed p) {
        return turns(p) ? p.turn() : 0;
    }

    /** Whether its inside is flipped, before it is turned. */
    public static boolean flip(Placed p) {
        return turns(p) && p.flip();
    }

    /**
     * The room each open place of a ship's inside belongs to. A place between two rooms that are open to each other is in the one that
     * stays where it is, if either does, or else in one that only moves.
     */
    public static Map<Rooms.Spot, Placed> owners(ShipLayout ship, Rooms.Shell shell, Map<Placed, Placed> moves) {
        List<Placed> modules = new ArrayList<>(Rooms.walked(ship, false));
        modules.sort(Comparator.comparingInt(p -> !moves.containsKey(p) ? 2 : stays(p, moves.get(p)) ? 0 : 1));
        Map<Rooms.Spot, Placed> out = new HashMap<>();
        for (Placed p : modules) for (Cell c : p.cells()) {
            int x0 = (c.x() - Rooms.CELL_X) * Rooms.ACROSS, y0 = c.y() * Rooms.UP, z0 = (c.z() - Rooms.CELL_Z) * Rooms.ACROSS;
            for (int x = 0; x <= Rooms.ACROSS; x++) for (int y = 0; y <= Rooms.UP; y++) for (int z = 0; z <= Rooms.ACROSS; z++) {
                Rooms.Spot s = new Rooms.Spot(x0 + x, y0 + y, z0 + z);
                if (shell.pieces().containsKey(s)) out.putIfAbsent(s, p);
            }
        }
        return out;
    }

    /** A place in blocks, or a point, in a room as its file has it. */
    public static double[] local(Placed p, double x, double y, double z) {
        double dx = x - base(p.x(), Rooms.CELL_X) - MIDDLE, dz = z - base(p.z(), Rooms.CELL_Z) - MIDDLE;
        for (int i = 0; i < turn(p); i++) {
            double was = dx;
            dx = -dz;
            dz = was;
        }
        return new double[]{(flip(p) ? -dx : dx) + MIDDLE, y - p.y() * Rooms.UP, dz + MIDDLE};
    }

    /** Where such a place is on the ship. */
    public static double[] placed(Placed p, double x, double y, double z) {
        double dx = (x - MIDDLE) * (flip(p) ? -1 : 1), dz = z - MIDDLE;
        for (int i = 0; i < turn(p); i++) {
            double was = dx;
            dx = dz;
            dz = -was;
        }
        return new double[]{dx + base(p.x(), Rooms.CELL_X) + MIDDLE, y + p.y() * Rooms.UP, dz + base(p.z(), Rooms.CELL_Z) + MIDDLE};
    }

    public static Rooms.Spot local(Placed p, Rooms.Spot s) {
        return spot(local(p, s.x(), s.y(), s.z()));
    }

    public static Rooms.Spot placed(Placed p, Rooms.Spot s) {
        return spot(placed(p, s.x(), s.y(), s.z()));
    }

    private static Rooms.Spot spot(double[] at) {
        return new Rooms.Spot((int) Math.round(at[0]), (int) Math.round(at[1]), (int) Math.round(at[2]));
    }

    private static int base(int cell, int first) {
        return (cell - first) * Rooms.ACROSS;
    }

    /**
     * Places on the floor where a crate can stand, the best first: against a wall, out of the way of doorways, seats and what is used,
     * and clear of the floor before the ship's door. After those, anywhere on a floor but right by the door.
     */
    public static List<Rooms.Spot> nooks(Rooms.Shell shell) {
        if (shell.entry() == null) return List.of();
        List<Rooms.Spot> good = new ArrayList<>(), rest = new ArrayList<>();
        Set<Rooms.Spot> floor = new HashSet<>();
        shell.pieces().forEach((s, p) -> {
            if (p == Rooms.Piece.FREE && Math.floorMod(s.y(), Rooms.UP) == 1) floor.add(s);
        });
        for (Rooms.Spot s : floor) {
            if (far(shell, s) < 2.5) continue;
            boolean wall = false, clear = Math.floorMod(s.x(), Rooms.ACROSS) != 0 && Math.floorMod(s.z(), Rooms.ACROSS) != 0;
            for (Side to : new Side[]{Side.FRONT, Side.BACK, Side.LEFT, Side.RIGHT}) {
                Rooms.Spot n = new Rooms.Spot(s.x() + to.x, s.y(), s.z() + to.z);
                Rooms.Piece at = shell.pieces().get(n);
                if (at == Rooms.Piece.WALL_LOW) wall = true;
                else if (at != Rooms.Piece.FREE || Math.floorMod(n.x(), Rooms.ACROSS) == 0 || Math.floorMod(n.z(), Rooms.ACROSS) == 0) clear = false;
            }
            (wall && clear ? good : rest).add(s);
        }
        Comparator<Rooms.Spot> near = Comparator.<Rooms.Spot>comparingDouble(s -> far(shell, s)).thenComparingInt(Rooms.Spot::x).thenComparingInt(Rooms.Spot::y).thenComparingInt(Rooms.Spot::z);
        good.sort(near);
        rest.sort(near);
        good.addAll(rest);
        return good;
    }

    private static double far(Rooms.Shell shell, Rooms.Spot s) {
        double x = s.x() + 0.5 - shell.entry().x(), y = s.y() - shell.entry().y(), z = s.z() + 0.5 - shell.entry().z();
        return Math.sqrt(x * x + 4 * y * y + z * z);
    }
}
