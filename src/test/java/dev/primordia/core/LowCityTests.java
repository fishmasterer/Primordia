package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.DoorShape;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Land;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.DoorRules;
import dev.primordia.core.civ.rival.LayerGoods;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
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
import java.util.UUID;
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
        goods();
        doors();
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

    /** Each home makes what another lacks, so there is something worth carrying every way. */
    static void goods() {
        List<Dwelling> homes = List.of(Dwelling.LAND, Dwelling.WATER, Dwelling.UNDERGROUND);
        for (Dwelling h : homes) {
            check(h + " deals in what it makes and lacks", RivalCityRules.GOODS.containsAll(LayerGoods.made(h)) && RivalCityRules.GOODS.containsAll(LayerGoods.lacks(h)));
            check(h + " makes nothing it lacks", LayerGoods.made(h).stream().noneMatch(LayerGoods.lacks(h)::contains));
            for (Dwelling o : homes) if (o != h && o != Dwelling.LAND) check(o + " makes something " + h + " lacks", LayerGoods.made(o).stream().anyMatch(LayerGoods.lacks(h)::contains));
        }
        check("the land grows what both below lack", LayerGoods.lacks(Dwelling.WATER).containsAll(List.of("minecraft:wheat", "minecraft:oak_log")) && LayerGoods.lacks(Dwelling.UNDERGROUND).containsAll(List.of("minecraft:wheat", "minecraft:oak_log")));
        for (long seed = 0; seed < 40; seed++) for (Dwelling h : LowCityRules.HOMES) {
            RivalCityRules.Board b = RivalCityRules.board(seed, seed / 3, List.of(), h);
            check("a city of " + h + " wants what it lacks and sells what it makes", b.wants().size() == 3 && LayerGoods.lacks(h).containsAll(b.wants()) && LayerGoods.made(h).contains(b.speciality()));
        }
        RivalCity sea = city(Dwelling.WATER), caves = city(Dwelling.UNDERGROUND), land = city(Dwelling.LAND);
        for (RivalCity[] way : new RivalCity[][] {{sea, land}, {caves, land}, {sea, caves}, {caves, sea}}) {
            double most = 0;
            for (String g : LayerGoods.made(way[0].dwelling())) most = Math.max(most, price(way[1], g) / price(way[0], g));
            check("goods of " + way[0].dwelling() + " fetch well over their price in " + way[1].dwelling() + ": " + most, most > 1.8 && most < 5);
        }
    }

    private static RivalCity city(Dwelling home) {
        return new RivalCity(new UUID(1, home.ordinal()), "Test", new UUID(2, 0), 0, RivalTrait.MERCHANT, "minecraft:overworld", 0, RivalCity.UNPLACED, 0, 4, 4, 40, List.of(), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of(), "", 0, 0, false).living(home);
    }

    /** What a good costs where nobody trades, out of its usual price. */
    private static double price(RivalCity c, String good) {
        return CityGoods.ratio(CityGoods.need(c.citizens()), CityGoods.rest(c, good, LayerGoods.made(c.dwelling())));
    }

    static void doors() {
        check("a door grows at 20 and at 60 crates", DoorRules.stage(0) == DoorRules.Stage.STALL && DoorRules.stage(19) == DoorRules.Stage.STALL && DoorRules.stage(20) == DoorRules.Stage.REST_STOP
                && DoorRules.stage(59) == DoorRules.Stage.REST_STOP && DoorRules.stage(60) == DoorRules.Stage.DOOR_TOWN && DoorRules.stage(100_000) == DoorRules.Stage.DOOR_TOWN);
        check("each stage lets one crate more through", DoorRules.Stage.STALL.more() == 0 && DoorRules.Stage.REST_STOP.more() == 1 && DoorRules.Stage.DOOR_TOWN.more() == 2);
        check("the toll is a tenth of what the goods are worth", DoorRules.toll(100, 0, 0.16) == 10 && DoorRules.toll(0, 116, 0.16) == 10 && DoorRules.toll(250) == 25);
        for (int turn = 0; turn < 4; turn++) for (Dwelling home : LowCityRules.HOMES) for (DoorRules.Stage stage : DoorRules.Stage.values()) {
            String at = home + " " + stage + " turned " + turn;
            boolean sea = home == Dwelling.WATER;
            CityGround g = CityGround.on(sea ? CityShape.HARBOUR_FORT : CityShape.HILL, turn).seen(false);
            CityBuilder.Plan p = new CityBuilder.Plan(140);
            int top = 32, cx = LowGround.way(g)[0], cz = LowGround.way(g)[1];
            if (sea) LowGround.sea(p, g, top);
            else LowGround.caves(p, g, top);
            Set<String> before = new HashSet<>();
            p.forEach((x, y, z, b) -> { if (!b.equals("air")) before.add(x + "," + y + "," + z); });
            Set<String> own = new HashSet<>();
            boolean once = true, clear = true;
            for (DoorShape.Block b : DoorShape.of(home, stage)) {
                once &= own.add(b.x() + "," + b.y() + "," + b.z());
                boolean pool = sea && b.z() == -5 && b.y() <= 0;
                clear &= pool || !before.contains((cx + b.x()) + "," + (top + b.y()) + "," + (cz + b.z()));
                p.set(cx + b.x(), top + b.y(), cz + b.z(), b.state());
            }
            check(at + ": no spot is drawn twice", once);
            check(at + ": it covers nothing of the way down", clear);
            java.util.function.Function<int[], String> is = o -> java.util.Objects.requireNonNullElse(p.get(cx + o[0], top + o[1], cz + o[2]), "air");
            List<int[]> stood = new java.util.ArrayList<>(List.of(DoorShape.keeper(home), DoorShape.customer(home)));
            if (stage == DoorRules.Stage.DOOR_TOWN) stood.addAll(DoorShape.guards(home));
            for (int[] o : stood) {
                boolean in = sea && o != stood.get(1);
                check(at + ": room to stand at " + Arrays.toString(o), !is.apply(new int[] {o[0], o[1] - 1, o[2]}).equals("air") && is.apply(o).equals(in ? "water" : "air")
                        && is.apply(new int[] {o[0], o[1] + 1, o[2]}).equals("air") && is.apply(new int[] {o[0], o[1] + 2, o[2]}).equals("air"));
            }
            if (!sea) continue;
            boolean held = true;
            for (int x = -4; x <= 4; x++) for (int z = -6; z <= -4; z++) held &= !is.apply(new int[] {x, 0, z}).equals("air");
            check(at + ": the pool holds its water", held);
            check(at + ": the opening and the bubbles stay free", is.apply(new int[] {4, 0, 0}).equals("air") && is.apply(new int[] {-4, 1, 0}).equals("air") && is.apply(new int[] {4, 1, 0}).equals("air"));
        }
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
