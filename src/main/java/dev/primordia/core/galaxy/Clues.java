package dev.primordia.core.galaxy;

import dev.primordia.core.planetgen.RolledPlanet.Climate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.IntFunction;

/**
 * Finding a place by clues, as Spore's star and planet clues do: a hunt hands the player a few true statements about
 * where something is, never a marker, and the player works out which lights on the galaxy map fit them. Pure.
 *
 * <p>A star is told by its distance from a landmark, about how far it is from where the hunt was given, where it lies
 * between two landmarks, whether it is nearer the core, and what kind of star it is. The planet is told by its place
 * counting out from the star, or by how warm it is.
 *
 * <p>Landmarks are the stars the map already draws as special: the core, black holes, young stars, and a seeded few
 * blue and red giants. Being a giant is a look and a name only, worked out from the world seed, so the galaxy's
 * fingerprint ({@code GalaxyTests}) never moves.
 */
public final class Clues {
    private Clues() {}

    /** A hunt's star clues leave this many stars that fit, among the ones the hunter can know of. */
    public static final int FEWEST = 3, MOST = 8;
    /** How near the line between two landmarks a star "on the line" lies, in map units. */
    public static final double BAND = 9;
    /** "About" a distance rounds to the nearest of this. */
    public static final int ROUND = 5;
    /** How wide a distance range is, at least and at most. */
    static final int RANGE_LEAST = 8, RANGE_MOST = 14;
    /** One star in about this many of each kind is a giant: blue, then red. Young stars, one in this many. */
    static final int BLUE_GIANT = 13, RED_GIANT = 50, YOUNG_MARK = 4;
    /** The nearest this many landmarks to the target are used for its clues. */
    static final int NEAR_MARKS = 6;

    public enum Type {
        /** Between {@code lo} and {@code hi} from landmark {@code a}. */
        RANGE,
        /** About {@code lo} from star {@code a}, where the hunt was given: within half of {@link #ROUND}. */
        ABOUT,
        /** Within {@link #BAND} of the line from landmark {@code a} to landmark {@code b}, and nearer {@code a}. */
        BETWEEN,
        /** Nearer the core than star {@code a} when {@code lo} is 1, further when 0. */
        CORE,
        /** A star of kind {@code what}. */
        KIND,
        /** The planet {@code lo}th out from its star, counting from 1. */
        ORBIT,
        /** A planet of climate {@code what}. */
        CLIMATE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public boolean planet() {
            return this == ORBIT || this == CLIMATE;
        }
    }

    /** One true statement. Which fields mean anything depends on its {@link Type}. */
    public record Clue(Type type, int a, int b, int lo, int hi, String what) {
        public static Clue range(int mark, int lo, int hi) { return new Clue(Type.RANGE, mark, -1, lo, hi, ""); }
        public static Clue about(int from, int n) { return new Clue(Type.ABOUT, from, -1, n, 0, ""); }
        public static Clue between(int near, int far) { return new Clue(Type.BETWEEN, near, far, 0, 0, ""); }
        public static Clue core(int than, boolean nearer) { return new Clue(Type.CORE, than, -1, nearer ? 1 : 0, 0, ""); }
        public static Clue kind(Star.Kind k) { return new Clue(Type.KIND, -1, -1, 0, 0, k.id); }
        public static Clue orbit(int n) { return new Clue(Type.ORBIT, -1, -1, n, 0, ""); }
        public static Clue climate(Climate c) { return new Clue(Type.CLIMATE, -1, -1, 0, 0, c.name().toLowerCase(Locale.ROOT)); }

        /** The stars it names, for the map to know where they are: landmarks and where it was given. */
        public List<Integer> stars() {
            List<Integer> out = new ArrayList<>(2);
            if (a >= 0) out.add(a);
            if (b >= 0) out.add(b);
            return out;
        }

        /** As saves and packets hold it: {@code type:a:b:lo:hi:what}. */
        public String encode() {
            return type.id() + ":" + a + ":" + b + ":" + lo + ":" + hi + ":" + what;
        }

        public static Optional<Clue> decode(String s) {
            String[] p = s.split(":", 6);
            if (p.length != 6) return Optional.empty();
            try {
                Type t = Type.valueOf(p[0].toUpperCase(Locale.ROOT));
                return Optional.of(new Clue(t, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]), p[5]));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
    }

    /** A landmark's kind, for its name in a clue. */
    public enum Mark {
        CORE, BLACK_HOLE, YOUNG, BLUE_GIANT, RED_GIANT;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A star as one hunter sees it.
     *
     * @param kind its kind, or null while it is only seen: an uncharted star's kind is not known to them
     */
    public record Light(int address, double x, double y, Star.Kind kind) {
        public static Light of(Star s, boolean charted) {
            return new Light(s.address(), s.x(), s.y(), charted ? s.kind() : null);
        }

        double distance(Light o) {
            return Math.hypot(x - o.x, y - o.y);
        }

        double fromCore() {
            return Math.hypot(x, y); // the core is the galaxy's middle
        }
    }

    public enum Truth { TRUE, FALSE, UNKNOWN }

    // ---- landmarks --------------------------------------------------------------------------------------------

    /** Whether a star is a landmark, and of what kind. The same for the same world seed and star. */
    public static Optional<Mark> landmark(Star s, long seed) {
        return switch (s.kind()) {
            case CENTRE -> Optional.of(Mark.CORE);
            case BLACK_HOLE -> Optional.of(Mark.BLACK_HOLE);
            case YOUNG -> pick(s, seed, YOUNG_MARK) ? Optional.of(Mark.YOUNG) : Optional.empty();
            case BLUE -> pick(s, seed, BLUE_GIANT) ? Optional.of(Mark.BLUE_GIANT) : Optional.empty();
            case RED -> pick(s, seed, RED_GIANT) ? Optional.of(Mark.RED_GIANT) : Optional.empty();
            default -> Optional.empty();
        };
    }

    private static boolean pick(Star s, long seed, int oneIn) {
        if (s.role() != Star.Role.NONE) return false; // the Home Cluster stays as the story made it
        return Math.floorMod(mix(seed ^ 0x2545F4914F6CDD1DL * (s.address() + 1)), oneIn) == 0;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    // ---- what fits --------------------------------------------------------------------------------------------

    /**
     * Whether a star fits a clue, as far as someone who knows only these lights can tell. Planet clues say nothing of
     * a star, so every star fits them.
     *
     * @param look the lights the hunter knows, by address; null for one they don't
     */
    public static Truth holds(Clue c, Light s, IntFunction<Light> look) {
        return switch (c.type()) {
            case RANGE -> {
                Light m = look.apply(c.a());
                if (m == null) yield Truth.UNKNOWN;
                double d = s.distance(m);
                yield of(d >= c.lo() && d <= c.hi());
            }
            case ABOUT -> {
                Light m = look.apply(c.a());
                yield m == null ? Truth.UNKNOWN : of(Math.abs(s.distance(m) - c.lo()) <= ROUND / 2.0);
            }
            case BETWEEN -> {
                Light near = look.apply(c.a()), far = look.apply(c.b());
                yield near == null || far == null ? Truth.UNKNOWN : of(between(s, near, far));
            }
            case CORE -> {
                Light m = look.apply(c.a());
                yield m == null ? Truth.UNKNOWN : of(c.lo() == 1 ? s.fromCore() < m.fromCore() : s.fromCore() > m.fromCore());
            }
            case KIND -> s.kind() == null ? Truth.UNKNOWN : of(s.kind().id.equals(c.what()));
            case ORBIT, CLIMATE -> Truth.TRUE;
        };
    }

    private static Truth of(boolean b) {
        return b ? Truth.TRUE : Truth.FALSE;
    }

    /** On the line from one landmark to the other, within the band, and nearer the first. */
    static boolean between(Light s, Light near, Light far) {
        double dx = far.x() - near.x(), dy = far.y() - near.y(), len = dx * dx + dy * dy;
        if (len < 1e-9) return false;
        double t = ((s.x() - near.x()) * dx + (s.y() - near.y()) * dy) / len;
        if (t < 0 || t >= 0.5) return false;
        double px = near.x() + t * dx, py = near.y() + t * dy;
        return Math.hypot(s.x() - px, s.y() - py) <= BAND;
    }

    /** Whether one of a star's planets fits a planet clue. Star clues say nothing of planets. */
    public static boolean holds(Clue c, Star.Kind kind, Star.Stub planet) {
        return switch (c.type()) {
            case ORBIT -> planet.index() + 1 == c.lo();
            case CLIMATE -> StarPlanets.climate(kind, planet).name().toLowerCase(Locale.ROOT).equals(c.what());
            default -> true;
        };
    }

    /**
     * The lights a hunter should see dimmed for a hunt: those that fail one of its clues for certain. A star whose
     * kind they don't know is never dimmed for its kind, and a clue about a star they don't know dims nothing.
     */
    public static Set<Integer> dimmed(List<Clue> clues, Map<Integer, Light> known) {
        Set<Integer> out = new HashSet<>();
        for (Light s : known.values())
            for (Clue c : clues)
                if (holds(c, s, known::get) == Truth.FALSE) {
                    out.add(s.address());
                    break;
                }
        return out;
    }

    /** The stars of a pool that fit every clue, for a hunter who knows everything. */
    public static List<Integer> candidates(Galaxy g, List<Clue> clues, Set<Integer> pool) {
        IntFunction<Light> all = a -> g.star(a).map(s -> Light.of(s, true)).orElse(null);
        List<Integer> out = new ArrayList<>();
        for (int a : pool) {
            Light s = all.apply(a);
            if (s != null && clues.stream().allMatch(c -> holds(c, s, all) == Truth.TRUE)) out.add(a);
        }
        out.sort(Integer::compare);
        return out;
    }

    // ---- making a hunt ----------------------------------------------------------------------------------------

    /**
     * Clues to a star, and to one of its planets: two or three star clues that leave {@link #FEWEST} to {@link #MOST}
     * stars of the pool, then a planet clue that leaves only the one planet. Empty when no such set can be made.
     *
     * @param target the star hunted; it must be in the pool
     * @param planet the planet hunted, by its place round the star, or -1 to hunt the star alone
     * @param from   where the hunt was given: "about so far from here" and "nearer the core than here" are from it
     * @param pool   the stars the hunter can know of: lit on their map
     * @param marks  the stars that may be named as landmarks: the ones on the hunter's map
     */
    public static Optional<List<Clue>> make(Galaxy g, long seed, Star target, int planet, Star from, Set<Integer> pool, Set<Integer> marks) {
        if (!pool.contains(target.address())) return Optional.empty();
        if (planet >= 0 && (planet >= target.planets().size())) return Optional.empty();
        SplittableRandom r = new SplittableRandom(seed ^ 0x3C6EF372FE94F82BL * (target.address() + 1));
        Light t = Light.of(target, true);

        List<Clue> offered = new ArrayList<>();
        List<Star> near = new ArrayList<>();
        for (int a : marks) g.star(a).filter(s -> s.address() != target.address() && landmark(s, seed).isPresent()).ifPresent(near::add);
        near.sort(Comparator.comparingDouble(target::distance).thenComparingInt(Star::address));
        if (near.size() > NEAR_MARKS) near = new ArrayList<>(near.subList(0, NEAR_MARKS));
        for (Star m : near) {
            int width = RANGE_LEAST + r.nextInt(RANGE_MOST - RANGE_LEAST + 1);
            double d = target.distance(m);
            int lo = Math.max(0, (int) Math.floor(d) - 1 - r.nextInt(width - 2));
            offered.add(Clue.range(m.address(), lo, lo + width));
        }
        if (from.address() != target.address()) {
            offered.add(Clue.about(from.address(), (int) (Math.round(target.distance(from) / ROUND) * ROUND)));
            double a = Math.hypot(target.x(), target.y()), b = Math.hypot(from.x(), from.y());
            if (Math.abs(a - b) > 3) offered.add(Clue.core(from.address(), a < b));
        }
        for (int i = 0; i < near.size(); i++)
            for (int j = 0; j < near.size(); j++)
                if (i != j && between(t, Light.of(near.get(i), true), Light.of(near.get(j), true)))
                    offered.add(Clue.between(near.get(i).address(), near.get(j).address()));
        offered.add(Clue.kind(target.kind()));
        // Each must be true of the target: anything else is a bug here, not a hard hunt.
        IntFunction<Light> all = a -> g.star(a).map(s -> Light.of(s, true)).orElse(null);
        offered.removeIf(c -> holds(c, t, all) != Truth.TRUE);
        shuffle(offered, r);

        List<Clue> star = pickSet(g, offered, pool);
        if (star.isEmpty()) return Optional.empty();
        List<Clue> out = new ArrayList<>(star);
        if (planet >= 0) out.add(planetClue(target, planet, r));
        return Optional.of(List.copyOf(out));
    }

    /** Two clues if two will do, else three, in the shuffled order: the first set that leaves a fair number. */
    private static List<Clue> pickSet(Galaxy g, List<Clue> offered, Set<Integer> pool) {
        int n = offered.size();
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++)
                if (fair(g, List.of(offered.get(i), offered.get(j)), pool)) return List.of(offered.get(i), offered.get(j));
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++)
                for (int k = j + 1; k < n; k++)
                    if (fair(g, List.of(offered.get(i), offered.get(j), offered.get(k)), pool)) return List.of(offered.get(i), offered.get(j), offered.get(k));
        return List.of();
    }

    private static boolean fair(Galaxy g, List<Clue> set, Set<Integer> pool) {
        if (set.stream().allMatch(c -> c.type() == Type.KIND)) return false;
        int left = candidates(g, set, pool).size();
        return left >= FEWEST && left <= MOST;
    }

    /** How warm it is when no other planet of the star is as warm, else its number. */
    private static Clue planetClue(Star target, int planet, SplittableRandom r) {
        Star.Stub p = target.planets().get(planet);
        Climate c = StarPlanets.climate(target.kind(), p);
        long same = StarSystem.of(target).worlds().stream().filter(o -> StarPlanets.climate(target.kind(), o.stub()) == c).count();
        return same == 1 && r.nextBoolean() ? Clue.climate(c) : Clue.orbit(planet + 1);
    }

    private static <T> void shuffle(List<T> l, SplittableRandom r) {
        for (int i = l.size() - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            T x = l.get(i);
            l.set(i, l.get(j));
            l.set(j, x);
        }
    }

    /** Whether the star is nearer the core than {@code from}: for naming an uncharted landmark by its direction. */
    public static boolean coreward(Light star, Light from) {
        return star.fromCore() < from.fromCore();
    }
}
