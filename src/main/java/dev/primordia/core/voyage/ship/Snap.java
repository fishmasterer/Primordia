package dev.primordia.core.voyage.ship;

import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Where a module can go on a ship: the Shipyard's gold points. */
public final class Snap {
    private Snap() {}

    /** Whether a module placed like this touches the ship face to face, both faces ones that join. */
    public static boolean joins(ShipLayout l, Placed p) {
        return l.touching(p).stream().anyMatch(t -> t.joined(p));
    }

    /** Whether all of a module is inside the build box, on cells nothing fills. */
    public static boolean fits(ShipLayout l, Placed p) {
        return space(l, p.id()).holds(p) && l.free(p, null);
    }

    /** The build box this module goes in: what is built already says, or with nothing built the module does. */
    private static ShipLayout.Space space(ShipLayout l, String id) {
        return l.modules().isEmpty() && VehicleParts.named(id) ? ShipLayout.Space.VEHICLE : l.space();
    }

    /**
     * A module in this cell, turned and flipped as asked if it joins that way, else the first way round that does. Empty when
     * the cell is taken, outside the build box, or joins nothing. An empty ship takes its first module anywhere. A module of
     * several cells has its first one here where that goes, and else another of them.
     */
    public static Optional<Placed> at(ShipLayout l, String id, int x, int y, int z, int turn, boolean flip) {
        Placed wanted = new Placed(id, x, y, z, turn, flip);
        if (!space(l, id).holds(x, y, z) || l.at(x, y, z).isPresent() || wanted.variant().isEmpty()) return Optional.empty();
        if (wanted.size().cells() == 1 && !l.modules().isEmpty() && !beside(l, x, y, z)) return Optional.empty(); // whichever way round, it would join nothing
        Optional<Placed> as = over(l, wanted);
        if (as.isPresent()) return as;
        // Flipped before turned: a wing carried to the other side should still point forward.
        for (int i = 0; i < 4; i++) for (boolean f : new boolean[]{flip, !flip}) {
            as = over(l, new Placed(id, x, y, z, turn + i, f));
            if (as.isPresent()) return as;
        }
        return Optional.empty();
    }

    private static boolean beside(ShipLayout l, int x, int y, int z) {
        for (Side s : Side.values()) if (l.at(x + s.x, y + s.y, z + s.z).isPresent()) return true;
        return false;
    }

    /** A module turned like this with one of its cells where its first one is, in the first way that fits and joins. */
    private static Optional<Placed> over(ShipLayout l, Placed p) {
        if (!VehicleParts.faces(p)) return Optional.empty();
        for (ShipLayout.Cell c : p.cells()) {
            Placed q = p.to(2 * p.x() - c.x(), 2 * p.y() - c.y(), 2 * p.z() - c.z(), p.turn(), p.flip());
            if (fits(l, q) && (l.modules().isEmpty() || joins(l, q))) return Optional.of(q);
        }
        return Optional.empty();
    }

    /** Every place this module can snap to: at least one over each cell where it can. */
    public static List<Placed> points(ShipLayout l, String id, int turn, boolean flip) {
        List<Placed> out = new ArrayList<>();
        ShipLayout.Space c = space(l, id);
        for (int y = 0; y < c.high(); y++) for (int z = c.z0(); z < c.z0() + c.length(); z++) for (int x = c.x0(); x < c.x0() + c.wide(); x++)
            at(l, id, x, y, z, turn, flip).filter(p -> p.size().cells() == 1 || !out.contains(p)).ifPresent(out::add);
        return out;
    }

    /**
     * A ship with some of its modules moved together by whole cells. Empty where that would put one on another or outside
     * the build box, or leave more modules hanging loose than before.
     */
    public static Optional<ShipLayout> moved(ShipLayout l, Set<Placed> some, int dx, int dy, int dz) {
        return moved(l, some, dx, dy, dz, FlightCheck.loose(l).size());
    }

    /** @param loose how many modules hang loose before */
    private static Optional<ShipLayout> moved(ShipLayout l, Set<Placed> some, int dx, int dy, int dz, int loose) {
        if (some.isEmpty() || !l.modules().containsAll(some)) return Optional.empty();
        List<Placed> next = new ArrayList<>(l.modules());
        next.removeAll(some);
        List<Placed> from = List.copyOf(some);
        List<Placed> to = from.stream().map(p -> p.to(p.x() + dx, p.y() + dy, p.z() + dz, p.turn(), p.flip())).toList();
        for (Placed p : to) if (!l.space().holds(p) || next.stream().anyMatch(q -> q.over(p))) return Optional.empty();
        ShipLayout out = l.moved(from, to);
        return FlightCheck.loose(out).size() > loose ? Optional.empty() : Optional.of(out);
    }

    /** Every way {@link #moved} lets a group go, as steps across, up and along. */
    public static List<int[]> moves(ShipLayout l, Set<Placed> some) {
        List<int[]> out = new ArrayList<>();
        ShipLayout.Space c = l.space();
        int loose = FlightCheck.loose(l).size();
        for (int dy = -c.high(); dy <= c.high(); dy++) for (int dz = -c.length(); dz <= c.length(); dz++) for (int dx = -c.wide(); dx <= c.wide(); dx++)
            if ((dx != 0 || dy != 0 || dz != 0) && moved(l, some, dx, dy, dz, loose).isPresent()) out.add(new int[]{dx, dy, dz});
        return out;
    }

    /**
     * Of some spots on a screen, the next from one of them in a direction: the nearest, counting what lies off to the side
     * as farther. -1 when nothing lies that way.
     *
     * @param at the spots, x and y
     */
    public static int toward(double[][] at, double x, double y, double dx, double dy) {
        double len = Math.hypot(dx, dy), least = Double.MAX_VALUE;
        int best = -1;
        for (int i = 0; i < at.length && len > 0; i++) {
            double ox = at[i][0] - x, oy = at[i][1] - y, along = (ox * dx + oy * dy) / len, side = Math.abs(ox * dy - oy * dx) / len;
            if (along < 1 || side > along * 1.8) continue;
            if (along + side * 2 < least) {
                least = along + side * 2;
                best = i;
            }
        }
        return best;
    }

    /** A face where a module in an empty cell would join the ship, seen from that cell. */
    public record Face(int x, int y, int z, Side side) {}

    /** Where modules put in these places would join the ship, each face once. */
    public static List<Face> faces(ShipLayout l, List<Placed> places) {
        List<Face> out = new ArrayList<>();
        java.util.Set<Face> had = new java.util.HashSet<>();
        for (Placed p : places) for (ShipLayout.Touch t : l.touching(p)) {
            Face f = new Face(t.cell().x(), t.cell().y(), t.cell().z(), t.side());
            if (t.joined(p) && had.add(f)) out.add(f);
        }
        return out;
    }

    /** The place a module goes when the player only asks for one: where it blocks nothing, has under it what it needs, faces forward and stays close in. */
    public static Optional<Placed> best(ShipLayout l, String id) {
        int floor = VehicleParts.named(id) ? 0 : 1; // a ship starts off the ground, for its gear; a vehicle is built up from it
        if (l.modules().isEmpty()) return at(l, id, ShipLayout.MIDDLE, floor, 3, 0, false);
        double cz = l.modules().stream().mapToInt(Placed::z).average().orElse(0);
        Placed best = null;
        double least = Double.MAX_VALUE;
        for (Placed p : points(l, id, 0, false)) {
            long blocked = FlightCheck.blocked(l.place(p)).size();
            double score = blocked * 100 + (VehicleParts.stands(l, p) ? 0 : 100) + (p.turn() == 0 ? 0 : 20) + Math.abs(p.centre()[0] - 0.5 - ShipLayout.MIDDLE) + Math.abs(p.centre()[2] - 0.5 - cz) + Math.abs(p.y() - floor) * 0.5;
            if (score < least) {
                least = score;
                best = p;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * What one placing puts on the ship: the module, and with the mirror on its twin across the middle where that joins too.
     * A module on the centre line, or over it, is its own twin.
     */
    public static List<Placed> placed(ShipLayout l, Placed p, boolean mirror) {
        Placed twin = p.mirrored();
        if (!mirror || p.over(twin)) return List.of(p);
        ShipLayout with = l.place(p);
        boolean room = with.free(twin, null) && joins(with, twin)
                && twin.variant().map(v -> !v.kind().single && (v.limit() == 0 || (VehicleParts.named(twin.id()) ? VehicleParts.count(with, VehicleParts.kin(twin.id())) : with.count(twin.id())) < v.limit())).orElse(false);
        return room ? List.of(p, twin) : Collections.singletonList(p);
    }
}
