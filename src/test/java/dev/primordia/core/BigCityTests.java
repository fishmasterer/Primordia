package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.AirRules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Dependency-free checks for the plans of big rival cities. Run with {@code ./gradlew bigCityTests}. */
public final class BigCityTests {
    private static int passed, failed;
    private static final List<String> LANDS = List.of("", "desert", "snow", "taiga", "savanna", "jungle");

    public static void main(String[] args) {
        shapes();
        // Every look, every land and every shape at least twice, without building all 216.
        List<Runnable> cities = new ArrayList<>();
        for (CityShape shape : CityShape.values())
            for (CityKit.Look look : CityKit.Look.values()) {
                String land = LANDS.get((shape.ordinal() + look.ordinal()) % LANDS.size());
                cities.add(() -> city(shape, look, land, 7 + look.ordinal()));
            }
        cities.parallelStream().forEach(Runnable::run);
        same();
        square();
        ground();
        roadsAndSkies();
        System.out.println("Big city tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static CityKit kit(CityKit.Look look, String land) {
        return land.isEmpty() ? CityKit.of(look, null, null) : TownForms.kit(TownForms.paletteOn(land, look, null));
    }

    static void shapes() {
        for (CityShape s : CityShape.values()) {
            CityShape.Rect b = s.bounds();
            int w = b.x1() - b.x0() + 1, d = b.z1() - b.z0() + 1, area = 0;
            for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++) if (s.has(x, z)) area++;
            check(s + " is between 190 and 430 by 190 and 430: " + w + " x " + d, Math.min(w, d) >= 190 && Math.max(w, d) <= 430);
            check(s + " isn't a rectangle", area < 0.9 * w * d);
            check(s + "'s gate is on its south edge", s.has(s.gateX, s.gateZ) && !s.has(s.gateX, s.gateZ + 1) && s.edgeTowards(s.gateX, s.gateZ + 1) == CityShape.Edge.WALL);
            check(s + " has wall over both weak stretches", Stream.of(-1, 1).allMatch(side -> {
                for (int i = 0; i <= BigCityBuilder.WEAK_TO; i++) if (!s.has(s.gateX + side * i, s.gateZ) || s.has(s.gateX + side * i, s.gateZ + 1)) return false;
                return true;
            }));
            check(s + " counts how far outside from its outline", s.outside(0, 0) == 0 && s.outside(s.gateX, s.gateZ + 7) == 7 && s.outside(b.x0() - 5, b.z0() - 9) >= 9);
            List<CityShape.Rect> apart = new ArrayList<>(s.places().stream().map(CityShape.Spot::ground).toList());
            apart.add(s.keepGround());
            apart.add(new CityShape.Rect(-CityShape.OLD_TOWN, -CityShape.OLD_TOWN, CityShape.OLD_TOWN, CityShape.OLD_TOWN));
            for (int i = 0; i < apart.size(); i++) {
                CityShape.Rect r = apart.get(i);
                boolean inside = true;
                for (int x = r.x0(); x <= r.x1(); x++) for (int z = r.z0(); z <= r.z1(); z++) inside &= s.has(x, z);
                check(s + " holds " + r, inside);
                for (CityShape.Rect o : apart.subList(i + 1, apart.size()))
                    check(s + " keeps " + r + " off " + o, r.x0() > o.x1() || o.x0() > r.x1() || r.z0() > o.z1() || o.z0() > r.z1());
            }
        }
    }

    /**
     * The square city's blocks, for every look on every land at every size. Cities in people's worlds are half built from
     * them, and go on row by row after an update.
     */
    static void square() {
        int sum = java.util.stream.IntStream.range(0, LANDS.size() * CityKit.Look.values().length).parallel().map(i -> {
            CityKit k = kit(CityKit.Look.values()[i % CityKit.Look.values().length], LANDS.get(i / CityKit.Look.values().length));
            int h = 0;
            for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN, CitySize.CITY)) h = 31 * h + String.join("\n", blocks(CityBuilder.build(k, size, 7))).hashCode();
            return h * (2 * i + 1);
        }).sum();
        check("the square city's blocks have changed (" + sum + "): if that is meant, raise RivalCityLayout.PLAN_VERSION, so that cities being built start over, and put the new sum here", sum == SQUARE_SUM);
    }

    private static final int SQUARE_SUM = -1123483556;

    /** What a city covers, at each size and turn. */
    static void ground() {
        for (CitySize size : CitySize.values()) {
            int half = RivalCityLayout.footprint(size);
            boolean same = CityGround.SQUARE.reach(size) == half;
            for (int x = -100; x <= 100; x += 3) for (int z = -100; z <= 100; z += 3)
                same &= CityGround.SQUARE.beyond(x + 0.5, z, size) == Math.max(Math.abs(x + 0.5), Math.abs(z)) - half && CityGround.SQUARE.wayOut(x, z, size) == half;
            check("the square city reaches as far as it always has as a " + size, same);
        }
        for (CityShape s : CityShape.values())
            for (int turn = 0; turn < 4; turn++) {
                CityGround g = CityGround.on(s, turn);
                String name = s + " turned " + turn;
                CityShape.Rect b = s.bounds();
                boolean whole = true, grows = true, edge = true;
                for (int x = b.x0() - 9; x <= b.x1() + 9; x += 2)
                    for (int z = b.z0() - 9; z <= b.z1() + 9; z += 2) {
                        int[] w = CityGround.turned(x, z, turn);
                        boolean city = g.beyond(w[0], w[1], CitySize.CITY) <= 0, town = g.beyond(w[0], w[1], CitySize.TOWN) <= 0, village = g.beyond(w[0], w[1], CitySize.VILLAGE) <= 0;
                        whole &= city == s.has(x, z);
                        grows &= (!town || city) && (!village || town);
                        if (city) edge &= g.wayOut(w[0], w[1], CitySize.CITY) >= Math.hypot(w[0], w[1]) - 1e-6;
                    }
                check(name + " covers its plan", whole);
                check(name + " only grows, from village to town to city", grows);
                check(name + ": the way out is past everything on that way", edge);
                boolean gates = true;
                for (CitySize size : List.of(CitySize.VILLAGE, CitySize.TOWN, CitySize.CITY))
                    for (CityGround.Gate a : g.gates(size)) gates &= g.beyond(a.dx(), a.dz(), size) <= 0 && g.beyond(a.dx() + 2 * a.outX(), a.dz() + 2 * a.outZ(), size) > 0;
                check(name + "'s gates are on its edge and lead out", gates);
                CityGround.Gate great = g.gates(CitySize.CITY).get(0);
                check(name + ": the road to the great gate ends there", great.equals(g.gateTowards(great.dx() + 300 * great.outX(), great.dz() + 300 * great.outZ(), CitySize.CITY)));
            }
        check("turn 1 has the great gate west", CityGround.on(CityShape.HILL, 1).gates(CitySize.CITY).get(0).outX() == -1);
        CityGround fort = CityGround.on(CityShape.HARBOUR_FORT, 5);
        check("turns go round", fort.turn() == 1);
        check("its open edge is seen once", fort.open() == CityGround.Open.UNSEEN && fort.seen(true).open() == CityGround.Open.KEPT && fort.seen(false).open() == CityGround.Open.WALLED);
    }

    static void roadsAndSkies() {
        List<AirRules.Shut> old = AirRules.over(10.5, -4.5, CityGround.SQUARE.covers(CitySize.CITY), AirRules.BY_WALL);
        check("the sky over the square city is as it was", old.equals(List.of(AirRules.over(10.5, -4.5, RivalCityLayout.footprint(CitySize.CITY), false))));
        CityGround g = CityGround.on(CityShape.LONG, 1);
        List<AirRules.Shut> sky = AirRules.over(0, 0, g.covers(CitySize.CITY), 20);
        boolean same = true, held = true;
        for (int x = -260; x <= 260; x += 7) for (int z = -260; z <= 260; z += 7) {
            double off = g.beyond(x, z, CitySize.CITY);
            same &= AirRules.shut(sky, x, z) == off < 20;
            if (off < 20) continue;
            for (double[] by : new double[][] {{9, 0}, {-9, 0}, {0, 9}, {0, -9}, {6, 6}, {-6, 6}}) {
                double[] to = AirRules.slide(sky, x, z, by[0], by[1]);
                held &= g.beyond(x + to[0], z + to[1], CitySize.CITY) >= 20 - 1e-2;
            }
        }
        check("the sky over a big city follows its outline", same);
        check("and nothing slides into it", held);
        check("the pilot's game hears of it", AirRules.decode(AirRules.encode(sky)).equals(sky));
    }

    /** Walks in from the road and looks for what can't be reached. */
    static void city(CityShape s, CityKit.Look look, String land, int seed) {
        String name = s + " " + look + (land.isEmpty() ? "" : " in " + land);
        CityBuilder.Plan p = BigCityBuilder.build(s, kit(look, land), seed);
        Set<Long> walked = walk(p, s, s.gateX, s.gateZ + 3);
        Set<String> far = new java.util.TreeSet<>();
        int[] doors = new int[1], blocks = new int[1], out = new int[1];
        List<String> shut = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            if (!b.equals("air")) blocks[0]++;
            boolean jetty = s.open() == CityShape.Edge.QUAY && y == 0 && s.outside(x, z) <= BigCityBuilder.JETTY;
            if (s.outside(x, z) > (y > BigCityBuilder.WALL_HEIGHT ? 4 : 2) && !jetty) { out[0]++; far.add(s.outside(x, z) + ":" + b.split("\\[")[0] + "@" + x + "," + y + "," + z); }
            if (y != 1 || !b.contains("_door[") || !b.contains("half=lower")) return;
            doors[0]++;
            if (!walked.contains(CityBuilder.Plan.keyOf(x, y, z))) shut.add(x + " " + z);
        });
        check(name + ": every door can be reached from the gate, not " + shut.size() + " of " + doors[0] + ": " + shut.stream().limit(6).toList(), shut.isEmpty() && doors[0] > 100);
        check(name + ": the square can", walked.contains(CityBuilder.Plan.keyOf(2, 1, 2)));
        check(name + ": the keep's hall can", walked.contains(CityBuilder.Plan.keyOf(s.keepX, s.keepRise + 1, s.keepZ)));
        for (CityShape.SideGate g : s.sideGates())
            check(name + ": the side gate at " + g.x() + " can", walked.contains(CityBuilder.Plan.keyOf(g.x() + (g.east() ? 5 : -5), 1, g.z())));
        check(name + ": nothing stands outside but the tops of its towers: " + out[0] + far.stream().limit(5).toList(), out[0] == 0);
        check(name + ": no bare ground 16 across: " + bare(p, s), bare(p, s).isEmpty());
        check(name + ": within its cost: " + blocks[0], blocks[0] > 120_000 && blocks[0] < 480_000);
    }

    /** The first square of 16 with nothing on it, off the square, the keep and the open places. */
    static String bare(CityBuilder.Plan p, CityShape s) {
        CityShape.Rect b = s.bounds();
        int side = 16;
        for (int x0 = b.x0(); x0 <= b.x1() - side; x0 += 4)
            next:
            for (int z0 = b.z0(); z0 <= b.z1() - side; z0 += 4) {
                for (int x = x0; x < x0 + side; x++)
                    for (int z = z0; z < z0 + side; z++) {
                        int px = x, pz = z;
                        if (!s.has(x, z) || p.get(x, 1, z) != null || s.keepGround().has(x, z) || Math.max(Math.abs(x), Math.abs(z)) <= CityGrid.SQUARE
                                || s.places().stream().anyMatch(o -> o.ground().has(px, pz))) continue next;
                    }
                return x0 + " " + z0;
            }
        return "";
    }

    /** Every spot a person can stand on foot from here: steps of one up and three down, two high. */
    static Set<Long> walk(CityBuilder.Plan p, CityShape s, int x0, int z0) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        open.add(new int[] {x0, 1, z0});
        seen.add(CityBuilder.Plan.keyOf(x0, 1, z0));
        while (!open.isEmpty()) {
            int[] c = open.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[2] + d[1];
                if (s.outside(x, z) > 8) continue;
                for (int y = c[1] + 1; y >= Math.max(1, c[1] - 3); y--) {
                    if (!stands(p, s, x, y, z)) continue;
                    if (y > c[1] && !clear(p.get(c[0], c[1] + 2, c[2]))) continue;
                    if (seen.add(CityBuilder.Plan.keyOf(x, y, z))) open.add(new int[] {x, y, z});
                    break;
                }
            }
        }
        return seen;
    }

    private static boolean stands(CityBuilder.Plan p, CityShape s, int x, int y, int z) {
        if (!clear(p.get(x, y, z)) || !clear(p.get(x, y + 1, z))) return false;
        String under = p.get(x, y - 1, z);
        if (under == null) return y == 1 && !s.has(x, z);
        return !clear(under) && !under.equals("water") && !under.contains("_fence") && !under.contains("_wall");
    }

    private static boolean clear(String b) {
        if (b == null) return true;
        String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        return id.equals("air") || id.endsWith("_carpet") || id.endsWith("_door") || id.endsWith("_fence_gate") || id.endsWith("_banner") || id.endsWith("torch")
                || id.equals("ladder") || id.equals("bamboo_sapling") || id.equals("snow") || id.equals("vine")
                || Set.of("poppy", "dandelion", "orange_tulip", "cornflower", "white_tulip", "lily_of_the_valley", "allium", "fern", "short_grass", "oxeye_daisy",
                "blue_orchid", "red_mushroom", "dead_bush").contains(id);
    }

    static void same() {
        CityKit k = kit(CityKit.Look.MERCHANT, "");
        List<String> one = blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 3)), two = blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 3));
        check("the same city always gets the same blocks", one.equals(two));
        check("another seed cuts its streets another way", !one.equals(blocks(BigCityBuilder.build(CityShape.HARBOUR_FORT, k, 4))));
    }

    private static List<String> blocks(CityBuilder.Plan p) {
        List<String> out = new ArrayList<>(p.size());
        p.forEach((x, y, z, b) -> out.add(x + " " + y + " " + z + " " + b));
        return out;
    }

    private static synchronized void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    private BigCityTests() {}
}
