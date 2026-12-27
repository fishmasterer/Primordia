package dev.primordia.core;

import dev.primordia.core.start.StartGround;
import dev.primordia.core.start.StartGround.Bone;
import dev.primordia.core.start.StartGround.Worn;
import dev.primordia.core.start.StartValley;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Land;
import dev.primordia.core.start.StartValley.Spot;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for the valley a new world begins in (docs/start-valley.md). Run with {@code ./gradlew startValleyTests}. */
public final class StartValleyTests {
    private static int passed, failed;
    private static final int SEA = 63;

    /** Rolling land with a winding river through it: hills to about 45 over the sea. Seeds differ. */
    private record Hills(long seed, boolean frozen, boolean green) implements Land {
        @Override
        public int ground(int x, int z) {
            double s = seed * 0.7;
            double river = Math.abs(x - 90 * Math.sin((z + s * 40) / 130.0) - 30 * Math.sin(z / 47.0 + s));
            double hills = 18 + 12 * Math.sin(x / 61.0 + s) * Math.cos(z / 73.0 - s) + 7 * Math.sin((x + z) / 29.0 + s);
            double bank = Math.min(1, Math.max(0, (river - 22) / 46));
            return (int) Math.round(SEA - 9 + bank * (9 + hills));
        }

        @Override
        public int seaLevel() {
            return SEA;
        }

        @Override
        public boolean land(int x, int z) {
            return ground(x, z) >= SEA;
        }

        @Override
        public boolean green(int x, int z) {
            return green && land(x, z);
        }

        @Override
        public boolean thawed(int x, int z) {
            return !frozen;
        }
    }

    private record Flat(int height) implements Land {
        @Override
        public int ground(int x, int z) {
            return height;
        }

        @Override
        public int seaLevel() {
            return SEA;
        }

        @Override
        public boolean land(int x, int z) {
            return height >= SEA;
        }

        @Override
        public boolean thawed(int x, int z) {
            return true;
        }
    }

    static void search() {
        for (int seed = 1; seed <= 5; seed++) {
            Land land = new Hills(seed, false, true);
            Optional<Found> found = StartValley.find(land);
            check("a valley is found in river country, seed " + seed, found.isPresent());
            if (found.isEmpty()) continue;
            Found f = found.get();
            check("the same every time, seed " + seed, StartValley.find(land).equals(found));
            check("the ledge is high over the water: " + f.start(), f.start().y() - SEA >= StartValley.LOW - 3 && f.start().y() - SEA <= StartValley.HIGH);
            check("the water in view is deep: " + f.water(), f.water().y() <= SEA - StartValley.DEEP);
            check("the bones stand on dry land a walk away", f.site().y() > SEA && f.site().distance(f.start()) >= StartValley.SITE_NEAR - 2 && f.site().distance(f.start()) <= StartValley.SITE_FAR + 2);
            check("both are before the eyes: " + off(f, f.water()) + ", " + off(f, f.site()), off(f, f.water()) <= 45 && off(f, f.site()) <= 45);
            path(land, f, seed);
        }
        check("dry flat land has none", StartValley.find(new Flat(70)).isEmpty());
        check("open sea has none", StartValley.find(new Flat(40)).isEmpty());
        check("frozen water will not do", StartValley.find(new Hills(1, true, true)).isEmpty());
        check("land that is nowhere green still gets one", StartValley.find(new Hills(1, false, false)).isPresent());
    }

    /** Degrees between the way the start faces and a spot. */
    private static double off(Found f, Spot s) {
        double to = Math.toDegrees(Math.atan2(-(s.x() - f.start().x()), s.z() - f.start().z()));
        return Math.abs(Math.IEEEremainder(to - f.yaw(), 360));
    }

    private static void path(Land land, Found f, int seed) {
        List<Spot> p = f.path();
        boolean dry = true, walk = true;
        for (int i = 0; i < p.size(); i++) {
            dry &= land.ground(p.get(i).x(), p.get(i).z()) >= SEA;
            if (i > 0) walk &= p.get(i).distance(p.get(i - 1)) < 6 && Math.abs(p.get(i).y() - p.get(i - 1).y()) <= 5;
        }
        check("the path runs from the ledge to the Nest spot, seed " + seed, p.size() > 2 && p.get(0).distance(f.start()) == 0 && p.get(p.size() - 1).distance(f.nest()) == 0);
        check("dry all the way, and never too steep to walk, seed " + seed, dry && walk);
        boolean pool = false;
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) pool |= land.ground(f.nest().x() + x, f.nest().z() + z) <= SEA - StartValley.NEST_DEEP;
        check("deep enough water lies within 12 blocks of the Nest spot, seed " + seed, pool);
    }

    /** A made-up valley: the start looks north over the water, the bones off to the right. */
    private static Found valley() {
        return new Found(new Spot(0, 90, 0), 180, new Spot(0, 54, -70), new Spot(-20, 64, -40), new Spot(10, 64, -80), new Spot(40, 68, -100),
                List.of(new Spot(0, 90, 0), new Spot(-8, 84, -10), new Spot(-16, 74, -24), new Spot(-20, 64, -40)), 0.8);
    }

    static void bones() {
        Found f = valley();
        List<Bone> bones = StartGround.bones(f, 67);
        int top = bones.stream().mapToInt(Bone::y).max().orElse(0);
        check("the bones tower over the ground (" + (top - 68) + ")", top - 68 >= 13 && top - 68 <= 22);
        check("and all lie within their ground", bones.stream().allMatch(b -> Math.hypot(b.x() - 40, b.z() + 100) < 32));
        Set<List<Integer>> at = new HashSet<>();
        check("no block is there twice", bones.stream().allMatch(b -> at.add(List.of(b.x(), b.y(), b.z()))));
        check("whole ribs reach for the ground", bones.stream().filter(Bone::foot).count() >= 8);
        check("a skull that would hang in the air is left out", StartGround.bones(f, 90).size() < bones.size());
        check("the same every time", new HashSet<>(StartGround.bones(f, 67)).equals(new HashSet<>(bones)));
    }

    static void ground() {
        Found f = valley();
        int bare = 0, all = 0;
        for (int x = -30; x <= 10; x++) for (int z = -50; z <= 10; z++) {
            Worn w = StartGround.worn(f, x, z);
            if (w == Worn.BARE) bare++;
            if (w != Worn.NONE) all++;
        }
        check("the path is bare along its middle and ragged at its edges (" + bare + " of " + all + ")", bare > 40 && all > bare * 1.5);
        check("nothing is worn away from it", StartGround.worn(f, 20, 20) == Worn.NONE);
        check("no tree on the ledge", StartGround.treeless(f, 4, 90, 3));
        check("nor over the Nest spot", StartGround.treeless(f, -20, 64, -44));
        check("nor on the path", StartGround.treeless(f, -12, 79, -17));
        check("nor right before the eyes", StartGround.treeless(f, 0, 88, -20));
        check("nor among the bones", StartGround.treeless(f, 40, 68, -100));
        check("trees low in the valley stay, for they hide nothing", !StartGround.treeless(f, 0, 64, -30));
        check("and so do those behind", !StartGround.treeless(f, 0, 92, 15));
        check("the start's own tree may stand where it is put", !StartGround.treeless(f, 0, 90, 11));
    }

    static void safe() {
        Found f = valley();
        check("the world begins before dawn", StartGround.BEGINS > 18_000 && StartGround.BEGINS < 23_000);
        check("safe at the start", StartGround.safe(f, StartGround.BEGINS, 10, 10));
        check("and along the way down to the Nest spot", StartGround.safe(f, StartGround.BEGINS, -20, -60));
        check("through the first day", StartGround.safe(f, 24_000 + 12_500, 0, 0));
        check("not after the first dusk", !StartGround.safe(f, StartGround.DUSK_OVER, 0, 0));
        check("and not far off", !StartGround.safe(f, StartGround.BEGINS, 0, 90));
    }

    public static void main(String[] args) {
        search();
        bones();
        ground();
        safe();
        System.out.println("Start valley tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
