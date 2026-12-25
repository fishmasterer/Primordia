package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.Ring;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.planetgen.PlanetRoller;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Dependency-free checks for a planet's sky and day (docs/planet-sky.md): its time of day, sleeping to dawn, how
 * light its nights are, where its sun, moons, ring and giant are, and the colours of its plants. Run with {@code ./gradlew planetSkyTests}.
 */
public final class PlanetSkyTests {
    private static int passed, failed;

    public static void main(String[] args) {
        time();
        sleeping();
        nights();
        suns();
        moons();
        rings();
        giants();
        pixels();
        packing();
        storms();
        doubleStars();
        weatherKinds();
        plants();
        System.out.println("Planet sky tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            if (System.getenv("SKY_VERBOSE") != null) System.out.println("ok   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static final Moon MOON = new Moon(1, 0xD8D4CC, 12);

    private static void time() {
        Day home = Day.HOME_DAY, longDay = new Day(48_000, Spin.TURNING), shortDay = new Day(12_000, Spin.TURNING);
        long seed = 1234;
        long s = PlanetClock.start(seed, home);
        check("a home-length day moves one unit a tick", PlanetClock.dayTime(home, seed, 1000, 0) - PlanetClock.dayTime(home, seed, 0, 0) == 1000);
        check("a day twice as long moves half as fast", PlanetClock.dayTime(longDay, seed, 48_000, 0) - PlanetClock.dayTime(longDay, seed, 0, 0) == 24_000);
        check("a short day moves twice as fast", PlanetClock.dayTime(shortDay, seed, 6_000, 0) - PlanetClock.dayTime(shortDay, seed, 0, 0) == 12_000);
        check("the start is inside a day", s >= 0 && s < home.length());
        check("two planets start at different times", PlanetClock.start(1, home) != PlanetClock.start(2, home));
        check("the same for every caller", PlanetClock.dayTime(longDay, seed, 123_456, 77) == PlanetClock.dayTime(longDay, seed, 123_456, 77));
        for (Spin spin : List.of(Spin.NOON, Spin.DUSK, Spin.NIGHT)) {
            Day locked = new Day(30_000, spin);
            check(spin + ": a locked sun never moves", PlanetClock.dayTime(locked, seed, 0, 0) == PlanetClock.dayTime(locked, seed, 9_999_999, 5000));
        }
        check("locked at noon is noon", PlanetClock.dayTime(new Day(30_000, Spin.NOON), seed, 0, 0) == PlanetClock.NOON);
        check("locked at night is midnight", PlanetClock.dayTime(new Day(30_000, Spin.NIGHT), seed, 0, 0) == PlanetClock.MIDNIGHT);
        long dusk = PlanetClock.dayTime(new Day(30_000, Spin.DUSK), seed, 0, 0);
        check("locked at dusk is past sunset, before dark", dusk > 12_000 && dusk < 13_500);
        check("moons keep moving on a locked world", Math.abs(PlanetClock.days(new Day(30_000, Spin.DUSK), seed, 30_000, 0) - PlanetClock.days(new Day(30_000, Spin.DUSK), seed, 0, 0) - 1) < 1e-9);
        check("days and day time agree on a turning planet",
                Math.abs(PlanetClock.days(longDay, seed, 99_000, 0) * PlanetClock.UNITS - PlanetClock.dayTime(longDay, seed, 99_000, 0)) < 1);
    }

    private static void sleeping() {
        long seed = 99;
        for (Day day : List.of(Day.HOME_DAY, new Day(12_000, Spin.TURNING), new Day(37_000, Spin.TURNING), new Day(48_000, Spin.TURNING))) {
            boolean dawns = true, forward = true;
            for (long t = 0; t < 200_000; t += 7_919) {
                long slept = 1234, skip = PlanetClock.toDawn(day, seed, t, slept);
                long after = PlanetClock.dayTime(day, seed, t, slept + skip);
                dawns &= Math.floorMod(after, PlanetClock.UNITS) < 2;
                forward &= skip >= 0 && skip <= day.length();
            }
            check(day.length() + ": sleeping wakes at dawn", dawns);
            check(day.length() + ": sleeping skips less than a day, never back", forward);
        }
        check("a locked world can't be slept through", PlanetClock.toDawn(new Day(20_000, Spin.NIGHT), seed, 5000, 0) == 0);
    }

    private static Sky sky(int moons, RingKind ring, boolean giant) {
        List<Moon> m = java.util.Collections.nCopies(moons, MOON);
        return new Sky(m, ring == RingKind.NONE ? Ring.NONE : new Ring(ring, 0xD8CCB0, 10), false,
                giant ? Optional.of(new Giant(0xD8A870, 0xA86838, 0.8)) : Optional.empty());
    }

    private static void nights() {
        check("no moons: home's night", PlanetClock.nightLight(Sky.EMPTY) == PlanetClock.HOME_NIGHT);
        check("one moon: home's night", PlanetClock.nightLight(sky(1, RingKind.NONE, false)) == PlanetClock.HOME_NIGHT);
        check("two moons: brighter", PlanetClock.nightLight(sky(2, RingKind.NONE, false)) > PlanetClock.HOME_NIGHT);
        check("a ring: brighter", PlanetClock.nightLight(sky(0, RingKind.THIN, false)) > PlanetClock.HOME_NIGHT);
        check("a giant: brighter", PlanetClock.nightLight(sky(0, RingKind.NONE, true)) > PlanetClock.HOME_NIGHT);
        check("three moons brighter than two", PlanetClock.nightLight(sky(3, RingKind.NONE, false)) > PlanetClock.nightLight(sky(2, RingKind.NONE, false)));
        check("never past the brightest", PlanetClock.nightLight(sky(3, RingKind.BROAD, true)) == PlanetClock.BRIGHTEST_NIGHT);
        boolean agree = true;
        for (int m = 0; m <= 3; m++)
            for (RingKind r : RingKind.values())
                for (boolean g : new boolean[]{false, true}) {
                    Sky s = sky(m, r, g);
                    agree &= 15 - PlanetClock.darkest(s) == PlanetClock.nightLight(s) && PlanetClock.darkest(s) <= PlanetClock.HOME_DARKEN;
                    agree &= PlanetClock.nightFloor(s) >= 0 && PlanetClock.nightFloor(s) < 1;
                }
        check("darkness and night light agree, never darker than home", agree);
    }

    private static void suns() {
        check("a yellow star's sun is home's", PlanetHeavens.sun(Star.Kind.YELLOW, false).equals(PlanetHeavens.HOME_SUN));
        PlanetHeavens.Sun red = PlanetHeavens.sun(Star.Kind.RED, false), blue = PlanetHeavens.sun(Star.Kind.BLUE, false);
        check("a red dwarf is big and red", red.size() > 1.5 && (red.colour() >> 16 & 255) > (red.colour() & 255) + 100);
        check("a blue giant is small and blue", blue.size() < 1 && (blue.colour() & 255) > (blue.colour() >> 16 & 255));
        check("only a double star has two suns", PlanetHeavens.sun(Star.Kind.BINARY, true).twin() && !PlanetHeavens.sun(Star.Kind.YELLOW, false).twin());
        PlanetHeavens.Sun twin = PlanetHeavens.sun(Star.Kind.BINARY, true);
        check("the second sun is smaller and trails", twin.secondSize() < twin.size() && twin.trail() > 0);
    }

    private static void pixels() {
        for (Star.Kind k : Star.Kind.values()) {
            SkyPixels.SunAt sun = SkyPixels.suns(k, false, Optional.empty()).getLast();
            int side = SkyPixels.sunSide(sun.look(), sun.cells());
            int[] cells = SkyPixels.sunPicture(sun.look(), sun.cells());
            boolean round = cells.length == side * side && cells[0] == 0 && cells[side - 1] == 0, even = true;
            for (int j = 0; j < side; j++) for (int i = 0; i < side; i++) even &= cells[j * side + i] == cells[j * side + side - 1 - i] && cells[j * side + i] == cells[i * side + j];
            check(k + ": its sun is round, solid in the middle and the same every way", round && even && cells[side / 2 * side + side / 2] >>> 24 == 255);
        }
        check("a red dwarf's sun is red and a blue giant's blue", redder(Star.Kind.RED) > 100 && redder(Star.Kind.BLUE) < 0);
        check("a double star's suns are its own two", SkyPixels.suns(Star.Kind.BINARY, true, Optional.of(new StarPairs.Pair(Star.Kind.BLUE, Star.Kind.RED))).stream()
                .map(SkyPixels.SunAt::look).toList().equals(List.of(SkyPixels.sunLook(Star.Kind.RED), SkyPixels.sunLook(Star.Kind.BLUE))));

        double turn = 0.1;
        double[] toSun = PlanetHeavens.onPath(turn, 0);
        SkyBall fresh = SkyBall.moon(0, new Moon(1, 0xD8D8D4, 8), turn, 0), full = SkyBall.moon(0, new Moon(1, 0xD8D8D4, 8), turn + 0.5, 0);
        List<SkyPixels.SunDisc> suns = List.of(SkyPixels.suns(Star.Kind.YELLOW, false, Optional.empty()).getFirst().disc(turn));
        int sky = 0x78A7FF;
        check("by day a new moon before the sun hides it, in the sky's colour", fresh.seen(fresh.at(), toSun, 1, sky, suns) == (0xFF000000 | sky));
        check("and away from the sun is not there", fresh.seen(fresh.at(), toSun, 1, sky, List.of()) >>> 24 == 0);
        check("by night its dark side hides the stars", fresh.seen(fresh.at(), toSun, 0, 0, List.of()) >>> 24 == 255);
        check("a full moon is lit in the middle", (full.seen(full.at(), toSun, 0, 0, List.of()) & 255) > 110);
        giantBall();

        for (RingKind k : new RingKind[]{RingKind.THIN, RingKind.BROAD}) {
            int most = SkyPixels.ringReach(k);
            double[] sheet = SkyPixels.ringSheet(k), edges = PlanetHeavens.ringEdges(k);
            boolean whole = sheet.length == 2 * most * most;
            for (int b = 0; b < most; b += 13) for (int a = -most; a < most; a += 3) {
                double r = Math.hypot(a + 0.5, b + 0.5) * SkyPixels.RING_CELL, there = sheet[(b * 2 + 1) * most + a];
                whole &= r > edges[0] && r < edges[1] ? there == SkyPixels.ringCell(k, (a + 0.5) * SkyPixels.RING_CELL, (b + 0.5) * SkyPixels.RING_CELL, 0) : there == 0;
            }
            check(k + ": its picture is the ring, and nothing past its edges", whole);
        }
        check("a ring is whole down to the horizon", SkyPixels.ringFade(new double[]{1, 0, 0}) == 1);
        check("goes on under it, fainter", SkyPixels.ringFade(new double[]{1, -0.1, 0}) > 0.4 && SkyPixels.ringFade(new double[]{1, -0.1, 0}) < 1);
        check("and is gone further down", SkyPixels.ringFade(new double[]{1, -0.4, 0}) == 0);
        Galaxy g = Galaxy.generate(7, 300);
        boolean story = true;
        for (Star s : g.stars()) if (s.role() != Star.Role.NONE) story &= s.kind() == s.role().kind();
        check("the story's stars are what their planets' skies show", story);
    }

    /** A giant is a ball at a place: finely drawn, and seen a little from another side as you cross the map, whichever way you look. */
    private static void giantBall() {
        PlanetCharacter.Giant g = new PlanetCharacter.Giant(0xD8A870, 0xA86838, 1);
        SkyBall mid = SkyBall.giant(g, 404, 0, 64, 0), east = SkyBall.giant(g, 404, 900, 64, 0), step = SkyBall.giant(g, 404, 1, 64, 0);
        check("in the middle of the map a giant is where its seed has it", angle(mid.at(), PlanetHeavens.giantAt(404)) < 1e-6 && Math.abs(mid.degrees() - PlanetHeavens.giantRadius(g)) < 1e-6);
        check("walking across the map moves it against the sky (" + Math.round(angle(mid.at(), east.at())) + " degrees)", angle(mid.at(), east.at()) > 4 && angle(mid.at(), east.at()) < 15);
        check("one step doesn't", angle(mid.at(), step.at()) < 0.03);
        check("it doesn't turn with you: its own right, up and front stay as they are", Arrays.deepEquals(mid.axes(), east.axes()));
        double[] side = {mid.axes()[0][1] * mid.axes()[1][2] - mid.axes()[0][2] * mid.axes()[1][1], mid.axes()[0][2] * mid.axes()[1][0] - mid.axes()[0][0] * mid.axes()[1][2], mid.axes()[0][0] * mid.axes()[1][1] - mid.axes()[0][1] * mid.axes()[1][0]};
        check("and are a right hand, so its outside faces out", angle(side, mid.axes()[2]) < 1e-3);
        double cell = 90.0 / mid.cells() * Math.sin(Math.toRadians(mid.degrees()));
        check("its cells are no larger than a block's pixels 20 blocks away (" + Math.round(cell * 100) / 100.0 + " degrees)", cell < Math.toDegrees(1 / 16.0 / 20));
        double[] toSun = PlanetHeavens.onPath(0.9, 0);
        java.util.Set<Integer> colours = new java.util.HashSet<>();
        int there = 0, last = 0, turns = 0;
        for (int i = -600; i <= 600; i++) { // straight up through its middle
            double a = Math.toRadians(mid.degrees()) * i / 500;
            double[] d = new double[3];
            for (int k = 0; k < 3; k++) d[k] = mid.at()[k] * Math.cos(a) + mid.axes()[1][k] * Math.sin(a);
            int c = mid.seen(d, toSun, 0, 0, List.of());
            if (c != 0) there++;
            if (c != last) turns++;
            last = c;
            colours.add(c);
        }
        check("it is round, whole and full of detail (" + there + ", " + turns + ")", there > 990 && there < 1010 && turns > 120 && colours.size() > 60);
    }

    private static double angle(double[] a, double[] b) {
        double dot = 0;
        for (int k = 0; k < 3; k++) dot += a[k] * b[k];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
    }

    private static int redder(Star.Kind k) {
        int rim = SkyPixels.sunLook(k).rim();
        return (rim >> 16 & 255) - (rim & 255);
    }

    private static void moons() {
        double[] up = PlanetHeavens.onPath(0, 0), west = PlanetHeavens.onPath(0.25, 0);
        check("the path is overhead at noon", Math.abs(up[1] - 1) < 1e-9);
        check("and west a quarter later, as the game's sun", west[0] < -0.99);
        double[] leant = PlanetHeavens.onPath(0, 20);
        check("a leant path passes off to one side", Math.abs(leant[2]) > 0.3);
        check("a full moon is opposite the sun", Math.abs(PlanetHeavens.moonTurn(0, 0) - 0.5) < 1e-9 && PlanetHeavens.lit(0) == 1);
        check("a new moon is beside the sun", Math.abs(PlanetHeavens.moonTurn(0.1, 0.5) - 0.1) < 1e-9 && PlanetHeavens.lit(0.5) < 1e-9);
        double a = PlanetHeavens.orbit(0, MOON, 0), b = PlanetHeavens.orbit(0, MOON, MOON.days());
        check("a moon comes round in its days", Math.abs(a - b) < 1e-9);
        check("and is elsewhere halfway", Math.abs(PlanetHeavens.orbit(0, MOON, MOON.days() / 2.0) - a) > 0.4);
        Moon other = new Moon(0.7, 0xC9A27A, 20);
        // Moons of every kind are dealt, a home-like one stays grey, and only small ones are lumps.
        java.util.Map<PlanetCharacter.MoonKind, Integer> kinds = new java.util.EnumMap<>(PlanetCharacter.MoonKind.class);
        boolean small = true, round = true, lumps = false;
        double[] toSun = PlanetHeavens.onPath(0, 0);
        for (Star s : Galaxy.generate(42, 1200).stars()) if (s.address() % 8 == 0) for (PlanetRecipe r : StarPlanets.roll(s)) for (Moon m : r.character().sky().moons()) {
            boolean first = kinds.merge(m.kind(), 1, Integer::sum) == 1;
            small &= m.kind() != PlanetCharacter.MoonKind.LUMPY || m.size() < 1;
            if (!first) continue;
            SkyBall ball = SkyBall.moon(0, m, 0.5, 0);
            int there = 0, n = 60;
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                double wide = Math.sin(Math.toRadians(ball.degrees())), sx = (i * 2 + 1.0 - n) / n * wide, sy = (j * 2 + 1.0 - n) / n * wide;
                double[] d = new double[3];
                double c = Math.sqrt(1 - sx * sx - sy * sy);
                for (int k = 0; k < 3; k++) d[k] = ball.at()[k] * c + ball.axes()[0][k] * sx + ball.axes()[1][k] * sy;
                if (ball.seen(d, toSun, 0, 0, List.of()) != 0) there++;
            }
            boolean full = there > n * n * 0.72;
            if (m.kind() == PlanetCharacter.MoonKind.LUMPY) lumps = !full && there > n * n * 0.25;
            else round &= full;
        }
        check("moons of every kind are dealt: " + kinds, kinds.size() == PlanetCharacter.MoonKind.values().length && kinds.values().stream().allMatch(k -> k * 20 > kinds.values().stream().mapToInt(x -> x).sum()));
        check("the home world's stays grey", new Moon(1, 0xD8D8D4, 8).kind() == PlanetCharacter.MoonKind.CRATERED);
        check("only a small moon is a lump, and only a lump isn't round", small && round && lumps);
        check("three moons on three paths",
                PlanetHeavens.tilt(0, MOON) != PlanetHeavens.tilt(1, other) && PlanetHeavens.tilt(1, other) != PlanetHeavens.tilt(2, MOON));
        check("two moons are at different places", PlanetHeavens.orbit(0, MOON, 3) != PlanetHeavens.orbit(1, other, 3));
    }

    /** How far from the east-west line the ring's arch reaches overhead: 0 when edge-on. */
    private static double spread(double latitude) {
        double most = 0;
        for (double r : PlanetHeavens.ringEdges(RingKind.BROAD))
            for (int i = 0; i < 200; i++) {
                double[] d = PlanetHeavens.ringPoint(latitude, r, i / 200.0);
                if (d[1] > 0) most = Math.max(most, Math.abs(d[2]));
            }
        return most;
    }

    private static void rings() {
        check("the map's middle is the equator", PlanetHeavens.latitude(0, 1000) == 0);
        check("north of it is north", PlanetHeavens.latitude(-500, 1000) > 0 && PlanetHeavens.latitude(500, 1000) < 0);
        check("never past the most", PlanetHeavens.latitude(-9000, 1000) == PlanetHeavens.MOST_LATITUDE);
        check("edge-on at the equator", spread(0) < 1e-9);
        check("wider toward the map's edge", spread(20) > 0.2 && spread(50) > spread(20));
        double[] d = PlanetHeavens.ringPoint(40, 2, 0.25);
        check("from the north it arches over the south", d[2] > 0);
        double[] t = PlanetHeavens.turned(new double[]{1, 0, 0}, 90);
        check("a lean turns it round the up line", Math.abs(t[2] - 1) < 1e-9 && t[1] == 0);
    }

    private static void giants() {
        Giant big = new Giant(0xD8A870, 0xA86838, 1), small = new Giant(0xD8A870, 0xA86838, 0.4);
        double r = Math.toRadians(PlanetHeavens.giantRadius(big));
        double share = 2 * Math.PI * (1 - Math.cos(r)) / (2 * Math.PI);
        check("the biggest giant fills a sixth of the sky overhead", Math.abs(share - 1 / 6.0) < 1e-6);
        check("a smaller giant is smaller", PlanetHeavens.giantRadius(small) < PlanetHeavens.giantRadius(big));
        double[] at = PlanetHeavens.giantAt(77);
        check("a giant hangs above the horizon", at[1] > 0.4 && at[1] < 0.8);
        check("the same place for everyone", Arrays.equals(at, PlanetHeavens.giantAt(77)));
        check("each planet's in its own place", !Arrays.equals(at, PlanetHeavens.giantAt(78)));
    }

    private static void packing() {
        Sky full = new Sky(List.of(MOON, new Moon(0.55, 0x9FB4C8, 7)), new Ring(RingKind.BROAD, 0xC8B898, 33), true,
                Optional.of(new Giant(0x88A8D0, 0x506890, 0.62)));
        check("a sky comes back as it was sent", PlanetHeavens.unpack(PlanetHeavens.pack(full)).equals(full));
        check("an empty one too", PlanetHeavens.unpack(PlanetHeavens.pack(Sky.EMPTY)).equals(Sky.EMPTY));
        check("nonsense reads as an empty sky", PlanetHeavens.unpack(new int[]{3, 1}).equals(Sky.EMPTY));
    }

    private static void storms() {
        long seed = 4242;
        double share = 0.4, edge = 1000;
        check("the same cells for two callers", PlanetWeather.cells(seed, share, 123_456, edge).equals(PlanetWeather.cells(seed, share, 123_456, edge)));
        check("no share, no storms", PlanetWeather.cells(seed, 0, 5000, edge).isEmpty());
        int samples = 20_000, stormy = 0, most = 0;
        boolean sizes = true, inside = true;
        for (int i = 0; i < samples; i++) {
            var cells = PlanetWeather.cells(seed, share, i * 997L, edge);
            if (!cells.isEmpty()) stormy++;
            most = Math.max(most, cells.size());
            for (var c : cells) {
                sizes &= c.radius() >= PlanetWeather.LEAST && c.radius() <= PlanetWeather.MOST;
                inside &= Math.abs(c.x()) < edge * 1.3 && Math.abs(c.z()) < edge * 1.3;
            }
        }
        check("a storm is somewhere on the map about its share of the time: " + stormy / (double) samples, Math.abs(stormy / (double) samples - share) < 0.04);
        check("at most two cells", most <= PlanetWeather.SLOTS);
        check("each cell 150 to 300 blocks across", sizes);
        check("cells stay round the charted area", inside);
        // drift: find a cell and follow it
        long t = 0;
        while (PlanetWeather.cells(seed, share, t, edge).isEmpty()) t += 200;
        var a = PlanetWeather.cells(seed, share, t + 1000, edge).get(0);
        var b = PlanetWeather.cells(seed, share, t + 2000, edge).stream().filter(c -> c.slot() == a.slot()).findFirst();
        check("a cell drifts", b.isPresent() && Math.hypot(b.get().x() - a.x(), b.get().z() - a.z()) > 10 && Math.hypot(b.get().x() - a.x(), b.get().z() - a.z()) < 120);
        var c = new PlanetWeather.Cell(0, 0, 0, 100, 1);
        check("it storms inside a cell and not outside", c.at(0, 0) == 1 && c.at(150, 0) == 0);
        check("the rim fades", c.at(90, 0) > 0 && c.at(90, 0) < 1);
        boolean fades = true;
        for (long g = 0; g < 200_000; g += 50) for (var x : PlanetWeather.cells(seed, share, g, edge)) fades &= x.strength() >= 0 && x.strength() <= 1;
        check("a cell comes in and goes out", fades);
    }

    private static void weatherKinds() {
        check("cold gives snow", PlanetWeather.kind(50, 10, true, false) == PlanetCharacter.WeatherKind.SNOW);
        check("dry and hot gives dust", PlanetWeather.kind(50, 75, false, false) == PlanetCharacter.WeatherKind.DUST);
        check("hotter still, ash", PlanetWeather.kind(50, 95, false, false) == PlanetCharacter.WeatherKind.ASH);
        check("wet and mild gives rain", PlanetWeather.kind(50, 50, true, false) == PlanetCharacter.WeatherKind.RAIN);
        check("thick wet air gives thunder", PlanetWeather.kind(85, 50, true, false) == PlanetCharacter.WeatherKind.THUNDER);
        check("dry and mild gives fog", PlanetWeather.kind(50, 50, false, false) == PlanetCharacter.WeatherKind.FOG);
        check("thin air carries nothing", PlanetWeather.kind(5, 50, true, false) == PlanetCharacter.WeatherKind.CLEAR);
        boolean neverDry = true;
        for (int air = 0; air <= 100; air += 5) for (int heat = 0; heat <= 100; heat += 5) for (boolean sea : new boolean[]{false, true}) {
            var k = PlanetWeather.kind(air, heat, sea, true);
            neverDry &= k != PlanetCharacter.WeatherKind.ASH && k != PlanetCharacter.WeatherKind.DUST;
        }
        check("a Living planet is never ash or dust", neverDry);
        var dealt = new PlanetCharacter.Weather(PlanetCharacter.WeatherKind.DUST, 0.3, false);
        check("untouched, a planet keeps what it was dealt", PlanetWeather.now(dealt, null, false, false, false, true).equals(dealt)
                && PlanetWeather.now(dealt, new int[]{40, 70, 50, 40, 70, 50}, false, false, false, true).equals(dealt));
        check("moved, it follows the grid", PlanetWeather.now(dealt, new int[]{50, 50, 50, 40, 70, 50}, true, false, false, true).kind() == PlanetCharacter.WeatherKind.RAIN);
        var wet = PlanetWeather.now(dealt, new int[]{50, 50, 90, 50, 50, 50}, false, false, false, true);
        check("a planet made wet rains often, sea or no sea", wet.kind() == PlanetCharacter.WeatherKind.RAIN && wet.share() == PlanetCharacter.Weather.MOST);
        boolean dry = true;
        for (int air = 0; air <= 100; air += 5) for (int heat = 0; heat <= 100; heat += 5) {
            var k = PlanetWeather.now(dealt, new int[]{air, heat, 20, 50, 50, 50}, true, false, false, true).kind();
            dry &= k != PlanetCharacter.WeatherKind.RAIN && k != PlanetCharacter.WeatherKind.THUNDER;
        }
        check("one made dry never has rain or thunder", dry);
        check("weather off: clear", PlanetWeather.now(dealt, null, false, false, false, false).kind() == PlanetCharacter.WeatherKind.CLEAR);
        check("no air: clear", PlanetWeather.now(dealt, null, false, false, true, true).kind() == PlanetCharacter.WeatherKind.CLEAR);
    }

    private static void doubleStars() {
        check("Spore's six double stars", StarPairs.PAIRS.size() == 6 && new java.util.HashSet<>(StarPairs.PAIRS).size() == 6);
        java.util.Map<StarPairs.Pair, Integer> seen = new java.util.HashMap<>();
        boolean brighterFirst = true, same = true;
        java.util.List<Star.Kind> order = java.util.List.of(Star.Kind.BLUE, Star.Kind.YELLOW, Star.Kind.RED);
        for (int a = 0; a < 3000; a++) {
            double x = Math.sin(a) * 900, y = Math.cos(a * 1.3) * 900;
            StarPairs.Pair p = StarPairs.of(a, x, y);
            seen.merge(p, 1, Integer::sum);
            brighterFirst &= order.indexOf(p.primary()) <= order.indexOf(p.companion());
            same &= p.equals(StarPairs.of(a, x, y));
        }
        check("every pair turns up, none much more than another: " + seen, seen.size() == 6 && seen.values().stream().allMatch(n -> n > 350 && n < 650));
        check("the brighter sun first", brighterFirst);
        check("the same star, the same pair", same);
        check("another world's star at the same address can differ", java.util.stream.IntStream.range(0, 50).anyMatch(a -> !StarPairs.of(a, 10, 20).equals(StarPairs.of(a, 11, 20))));
        Star twin = new Star(7, 1, 2, "Twin", Star.Kind.BINARY, Star.Role.NONE, -1, java.util.List.of());
        Star red = new Star(7, 1, 2, "Red", Star.Kind.RED, Star.Role.NONE, -1, java.util.List.of());
        check("a double star has a pair, a red one none", StarPairs.of(twin).isPresent() && StarPairs.of(red).isEmpty());
        check("what lights a double star's planets is its brighter sun", StarPairs.lightOf(twin) == StarPairs.of(twin).get().primary() && StarPairs.lightOf(red) == Star.Kind.RED);
        var blueRed = PlanetHeavens.sun(new StarPairs.Pair(Star.Kind.BLUE, Star.Kind.RED));
        check("blue and red: a small hard white-blue sun, a big dull red one trailing", blueRed.colour() == PlanetHeavens.sun(Star.Kind.BLUE, false).colour()
                && blueRed.second() == PlanetHeavens.sun(Star.Kind.RED, false).colour() && blueRed.secondSize() > blueRed.size() && blueRed.twin());
        var yy = PlanetHeavens.sun(new StarPairs.Pair(Star.Kind.YELLOW, Star.Kind.YELLOW));
        check("two yellow suns, the second smaller", yy.secondSize() < yy.size() && yy.second() == yy.colour());
        boolean packs = true;
        for (Star.Kind k : Star.Kind.values()) {
            packs &= PlanetHeavens.kindOf(PlanetHeavens.packStar(k, java.util.Optional.empty())) == k && PlanetHeavens.pairOf(PlanetHeavens.packStar(k, java.util.Optional.empty())).isEmpty();
            for (StarPairs.Pair p : StarPairs.PAIRS) {
                int b = PlanetHeavens.packStar(k, java.util.Optional.of(p));
                packs &= b < 128 && PlanetHeavens.kindOf(b) == k && PlanetHeavens.pairOf(b).equals(java.util.Optional.of(p));
            }
        }
        check("a star and its pair go in one byte and come back", packs);
        check("a planet of a double star with no pair known keeps the old look", PlanetHeavens.sun(Star.Kind.BINARY, false, java.util.Optional.empty()).equals(PlanetHeavens.sun(Star.Kind.BINARY, false)));
        int rr = 0, bb = 0;
        while (StarPairs.of(rr, 1, 2).primary() != Star.Kind.RED) rr++;
        while (StarPairs.of(bb, 1, 2).primary() != Star.Kind.BLUE) bb++;
        Star reds = new Star(rr, 1, 2, "Reds", Star.Kind.BINARY, Star.Role.NONE, -1, java.util.List.of(), 0, -1);
        Star blues = new Star(bb, 1, 2, "Blues", Star.Kind.BINARY, Star.Role.NONE, -1, java.util.List.of(), 0, -1);
        long redLocked = java.util.stream.IntStream.range(0, 8).filter(i -> PlanetCharacters.day(reds, i).locked()).count();
        long blueLocked = java.util.stream.IntStream.range(0, 8).filter(i -> PlanetCharacters.day(blues, i).locked()).count();
        check("half a double red dwarf's planets are locked, a blue pair's none: " + redLocked + ", " + blueLocked, redLocked == 4 && blueLocked == 0);
        check("pairs by name", StarPairs.PAIRS.stream().allMatch(p -> StarPairs.Pair.byId(p.id()).equals(java.util.Optional.of(p))) && StarPairs.Pair.byId("").isEmpty());
    }

    private static void plants() {
        int looks = PlanetRoller.looks();
        boolean each = true, same = true, clear = true;
        Set<Integer> met = new HashSet<>();
        for (int star = 0; star < 200; star++) {
            Set<Integer> cards = new HashSet<>();
            for (int i = 0; i < 6; i++) {
                PlanetId id = new PlanetId("star-" + star, i);
                PlanetRecipe r = PlanetRoller.ofLook((star + i) % looks, star * 31L + i).recipe(id, "Test", PlanetFamily.BARREN);
                var plants = PlanetPlants.all(r).orElseThrow();
                each &= plants.size() == r.script().regions().size() + 1;
                same &= plants.equals(PlanetPlants.all(r).orElseThrow());
                var card = PlanetPlants.CARDS.get(PlanetPlants.card(id));
                clear &= PlanetPlants.apart(plants.getFirst().leaves(), r.fogColor()) == Math.max(PlanetPlants.apart(card.leaves(), r.fogColor()), PlanetPlants.apart(card.leavesToo(), r.fogColor()));
                cards.add(PlanetPlants.card(id));
            }
            same &= cards.size() == 6;
            met.addAll(cards);
        }
        check("every region of a planet has its plant colours", each);
        check("they are the same every time, and no two planets of a star share them", same);
        check("a planet's leaves are the ones that stand out from its horizon", clear);
        check("every card of plant colours is met", met.size() == PlanetPlants.CARDS.size());
        check("grass and leaves are told apart on every card but the greens", PlanetPlants.CARDS.stream().filter(c -> PlanetPlants.apart(c.grass(), c.leaves()) < 90).count() <= 2);
        check("the quiet world is as green as home", PlanetPlants.all(HiddenHome.planet(TestPlanets.MOON)).isEmpty());
    }
}
