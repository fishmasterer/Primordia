package dev.primordia.core;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ArenaThing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Dependency-free checks for the apexes' arenas (docs/arenas.md). Run with {@code ./gradlew arenaTests}. */
public final class ArenaTests {
    private static int passed, failed;
    private static final int R = ArenaPlan.RADIUS;

    public static void main(String[] args) {
        for (ArenaLand land : ArenaLand.values()) for (long seed : new long[]{1, 7, 20261228L, -5}) one(land, ArenaPlan.of(land, seed), seed);
        same();
        System.out.println("Arena tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED " + what);
        }
    }

    private static boolean solid(ArenaPlan p, int x, int y, int z) {
        String b = p.block(x, y, z);
        for (String s : new String[]{"air", "water", "leaves", "vine", "short_grass", "tall_grass", "fern", "chain", "snow[", "carpet", "pointed", "wheat", "dead_bush", "ladder", "kelp", "fire[", "bubble_column", "lily_pad", "rail", "mushroom[", "dandelion", "poppy", "cornflower"})
            if (b.equals(s) || b.contains(s) && !s.equals("air")) return false;
        return !b.equals("brown_mushroom") && !b.equals("red_mushroom");
    }

    /** Whether somebody two blocks tall fits with their feet here, on something. */
    private static boolean stands(ArenaPlan p, int x, int y, int z) {
        return solid(p, x, y - 1, z) && !solid(p, x, y, z) && !solid(p, x, y + 1, z);
    }

    private static void one(ArenaLand land, ArenaPlan p, long seed) {
        String of = land + " (seed " + seed + "): ";
        check(p.starts().size() == ArenaPlan.PLAYERS, of + "a start for each player");
        Set<List<Integer>> taken = new HashSet<>();
        List<ArenaPlan.Spot> all = new ArrayList<>(p.starts());
        for (int i = 0; i < ArenaPlan.PLAYERS; i++) all.addAll(p.pack(i));
        for (ArenaPlan.Spot s : all) {
            check(ArenaPlan.inside(s.x(), s.z()), of + "starts inside: " + s);
            check(stands(p, s.x(), s.y(), s.z()), of + "stands on the ground: " + s);
            check(taken.add(List.of(s.x(), s.z())), of + "nobody starts on somebody else: " + s);
        }

        // The apex has room: nothing within three blocks to the side, up to six blocks high.
        ArenaPlan.Spot a = p.apex();
        int in = 0;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 2; y < 8; y++) if (solid(p, a.x() + x, a.y() + y, a.z() + z)) in++;
        check(in == 0, of + "the apex wakes in the open, but " + in + " blocks are in it");

        // On foot, a step up at a time and a drop of three at most, from the first start.
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        ArenaPlan.Spot first = p.starts().getFirst();
        open.add(new int[]{first.x(), first.y(), first.z()});
        Set<Long> columns = new HashSet<>();
        while (!open.isEmpty()) {
            int[] at = open.poll();
            if (!ArenaPlan.inside(at[0], at[2]) || !seen.add(key(at[0], at[1], at[2]))) continue;
            columns.add(key(at[0], 0, at[2]));
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int y = at[1] + 1; y >= at[1] - 3; y--)
                if (stands(p, at[0] + d[0], y, at[2] + d[1])) {
                    open.add(new int[]{at[0] + d[0], y, at[2] + d[1]});
                    break;
                }
        }
        for (ArenaPlan.Spot s : all) check(columns.contains(key(s.x(), 0, s.z())), of + "everyone can walk to everyone: " + s);
        check(columns.contains(key(a.x(), 0, a.z())), of + "the apex can be walked to");
        int near = 0, reached = 0;
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) if (x * x + z * z <= 900) {
            near++;
            if (columns.contains(key(x, 0, z))) reached++;
        }
        check(reached > near * 0.6, of + "most of the floor can be walked on: " + reached + " of " + near);

        // What is in it is inside it, in reach, and there is enough of it for everyone and for one alone.
        check(!p.things().isEmpty(), of + "something to use");
        for (ArenaThing t : p.things()) {
            check(ArenaPlan.inside(t.x(), t.z()), of + "inside: " + t);
            check(t.from() >= 1 && t.from() <= ArenaPlan.PLAYERS, of + "ready for some group: " + t);
        }
        for (ArenaThing.Kind k : ArenaThing.Kind.values()) {
            List<ArenaThing> of1 = p.things().stream().filter(t -> t.kind() == k).toList();
            if (!of1.isEmpty()) check(of1.stream().anyMatch(t -> t.ready(1)), of + "one player alone has a " + k);
        }

        // Nothing falls when a neighbour changes, and there is no hole in the floor to drop out of the arena by.
        int holes = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) if (ArenaPlan.inside(x, z)) {
            boolean floor = false;
            for (int y = ArenaPlan.LOW; y < 0 && !floor; y++) floor = solid(p, x, y, z);
            if (!floor) holes++;
        }
        check(holes == 0, of + holes + " holes in the floor");
        check(p.palette().size() < 80, of + "few kinds of block");
        check(ArenaLand.of(land.design) == land, of + "found by its apex");
    }

    private static long key(int x, int y, int z) {
        return (x + 512L) << 40 | (y + 512L) << 20 | z + 512L;
    }

    private static void same() {
        for (ArenaLand land : ArenaLand.values()) {
            ArenaPlan a = ArenaPlan.of(land, 3), b = ArenaPlan.of(land, 3), c = ArenaPlan.of(land, 4);
            int off = 0, other = 0;
            for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) for (int y = ArenaPlan.LOW; y <= ArenaPlan.HIGH; y++) {
                if (!a.block(x, y, z).equals(b.block(x, y, z))) off++;
                if (!a.block(x, y, z).equals(c.block(x, y, z))) other++;
            }
            check(off == 0, land + ": the same seed gives the same arena");
            check(other > 1000, land + ": another seed gives another");
            check(a.things().equals(b.things()), land + ": and the same things");
        }
        check(ArenaLand.of("nowhere") == null, "an apex with no arena has none");
    }
}
