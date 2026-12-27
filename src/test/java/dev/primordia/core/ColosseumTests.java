package dev.primordia.core;

import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Colosseum;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Dependency-free checks for the colosseum (docs/championships.md). Run with {@code ./gradlew colosseumTests}. */
public final class ColosseumTests {
    private static int passed, failed;

    public static void main(String[] args) {
        for (int front = 0; front < 4; front++) for (boolean along : new boolean[] {true, false}) {
            Colosseum c = along ? new Colosseum(Colosseum.LONG, Colosseum.SHORT, front) : new Colosseum(Colosseum.SHORT, Colosseum.LONG, front);
            ground(c, "front " + front + (along ? " along" : " across") + ": ");
        }
        sites();
        System.out.println("Colosseum tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static String[][][] built(Colosseum c, boolean[] outside) {
        String[][][] all = new String[c.width][Colosseum.TOP + 4][c.depth];
        c.build(CityKit.of(CityKit.Look.MARTIAL, null, null), (x, y, z, b) -> {
            if (x < 0 || z < 0 || y < 0 || x >= c.width || z >= c.depth || y > Colosseum.TOP) outside[0] = true;
            else all[x][y][z] = b.equals("air") ? null : b;
        });
        return all;
    }

    private static void ground(Colosseum c, String at) {
        boolean[] outside = {false};
        String[][][] all = built(c, outside);
        check(!outside[0], at + "nothing stands outside its ground");
        for (int x = 0; x < c.width; x++) for (int z = 0; z < c.depth; z++) if (all[x][0][z] == null) { check(false, at + "a hole in the ground at " + x + " " + z); return; }

        // On foot from the street: up a stair or a slab at a time, down a block.
        int[] gate = c.gate(), host = c.host();
        Set<Integer> been = new HashSet<>();
        ArrayDeque<int[]> next = new ArrayDeque<>();
        next.add(new int[] {gate[0], 1, gate[1]});
        while (!next.isEmpty()) {
            int[] p = next.poll();
            if (!stands(all, p[0], p[1], p[2]) || !been.add(key(p[0], p[1], p[2]))) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = p[0] + d[0], z = p[2] + d[1];
                if (x < 0 || z < 0 || x >= c.width || z >= c.depth) continue;
                next.add(new int[] {x, p[1], z});
                next.add(new int[] {x, p[1] - 1, z});
                if (all[x][p[1]][z] != null && all[x][p[1]][z].contains("_stairs")) next.add(new int[] {x, p[1] + 1, z});
            }
        }
        double[] mid = c.middle();
        check(been.contains(key((int) mid[0], 1, (int) mid[1])), at + "the street leads onto the sand");
        check(been.contains(key(host[0], 1, host[1])), at + "the host stands where one can walk");
        var seats = c.seats();
        long reached = seats.stream().filter(s -> been.contains(key(s.x(), s.y() + 1, s.z()))).count();
        check(seats.size() > 900 && reached >= seats.size() * .97, at + reached + " of " + seats.size() + " seats can be walked to");
        check(seats.stream().allMatch(s -> all[s.x()][s.y()][s.z()] != null && all[s.x()][s.y()][s.z()].contains("_stairs") && all[s.x()][s.y() + 1][s.z()] == null), at + "every seat is one, with room over it");
        var throne = c.throne();
        check(all[throne.x()][throne.y()][throne.z()] != null && all[throne.x()][throne.y()][throne.z()].contains("_stairs"), at + "the ruler has a seat");
        for (int sides : new int[] {2, 4}) for (int s = 0; s < sides; s++) for (int i = 0; i < 4; i++) {
            double[] p = c.start(s, sides, i, 4);
            check(c.onSand(p[0], p[1], 1.5) && stands(all, (int) p[0], 1, (int) p[1]), at + "fighter " + i + " of side " + s + " of " + sides + " begins on the sand");
            double yaw = Math.toRadians(p[2]), dx = mid[0] - p[0], dz = mid[1] - p[1];
            check(-Math.sin(yaw) * dx + Math.cos(yaw) * dz > 0, at + "looking inward");
        }
    }

    /** The eight spots outside a city: none on the city, its slope or a road, none over another by the same road, and each gate looks at its road. */
    private static void sites() {
        int half = dev.primordia.core.civ.rival.RivalCityLayout.maxFootprint(), keep = half + dev.primordia.core.civ.rival.RivalCityLayout.TAPER;
        var spots = dev.primordia.core.civ.rival.ColosseumSite.round(0, 0, half, 5);
        check(spots.size() == 8 && new java.util.HashSet<>(spots).size() == 8, "eight spots");
        for (var s : spots) {
            String at = "spot " + s + ": ";
            var c = s.building();
            int taper = dev.primordia.core.civ.rival.ColosseumSite.TAPER;
            boolean clear = true, road = true;
            for (int x = -keep; x <= keep; x++) for (int z = -keep; z <= keep; z++) if (s.outside(x, z) <= taper) clear = false;
            for (int i = -200; i <= 200; i++) for (int w = -2; w <= 2; w++) if (s.outside(i, w) <= taper || s.outside(w, i) <= taper) road = false;
            check(clear, at + "clear of the city and its slope");
            check(road, at + "clear of the roads");
            int gx = s.x() + c.gate()[0], gz = s.z() + c.gate()[1];
            boolean northSouth = Math.abs(s.midZ()) > Math.abs(s.midX());
            check(northSouth ? Math.abs(gx) < Math.abs(s.midX()) - 20 : Math.abs(gz) < Math.abs(s.midZ()) - 20, at + "its gate looks at the road");
        }
        var flat = new java.util.ArrayList<dev.primordia.core.civ.rival.RivalCityLayout.Sample>();
        for (int i = 0; i < 40; i++) flat.add(new dev.primordia.core.civ.rival.RivalCityLayout.Sample(i, 0, 60 + i % 5, i < 5));
        check(dev.primordia.core.civ.rival.ColosseumSite.judge(flat) == 4, "one wet column in eight will do");
        flat.add(new dev.primordia.core.civ.rival.RivalCityLayout.Sample(0, 0, 60, true));
        check(dev.primordia.core.civ.rival.ColosseumSite.judge(flat) == -1, "more is too wet");
        check(dev.primordia.core.civ.rival.ColosseumSite.judge(java.util.List.of()) == -1, "nothing seen is no ground");
    }

    private static boolean stands(String[][][] all, int x, int y, int z) {
        return y >= 1 && y < Colosseum.TOP && all[x][y - 1][z] != null && !all[x][y - 1][z].startsWith("lantern") && all[x][y][z] == null && all[x][y + 1][z] == null;
    }

    private static int key(int x, int y, int z) { return x << 16 | y << 8 | z; }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { failed++; System.out.println("FAILED: " + what); }
    }

    private ColosseumTests() {}
}
