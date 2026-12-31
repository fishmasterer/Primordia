package dev.primordia.core;

import dev.primordia.core.tribe.CampDress;
import dev.primordia.core.tribe.CampLevel;
import dev.primordia.core.tribe.CampDress.Kind;

import java.util.List;
import java.util.Random;

/** Dependency-free checks for how a tribe's camp dresses itself. Run with {@code ./gradlew campDressTests}. */
public final class CampDressTests {
    private static int passed, failed;

    public static void main(String[] args) {
        grows();
        keepsClear();
        front();
        trails();
        levels();
        System.out.println("Camp dress tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static CampDress.Plan at(int huts, int members) { return CampDress.plan(CampDressPreview.site(huts, members)); }

    private static long count(CampDress.Plan p, Kind k) { return p.things().stream().filter(t -> t.kind() == k).count(); }

    static void grows() {
        CampDress.Plan first = at(0, 1), last = at(5, 13);
        check("a lone kin's camp is a fire with seats and torches", count(first, Kind.SEAT) == 2 && count(first, Kind.TORCH) == 2);
        check("and has no gate or fence", count(first, Kind.GATE) == 0 && count(first, Kind.FENCE) == 0);
        check("a grown camp has one gate of two posts", count(last, Kind.GATE) == 2);
        check("a fence", count(last, Kind.FENCE) >= 12);
        check("two drums and a training patch", count(last, Kind.DRUM) == 2 && count(last, Kind.DUMMY) == 1 && count(last, Kind.SPEARS) == 1);
        int worn = -1;
        for (int[] s : new int[][]{{0, 1}, {1, 4}, {3, 8}, {5, 13}}) {
            int now = at(s[0], s[1]).wear().size();
            check("more ground is worn at " + s[0] + " huts", now > worn);
            worn = now;
        }
        check("the wood pile grows with the logs in store", CampDress.pile(0) == 0 && CampDress.pile(1) == 1 && CampDress.pile(16) == 2 && CampDress.pile(48) == 3 && CampDress.pile(1000) == 3);
        check("the same camp always gets the same plan", at(5, 13).equals(at(5, 13)));
    }

    static void keepsClear() {
        Random rng = new Random(7);
        int near = 0, inside = 0, far = 0, twice = 0;
        for (int i = 0; i < 200; i++) {
            int fx = rng.nextInt(9) - 4, fz = rng.nextInt(9) - 4;
            CampDress.Plan p = CampDress.plan(new CampDress.Site(fx, fz, rng.nextInt(4), CampDressPreview.HUTS.subList(0, rng.nextInt(6)), 1 + rng.nextInt(16), rng.nextLong()));
            var seen = new java.util.HashSet<CampDress.Cell>();
            for (CampDress.Thing t : p.things()) {
                boolean edge = t.kind() == Kind.FENCE || t.kind() == Kind.GATE;
                if (!edge && (Math.hypot(t.x(), t.z()) < 1.5 || Math.hypot(t.x() - fx, t.z() - fz) < 2.5)) near++;
                if (Math.hypot(t.x(), t.z()) > CampDress.MOST + 7) far++;
                if (!seen.add(new CampDress.Cell(t.x(), t.z()))) twice++;
            }
        }
        check("nothing stands on the fire or at the Totem", near == 0);
        check("nothing stands far from the camp", far == 0);
        check("no two things share a block", twice == 0);
        for (CampDress.Hut h : CampDressPreview.HUTS)
            inside += (int) at(5, 13).things().stream().filter(t -> t.x() >= h.x0() && t.x() <= h.x1() && t.z() >= h.z0() && t.z() <= h.z1()).count();
        check("nothing stands in a hut", inside == 0);
    }

    static void front() {
        check("the way to a rival in the east", CampDress.way(90, -20) == 1);
        check("and one in the north", CampDress.way(10, -300) == 0);
        for (int f = 0; f < 4; f++) {
            int[] w = CampDress.WAYS[f];
            CampDress.Plan p = CampDress.plan(new CampDress.Site(w[0] * 4, w[1] * 4, f, List.of(), 13, 5));
            check("the gate and the fence stand on side " + f, p.things().stream().filter(t -> t.kind() == Kind.GATE || t.kind() == Kind.FENCE).allMatch(t -> t.x() * w[0] + t.z() * w[1] > 0));
            check("side " + f + " has both halves of the gate", p.things().stream().filter(t -> t.kind() == Kind.GATE).map(CampDress.Thing::look).distinct().count() == 2);
        }
    }

    /** The ground of a camp the kin have levelled: {@link CampLevel}. */
    static void levels() {
        CampLevel.Pad fire = new CampLevel.Pad(0, 4, 0, 4, 0, 0, 4);
        CampLevel.Pad up = new CampLevel.Pad(8, -2, 12, 2, 3, 7, 0), down = new CampLevel.Pad(-13, -2, -9, 2, -3, -8, 0);
        CampLevel.Plan p = new CampLevel.Plan(fire, List.of(up, down));
        for (int slope = 0; slope <= 2; slope++) {
            int tilt = slope;
            java.util.function.IntBinaryOperator land = (x, z) -> Math.round(x * tilt / 3f), at = (x, z) -> p.at(x, z, land.applyAsInt(x, z));
            boolean flat = true, walk = true, still = true, twice = true;
            for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) {
                int h = at.applyAsInt(x, z), far = (int) Math.hypot(x, z);
                if (Math.hypot(x, z) < 4 && h != 0) flat = false;
                if ((up.covers(x, z) || x == up.doorX() && z == 0) && h != 3 || down.covers(x, z) && h != -3) flat = false;
                if (x < 7 && x > -8 && z == 0 && Math.abs(at.applyAsInt(x + 1, z) - h) > 1) walk = false;
                if (far > 28 && h != land.applyAsInt(x, z)) still = false;
                if (p.at(x, z, h) != h) twice = false;
            }
            check("the middle and the huts are level on slope " + slope, flat);
            check("the way to each hut climbs a block at a time on slope " + slope, walk);
            check("the hill further out stays on slope " + slope, still);
            check("levelled ground is left as it is on slope " + slope, twice);
        }
        List<Long> keys = p.keys();
        check("nothing is left once all is done", p.cells(keys::contains).isEmpty());
        check("a new hut has only the ground round it levelled", p.cells(k -> k != keys.get(1)).stream().noneMatch(c -> c[0] < -4));
    }

    static void trails() {
        Random rng = new Random(3);
        int[] line = new int[20];
        for (int walk = 0; walk < 400; walk++)
            for (int x = 0; x < line.length; x++)
                line[x] = CampDress.step(line[x], (x > 0 && line[x - 1] > 0 ? 1 : 0) + (x < 19 && line[x + 1] > 0 ? 1 : 0), rng.nextDouble());
        check("the same way walked 400 times is a path", java.util.Arrays.stream(line).allMatch(w -> w >= 1));
        int worn = 0;
        for (int i = 0; i < 2000; i++) if (CampDress.step(0, 0, rng.nextDouble()) > 0) worn++;
        check("ground crossed once hardly ever shows it", worn < 60);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }
}
