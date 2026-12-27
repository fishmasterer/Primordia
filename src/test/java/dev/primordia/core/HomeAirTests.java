package dev.primordia.core;

import dev.primordia.core.air.Flock;
import dev.primordia.core.air.HomeAir;
import dev.primordia.core.wild.FarHerds;

import java.util.List;

/** The home world's air, and the birds and fish that are only there to be seen: run with {@code ./gradlew homeAirTests}. */
public final class HomeAirTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) {
        air();
        birds();
        fish();
        herds();
        System.out.println("Home air tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void air() {
        for (HomeAir.Land land : HomeAir.Land.values()) {
            HomeAir.Air was = HomeAir.of(land, 23999, 5, 0), first = HomeAir.of(land, 0, 5, 0);
            check(land + ": no jump at midnight of the clock", Math.abs(was.tint() - first.tint()) < 0.01 && Math.abs(was.sight() - first.sight()) < 0.01);
            for (int t = 0; t < 24000; t += 100) for (double above : new double[]{-20, 5, 80}) {
                HomeAir.Air a = HomeAir.of(land, t, above, 0);
                if (a.tint() < 0 || a.tint() > 0.95 || a.sight() < 0.39 || a.sight() > 1 || a.haze() < 0 || a.haze() > 0.85) check(land + " at " + t + ": " + a, false);
            }
            HomeAir.Air dry = HomeAir.of(land, 6000, 5, 0), rain = HomeAir.of(land, 6000, 5, 1);
            check(land + ": rain has the game's own air", rain.tint() < dry.tint() * 0.3);
        }
        HomeAir.Air low = HomeAir.of(HomeAir.Land.FOREST, 23600, 3, 0), high = HomeAir.of(HomeAir.Land.FOREST, 23600, 60, 0), noon = HomeAir.of(HomeAir.Land.FOREST, 6000, 3, 0);
        check("morning mist lies in the valleys", low.sight() < high.sight() - 0.2 && low.sight() < noon.sight() - 0.2);
        HomeAir.Air gold = HomeAir.of(HomeAir.Land.SAVANNA, 23600, 10, 0);
        check("a savanna dawn is gold", gold.r() > gold.b() + 0.3 && gold.tint() > 0.4);
    }

    private static void birds() {
        Flock f = new Flock(Flock.Kind.GROUND, 3, 7, 0, 64, 0, 0);
        for (int i = 0; i < 200; i++) f.tick(List.of(new Flock.Threat(30, 64, 0, 6, false)));
        check("they sit while nobody is near", java.util.Arrays.stream(f.all).allMatch(o -> o.sits && Math.abs(o.y - 64) < 0.2));
        f.tick(List.of(new Flock.Threat(5, 64, 0, 7, false)));
        check("they go up when somebody comes", f.startled() && java.util.Arrays.stream(f.all).noneMatch(o -> o.sits));
        double[] from = java.util.Arrays.stream(f.all).mapToDouble(o -> o.x).toArray();
        for (int i = 0; i < 60; i++) f.tick(List.of());
        double moved = 0;
        for (int i = 0; i < from.length; i++) moved += f.all[i].x - from[i];
        check("away from who came, and up", moved < 0 && java.util.Arrays.stream(f.all).allMatch(o -> o.y > 66));
        for (int i = 0; i < 260; i++) f.tick(List.of());
        check("and are gone", f.over());

        Flock s = new Flock(Flock.Kind.SKY, 4, 9, 0, 90, 0, 0);
        for (int i = 0; i < 300; i++) s.tick(List.of());
        check("a crossing flock keeps together: " + spread(s), spread(s) < 14 && s.z() > 80 && s.all[0].z > 60);
        double was = spread(s);
        s.tick(List.of(new Flock.Threat(s.x(), 65, s.z(), 6, false)));
        check("who only walks beneath is let be", !s.startled());
        s.tick(List.of(new Flock.Threat(s.x(), 65, s.z(), 6, true)));
        for (int i = 0; i < 25; i++) s.tick(List.of());
        check("a running hunter scatters them", spread(s) > was + 1);
        for (int i = 0; i < 300; i++) s.tick(List.of());
        check("they gather again", spread(s) < 14);
    }

    private static void fish() {
        Flock f = new Flock(Flock.Kind.FISH, 5, 6, 0, 62, 0, 0);
        for (int i = 0; i < 1000; i++) f.tick(List.of());
        check("a shoal stays where it is, and under water: " + spread(f), spread(f) < 9 && java.util.Arrays.stream(f.all).allMatch(o -> o.y == 62));
        double was = java.util.Arrays.stream(f.all).mapToDouble(o -> o.x).average().orElse(0);
        f.tick(List.of(new Flock.Threat(was + 3, 62, 0, 9, false)));
        for (int i = 0; i < 15; i++) f.tick(List.of());
        check("it darts off", java.util.Arrays.stream(f.all).mapToDouble(o -> o.x).average().orElse(0) < was - 1);
    }

    private static void herds() {
        int n = 0, jumps = 0, near = 0, stands = 0, all = 0;
        for (int cx = -20; cx < 20; cx++) for (int cz = -20; cz < 20; cz++) {
            var s = FarHerds.at(77, cx, cz, 5000);
            if (!s.equals(FarHerds.at(77, cx, cz, 5000))) check("the same place has the same herd", false);
            if (s.isEmpty()) continue;
            n++;
            for (int i = 0; i < s.get().count(); i++) {
                FarHerds.Place was = FarHerds.place(s.get(), i, 0);
                for (int t = 1; t < 1500; t += 1) {
                    FarHerds.Place now = FarHerds.place(s.get(), i, t);
                    if (Math.hypot(now.x() - was.x(), now.z() - was.z()) > 0.4) jumps++;
                    if (Math.hypot(now.x() - s.get().x(), now.z() - s.get().z()) > 33) near++;
                    if (now.step() < 0) stands++;
                    all++;
                    was = now;
                }
            }
        }
        check("three squares in five have a herd: " + n + " of 1600", n > 850 && n < 1070);
        check("nobody jumps: " + jumps, jumps == 0);
        check("they stay about their spot", near == 0);
        check("they graze more than they walk: " + 100 * stands / all, stands > all / 2 && stands < all * 0.9);
        var round = FarHerds.around(77, 10, -40, 100, 200, 5000);
        check("those round a place are in the ring, nearest first", !round.isEmpty() && round.stream().allMatch(s -> Math.hypot(s.x() - 10, s.z() + 40) >= 100 && Math.hypot(s.x() - 10, s.z() + 40) <= 200)
                && java.util.stream.IntStream.range(1, round.size()).allMatch(i -> Math.hypot(round.get(i).x() - 10, round.get(i).z() + 40) >= Math.hypot(round.get(i - 1).x() - 10, round.get(i - 1).z() + 40)));
        check("none is seen near by", FarHerds.size(99) == 0 && FarHerds.size(112) > 1);
    }

    private static double spread(Flock f) {
        double most = 0;
        for (Flock.One o : f.all) most = Math.max(most, Math.hypot(o.x - f.x(), o.z - f.z()));
        return most;
    }
}
