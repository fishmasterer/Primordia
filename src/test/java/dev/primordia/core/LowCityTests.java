package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Land;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.LowCityRules;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.dwell.Dwelling;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntBinaryOperator;

/** Dependency-free checks of the cities of the sea floor and the caves. Run with {@code ./gradlew lowCityTests}. */
public final class LowCityTests {
    private static int passed, failed;

    public static void main(String[] args) {
        places();
        for (int turn = 0; turn < 4; turn++) {
            sea(turn);
            caves(turn);
        }
        looks();
        System.out.println("Low city tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    private static CoastRules.Land land(IntBinaryOperator h) {
        return new CoastRules.Land() {
            @Override
            public boolean sea(int x, int z) { return h.applyAsInt(x, z) < 60; }

            @Override
            public int ground(int x, int z) { return h.applyAsInt(x, z); }

            @Override
            public int seaLevel() { return 63; }
        };
    }

    static void places() {
        for (Dwelling home : LowCityRules.HOMES) {
            int all = LowCityRules.tries(home);
            boolean near = true, same = true;
            Set<Integer> sides = new HashSet<>();
            for (int n = 0; n < 2 * all; n++) {
                int[] at = LowCityRules.spot(77, home, n, 100, -300);
                double d = Math.hypot(at[0] - 100, at[1] + 300);
                near &= d >= (n < all ? LowCityRules.FROM : LowCityRules.TO) - 1 && d <= (n < all ? LowCityRules.TO : LowCityRules.FAR) + 1;
                same &= Arrays.equals(at, LowCityRules.spot(77, home, n, 100, -300));
                sides.add((at[0] > 100 ? 1 : 0) + (at[1] > -300 ? 2 : 0));
            }
            check(home + ": looked for in its rings, the near one first", near);
            check(home + ": the same places each time, on every side", same && sides.size() == 4);
        }
        CityGround on = LowCityRules.ground(Dwelling.WATER, 5);
        check("a deep sea takes it on its bed", LowCityRules.bed(land((x, z) -> 25), on, 0, 0).orElse(0) == 25);
        check("a shallower one is dug out", LowCityRules.bed(land((x, z) -> 48), on, 0, 0).orElse(0) == 63 - LowCityRules.DEEP);
        check("no shoal or shore is dug away", LowCityRules.bed(land((x, z) -> x > 80 ? 59 : 40), on, 0, 0).isEmpty());
        check("none where it is dark and far", LowCityRules.bed(land((x, z) -> 5), on, 0, 0).isEmpty());
        check("none on land", LowCityRules.bed(land((x, z) -> 70), on, 0, 0).isEmpty());
    }

    private static CityBuilder.Plan plan(CityGround on, Land land, CityKit.Look look) {
        return BigCityBuilder.build(on, BigCityTests.kit(look, land.name()), 5, CitySize.CITY);
    }

    static void looks() {
        for (CityKit.Look look : CityKit.Look.values()) {
            Set<String> wrong = new TreeSet<>();
            plan(LowCityRules.ground(Dwelling.WATER, 0), Land.SEA, look).forEach((x, y, z, b) -> {
                String id = b.split("\\[")[0];
                boolean wood = List.of("oak", "spruce", "birch", "acacia", "jungle", "mangrove", "cherry", "bamboo").stream().anyMatch(w -> id.startsWith(w + "_") || id.contains("_" + w + "_"));
                if (wood || id.endsWith("_door") || id.endsWith("torch") || id.contains("campfire") || id.equals("fire") || id.equals("lava") || id.endsWith("carpet") || id.contains("rail") || id.endsWith("candle")) wrong.add(id);
            });
            check(look + " under the sea has nothing that burns, floats off or shuts out water: " + wrong, wrong.isEmpty());
        }
    }

    static void sea(int turn) {
        CityGround on = CityGround.on(CityShape.HARBOUR_FORT, turn).seen(false);
        CityBuilder.Plan p = plan(on, Land.SEA, CityKit.Look.values()[turn % CityKit.Look.values().length]);
        CityShape s = on.shape().orElseThrow();
        int[] top = {0, 0}, at = LowGround.way(on), keep = CityGround.turned(s.keepX, s.keepZ, turn);
        p.forEach((x, y, z, b) -> {
            int of = Math.max(Math.abs(x - keep[0]), Math.abs(z - keep[1])) <= 30 ? 0 : 1;
            if (!b.equals("air")) top[of] = Math.max(top[of], y);
        });
        check("turn " + turn + ": only its keep rises out of the water: " + top[0] + ", " + top[1], top[0] > LowCityRules.DEEP + 5 && top[1] < LowCityRules.DEEP);
        LowGround.sea(p, on, LowCityRules.DEEP);
        boolean lift = true, down = true;
        for (int y = 1; y < LowCityRules.DEEP; y++) {
            lift &= "bubble_column[drag=false]".equals(or(p, at[0] - 4, y, at[1]));
            down &= "air".equals(or(p, at[0] + 4, y, at[1]));
        }
        check("turn " + turn + ": bubbles lift one from the bed to the top, and the way down is open", or(p, at[0] - 4, LowCityRules.DEEP, at[1]).equals("air") && lift && down && p.get(at[0] - 4, 0, at[1]).equals("soul_sand") && or(p, at[0] + 4, LowCityRules.DEEP, at[1]).equals("air"));
        int[] conduits = {0};
        p.forEach((x, y, z, b) -> { if (b.startsWith("conduit")) conduits[0]++; });
        check("turn " + turn + ": two conduits", conduits[0] == 2);
    }

    private static String or(CityBuilder.Plan p, int x, int y, int z) {
        String b = p.get(x, y, z);
        return b == null ? "air" : b;
    }

    static void caves(int turn) {
        CityGround on = CityGround.on(CityShape.HILL, turn).seen(false);
        CityBuilder.Plan p = plan(on, Land.CAVES, CityKit.Look.values()[turn % CityKit.Look.values().length]);
        LowGround.Cavern c = LowGround.cavern(p, on, CitySize.CITY);
        int[] low = {0}, highest = {0};
        p.forEach((x, y, z, b) -> { if (!b.equals("air") && y > 0 && c.high(x, z) < Math.min(LowGround.HIGHEST, y + 1)) low[0]++; });
        CityShape.Rect r = on.bounds(CitySize.CITY);
        boolean steps = true, ends = true, open = true;
        for (int x = r.x0() - 40; x <= r.x1() + 40; x++) for (int z = r.z0() - 40; z <= r.z1() + 40; z++) {
            int h = c.high(x, z);
            highest[0] = Math.max(highest[0], h);
            double out = on.beyond(x, z, CitySize.CITY);
            if (out >= RivalCityLayout.WIDE_BANK) ends &= h == 0;
            if (out <= 0) open &= h >= LowGround.VAULT;
            if (h > 3 && c.high(x + 1, z) > 3) steps &= Math.abs(h - c.high(x + 1, z)) <= 1;
        }
        check("turn " + turn + ": all that is built has open air over it: " + low[0], low[0] == 0);
        check("turn " + turn + ": its roof is " + highest[0] + " high, falls a step at a time and ends round the city", highest[0] <= LowGround.HIGHEST && steps && ends && open);
        for (int top : new int[] {74, 81, 90, 127}) {
            CityBuilder.Plan q = plan(on, Land.CAVES, CityKit.Look.values()[0]);
            LowGround.caves(q, on, top);
            check("turn " + turn + ": the stair can be walked up " + top + " blocks and out of the gatehouse", climbs(q, LowGround.way(on), top));
        }
    }

    /** Whether one can walk from the parade ground to the land over it, a step up at a time, and back. */
    private static boolean climbs(CityBuilder.Plan p, int[] at, int top) {
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        int reach = LowGround.MOUTH + 1;
        for (int[] s = {at[0] - 3, 1, at[1] + LowGround.SHAFT + 1}; s != null; s = todo.poll()) {
            if (!seen.add(CityBuilder.Plan.keyOf(s[0], s[1], s[2]))) continue;
            if (s[1] == top + 1 && Math.max(Math.abs(s[0] - at[0]), Math.abs(s[2] - at[1])) == LowGround.MOUTH) return true;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int up = 1; up >= -1; up--) {
                int x = s[0] + d[0], y = s[1] + up, z = s[2] + d[1];
                if (Math.max(Math.abs(x - at[0]), Math.abs(z - at[1])) > reach) continue;
                boolean head = up <= 0 || "air".equals(or(p, s[0], s[1] + 2, s[2])), step = up <= 0 || or(p, x, y - 1, z).contains("stairs");
                if (head && step && "air".equals(or(p, x, y, z)) && "air".equals(or(p, x, y + 1, z)) && !"air".equals(or(p, x, y - 1, z))) todo.add(new int[] {x, y, z});
            }
        }
        return false;
    }
}
