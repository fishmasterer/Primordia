package dev.primordia.core;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.arena.LairGround;
import dev.primordia.core.tribe.CampShots;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the apexes' arenas (docs/arenas.md). Run with {@code ./gradlew arenaTests}. */
public final class ArenaTests {
    private static int passed, failed;
    private static final int R = ArenaPlan.RADIUS;

    public static void main(String[] args) {
        for (ArenaLand land : ArenaLand.values()) for (long seed : new long[]{1, 7, 20261228L, -5}) one(land, ArenaPlan.of(land, seed), seed);
        same();
        lair();
        gathering();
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
        check(p.things().stream().map(ArenaThing::kind).collect(java.util.stream.Collectors.toSet()).equals(Set.copyOf(land.kinds)), of + "its kinds of things are the ones it names");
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

    /** Everyone at a lair stands apart from the others and from the fire, and is in the picture between the words, in a wide window and a narrow one. */
    private static void lair() {
        double[] fire = {0.5, 64, 0.5}, dir = {0, 1};
        for (int of = 1; of <= ArenaPlan.PLAYERS; of++) {
            int each = of == 1 ? 3 : of == 2 ? 2 : 1;
            List<double[]> all = new ArrayList<>();
            for (int i = 0; i < of; i++) {
                all.add(LairGround.player(i, of));
                List<double[]> pack = LairGround.pack(i, of, each);
                check(pack.size() == each, of + " at the lair: a place for each creature");
                all.addAll(pack);
            }
            for (int i = 0; i < all.size(); i++) {
                double[] a = all.get(i);
                check(Math.hypot(a[0], a[1]) >= 2.2, of + " at the lair: nobody stands in the fire");
                for (int k = 0; k < i; k++) check(Math.hypot(a[0] - all.get(k)[0], a[1] - all.get(k)[1]) >= 2.2, of + " at the lair: " + i + " and " + k + " stand apart");
            }
            for (double aspect : new double[]{16 / 9.0, 4 / 3.0}) {
                CampShots.Shot s = LairGround.shot(fire, dir, of, aspect);
                for (double[] a : all) {
                    double[] on = on(s, CampShots.spot(fire, dir, a[0], a[1]), aspect);
                    check(on[0] > 0.03 && on[0] < 0.97 && on[1] > 0.3 && on[1] < 0.86, of + " at the lair: in the picture " + on[0] + " " + on[1]);
                }
                double[] apex = on(s, CampShots.spot(fire, dir, LairGround.APEX[0], LairGround.APEX[1]), aspect);
                check(apex[1] > 0.2 && apex[1] < 0.6, of + " at the lair: the apex is in the picture " + apex[1]);
            }
        }
    }

    /** Where a spot is in a shot, 0 to 1 each way from the top left. */
    private static double[] on(CampShots.Shot s, double[] p, double aspect) {
        double[] ahead = unit(s.at()[0] - s.eye()[0], s.at()[1] - s.eye()[1], s.at()[2] - s.eye()[2]), right = unit(-ahead[2], 0, ahead[0]);
        double[] up = {right[1] * ahead[2] - right[2] * ahead[1], right[2] * ahead[0] - right[0] * ahead[2], right[0] * ahead[1] - right[1] * ahead[0]};
        double[] v = {p[0] - s.eye()[0], p[1] - s.eye()[1], p[2] - s.eye()[2]};
        double tall = Math.tan(Math.toRadians(s.fov() / 2)) * dot(v, ahead);
        return new double[]{(1 + dot(v, right) / (tall * aspect)) / 2, (1 - dot(v, up) / tall) / 2};
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }

    /** What a click on a creature asks for. */
    private static void gathering() {
        UUID you = new UUID(0, 1);
        Gathering.Beast in = new Gathering.Beast(new UUID(0, 2), "Loox", null, true, ""), out = new Gathering.Beast(new UUID(0, 3), "Pip", null, false, ""),
                hurt = new Gathering.Beast(new UUID(0, 4), "Bramble", null, false, "downed");
        for (int each = 1; each <= 2; each++) {
            Gathering g = new Gathering(ArenaLand.GROVE, new Gathering.Apex(null, "Vinefang Stalker", null, 1), you, false, new Gathering.Strength(3, 220, each),
                    List.of(new Gathering.Guest(you, "Ash", null, true, List.of(in)), new Gathering.Guest(new UUID(0, 9), "Tam", null, false, List.of())), List.of(in, out, hurt), List.of(), 4, 12,
                    new Gathering.Stops("", "", ""));
            check(g.ready() && g.readied() == 1, "one of the two is ready");
            check(g.swap(in).act() == Gathering.Act.LEAVE_BEHIND, "one who comes can be left behind");
            check((g.swap(out) == null) == (each == 1), "another can come only while there is room, with " + each + " each");
            check(g.swap(hurt) == null, "one who is hurt can't come");
        }
    }
}
