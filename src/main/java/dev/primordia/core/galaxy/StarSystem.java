package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Everything that goes round a star, story planets aside (docs/star-systems.md): the planets its stubs say, and what
 * was added beside them later to have as much as a star of Spore's: gas giants, moons to land on, a few more planets.
 * Worked out from the star each time and never saved.
 *
 * <p>The stubs come first and stay as they always were: their numbers, names, orbits and bearings, and what is dealt to
 * them. The rest hangs on the numbers here and on {@link SystemLayout}'s sizes and orbits, {@link DeepRules#HOT} and the
 * giants dealt to skies: change one and moons people have built on move or go, so {@code DeepTests} holds a print of them.
 * Whatever counts planets to decide something else (empires, peoples, the decks of characters) goes on counting
 * {@link Star#planets}, so nothing in an old world moves.
 *
 * @param worlds what can be landed on, by index
 * @param giants the gas giants, nobody lands on those
 */
public record StarSystem(List<World> worlds, List<Giant> giants) {
    /** At most this many worlds and giants a star, as in Spore. */
    public static final int WORLDS = 5, GIANTS = 3;
    /** How big giants and their moons are, in blocks across the middle to the edge. */
    static final double SMALL_GIANT = 185, LARGE_GIANT = 250, SMALL_MOON = 60, LARGE_MOON = 84;
    /** The free space kept between the airs of any two bodies: room for a ship to come out of one. */
    static final double APART = 90;
    /** Nothing reaches further out than this, so a ship arriving at the edge has room. */
    static final double OUTERMOST = 3840;
    /** Nor further over or under the plane, so a ship can go round it and a wreck that drifts high (Hunts) is clear of it. */
    static final double HIGHEST = 270;
    /** The shares of stars that get no giant of their own, one, two and three; and of giants with no moon, one and two. */
    private static final double[] GIANT_SHARES = {0.44, 0.35, 0.15, 0.06}, MOON_SHARES = {0.24, 0.42, 0.34};
    /** The shares of stars that get no planet more, one and two. */
    private static final double[] PLANET_SHARES = {0.66, 0.24, 0.10};
    /** The orbit of the one giant at a star of the story's. */
    static final int STORY_ORBIT = SystemLayout.ORBITS - 1;
    private static final int BEARINGS = 24;

    public StarSystem {
        worlds = List.copyOf(worlds);
        giants = List.copyOf(giants);
    }

    /**
     * A planet or moon ships land on. Its place is from the middle of its sun.
     *
     * @param giant the giant it goes round, or -1
     * @param moon  whether it is named as that giant's moon; a planet that was there before its giant keeps its number
     */
    public record World(Star.Stub stub, int giant, boolean moon, double x, double y, double z, double radius) {}

    /** @param seed its look comes from this ({@link #look}) */
    public record Giant(int orbit, long seed, double x, double y, double z, double radius) {
        /** Which of {@link PlanetCharacters#GIANTS} it wears. */
        public int look() {
            return StarSystem.look(seed);
        }
    }

    public static int look(long seed) {
        return Math.floorMod(seed, PlanetCharacters.GIANTS.length);
    }

    /** The seed a planet's ball has in the Deep, by its number; 0 for no such planet. Its ground has another. */
    public static long ball(Star star, int index) {
        return of(star).worlds().stream().filter(w -> w.stub.index() == index).mapToLong(w -> w.stub.seed()).findFirst().orElse(0);
    }

    /** A giant's ring: 0 for none, as two in three have; else 1, with 2 for a broad one and how it leans (0 to 15) above that. */
    public static int ring(long seed) {
        long m = seed + 41;
        m = (m ^ m >>> 30) * 0xBF58476D1CE4E5B9L;
        m = (m ^ m >>> 27) * 0x94D049BB133111EBL;
        m ^= m >>> 31;
        return Math.floorMod(m, 3) != 0 ? 0 : 1 | (int) (m >>> 8 & 1) << 1 | (int) (m >>> 12 & 15) << 2;
    }

    /** A giant's two colours. */
    public static int[] colours(int look) {
        return PlanetCharacters.GIANTS[Math.floorMod(look, PlanetCharacters.GIANTS.length)].clone();
    }

    // ---- names ------------------------------------------------------------------------------------------------

    private static final String[] NUMERALS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII"};

    /** A giant's letter. */
    public static String letter(int giant) {
        return String.valueOf((char) ('A' + giant));
    }

    /**
     * What a world is called after its star's name: a planet's number, or its giant's letter and its own number.
     *
     * @param moonOf for each world in order, the giant it is a moon of, or -1
     */
    public static String label(int[] moonOf, int index) {
        int n = 0;
        for (int i = 0; i <= index && i < moonOf.length; i++) if (moonOf[i] == moonOf[index]) n++;
        if (moonOf[index] >= 0) return letter(moonOf[index]) + n;
        return n <= NUMERALS.length ? NUMERALS[n - 1] : Integer.toString(n);
    }

    public int[] moonOf() {
        return worlds.stream().mapToInt(w -> w.moon ? w.giant : -1).toArray();
    }

    public String label(int index) {
        return index >= 0 && index < worlds.size() ? label(moonOf(), index) : Integer.toString(index + 1);
    }

    // ---- as the galaxy map gets it ----------------------------------------------------------------------------

    /**
     * Each world as one number for the map: its orbit, the giant it goes round, whether it is its moon, and its bearing
     * from the star, or a moon's from its giant.
     */
    public int[] packWorlds() {
        return worlds.stream().mapToInt(w -> {
            double[] of = w.moon ? new double[]{giants.get(w.giant).x, giants.get(w.giant).z} : new double[2];
            return w.stub.orbit() | w.giant + 1 << 4 | (w.moon ? 1 : 0) << 7 | bearing(w.x - of[0], w.z - of[1]) << 8;
        }).toArray();
    }

    /** Each giant as one number: its orbit, its look, its bearing and its ring. */
    public int[] packGiants() {
        return giants.stream().mapToInt(g -> g.orbit | g.look() << 4 | bearing(g.x, g.z) << 8 | ring(g.seed) << 17).toArray();
    }

    /** Degrees round from up on the map, as story planets' files have it. */
    private static int bearing(double x, double z) {
        return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(z, x))) + 90, 360);
    }

    public static int orbit(int packed) { return packed & 15; }

    /** The giant a packed world goes round, or -1. */
    public static int giant(int packed) { return (packed >> 4 & 7) - 1; }

    public static boolean moon(int packed) { return (packed >> 7 & 1) == 1; }

    public static int packedLook(int packed) { return packed >> 4 & 15; }

    public static int bearing(int packed) { return packed >> 8 & 511; }

    /** A packed giant's {@link #ring(long)}. */
    public static int packedRing(int packed) { return packed >> 17 & 63; }

    /** {@link #label(int)}, from the packed worlds. */
    public static String packedLabel(int[] worlds, int index) {
        return label(java.util.Arrays.stream(worlds).map(w -> moon(w) ? giant(w) : -1).toArray(), index);
    }

    // ---- working it out ---------------------------------------------------------------------------------------

    public static StarSystem of(Star star) {
        return new Maker(star).make();
    }

    private static final class Maker {
        final Star star;
        final long seed;
        final SplittableRandom r;
        final List<World> worlds = new ArrayList<>();
        final List<Giant> giants = new ArrayList<>();
        /** Every body so far: x, y, z and how far its air reaches. */
        final List<double[]> bodies = new ArrayList<>();
        final boolean[] taken = new boolean[SystemLayout.ORBITS + 1];
        final SystemLayout.Belt belt;

        Maker(Star star) {
            this.star = star;
            seed = SystemLayout.seed(star);
            r = new SplittableRandom(SystemLayout.mix(seed + 77));
            belt = SystemLayout.belt(star).orElse(null);
        }

        StarSystem make() {
            for (Star.Stub s : star.planets()) {
                double[] at = at(s.orbit(), SystemLayout.angle(star.address(), s.index()), height(s.seed()));
                double radius = SystemLayout.radius(s.seed());
                taken[s.orbit()] = true;
                world(s, -1, false, at, radius);
            }
            // A black hole swallowed its own, a young star has none yet, and the galaxy's middle is as the story has it.
            if (star.kind() == Star.Kind.BLACK_HOLE || star.kind() == Star.Kind.YOUNG || star.kind() == Star.Kind.CENTRE || star.role() == Star.Role.CENTRE) return done();
            if (star.role() != Star.Role.NONE) { // clear of the story's planets, which keep off its orbit; home's giant has no moon, as in Spore
                giant(STORY_ORBIT, r.nextLong(), star.role() == Star.Role.HOME ? 0 : 1);
                return done();
            }
            circled();
            int more = Math.min(share(GIANT_SHARES), GIANTS) - giants.size();
            for (int i = 0; i < more; i++) {
                int orbit = free(3);
                if (orbit > 0) giant(orbit, r.nextLong(), share(MOON_SHARES));
            }
            int planets = share(PLANET_SHARES);
            for (int i = 0; i < planets && worlds.size() < WORLDS; i++) {
                int orbit = free(1);
                if (orbit > 0) planet(orbit, r.nextLong());
            }
            return done();
        }

        StarSystem done() {
            return new StarSystem(worlds, giants);
        }

        /** A planet whose sky has always had a giant in it gets that giant, beside it. */
        void circled() {
            for (Star.Stub s : star.planets()) {
                PlanetCharacter.Giant sky = PlanetCharacters.sky(star, s.index(), s, s.seed()).giant().orElse(null);
                if (sky == null || giants.size() >= GIANTS) continue;
                World w = worlds.get(s.index());
                long g = r.nextLong();
                g += PlanetCharacters.look(sky) - look(g);
                for (double radius = LARGE_GIANT; radius >= SMALL_GIANT; radius -= 21) {
                    double[] at = round(new double[]{w.x, w.y, w.z}, w.radius * SystemLayout.AIR + APART + radius + 10, radius);
                    if (at == null) continue;
                    worlds.set(s.index(), new World(s, giants.size(), false, w.x, w.y, w.z, w.radius));
                    giants.add(new Giant(s.orbit(), g, at[0], at[1], at[2], radius));
                    bodies.add(new double[]{at[0], at[1], at[2], radius});
                    break;
                }
            }
        }

        void giant(int orbit, long g, int moons) {
            double size = SMALL_GIANT + (LARGE_GIANT - SMALL_GIANT) * SystemLayout.unit(SystemLayout.mix(g + 5));
            for (double radius : new double[]{size, SMALL_GIANT}) {
                double[] at = bearing(orbit, height(g), radius);
                if (at == null) continue;
                taken[orbit] = true;
                int me = giants.size();
                giants.add(new Giant(orbit, g, at[0], at[1], at[2], radius));
                bodies.add(new double[]{at[0], at[1], at[2], radius});
                for (int i = 0; i < moons && worlds.size() < WORLDS; i++) {
                    long s = r.nextLong();
                    double small = SMALL_MOON + (LARGE_MOON - SMALL_MOON) * SystemLayout.unit(SystemLayout.mix(s + 5)), air = small * SystemLayout.AIR;
                    double[] spot = round(at, radius + APART + air + 10 + 30 * i, air);
                    if (spot != null) world(new Star.Stub(worlds.size(), orbit, s), me, true, spot, small);
                }
                return;
            }
        }

        void planet(int orbit, long s) {
            double radius = SystemLayout.radius(s);
            double[] at = bearing(orbit, height(s), radius * SystemLayout.AIR);
            if (at == null) return;
            taken[orbit] = true;
            world(new Star.Stub(worlds.size(), orbit, s), -1, false, at, radius);
        }

        void world(Star.Stub s, int giant, boolean moon, double[] at, double radius) {
            worlds.add(new World(s, giant, moon, at[0], at[1], at[2], radius));
            bodies.add(new double[]{at[0], at[1], at[2], radius * SystemLayout.AIR});
        }

        /** An empty orbit from this one out, any of them; 0 if there is none. */
        int free(int from) {
            List<Integer> out = new ArrayList<>();
            for (int n = from; n <= SystemLayout.ORBITS; n++) if (!taken[n]) out.add(n);
            return out.isEmpty() ? 0 : out.get(r.nextInt(out.size()));
        }

        /** A clear place on an orbit, at some bearing; null if there is none. */
        double[] bearing(int orbit, double y, double reach) {
            int first = r.nextInt(360);
            for (int i = 0; i < BEARINGS; i++) {
                double[] at = at(orbit, first + i * 360 / BEARINGS, y);
                if (clear(at, reach, null)) return at;
            }
            return null;
        }

        /** A clear place this far from another body, at some bearing and a little over or under it; null if there is none. */
        double[] round(double[] of, double far, double reach) {
            int first = r.nextInt(360);
            for (int i = 0; i < BEARINGS; i++) {
                double a = StrictMath.toRadians(first + i * 360.0 / BEARINGS), most = HIGHEST - reach;
                double y = Math.max(-most, Math.min(most, of[1] + (r.nextDouble() - 0.5) * 0.5 * far)), flat = Math.sqrt(far * far - (y - of[1]) * (y - of[1]));
                double[] at = {of[0] + StrictMath.cos(a) * flat, y, of[2] + StrictMath.sin(a) * flat};
                if (clear(at, reach, of)) return at;
            }
            return null;
        }

        /** Whether a body reaching this far has room there. {@code beside} is one whose distance was seen to. */
        boolean clear(double[] at, double reach, double[] beside) {
            double out = Math.hypot(at[0], at[2]);
            if (out + reach > OUTERMOST || out - reach < SystemLayout.SUN * DeepRules.HOT + 60) return false;
            if (belt != null && Math.abs(out - belt.radius()) < belt.half() + 12 + reach) return false;
            for (double[] b : bodies) {
                if (beside != null && b[0] == beside[0] && b[1] == beside[1] && b[2] == beside[2]) continue;
                double x = at[0] - b[0], y = at[1] - b[1], z = at[2] - b[2], room = reach + b[3] + APART;
                if (x * x + y * y + z * z < room * room) return false;
            }
            return true;
        }

        int share(double[] shares) {
            double k = r.nextDouble();
            for (int i = 0; i < shares.length; i++) if ((k -= shares[i]) < 0) return i;
            return 0;
        }

        static double[] at(int orbit, double angle, double y) {
            double a = StrictMath.toRadians(angle - 90), far = SystemLayout.orbit(orbit);
            return new double[]{StrictMath.cos(a) * far, y, StrictMath.sin(a) * far};
        }

        static double height(long seed) {
            return SystemLayout.height(seed);
        }
    }
}
