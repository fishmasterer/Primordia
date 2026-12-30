package dev.primordia.core;

import dev.primordia.core.arena.ColosseumLand;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.ColosseumGate;
import dev.primordia.core.contest.ColosseumRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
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
        for (int front = 0; front < 4; front++) for (CityKit.Look look : CityKit.Look.values()) gatehouse(front, look);
        for (ColosseumLand land : ColosseumLand.values()) scene(land);
        everyCallerKnowsWhichWorldItMeans();
        System.out.println("Colosseum tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The gatehouse of a square city's: on its ground, with a way in to the bars, and room for the keeper and for whoever stands about. */
    private static void gatehouse(int front, CityKit.Look look) {
        String at = "gatehouse " + look + " front " + front + ": ";
        boolean along = front % 2 == 0;
        ColosseumGate g = new ColosseumGate(along ? ColosseumGate.WIDE : ColosseumGate.DEEP, along ? ColosseumGate.DEEP : ColosseumGate.WIDE, front);
        int w = along ? ColosseumGate.WIDE : ColosseumGate.DEEP, d = along ? ColosseumGate.DEEP : ColosseumGate.WIDE;
        String[][][] all = new String[w][ColosseumGate.TOP + 1][d];
        boolean[] outside = {false};
        g.build(CityKit.of(look, null, null), (x, y, z, b) -> {
            if (x < 0 || z < 0 || y < 0 || x >= w || z >= d || y > ColosseumGate.TOP) outside[0] = true;
            else all[x][y][z] = b;
        });
        check(!outside[0], at + "nothing stands outside its ground");
        boolean whole = true;
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) whole &= all[x][0][z] != null;
        check(whole, at + "no hole in the ground");
        Set<Integer> been = new HashSet<>();
        ArrayDeque<int[]> next = new ArrayDeque<>(List.of(g.gate()));
        while (!next.isEmpty()) {
            int[] p = next.poll();
            if (p[0] < 0 || p[1] < 0 || p[0] >= w || p[1] >= d || all[p[0]][1][p[1]] != null || all[p[0]][2][p[1]] != null || !been.add(p[0] * 100 + p[1])) continue;
            for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) next.add(new int[] {p[0] + s[0], p[1] + s[1]});
        }
        check(been.contains((int) g.middle()[0] * 100 + (int) g.middle()[1]), at + "the street leads into its hall");
        int[] host = g.host();
        check(been.contains(host[0] * 100 + host[1]), at + "the keeper stands where one can walk");
        Set<Integer> taken = new HashSet<>(Set.of(host[0] * 100 + host[1]));
        for (var s : g.seats()) check(s.y() == 0 && been.contains(s.x() * 100 + s.z()) && taken.add(s.x() * 100 + s.z()), at + "room for whoever stands about at " + s);
        check(g.seats().size() >= 10, at + "for ten of them");
    }

    /** The one of a land that the fights are brought to. */
    private static void scene(ColosseumLand land) {
        String at = land + ": ";
        ColosseumPlan p = ColosseumPlan.of(land, 7);
        List<String> names = p.palette();
        check(names.size() <= 255, at + "its blocks can be numbered");
        int wide = 45, steep = 0;
        Set<Long> room = new HashSet<>(), been = new HashSet<>();
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) {
            if (!ColosseumPlan.onSand(x, z, 1)) continue;
            if (Math.abs(p.floor(x, z) - p.floor(x + 1, z)) > 1 && ColosseumPlan.onSand(x + 1, z, 1) || Math.abs(p.floor(x, z) - p.floor(x, z + 1)) > 1 && ColosseumPlan.onSand(x, z + 1, 1)) steep++;
            if (p.open(x, z)) room.add(x * 1000L + z);
        }
        check(steep == 0, at + "its slopes can be walked: " + steep);
        int[] mid = p.near(0, 0);
        ArrayDeque<int[]> next = new ArrayDeque<>(List.of(mid));
        while (!next.isEmpty()) {
            int[] q = next.poll();
            if (!room.contains(q[0] * 1000L + q[1]) || !been.add(q[0] * 1000L + q[1])) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) next.add(new int[] {q[0] + d[0], q[1] + d[1]});
        }
        check(room.size() > 3000 && been.size() >= room.size() * .97, at + been.size() + " of " + room.size() + " spots on the sand can be reached");
        for (int sides : new int[] {2, 4}) {
            Set<String> taken = new HashSet<>();
            for (int s = 0; s < sides; s++) for (int i = 0; i < 4; i++) {
                double[] q = p.start(s, sides, i, 4);
                int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[2]), y = (int) q[1];
                String who = at + "fighter " + i + " of side " + s + " of " + sides;
                check(been.contains(x * 1000L + z), who + " begins where one can walk");
                check(!names.get(p.number(x, y - 1, z)).equals("air") && names.get(p.number(x, y, z)).matches("(minecraft:)?(air|water.*)"), who + " stands on the ground: " + names.get(p.number(x, y - 1, z)) + " " + names.get(p.number(x, y, z)));
                check(taken.add(x + " " + z), who + " has a spot of their own");
                double yaw = Math.toRadians(q[3]);
                check(-Math.sin(yaw) * -q[0] + Math.cos(yaw) * -q[2] > 0, who + " looks inward");
            }
        }
        lid(p, at);
        var crowd = p.crowd(ColosseumRules.CROWD);
        check(crowd.size() == ColosseumRules.CROWD && new HashSet<>(p.seats()).containsAll(crowd), at + "seats for all who come: " + crowd.size());
        check(crowd.stream().noneMatch(s -> ColosseumPlan.onSand(s.x(), s.z(), 0)), at + "and none on the sand");
    }

    /** Nobody gets anywhere on the sand, or off it, that a fighter can't follow to or strike at from beside it. */
    private static void lid(ColosseumPlan p, String at) {
        List<String> names = p.palette();
        boolean sea = names.contains("barrier[waterlogged=true]");
        int high = 0, open = 0, low = 0;
        String first = "";
        for (int x = -44; x <= 44; x++) for (int z = -36; z <= 36; z++) {
            boolean sand = ColosseumPlan.onSand(x, z, 0);
            if (!sand && !(ColosseumPlan.onSand(x, z, -1))) continue;
            int floor = p.floor(x, z), lid = p.lid(x, z);
            if (!sand) { // the wall round it: closed from its top all the way up
                for (int y = lid; y <= 60; y++) if (names.get(p.number(x, y, z)).equals("air") || names.get(p.number(x, y, z)).equals("water")) open++;
                if (lid > 60) open++;
                continue;
            }
            if (p.open(x, z) && lid < floor + 3) low++;
            if (sea) {
                if (lid > floor + 16) high++;
                continue;
            }
            for (int y = floor + 3; y < 60; y++) { // every top that somebody could stand on, over what can be struck at
                String under = names.get(p.number(x, y - 1, z)), here = names.get(p.number(x, y, z)), over = names.get(p.number(x, y + 1, z));
                if (!under.equals("air") && !under.startsWith("water") && !under.startsWith("barrier") && !under.contains("vine") && !under.contains("carpet") && here.equals("air") && over.equals("air")) {
                    high++;
                    if (first.isEmpty()) first = x + " " + y + " " + z + " " + under;
                }
            }
        }
        check(high == 0, at + high + " places out of reach, such as " + first);
        check(open == 0, at + "a way into the seats: " + open);
        check(low == 0, at + "room over every open spot on the sand: " + low);
    }

    /** What asks whether a level is the apexes' world must not mean the colosseums' as well: that is {@code ArenaLevel.borrowed}. Sort a new caller before adding it here. */
    private static void everyCallerKnowsWhichWorldItMeans() {
        Set<String> apexOnly = Set.of("form/Forms.java", "weapon/Weapons.java", "entity/CreatureEntity.java", "skill/Learning.java", "client/CompassHud.java", "client/JoyShots.java"), found = new HashSet<>();
        Path src = Path.of("src/main/java/dev/primordia/neoforge");
        try (var files = Files.walk(src)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                String name = src.relativize(f).toString().replace('\\', '/');
                if (!name.startsWith("arena/") && !name.startsWith("test/") && Files.readString(f).contains("ArenaLevel.is(")) found.add(name);
            }
        } catch (IOException e) {
            check(false, "the sources can't be read: " + e);
        }
        check(found.equals(apexOnly), "these ask for the apexes' world alone: " + found);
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
            check(northSouth ? Math.abs(gx) < Math.abs(s.midX()) - 5 : Math.abs(gz) < Math.abs(s.midZ()) - 5, at + "its gate looks at the road");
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
