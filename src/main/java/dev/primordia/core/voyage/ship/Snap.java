package dev.primordia.core.voyage.ship;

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
        for (Side s : Side.values())
            if (l.at(p.x() + s.x, p.y() + s.y, p.z() + s.z).filter(q -> FlightCheck.joined(p, s, q)).isPresent()) return true;
        return false;
    }

    /**
     * A module in this cell, turned and flipped as asked if it joins that way, else the first way round that does. Empty when
     * the cell is taken, outside the build box, or joins nothing. An empty ship takes its first module anywhere.
     */
    public static Optional<Placed> at(ShipLayout l, String id, int x, int y, int z, int turn, boolean flip) {
        Placed wanted = new Placed(id, x, y, z, turn, flip);
        if (!l.shipClass().holds(x, y, z) || l.at(x, y, z).isPresent() || wanted.variant().isEmpty()) return Optional.empty();
        if (l.modules().isEmpty() || joins(l, wanted)) return Optional.of(wanted);
        // Flipped before turned: a wing carried to the other side should still point forward.
        for (int i = 0; i < 4; i++) for (boolean f : new boolean[]{flip, !flip}) {
            Placed p = new Placed(id, x, y, z, turn + i, f);
            if (joins(l, p)) return Optional.of(p);
        }
        return Optional.empty();
    }

    /** Every place this module can snap to, one for each cell. */
    public static List<Placed> points(ShipLayout l, String id, int turn, boolean flip) {
        List<Placed> out = new ArrayList<>();
        ShipClass c = l.shipClass();
        for (int y = 0; y < c.high; y++) for (int z = c.z0; z < c.z0 + c.length; z++) for (int x = c.x0; x < c.x0 + c.wide; x++)
            at(l, id, x, y, z, turn, flip).ifPresent(out::add);
        return out;
    }

    /**
     * A ship with some of its modules moved together by whole cells. Empty where that would put one on another or outside
     * the build box, or leave more modules hanging loose than before.
     */
    public static Optional<ShipLayout> moved(ShipLayout l, Set<Placed> some, int dx, int dy, int dz) {
        if (some.isEmpty() || !l.modules().containsAll(some)) return Optional.empty();
        List<Placed> next = new ArrayList<>(l.modules());
        next.removeAll(some);
        List<Placed> to = some.stream().map(p -> p.to(p.x() + dx, p.y() + dy, p.z() + dz, p.turn(), p.flip())).toList();
        for (Placed p : to) if (!l.shipClass().holds(p.x(), p.y(), p.z()) || next.stream().anyMatch(q -> q.at(p.x(), p.y(), p.z()))) return Optional.empty();
        next.addAll(to);
        ShipLayout out = new ShipLayout(l.name(), next, l.belt(), l.hullPaint(), l.trimPaint());
        return FlightCheck.loose(out).size() > FlightCheck.loose(l).size() ? Optional.empty() : Optional.of(out);
    }

    /** Every way {@link #moved} lets a group go, as steps across, up and along. */
    public static List<int[]> moves(ShipLayout l, Set<Placed> some) {
        List<int[]> out = new ArrayList<>();
        ShipClass c = l.shipClass();
        for (int dy = -c.high; dy <= c.high; dy++) for (int dz = -c.length; dz <= c.length; dz++) for (int dx = -c.wide; dx <= c.wide; dx++)
            if ((dx != 0 || dy != 0 || dz != 0) && moved(l, some, dx, dy, dz).isPresent()) out.add(new int[]{dx, dy, dz});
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
        for (Placed p : places) for (Side s : Side.values())
            if (l.at(p.x() + s.x, p.y() + s.y, p.z() + s.z).filter(q -> FlightCheck.joined(p, s, q)).isPresent()) out.add(new Face(p.x(), p.y(), p.z(), s));
        return out;
    }

    /** The place a module goes when the player only asks for one: where it blocks nothing, faces forward and stays close in. */
    public static Optional<Placed> best(ShipLayout l, String id) {
        if (l.modules().isEmpty()) return at(l, id, ShipLayout.MIDDLE, 1, 3, 0, false);
        double cz = l.modules().stream().mapToInt(Placed::z).average().orElse(0);
        Placed best = null;
        double least = Double.MAX_VALUE;
        for (Placed p : points(l, id, 0, false)) {
            long blocked = FlightCheck.of(l.place(p), Set.of()).stream().filter(i -> i.code() == FlightCheck.Code.BLOCKED).count();
            double score = blocked * 100 + (p.turn() == 0 ? 0 : 20) + Math.abs(p.x() - ShipLayout.MIDDLE) + Math.abs(p.z() - cz) + Math.abs(p.y() - 1) * 0.5;
            if (score < least) {
                least = score;
                best = p;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * What one placing puts on the ship: the module, and with the mirror on its twin across the middle where that joins too.
     * A module on the centre line is its own twin.
     */
    public static List<Placed> placed(ShipLayout l, Placed p, boolean mirror) {
        if (!mirror || p.x() == ShipLayout.MIDDLE) return List.of(p);
        Placed twin = p.mirrored();
        ShipLayout with = l.place(p);
        boolean room = with.at(twin.x(), twin.y(), twin.z()).isEmpty() && joins(with, twin)
                && twin.variant().map(v -> !v.kind().single && (v.limit() == 0 || with.count(twin.id()) < v.limit())).orElse(false);
        return room ? List.of(p, twin) : Collections.singletonList(p);
    }
}
