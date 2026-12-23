package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Walk mode: building a ship in first person, standing and hovering round it on its pad (Shipyard step 6c). The rules
 * that need no world: which cell the crosshair is on, what a placing or a taking off does to the plan, what the hotbar
 * holds and what changed. The server holds the plan and checks everything again; the game only shows it.
 *
 * <p>Cells here are counted as in {@link ShipLayout}: whole numbers at a cell's low corner, one cell two blocks.
 */
public final class WalkRules {
    private WalkRules() {}

    /** How far from the pad, in blocks, a builder may hover. Past it they leave Walk mode and float down. */
    public static final double RANGE = 24;
    /** How far from the eye, in blocks, a module can be placed or taken off: a cell's middle within this. */
    public static final double REACH = 10;
    /** Slots on the hotbar. */
    public static final int SLOTS = 9;

    /** What the crosshair is on: a module's cell, the face of it looked at, and the empty cell beyond that face. */
    public record Hit(int x, int y, int z, Side face) {
        public int[] beyond() {
            return new int[]{x + face.x, y + face.y, z + face.z};
        }
    }

    /**
     * The first cell with a module that a look from {@code from} along {@code dir} passes into, within {@code cells}, and the
     * face it went in by. Both in cells of the build space.
     */
    public static Optional<Hit> look(ShipLayout l, double[] from, double[] dir, double cells) {
        double len = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        if (len < 1e-9) return Optional.empty();
        double[] d = {dir[0] / len, dir[1] / len, dir[2] / len};
        int[] at = {(int) Math.floor(from[0]), (int) Math.floor(from[1]), (int) Math.floor(from[2])};
        int[] step = new int[3];
        double[] next = new double[3], delta = new double[3];
        for (int k = 0; k < 3; k++) {
            step[k] = d[k] > 0 ? 1 : d[k] < 0 ? -1 : 0;
            delta[k] = step[k] == 0 ? Double.MAX_VALUE : Math.abs(1 / d[k]);
            next[k] = step[k] == 0 ? Double.MAX_VALUE : (step[k] > 0 ? at[k] + 1 - from[k] : from[k] - at[k]) * delta[k];
        }
        // Started inside a module: it is the one looked at, by the face looked out of.
        if (l.at(at[0], at[1], at[2]).isPresent()) return Optional.of(new Hit(at[0], at[1], at[2], facing(d).opposite()));
        double gone = 0;
        while (gone <= cells) {
            int k = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
            gone = next[k];
            if (gone > cells) break;
            at[k] += step[k];
            next[k] += delta[k];
            if (l.at(at[0], at[1], at[2]).isPresent()) {
                Side face = k == 0 ? step[k] > 0 ? Side.LEFT : Side.RIGHT : k == 1 ? step[k] > 0 ? Side.DOWN : Side.UP : step[k] > 0 ? Side.BACK : Side.FRONT;
                return Optional.of(new Hit(at[0], at[1], at[2], face));
            }
            // Far outside any build box: nothing more to find.
            if (Math.abs(at[0]) > 16 || Math.abs(at[1]) > 16 || Math.abs(at[2]) > 16) break;
        }
        return Optional.empty();
    }

    /** The side a direction mostly points to. */
    private static Side facing(double[] d) {
        double ax = Math.abs(d[0]), ay = Math.abs(d[1]), az = Math.abs(d[2]);
        if (ax >= ay && ax >= az) return d[0] > 0 ? Side.RIGHT : Side.LEFT;
        if (ay >= az) return d[1] > 0 ? Side.UP : Side.DOWN;
        return d[2] > 0 ? Side.FRONT : Side.BACK;
    }

    /** Whether a builder may use a module: they have found it, or the ship as built has one already. */
    public static boolean mayUse(String id, Set<String> found, ShipLayout built) {
        return Modules.get(id).map(v -> FlightCheck.available(v, found) || built.count(id) > 0).orElse(false);
    }

    /**
     * The plan with a module put in a cell, turned and flipped as asked where it joins that way, and its twin with the mirror
     * on. Empty when it may not go there: the cell is taken or outside the build space, it joins nothing, the builder hasn't
     * found it, or a ship has only one and this one has it.
     */
    public static Optional<ShipLayout> place(ShipLayout plan, String id, int x, int y, int z, int turn, boolean flip, boolean mirror, Set<String> found, ShipLayout built) {
        if (!mayUse(id, found, built)) return Optional.empty();
        ModuleVariant v = Modules.get(id).orElseThrow();
        if (v.kind().single && !plan.of(v.kind()).isEmpty()) return Optional.empty();
        if (v.limit() > 0 && plan.count(id) >= v.limit()) return Optional.empty();
        Optional<Placed> at = Snap.at(plan, id, x, y, z, turn, flip);
        if (at.isEmpty()) return Optional.empty();
        ShipLayout out = plan;
        for (Placed p : Snap.placed(plan, at.get(), mirror)) out = out.place(p);
        return Optional.of(out);
    }

    /** The plan with the module in this cell taken off, and its twin with the mirror on. Empty when there is none. */
    public static Optional<ShipLayout> take(ShipLayout plan, int x, int y, int z, boolean mirror) {
        Optional<Placed> p = plan.at(x, y, z);
        if (p.isEmpty()) return Optional.empty();
        ShipLayout out = plan.remove(p.get());
        Placed twin = p.get().mirrored();
        if (mirror && !p.get().over(twin)) {
            Optional<Placed> there = out.at(twin.x(), twin.y(), twin.z()).filter(q -> q.id().equals(twin.id()) && q.x() == twin.x() && q.y() == twin.y() && q.z() == twin.z());
            if (there.isPresent()) out = out.remove(there.get());
        }
        return Optional.of(out);
    }

    /** What a plan adds to the ship as built, and what it takes off. A module turned in its cell is both. */
    public record Changes(List<Placed> added, List<Placed> removed) {
        public int count() {
            return added.size() + removed.size();
        }
    }

    public static Changes changes(ShipLayout built, ShipLayout plan) {
        List<Placed> added = new ArrayList<>(), removed = new ArrayList<>();
        for (Placed p : plan.modules()) if (!built.modules().contains(p)) added.add(p);
        for (Placed p : built.modules()) if (!plan.modules().contains(p)) removed.add(p);
        return new Changes(List.copyOf(added), List.copyOf(removed));
    }

    /** The numbers a plan changes, each as it is built and as planned, in the order the Shipyard shows them. */
    public static Map<String, double[]> moved(ShipLayout built, ShipLayout plan) {
        ShipStats a = ShipStats.of(built), b = ShipStats.of(plan);
        Map<String, double[]> all = new LinkedHashMap<>();
        all.put("speed", new double[]{a.speed(), b.speed()});
        all.put("turn", new double[]{a.turn(), b.turn()});
        all.put("hull", new double[]{a.hull(), b.hull()});
        all.put("cargo", new double[]{a.cargo(), b.cargo()});
        all.put("seats", new double[]{a.seats(), b.seats()});
        all.put("energy", new double[]{a.tank(), b.tank()});
        all.put("reach", new double[]{a.reach(), b.reach()});
        all.put("mass", new double[]{a.mass(), b.mass()});
        all.values().removeIf(v -> Math.abs(v[0] - v[1]) < 1e-6);
        return all;
    }

    /** The kinds the hotbar starts with, one to a slot: what a ship is made of, most wanted first. */
    public static final List<ModuleKind> HOTBAR = List.of(ModuleKind.STRUCTURE, ModuleKind.HOLD, ModuleKind.ENGINE, ModuleKind.CABIN,
            ModuleKind.CELL, ModuleKind.GEAR, ModuleKind.HARDPOINT, ModuleKind.REACTOR, ModuleKind.DRIVE);

    /** A first hotbar: the first module of each of {@link #HOTBAR}'s kinds the builder may use, or "" where there is none. */
    public static List<String> hotbar(Set<String> found, ShipLayout built) {
        List<String> out = new ArrayList<>();
        for (ModuleKind k : HOTBAR) out.add(rows(k, found, built, java.util.Map.of()).stream().findFirst().orElse(""));
        return out;
    }

    /** Every module of a kind the builder may use, in the order the Shipyard lists them. */
    public static List<String> ofKind(ModuleKind k, Set<String> found, ShipLayout built) {
        List<String> out = new ArrayList<>();
        for (String id : Modules.ids()) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (v.kind() == k && mayUse(id, found, built)) out.add(id);
        }
        return out;
    }

    /** As above with one mark for each line: the one it was last turned to, else the best the builder may use ({@link Lines}). */
    public static List<String> rows(ModuleKind k, Set<String> found, ShipLayout built, java.util.Map<String, String> picked) {
        return Lines.folded(ofKind(k, found, built), picked, id -> true, built.shipClass());
    }

    /** The mark {@code by} along a module's line of those the builder may use, stopping at the ends. */
    public static String mark(String id, int by, Set<String> found, ShipLayout built) {
        List<String> all = Lines.marks(id).stream().filter(o -> o.equals(id) || mayUse(o, found, built)).toList();
        return all.get(Math.max(0, Math.min(all.size() - 1, all.indexOf(id) + by)));
    }

    /** The next module of the same kind as {@code id} the builder may use, a line counting as one, round to the first; itself when it is the only one. */
    public static String next(String id, Set<String> found, ShipLayout built) {
        Optional<ModuleVariant> v = Modules.get(id);
        if (v.isEmpty()) return id;
        List<String> all = rows(v.get().kind(), found, built, java.util.Map.of(Lines.of(id), id));
        if (all.isEmpty()) return id;
        int at = all.indexOf(id);
        return all.get((at + 1) % all.size());
    }

    /** Whether a builder this far from the pad, across and up, is in hover range. */
    public static boolean inRange(double dx, double dy, double dz) {
        return dx * dx + dz * dz <= RANGE * RANGE && dy >= -4 && dy <= RANGE;
    }
}
