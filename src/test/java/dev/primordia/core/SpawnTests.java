package dev.primordia.core;

import dev.primordia.core.companion.PackTactics;
import dev.primordia.core.social.Approach;
import dev.primordia.core.social.Memory;
import dev.primordia.core.wild.Currents;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.dwell.BurrowRules;
import dev.primordia.core.wild.CaveGardens;
import dev.primordia.core.wild.DeepLife;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.core.wild.HerdLife;
import dev.primordia.core.wild.spawn.BucketOdds;
import dev.primordia.core.wild.spawn.Habitat;
import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.Niche.Bucket;
import dev.primordia.core.wild.spawn.Niche.Context;
import dev.primordia.core.wild.spawn.SpawnConditions;
import dev.primordia.core.wild.spawn.SpawnPoint;
import dev.primordia.core.wild.spawn.SpawnRules;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Dependency-free checks for wild spawn rules (habitat files, niches, buckets). Run with {@code ./gradlew spawnTests}. */
public final class SpawnTests {
    private static int passed, failed;

    public static void main(String[] args) {
        timeAndWeather();
        habitatMatching();
        validation();
        conditions();
        bucketOdds();
        picks();
        spawner();
        nativeSlots();
        rhythm();
        foodChain();
        approach();
        herdLife();
        memory();
        packTactics();
        seaLife();
        layers();
        deepLife();
        currents();
        shoals();
        System.out.println("Spawn tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    /** The kinds of the sea: how each lives, when it strikes, and the ball a school makes. */
    static void seaLife() {
        check("a niche without a way of its own schools", SeaLife.of("reef_school") == SeaLife.Way.SCHOOL && SeaLife.of(null) == SeaLife.Way.SCHOOL);
        check("shellers and lurkers keep to the floor", SeaLife.onTheFloor(SeaLife.of("shellers")) && SeaLife.onTheFloor(SeaLife.of("lurkers")) && !SeaLife.onTheFloor(SeaLife.of("kelp_grazers")));
        check("a lurker lunges from further than others pounce", SeaLife.strikes(SeaLife.Way.LURK, 6.5, false, 0) && !SeaLife.strikes(SeaLife.Way.SCHOOL, 6.5, false, 0));
        check("a pack waits till all are in place", !SeaLife.strikes(SeaLife.Way.PACK, 9, false, 20) && SeaLife.strikes(SeaLife.Way.PACK, 9, true, 20));
        check("but not for ever", SeaLife.strikes(SeaLife.Way.PACK, 9, false, SeaLife.RING_TICKS));
        double[] a = SeaLife.ring(0, 3, 0), b = SeaLife.ring(1, 3, 0);
        check("the pack stands apart round the prey", Math.abs(Math.hypot(a[0], a[1]) - SeaLife.RING) < 1e-9 && Math.hypot(a[0] - b[0], a[1] - b[1]) > SeaLife.RING);
        double[] by = SeaLife.round(9, 0, b[0], b[1]);
        check("and goes round it, not across", Math.hypot((9 + by[0]) / 2, by[1] / 2) > 8 && by[1] > 0);
        boolean tight = true, apart = true;
        for (int i = 0; i < 6; i++) {
            double[] at = SeaLife.ball(i, 6, 33), next = SeaLife.ball((i + 1) % 6, 6, 33);
            tight &= Math.hypot(at[0], at[2]) < 2.5;
            apart &= Math.hypot(at[0] - next[0], at[2] - next[2]) > 0.8;
        }
        check("a ball is tight and nobody is on anybody", tight && apart);
        double[] then = SeaLife.ball(0, 6, 0), half = SeaLife.ball(0, 6, SeaLife.TURN / 2);
        check("and it turns", Math.abs(then[0] + half[0]) < 1e-9);
    }

    /** A current runs along a coast with the land on its left, a little way out and nowhere else. */
    static void currents() {
        Currents.Land north = (x, z) -> z < 0;
        double[] by = Currents.in(3, 3, north); // 28 blocks out
        check("along a north coast it runs east or west", by != null && Math.abs(by[1]) < 1e-9 && Math.abs(Math.abs(by[0]) - 1) < 1e-9);
        double[] south = Currents.in(3, -4, (x, z) -> z >= 0);
        check("and the other way along the far shore", south != null && south[0] * by[0] < 0);
        check("none at the beach, out at sea or on land", Currents.in(3, 1, north) == null && Currents.in(3, 9, north) == null && Currents.in(3, -5, north) == null);
        check("a strait lies still", Currents.in(0, 3, (x, z) -> z < 0 || z > 56) == null);
        check("schools travel at dawn and dusk", Currents.travels(0) && Currents.travels(23500) && Currents.travels(12500) && !Currents.travels(6000) && !Currents.travels(18000) && Currents.travels(24000 * 9L + 12000));
        check("a side line feels a big body, not a small one", dev.primordia.core.dwell.Elements.felt(1.5, 1.2) && !dev.primordia.core.dwell.Elements.felt(0.6, 0.6));
    }

    /** A far shoal is down in the sea: a back shows here and there, and one leaps now and then. */
    static void shoals() {
        for (double tall : new double[]{0.5, 1.2, 2.5}) {
            var spot = new dev.primordia.core.wild.FarHerds.Spot(0, 0, dev.primordia.core.wild.FarHerds.SHOAL, 8, 4242);
            int seen = 0, backs = 0, leaps = 0, all = 0, most = 0;
            boolean pops = false;
            double[] was = new double[8];
            java.util.Arrays.fill(was, Double.NaN);
            for (int t = 0; t < 24000; t++) {
                int now = 0;
                for (int i = 0; i < 8; i++) {
                    double y = dev.primordia.core.wild.FarHerds.overWater(spot, i, t, tall);
                    if (t > 0 && Double.isNaN(y) != Double.isNaN(was[i])) pops |= (Double.isNaN(y) ? was[i] : y) + tall > 0;
                    was[i] = y;
                    all++;
                    if (Double.isNaN(y) || y + tall <= 0) continue;
                    now++;
                    if (y > 0) leaps++;
                    else backs++;
                }
                if (now > 0) seen++;
                most = Math.max(most, now);
            }
            check("most of a shoal is under water, " + tall + " tall", backs + leaps < all / 6 && most < 8);
            check("but it shows itself now and then", seen > 24000 / 8 && leaps > 0 && backs > leaps);
            check("and none appears or goes in plain sight", !pops);
        }
    }

    /** Life in the caves: what a blind hunter hears, and which garden is where. */
    static void deepLife() {
        check("a sprint is heard from 16 blocks", DeepLife.hears(true, true, false, 15.9) && !DeepLife.hears(true, true, false, 16.1));
        check("a walk from 8", DeepLife.hears(true, false, false, 7.9) && !DeepLife.hears(true, false, false, 8.1));
        check("a crouch never, nor who stands still", !DeepLife.hears(true, false, true, 1) && !DeepLife.hears(false, false, false, 1));
        check("only its own kinds live so", DeepLife.of("blind_hunters") == DeepLife.Way.LISTEN && DeepLife.of("cave_lurker") == DeepLife.Way.NONE && DeepLife.of(null) == DeepLife.Way.NONE);
        var way = new BurrowRules.Way(1, 0, 0);
        check("it burrows the way it looks", BurrowRules.way(-90, 0).equals(way) && BurrowRules.way(-90, 45).equals(new BurrowRules.Way(1, -1, 0)) && BurrowRules.way(180, -45).equals(new BurrowRules.Way(0, 1, -1)));
        check("and straight down when it looks at its feet", BurrowRules.way(33, 80).equals(new BurrowRules.Way(0, -1, 0)));
        check("lush and wet caves grow a grove", CaveGardens.of(true, false, true, 5) == CaveGardens.Kind.GROVE && CaveGardens.of(false, true, false, 90) == CaveGardens.Kind.GROVE);
        check("roots hang under a forest, near the top", CaveGardens.of(false, false, true, 20) == CaveGardens.Kind.TANGLE && CaveGardens.of(false, false, true, 60) == CaveGardens.Kind.MAT);
        check("plain stone has a mat", CaveGardens.of(false, false, false, 20) == CaveGardens.Kind.MAT);
    }

    /** The layer the player is in gets the room for herds, and the total stays. */
    static void layers() {
        var usual = SpawnerRules.Config.DEFAULT;
        var sea = usual.in(Context.SURFACE);
        var deep = usual.in(Context.CAVE);
        check("on land it is as it was", usual.in(Context.LAND).equals(usual));
        check("in the sea the schools get four", sea.water() == 4 && sea.land() == 2 && sea.cave() == 2 && sea.air() == usual.air());
        check("in a cave its herds do", deep.cave() == 4 && deep.land() == 2 && deep.water() == 2);
        check("the total is one", sea.hardLimit() == usual.hardLimit() && deep.hardLimit() == usual.hardLimit());
    }

    static Niche niche(String id, Context ctx, Bucket bucket, int weight) {
        return new Niche(id, -1, ctx, bucket, weight, 2, 4, Set.of(), Set.of(), Niche.Where.ANY, Niche.Rhythm.DIURNAL, Niche.Body.ANY);
    }

    static Niche with(Niche n, Set<TimeOfDay> times, Set<Weather> weather, Niche.Where where) {
        return new Niche(n.id(), n.slot(), n.context(), n.bucket(), n.weight(), n.herdMin(), n.herdMax(), times, weather,
                where, n.rhythm(), n.body());
    }

    static Niche.Where where(Boolean sky, Integer minLight, List<String> on, String fluid, int depth, boolean perch) {
        return new Niche.Where(sky, null, null, minLight, null, on, List.of(), fluid, depth, perch);
    }

    static SpawnPoint point(Context ctx, int y, int light, boolean sky, int depth, boolean perch, Set<String> ground, Set<String> fluids) {
        return new SpawnPoint(ctx, y, light, sky, depth, perch, ground::contains, b -> false, fluids::contains);
    }

    static SpawnPoint land() {
        return point(Context.LAND, 70, 15, true, 0, false, Set.of("#minecraft:dirt"), Set.of());
    }

    static void timeAndWeather() {
        check("23500 is dawn", TimeOfDay.of(23500) == TimeOfDay.DAWN);
        check("500 is dawn", TimeOfDay.of(500) == TimeOfDay.DAWN);
        check("6000 is day", TimeOfDay.of(6000) == TimeOfDay.DAY);
        check("12500 is dusk", TimeOfDay.of(12500) == TimeOfDay.DUSK);
        check("18000 is night", TimeOfDay.of(18000) == TimeOfDay.NIGHT);
        check("day 5 at noon is day", TimeOfDay.of(5 * 24000L + 6000) == TimeOfDay.DAY);
        check("thunder counts as rain", Weather.THUNDER.satisfies(Weather.RAIN));
        check("rain is not thunder", !Weather.RAIN.satisfies(Weather.THUNDER));
    }

    static void habitatMatching() {
        Habitat fallback = new Habitat(List.of("#minecraft:is_overworld"), 1, false, true, List.of(niche("f", Context.LAND, Bucket.COMMON, 1)));
        Habitat forestTag = new Habitat(List.of("#minecraft:is_forest"), 0.8, false, false, List.of(niche("t", Context.LAND, Bucket.COMMON, 1)));
        Habitat birch = new Habitat(List.of("minecraft:birch_forest"), 1.2, false, false, List.of(niche("b", Context.LAND, Bucket.COMMON, 1)));
        Habitat addOn = new Habitat(List.of("#minecraft:is_forest"), 1, true, false,
                List.of(niche("extra", Context.LAND, Bucket.RARE, 1), niche("t", Context.WATER, Bucket.COMMON, 1)));
        Habitat mushroom = new Habitat(List.of("minecraft:mushroom_fields"), 1, false, false, List.of());
        Map<String, Habitat> all = new TreeMap<>(Map.of("a:fallback", fallback, "a:forest", forestTag, "a:birch", birch,
                "z:addon", addOn, "a:mushroom", mushroom));
        var plains = Habitats.resolve(all, "minecraft:plains", Set.of("minecraft:is_overworld")::contains);
        check("plains falls back", plains.sources().equals(List.of("a:fallback")) && plains.niches().size() == 1);
        var forest = Habitats.resolve(all, "minecraft:forest", Set.of("minecraft:is_overworld", "minecraft:is_forest")::contains);
        check("tag beats fallback, merge adds", forest.sources().equals(List.of("a:forest", "z:addon")) && forest.density() == 0.8);
        check("merge niche with the same id replaces", forest.niches().size() == 2
                && forest.niches().stream().anyMatch(n -> n.id().equals("t") && n.context() == Context.WATER));
        var b = Habitats.resolve(all, "minecraft:birch_forest", Set.of("minecraft:is_overworld", "minecraft:is_forest")::contains);
        check("id beats tag", b.sources().get(0).equals("a:birch") && b.density() == 1.2);
        var m = Habitats.resolve(all, "minecraft:mushroom_fields", Set.of("minecraft:is_overworld")::contains);
        check("an empty file keeps a biome empty", m.niches().isEmpty() && m.sources().equals(List.of("a:mushroom")));
        var end = Habitats.resolve(all, "minecraft:the_end", Set.of("minecraft:is_end")::contains);
        check("no match, nothing lives", end.niches().isEmpty() && end.sources().isEmpty());
    }

    static void validation() {
        List<String> problems = new ArrayList<>();
        Niche bad = new Niche("x", 5, Context.LAND, Bucket.COMMON, 0, 3, 2, Set.of(), Set.of(),
                new Niche.Where(null, null, null, null, null, List.of(), List.of(), "honey", 2, false), Niche.Rhythm.DIURNAL, Niche.Body.ANY);
        Habitats.validate(new Habitat(List.of(), -1, false, false, List.of(bad, bad)), problems::add);
        check("bad habitat reports every problem (" + problems.size() + ")", problems.size() >= 8);
        problems.clear();
        Habitats.validate(new Habitat(List.of("minecraft:plains"), 1, false, false, List.of(niche("ok", Context.LAND, Bucket.COMMON, 1))), problems::add);
        check("good habitat has no problems", problems.isEmpty());
    }

    static void conditions() {
        Niche night = with(niche("night", Context.LAND, Bucket.COMMON, 1), Set.of(TimeOfDay.NIGHT), Set.of(), Niche.Where.ANY);
        var day = new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(land()));
        check("night niche blocked by day", !SpawnRules.check(night, day).fits()
                && SpawnRules.check(night, day).blocked().startsWith("wrong time"));
        check("night niche fits at night", SpawnRules.check(night, new SpawnConditions(TimeOfDay.NIGHT, Weather.CLEAR, List.of(land()))).fits());
        check("timed niche blocked where there is no day",
                SpawnRules.check(night, new SpawnConditions(null, Weather.CLEAR, List.of(land()))).blocked().equals("no day and night here"));
        check("untimed niche fits where there is no day",
                SpawnRules.check(niche("n", Context.LAND, Bucket.COMMON, 1), new SpawnConditions(null, Weather.CLEAR, List.of(land()))).fits());
        Niche rainy = with(niche("r", Context.LAND, Bucket.COMMON, 1), Set.of(), Set.of(Weather.RAIN), Niche.Where.ANY);
        check("rain niche blocked when clear", !SpawnRules.check(rainy, day).fits());
        check("rain niche fits in thunder", SpawnRules.check(rainy, new SpawnConditions(TimeOfDay.DAY, Weather.THUNDER, List.of(land()))).fits());

        Niche fish = niche("fish", Context.WATER, Bucket.COMMON, 1);
        check("water niche needs a water point", SpawnRules.check(fish, day).blocked().equals("no water spot here"));
        Niche deep = with(fish, Set.of(), Set.of(), where(null, null, List.of(), null, 10, false));
        var shallow = new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(point(Context.WATER, 60, 8, true, 3, false, Set.of(), Set.of("water"))));
        check("deep niche blocked in shallow water", SpawnRules.check(deep, shallow).blocked().equals("water too shallow"));
        check("shallow water fits a plain fish", SpawnRules.check(fish, shallow).fits());

        Niche lit = with(niche("lit", Context.LAND, Bucket.COMMON, 1), Set.of(), Set.of(), where(true, 9, List.of("#minecraft:dirt"), "water", 0, false));
        check("dark ground is too dark", SpawnRules.check(lit, new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR,
                List.of(point(Context.LAND, 70, 4, true, 0, false, Set.of("#minecraft:dirt"), Set.of("water"))))).blocked().equals("too dark"));
        check("covered ground needs sky", SpawnRules.check(lit, new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR,
                List.of(point(Context.LAND, 40, 12, false, 0, false, Set.of("#minecraft:dirt"), Set.of("water"))))).blocked().equals("needs open sky"));
        check("stone is the wrong ground", SpawnRules.check(lit, new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR,
                List.of(point(Context.LAND, 70, 15, true, 0, false, Set.of("minecraft:stone"), Set.of("water"))))).blocked().equals("wrong ground"));
        check("dry ground has no water nearby", SpawnRules.check(lit, day).blocked().equals("no water nearby"));
        var cave = point(Context.LAND, 30, 0, false, 0, false, Set.of("#minecraft:dirt"), Set.of());
        var meadow = point(Context.LAND, 70, 15, true, 0, false, Set.of("#minecraft:dirt"), Set.of("water"));
        var picked = SpawnRules.check(lit, new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(cave, meadow)));
        check("the fitting point of two is used", picked.fits() && picked.point() == meadow);
        Niche glider = with(niche("g", Context.AIR, Bucket.COMMON, 1), Set.of(), Set.of(), where(null, null, List.of(), null, 0, true));
        check("air niche needs a perch", !SpawnRules.check(glider, new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR,
                List.of(point(Context.AIR, 90, 15, true, 0, false, Set.of(), Set.of())))).fits());
    }

    static void bucketOdds() {
        BucketOdds o = BucketOdds.DEFAULT;
        check("default odds add to 1", Math.abs(o.chance(Bucket.COMMON) + o.chance(Bucket.UNCOMMON) + o.chance(Bucket.RARE)
                + o.chance(Bucket.VERY_RARE) - 1) < 1e-9);
        check("roll 0.5 is common", o.roll(0.5) == Bucket.COMMON);
        check("roll 0.8 is uncommon", o.roll(0.8) == Bucket.UNCOMMON);
        check("roll 0.95 is rare", o.roll(0.95) == Bucket.RARE);
        check("roll 0.999 is very rare", o.roll(0.999) == Bucket.VERY_RARE);

        var c = new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(land()));
        Niche a = niche("a", Context.LAND, Bucket.COMMON, 3), b = niche("b", Context.LAND, Bucket.COMMON, 1),
                r = niche("r", Context.LAND, Bucket.RARE, 1), w = niche("w", Context.WATER, Bucket.COMMON, 5);
        var ch = SpawnRules.chances(SpawnRules.check(List.of(a, b, r, w), c), o);
        double sum = ch.values().stream().mapToDouble(Double::doubleValue).sum();
        check("chances add to 1 when a common niche fits", Math.abs(sum - 1) < 1e-9);
        check("rare gets rare and very rare rolls", Math.abs(ch.get(r) - 0.10) < 1e-9);
        check("common split by weight, plus uncommon falling through", Math.abs(ch.get(a) - 0.90 * 0.75) < 1e-9
                && Math.abs(ch.get(b) - 0.90 * 0.25) < 1e-9);
        check("blocked niche has no chance", !ch.containsKey(w));
        var onlyRare = SpawnRules.chances(SpawnRules.check(List.of(r), c), o);
        check("only a rare niche: it spawns at its own rate", Math.abs(onlyRare.get(r) - 0.10) < 1e-9);
        check("nothing fits: nothing spawns", SpawnRules.pick(SpawnRules.check(List.of(w), c), o, new Random(1)).isEmpty());
    }

    static void picks() {
        var c = new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(land()));
        Niche a = niche("a", Context.LAND, Bucket.COMMON, 1), u = niche("u", Context.LAND, Bucket.UNCOMMON, 1),
                r = niche("r", Context.LAND, Bucket.RARE, 1), v = niche("v", Context.LAND, Bucket.VERY_RARE, 1);
        var checks = SpawnRules.check(List.of(a, u, r, v), c);
        Map<String, Integer> counts = new HashMap<>();
        Random random = new Random(42);
        int n = 200_000;
        boolean herdOk = true;
        for (int i = 0; i < n; i++) {
            var p = SpawnRules.pick(checks, BucketOdds.DEFAULT, random).orElseThrow();
            counts.merge(p.niche().id(), 1, Integer::sum);
            herdOk &= p.herd() >= 2 && p.herd() <= 4 && p.point() != null;
        }
        check("herd sizes in range, point set", herdOk);
        check("common about 60%", near(counts.get("a"), n, 0.60));
        check("uncommon about 30%", near(counts.get("u"), n, 0.30));
        check("rare about 8.5%", near(counts.get("r"), n, 0.085));
        check("very rare about 1.5%", near(counts.get("v"), n, 0.015));

        // Variety: herds of a niche already nearby make it less likely, and crowded commons give way to rarer ones.
        Niche a2 = niche("a2", Context.LAND, Bucket.COMMON, 1);
        var two = SpawnRules.check(List.of(a, a2, u), c);
        Map<String, Integer> near = Map.of("a", 1);
        Map<String, Integer> got = new HashMap<>();
        for (int i = 0; i < 100_000; i++)
            got.merge(SpawnRules.pick(two, BucketOdds.DEFAULT, id -> near.getOrDefault(id, 0), random).orElseThrow().niche().id(), 1, Integer::sum);
        check("a niche with a herd nearby is picked less (" + got + ")", got.get("a") * 2.5 < got.get("a2"));
        Map<String, Integer> crowded = Map.of("a", 2, "a2", 3);
        int rarer = 0;
        for (int i = 0; i < 10_000; i++)
            if (SpawnRules.pick(two, BucketOdds.DEFAULT, id -> crowded.getOrDefault(id, 0), random).orElseThrow().niche().id().equals("u")) rarer++;
        check("crowded commons give way to an uncommon niche (" + rarer + " of 10000)", rarer > 9000);
        // A crowded common bucket gives way to uncommon only: a rare niche stays rare.
        var noUncommon = SpawnRules.check(List.of(a, r), c);
        int rare = 0;
        for (int i = 0; i < 10_000; i++)
            if (SpawnRules.pick(noUncommon, BucketOdds.DEFAULT, id -> id.equals("a") ? 3 : 0, random).orElseThrow().niche().id().equals("r")) rare++;
        check("crowded commons never make a rare niche common (" + rare + " of 10000)", rare > 800 && rare < 1200);
        varietyOverTime();
        check("with nothing nearby the odds are unchanged", SpawnRules.pick(checks, BucketOdds.DEFAULT, id -> 0, new Random(7)).isPresent());
    }

    /**
     * A plains-like biome over many spawns: two common niches, three uncommon and two rare, with four herds around
     * the player and one leaving before each new one. The two commonest species must not be most of what is met.
     */
    static void varietyOverTime() {
        var c = new SpawnConditions(TimeOfDay.DAY, Weather.CLEAR, List.of(land()));
        List<Niche> all = List.of(niche("grazers", Context.LAND, Bucket.COMMON, 3), niche("critters", Context.LAND, Bucket.COMMON, 2),
                niche("striders", Context.LAND, Bucket.UNCOMMON, 1), niche("foragers", Context.LAND, Bucket.UNCOMMON, 1),
                niche("browsers", Context.LAND, Bucket.UNCOMMON, 1), niche("brute", Context.LAND, Bucket.RARE, 1),
                niche("pickers", Context.LAND, Bucket.RARE, 1));
        var checks = SpawnRules.check(all, c);
        Random random = new Random(11);
        List<String> around = new java.util.ArrayList<>();
        Map<String, Integer> met = new HashMap<>();
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            if (around.size() >= 4) around.remove(random.nextInt(around.size()));
            Map<String, Integer> nearby = new HashMap<>();
            for (String id : around) nearby.merge(id, 1, Integer::sum);
            String id = SpawnRules.pick(checks, BucketOdds.DEFAULT, k -> nearby.getOrDefault(k, 0), random).orElseThrow().niche().id();
            around.add(id);
            met.merge(id, 1, Integer::sum);
        }
        double top = (met.get("grazers") + met.get("critters")) / (double) n, rare = (met.get("brute") + met.get("pickers")) / (double) n;
        check("the two common species are under 45% of herds over time (" + met + ")", top < 0.45 && top > 0.25);
        check("each uncommon species is met often", met.get("striders") > n * 0.10 && met.get("foragers") > n * 0.10 && met.get("browsers") > n * 0.10);
        check("rare species stay rare (" + rare + ")", rare < 0.15);
        // Players' species: an occasional meeting, shared between however many players there are.
        check("players' species are 1 herd in 20 by default", dev.primordia.core.wild.PlayerDesigns.DEFAULT_CHANCE <= 0.05);
    }

    static boolean near(Integer count, int n, double expected) {
        double got = (count == null ? 0 : count) / (double) n;
        return Math.abs(got - expected) < Math.max(0.002, expected * 0.08);
    }

    static void spawner() {
        var c = dev.primordia.core.wild.spawn.SpawnerRules.Config.DEFAULT;
        check("land cap 4", dev.primordia.core.wild.spawn.SpawnerRules.cap(Context.LAND, 1.0, c) == 4);
        check("half-density biome holds 2 land herds", dev.primordia.core.wild.spawn.SpawnerRules.cap(Context.LAND, 0.5, c) == 2);
        check("surface counts as water", dev.primordia.core.wild.spawn.SpawnerRules.cap(Context.SURFACE, 1.0, c) == 2);
        check("air cap 1", dev.primordia.core.wild.spawn.SpawnerRules.cap(Context.AIR, 1.0, c) == 1);
        check("wildDensity 2 doubles land", dev.primordia.core.wild.spawn.SpawnerRules.cap(Context.LAND, 1.0, c.withDensity(2)) == 8);
        Map<Context, Integer> herds = new HashMap<>(Map.of(Context.LAND, 3, Context.WATER, 2));
        check("room for a fourth land herd", dev.primordia.core.wild.spawn.SpawnerRules.hasRoom(Context.LAND, herds, 10, 1.0, c));
        check("no room for a third school", !dev.primordia.core.wild.spawn.SpawnerRules.hasRoom(Context.SURFACE, herds, 10, 1.0, c));
        check("hard limit stops everything", !dev.primordia.core.wild.spawn.SpawnerRules.hasRoom(Context.AIR, herds, 24, 1.0, c));
        check("density 0 spawns nothing", !dev.primordia.core.wild.spawn.SpawnerRules.hasRoom(Context.LAND, Map.of(), 0, 1.0, c.withDensity(0)));
        Random r = new Random(3);
        boolean ring = true;
        for (int i = 0; i < 10_000; i++) {
            int[] d = dev.primordia.core.wild.spawn.SpawnerRules.column(r);
            double dist = Math.sqrt(d[0] * d[0] + d[1] * d[1]);
            ring &= dist >= 23 && dist <= 65;
        }
        check("columns are 24 to 64 blocks out", ring);
        check("far for 30 seconds: removed", dev.primordia.core.wild.spawn.SpawnerRules.despawn(10, 600, 100 * 100));
        check("far for 29 seconds: kept", !dev.primordia.core.wild.spawn.SpawnerRules.despawn(10, 599, 100 * 100));
        check("a day old, nobody within 48: removed", dev.primordia.core.wild.spawn.SpawnerRules.despawn(24001, 0, 60 * 60));
        check("a day old with a player at 40: kept", !dev.primordia.core.wild.spawn.SpawnerRules.despawn(24001, 0, 40 * 40));
        check("young with a player at 60: kept", !dev.primordia.core.wild.spawn.SpawnerRules.despawn(1000, 0, 60 * 60));
        check("remembered for three days", dev.primordia.core.wild.spawn.SpawnerRules.remembered(72000 + 5, 5 + 71999)
                && !dev.primordia.core.wild.spawn.SpawnerRules.remembered(72005, 72005));
    }

    static Niche bodied(String id, List<String> plans, List<String> diet, int slot) {
        return new Niche(id, slot, Context.LAND, Bucket.COMMON, 1, 2, 4, Set.of(), Set.of(), Niche.Where.ANY, Niche.Rhythm.DIURNAL,
                new Niche.Body(diet, plans, List.of(), "walker", 0));
    }

    static void nativeSlots() {
        Niche came = new Niche("came", -1, Context.LAND, Bucket.COMMON, 9, 2, 4, Set.of(), Set.of(), Niche.Where.ANY, Niche.Rhythm.DIURNAL, Niche.Body.ANY, 2);
        check("a newcomer stays one when its ground or slot is set", came.newcomer() && came.withGround(List.of("#minecraft:dirt")).since() == 2 && came.withSlot(1).since() == 2);
        var slotted = dev.primordia.core.wild.spawn.NativeSlots.assign(List.of(came, bodied("old", List.of(), List.of(), -1)), Set.of("came", "old"),
                List.of(new dev.primordia.core.wild.spawn.NativeSlots.Traits("grazer", "herbivore")));
        check("an original species never goes to a newcomer's niche", slotted.get(0).slot() == -1 && slotted.get(1).slot() == 0);
        List<String> wrong = new ArrayList<>();
        Habitats.validate(new Habitat(List.of("minecraft:plains"), 1, true, false, List.of(came.withSlot(1))), wrong::add);
        check("a newcomer with a slot is a mistake", wrong.size() == 1);
        var natives = List.of(new dev.primordia.core.wild.spawn.NativeSlots.Traits("stalker", "carnivore"),
                new dev.primordia.core.wild.spawn.NativeSlots.Traits("grazer", "herbivore"),
                new dev.primordia.core.wild.spawn.NativeSlots.Traits("critter", "omnivore"),
                new dev.primordia.core.wild.spawn.NativeSlots.Traits("brute", "herbivore"));
        List<Niche> niches = List.of(bodied("grazers", List.of("grazer", "tank"), List.of("herbivore"), -1),
                bodied("hunters", List.of("stalker"), List.of("carnivore"), -1),
                bodied("critters", List.of("critter"), List.of(), -1),
                bodied("brute", List.of("brute"), List.of(), -1),
                niche("fish", Context.WATER, Bucket.COMMON, 1));
        Set<String> base = Set.of("grazers", "hunters", "critters", "brute", "fish");
        var out = dev.primordia.core.wild.spawn.NativeSlots.assign(niches, base, natives);
        Map<String, Integer> slot = new HashMap<>();
        for (Niche n : out) slot.put(n.id(), n.slot());
        check("hunter niche gets the stalker", slot.get("hunters") == 0);
        check("grazer niche gets the grazer", slot.get("grazers") == 1);
        check("critter niche gets the critter", slot.get("critters") == 2);
        check("brute niche gets the brute", slot.get("brute") == 3);
        check("water niche keeps no slot", slot.get("fish") == -1);
        var five = new ArrayList<>(niches);
        five.add(bodied("extra", List.of(), List.of(), -1));
        var out5 = dev.primordia.core.wild.spawn.NativeSlots.assign(five, Set.of("grazers", "hunters", "critters", "brute", "extra"), natives);
        long filled = out5.stream().filter(n -> n.slot() >= 0).count();
        check("five land niches: four get species, one its own", filled == 4
                && out5.stream().filter(n -> n.id().equals("extra")).findFirst().orElseThrow().slot() == -1);
        var merged = dev.primordia.core.wild.spawn.NativeSlots.assign(niches, Set.of("grazers"), natives);
        check("merged-in niches get their own species", merged.stream().filter(n -> n.slot() >= 0).count() == 1);
        var fixed = dev.primordia.core.wild.spawn.NativeSlots.assign(List.of(bodied("a", List.of(), List.of(), 1),
                bodied("b", List.of("grazer"), List.of(), -1)), Set.of("a", "b"), natives);
        check("an explicit slot is kept and not given twice", fixed.get(0).slot() == 1 && fixed.get(1).slot() != 1 && fixed.get(1).slot() >= 0);
        Habitat grounded = new Habitat(List.of("x:y"), 1, false, false, List.of(niche("g", Context.LAND, Bucket.COMMON, 1),
                niche("w", Context.WATER, Bucket.COMMON, 1)), List.of("#minecraft:dirt"));
        var gn = grounded.groundedNiches();
        check("habitat ground fills land niches only", gn.get(0).where().on().equals(List.of("#minecraft:dirt")) && gn.get(1).where().on().isEmpty());
    }

    static void foodChain() {
        long first = FoodChain.firstHungryAt(1000, 12345);
        check("a new hunter isn't hungry for a quarter day at least", first >= 1000 + 6000 && first <= 1000 + 12000);
        check("first hunger differs between hunters", first != FoodChain.firstHungryAt(1000, 54321));
        check("a lone hunter leaves much bigger prey alone", !FoodChain.takesOn(20, 1, 40));
        check("a pack takes on bigger prey", FoodChain.takesOn(20, 2, 40));
        check("the pack bonus stops at three", !FoodChain.takesOn(20, 9, 100));
        double adult = FoodChain.preyScore(false, 1, 0, 10);
        check("the young are picked over a grown one", FoodChain.preyScore(true, 1, 0, 10) > adult);
        check("the hurt are picked over a healthy one", FoodChain.preyScore(false, 0.3, 0, 10) > adult);
        check("a straggler is picked over one in the herd", FoodChain.preyScore(false, 1, 8, 10) > adult);
        check("a hurt one further off still beats a healthy one close by",
                FoodChain.preyScore(false, 0.2, 0, 20) > FoodChain.preyScore(false, 1, 0, 6));
        double sentry = FoodChain.noticeRange(FoodChain.Watch.SENTRY, true);
        double awake = FoodChain.noticeRange(FoodChain.Watch.AWAKE, true);
        double asleep = FoodChain.noticeRange(FoodChain.Watch.ASLEEP, true);
        check("the sentry sees furthest, a sleeper least", sentry > awake && awake > asleep);
        check("a sleeper can be reached before it wakes", asleep < FoodChain.POUNCE_RANGE);
        check("a charge is seen from further than a stalk",
                FoodChain.noticeRange(FoodChain.Watch.AWAKE, false) > awake);
        check("nothing is noticed beyond the range", FoodChain.noticeChance(9, 8) == 0);
        check("up close it is always noticed", FoodChain.noticeChance(0, 8) == 1.0);
        check("closer is likelier", FoodChain.noticeChance(2, 8) > FoodChain.noticeChance(6, 8));
        check("the alpha stands", FoodChain.response(true, false) == FoodChain.Response.STAND);
        check("the rest run", FoodChain.response(false, false) == FoodChain.Response.FLEE);
        double[] to = FoodChain.fleePoint(10, 0, 0, 0);
        check("the herd runs straight away from the hunter", Math.abs(to[0] - 30) < 1e-6 && Math.abs(to[1]) < 1e-6);
        double[] mid = FoodChain.fleePoint(5, 5, 5, 5);
        check("a hunter in the middle still gives a way out", Math.hypot(mid[0] - 5, mid[1] - 5) > 19);
    }

    static void approach() {
        check("walking up plainly changes nothing", Approach.factor(false, false, false) == 1.0);
        check("sneaking brings you closer", Approach.factor(true, false, false) < 1);
        check("sprinting keeps you further off", Approach.factor(false, true, false) > 1);
        check("sneaking with food brings you closest", Approach.factor(true, false, true) < Approach.factor(true, false, false));
        check("Wary warns first", Approach.warns(dev.primordia.core.social.Reputation.Band.WARY, false));
        check("Hostile attacks on sight", !Approach.warns(dev.primordia.core.social.Reputation.Band.HOSTILE, false));
        check("the apex never warns", !Approach.warns(dev.primordia.core.social.Reputation.Band.NEUTRAL, true));
        check("a fresh warning holds", Approach.warning(6, 6, 5, 0, false) == Approach.Step.WARN);
        check("staying put through the warning is taken as a dare", Approach.warning(6, 6, Approach.WARN_TICKS, 0, false) == Approach.Step.ATTACK);
        check("closing half the distance sets it off", Approach.warning(2.9, 6, 5, 0, false) == Approach.Step.ATTACK);
        check("sprinting closer sets it off", Approach.warning(5, 6, 12, 0, true) == Approach.Step.ATTACK);
        check("backing off holds the warning", Approach.warning(7, 6, Approach.WARN_TICKS + 5, 3, false) == Approach.Step.WARN);
        check("staying out of range ends it", Approach.warning(9, 6, 40, Approach.BACKED_OFF_TICKS, false) == Approach.Step.STAND_DOWN);
        int curious = 0;
        for (long i = 1; i <= 1000; i++) if (Approach.curious(new java.util.Random(i).nextLong())) curious++;
        check("about half of all creatures are curious, got " + curious, curious > 400 && curious < 600);
        check("standing still is calm", Approach.calm(false, 0));
        check("sneaking is calm", Approach.calm(false, 0.07));
        check("walking is not calm", !Approach.calm(false, 0.2));
        check("sprinting is never calm", !Approach.calm(true, 0));
        check("Neutral is welcome to a look, Wary isn't", Approach.welcome(dev.primordia.core.social.Reputation.Band.NEUTRAL)
                && !Approach.welcome(dev.primordia.core.social.Reputation.Band.WARY));
        check("it stops just outside the distance it shies at", Approach.standOff(8) == 9);
        check("a trusting one still keeps a step away", Approach.standOff(0) == Approach.NEAREST);
    }

    static void herdLife() {
        int young = 0, early = 0;
        double least = 1, most = 0;
        for (long seed = 1; seed <= 1000; seed++) {
            for (int m = 1; m <= 6; m++) {
                if (!HerdLife.young(seed, m)) continue;
                if (m < HerdLife.FIRST_YOUNG) early++;
                young++;
                double left = HerdLife.growthLeft(seed, m);
                least = Math.min(least, left);
                most = Math.max(most, left);
            }
        }
        check("the first three of a herd are always grown", early == 0);
        check("about half of the later members are young, got " + young + " of 3000", young > 1300 && young < 1700);
        check("the young are part-grown, never newly hatched or nearly grown", least >= 0.3 && most <= 1.0 && most - least > 0.5);
        check("the same herd always has the same young", HerdLife.young(77, 5) == HerdLife.young(77, 5));
        check("a young one that fell behind trots back", HerdLife.next(6, true, 0) == HerdLife.Young.FOLLOW);
        check("beside its guardian it mostly stays", HerdLife.next(2, true, 0.9) == HerdLife.Young.STAY);
        check("with a playmate it sometimes plays", HerdLife.next(2, true, 0.05) == HerdLife.Young.PLAY);
        check("alone it doesn't play", HerdLife.next(2, false, 0.05) == HerdLife.Young.STAY);
    }

    static void memory() {
        check("a stranger is neither trusted nor feared", Memory.feeling(0) == Memory.Feeling.INDIFFERENT);
        check("two meals by hand earn trust", Memory.feeling(Memory.change(Memory.change(0, Memory.FED), Memory.FED)) == Memory.Feeling.TRUSTS);
        check("one hit is enough to be feared", Memory.feeling(Memory.change(0, Memory.HIT)) == Memory.Feeling.FEARS);
        check("memory stops at the ends", Memory.change(95, 20) == Memory.MAX && Memory.change(-95, -20) == Memory.MIN);
        check("trust makes a Neutral animal act Friendly", Memory.seenAs(dev.primordia.core.social.Reputation.Band.NEUTRAL, 40) == dev.primordia.core.social.Reputation.Band.FRIENDLY);
        check("trust lifts a Wary animal to Neutral", Memory.seenAs(dev.primordia.core.social.Reputation.Band.WARY, 40) == dev.primordia.core.social.Reputation.Band.NEUTRAL);
        check("trust alone never makes an animal Allied", Memory.seenAs(dev.primordia.core.social.Reputation.Band.FRIENDLY, 100) == dev.primordia.core.social.Reputation.Band.FRIENDLY);
        check("fear makes a Neutral animal act Wary", Memory.seenAs(dev.primordia.core.social.Reputation.Band.NEUTRAL, -40) == dev.primordia.core.social.Reputation.Band.WARY);
        check("fear can't go below Hostile", Memory.seenAs(dev.primordia.core.social.Reputation.Band.HOSTILE, -100) == dev.primordia.core.social.Reputation.Band.HOSTILE);
        check("no strong feeling, the species decides", Memory.seenAs(dev.primordia.core.social.Reputation.Band.WARY, 10) == dev.primordia.core.social.Reputation.Band.WARY);
        check("an animal that trusts you lets you pet it", Memory.letsYouPet(dev.primordia.core.social.Reputation.Band.NEUTRAL, 40));
        check("a stranger of a Neutral kind doesn't", !Memory.letsYouPet(dev.primordia.core.social.Reputation.Band.NEUTRAL, 0));
        check("a Friendly kind does", Memory.letsYouPet(dev.primordia.core.social.Reputation.Band.FRIENDLY, 0));
        check("unless this one fears you", !Memory.letsYouPet(dev.primordia.core.social.Reputation.Band.ALLIED, -40));
    }

    static void packTactics() {
        check("a badly hurt follower falls back", PackTactics.fallsBack(0.2, dev.primordia.core.companion.Order.FOLLOW, false));
        check("a hurt but able one fights on", !PackTactics.fallsBack(0.4, dev.primordia.core.companion.Order.FOLLOW, false));
        check("once falling back it keeps on until half health", PackTactics.fallsBack(0.4, dev.primordia.core.companion.Order.FOLLOW, true)
                && !PackTactics.fallsBack(0.5, dev.primordia.core.companion.Order.FOLLOW, true));
        check("told to Hunt, it fights to the end", !PackTactics.fallsBack(0.1, dev.primordia.core.companion.Order.HUNT, false));
        check("the first attacker goes straight in", !PackTactics.goesRound(0, dev.primordia.core.companion.MoveRules.Zone.FRONT, 0));
        check("the second goes round", PackTactics.goesRound(1, dev.primordia.core.companion.MoveRules.Zone.FRONT, 0));
        check("from the side it keeps going, at the rear it strikes", !PackTactics.goesRound(1, dev.primordia.core.companion.MoveRules.Zone.REAR, 0)
                && PackTactics.goesRound(1, dev.primordia.core.companion.MoveRules.Zone.SIDE, 0));
        double[] side = PackTactics.flankPoint(0, 0, 0, 2, 0.5, 3, true, 0);
        check("from the front it makes for the side it is nearer, never through the target",
                dev.primordia.core.companion.MoveRules.zone(0, side[0], side[1]) == dev.primordia.core.companion.MoveRules.Zone.SIDE && side[0] > 0);
        check("dead ahead it still picks a side", Math.abs(PackTactics.flankPoint(0, 0, 0, 2, 0, 3, true, 0)[0]) > 1.9
                && PackTactics.flankPoint(0, 0, 0, 2, 0, 3, true, 0)[0] == -PackTactics.flankPoint(0, 0, 0, 2, 0, 3, false, 0)[0]);
        check("not the side an ally holds, though it is nearer", PackTactics.flankPoint(0, 0, 0, 2, 0.5, 3, true, 1)[0] < -1.9
                && PackTactics.flankPoint(0, 0, 0, 2, 0.5, 3, true, -1)[0] > 1.9);
        double[] on = PackTactics.flankPoint(0, 0, 0, 2, 2, 0, true, 0);
        check("from the side it goes on to the rear", dev.primordia.core.companion.MoveRules.zone(0, on[0], on[1]) == dev.primordia.core.companion.MoveRules.Zone.REAR);
        check("it doesn't circle for ever", !PackTactics.goesRound(1, dev.primordia.core.companion.MoveRules.Zone.FRONT, PackTactics.FLANK_TICKS));
        double[] b = PackTactics.behind(0, 0, 0, 2);
        check("behind a body facing +z is -z", Math.abs(b[0]) < 1e-9 && Math.abs(b[1] + 2) < 1e-9);
        b = PackTactics.behind(0, 0, 90, 2);
        check("behind a body facing -x is +x", Math.abs(b[0] - 2) < 1e-9 && Math.abs(b[1]) < 1e-9);
        check("the spot behind is in the rear zone", dev.primordia.core.companion.MoveRules.zone(37, PackTactics.behind(0, 0, 37, 2)[0],
                PackTactics.behind(0, 0, 37, 2)[1]) == dev.primordia.core.companion.MoveRules.Zone.REAR);
        check("losing wildlife breaks away", PackTactics.breaksAway(0.2, false, PackTactics.ROUT_GAP_TICKS));
        check("not while it still has its health", !PackTactics.breaksAway(0.5, false, PackTactics.ROUT_GAP_TICKS));
        check("not one standing its ground", !PackTactics.breaksAway(0.2, true, PackTactics.ROUT_GAP_TICKS));
        check("not twice in a minute: cornered, it fights", !PackTactics.breaksAway(0.1, false, 200));
    }

    static void rhythm() {
        var H = dev.primordia.core.wild.spawn.HerdRhythm.class;
        java.util.function.BiFunction<Niche.Rhythm, Long, dev.primordia.core.wild.spawn.HerdRhythm.Phase> at =
                (r, t) -> dev.primordia.core.wild.spawn.HerdRhythm.phase(r, t, 0, 0);
        var P = dev.primordia.core.wild.spawn.HerdRhythm.Phase.class;
        check("diurnal forages in the morning", at.apply(Niche.Rhythm.DIURNAL, 2000L).name().equals("FORAGE"));
        check("diurnal drinks at noon", at.apply(Niche.Rhythm.DIURNAL, 6000L).name().equals("DRINK"));
        check("diurnal forages in the afternoon", at.apply(Niche.Rhythm.DIURNAL, 9000L).name().equals("FORAGE"));
        check("diurnal gathers at dusk", at.apply(Niche.Rhythm.DIURNAL, 12800L).name().equals("GATHER"));
        check("diurnal sleeps at midnight", at.apply(Niche.Rhythm.DIURNAL, 18000L).name().equals("SLEEP"));
        check("nocturnal sleeps by day", at.apply(Niche.Rhythm.NOCTURNAL, 6000L).name().equals("SLEEP"));
        check("nocturnal forages at night", at.apply(Niche.Rhythm.NOCTURNAL, 18000L).name().equals("FORAGE"));
        check("nocturnal heads for cover at dawn", at.apply(Niche.Rhythm.NOCTURNAL, 23500L).name().equals("GATHER"));
        check("crepuscular forages at dawn", at.apply(Niche.Rhythm.CREPUSCULAR, 500L).name().equals("FORAGE"));
        check("crepuscular rests at midday", at.apply(Niche.Rhythm.CREPUSCULAR, 7000L).name().equals("SLEEP"));
        check("crepuscular forages at dusk", at.apply(Niche.Rhythm.CREPUSCULAR, 12500L).name().equals("FORAGE"));
        check("crepuscular rests at midnight", at.apply(Niche.Rhythm.CREPUSCULAR, 18000L).name().equals("SLEEP"));
        int forage = 0, total = 0;
        for (long g = 0; g < 20 * 60 * 40; g += 20, total++)
            if (dev.primordia.core.wild.spawn.HerdRhythm.phase(Niche.Rhythm.RESTLESS, 0, g, 7).name().equals("FORAGE")) forage++;
        double share = forage / (double) total;
        check("restless herds rest a short while every few minutes (" + share + ")", share > 0.75 && share < 0.88);
        Set<Integer> offsets = new java.util.HashSet<>();
        boolean bounded = true;
        for (long id = 1; id < 50; id++) {
            int o = dev.primordia.core.wild.spawn.HerdRhythm.offset(id * 7919);
            offsets.add(o);
            bounded &= o >= 0 && o <= dev.primordia.core.wild.spawn.HerdRhythm.MAX_OFFSET;
        }
        check("herd clocks are offset up to 30 seconds", bounded && offsets.size() > 30);
        check("a crouching player slips past sleepers", !dev.primordia.core.wild.spawn.HerdRhythm.notices(false, true, 3));
        check("sleepers notice a walker close by", dev.primordia.core.wild.spawn.HerdRhythm.notices(false, false, 6));
        check("sleepers miss a walker at 12", !dev.primordia.core.wild.spawn.HerdRhythm.notices(false, false, 12));
        check("the sentry sees a croucher at 12", dev.primordia.core.wild.spawn.HerdRhythm.notices(true, true, 12));
    }
}
