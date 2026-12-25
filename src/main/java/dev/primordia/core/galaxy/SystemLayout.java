package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Where everything round a star is in the Deep, the shared space dimension ships fly in. Each star owns a square cell
 * of it, by its address, so no two systems ever load each other. Its sun is in the middle, its planets are balls on
 * fixed orbits, and some have a belt of asteroids. Nothing here moves and nothing is saved: a star and the story
 * planets that belong to it always give the same layout.
 *
 * <p>East in the Deep is right on the galaxy map and south is down, and a planet is at the bearing the map shows it at.
 */
public record SystemLayout(int star, List<Body> bodies, Optional<Belt> belt) {
    /** A star's cell is this wide, in blocks, and a row of the grid holds this many. */
    public static final int CELL = 8192, COLUMNS = 40;
    /**
     * The addresses from {@link #MANY} on have a second block of cells beside the first, with longer rows, so that the
     * furthest of 100,000 stars is some four million blocks out. Those before it keep the cells they always had.
     */
    static final int MANY = Galaxy.MAX_SIZE, SECOND = 64, MANY_COLUMNS = 192;
    /** The suns' radius, and a black hole's. */
    public static final double SUN = 300, HOLE = 120;
    /** The first orbit, and how much further each next one is. */
    public static final double ORBIT = 500, STEP = 450;
    public static final int ORBITS = 8;
    public static final double SMALLEST = 96, LARGEST = 160;
    /** A planet's air reaches this many times its radius: flying into it lands you. */
    public static final double AIR = 1.15;
    /** Ships are turned back this far from the middle of a cell, short of its edge. */
    public static final double EDGE = 4000;
    /** Ships stay this near the plane the planets are in, up and down. */
    public static final double HEIGHT = 360;
    /** The home world: its bearing on the map, and how far each way the land you can dive to reaches round your pad. */
    public static final int HOME_ANGLE = 215, HOME_HALF = 2048;
    public static final String HOME = "home";

    public SystemLayout {
        bodies = List.copyOf(bodies);
    }

    public enum Kind { SUN, BLACK_HOLE, HOME, STORY, GENERATED, GIANT }

    /**
     * One thing in a system: a ball.
     *
     * @param id    a story planet's id, {@link #HOME}, a generated planet's dimension id, or "" for the sun
     * @param index a generated planet's place in its star's list, else -1
     * @param name  a story planet's name, or a giant's; "" for the rest, which the client names
     */
    public record Body(Kind kind, String id, int index, String name, double x, double y, double z, double radius, long seed) {
        /** How far out its air reaches; a black hole pulls ships in from the same share of its size. A sun has none, and nobody comes down on a giant. */
        public double air() {
            return kind == Kind.SUN || kind == Kind.GIANT ? radius : radius * AIR;
        }

        public boolean planet() {
            return kind == Kind.HOME || kind == Kind.STORY || kind == Kind.GENERATED;
        }

        public double distance(double px, double py, double pz) {
            return Math.sqrt((px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z));
        }

        /** Whether a place is in its air. */
        public boolean holds(double px, double py, double pz) {
            return distance(px, py, pz) < air();
        }
    }

    /** A ring of asteroids: how far out its middle is, and how far it reaches to each side and up and down. */
    public record Belt(double radius, double half, double tall) {}

    private static final double BELT = 34;

    /** A story planet as its file places it: which orbit it asks for, its bearing in degrees, and its gravity. */
    public record Place(String id, String name, int orbit, int angle, double gravity) {}

    // ---- the grid ---------------------------------------------------------------------------------------------

    public static double middleX(int star) {
        return (star < MANY ? star % COLUMNS + 0.5 : SECOND + (star - MANY) % MANY_COLUMNS + 0.5) * CELL;
    }

    public static double middleZ(int star) {
        return ((star < MANY ? star / COLUMNS : (star - MANY) / MANY_COLUMNS) + 0.5) * CELL;
    }

    /** The star whose cell a place is in, or -1 off the grid. The galaxy may have fewer stars than this. */
    public static int starAt(double x, double z) {
        int col = (int) Math.floor(x / CELL), row = (int) Math.floor(z / CELL);
        if (col < 0 || row < 0) return -1;
        if (col < COLUMNS) return row < MANY / COLUMNS ? row * COLUMNS + col : -1;
        return col >= SECOND && col < SECOND + MANY_COLUMNS ? MANY + row * MANY_COLUMNS + col - SECOND : -1;
    }

    // ---- the layout -------------------------------------------------------------------------------------------

    /** What is round a star. {@code story} are the planets with a file that belong to it. */
    public static SystemLayout of(Star star, List<Place> story) {
        return of(star, story, Set.of());
    }

    /**
     * What is round a star some of whose planets were broken (WorldBreaking), by their index: nothing is where they
     * were, everything else is where it was, and where there was no belt their rubble makes one.
     */
    public static SystemLayout of(Star star, List<Place> story, Set<Integer> gone) {
        double mx = middleX(star.address()), mz = middleZ(star.address());
        long seed = seed(star);
        List<Body> out = new ArrayList<>();
        boolean hole = star.kind() == Star.Kind.BLACK_HOLE;
        out.add(new Body(hole ? Kind.BLACK_HOLE : Kind.SUN, "", -1, "", mx, 0, mz, hole ? HOLE : SUN, seed));

        Set<Integer> taken = new HashSet<>();
        if (star.role() == Star.Role.HOME) {
            taken.add(1);
            out.add(ball(Kind.HOME, HOME, -1, "", mx, mz, 1, HOME_ANGLE, size(1), mix(seed + 1)));
        }
        StarSystem system = StarSystem.of(star);
        if (star.role() != Star.Role.NONE && !system.giants().isEmpty()) taken.add(StarSystem.STORY_ORBIT);
        List<Place> files = new ArrayList<>(story);
        files.sort(Comparator.comparingInt((Place p) -> p.orbit() > 0 ? p.orbit() : ORBITS + 1).thenComparing(Place::id));
        for (Place p : files) {
            int orbit = free(taken, p.orbit() > 0 ? p.orbit() : 1);
            out.add(ball(Kind.STORY, p.id(), -1, p.name(), mx, mz, orbit, p.angle(), size(p.gravity()), mix(seed + p.id().hashCode())));
        }
        for (StarSystem.World w : system.worlds()) if (!gone.contains(w.stub().index()))
            out.add(new Body(Kind.GENERATED, new PlanetId(Integer.toString(star.address()), w.stub().index()).dimension(), w.stub().index(), "", mx + w.x(), w.y(), mz + w.z(), w.radius(), w.stub().seed()));
        for (int i = 0; i < system.giants().size(); i++) {
            StarSystem.Giant g = system.giants().get(i);
            out.add(new Body(Kind.GIANT, "", -1, star.name() + " " + StarSystem.letter(i), mx + g.x(), g.y(), mz + g.z(), g.radius(), g.seed()));
        }
        return new SystemLayout(star.address(), out, belt(star).or(() -> rubble(system, gone)));
    }

    /** What is left of a broken planet goes round its sun as a belt. A giant holds on to what was beside it, and a ring that would run into another body is no belt. */
    private static Optional<Belt> rubble(StarSystem system, Set<Integer> gone) {
        for (int i = system.worlds().size() - 1; i >= 0; i--) {
            StarSystem.World w = system.worlds().get(i);
            if (!gone.contains(w.stub().index()) || w.giant() >= 0) continue;
            double ring = Math.hypot(w.x(), w.z());
            boolean clear = system.worlds().stream().allMatch(o -> o == w || gone.contains(o.stub().index()) || clear(ring, o.x(), o.z(), o.radius()))
                    && system.giants().stream().allMatch(g -> clear(ring, g.x(), g.z(), g.radius()));
            if (clear) return Optional.of(new Belt(ring, BELT, 20));
        }
        return Optional.empty();
    }

    private static boolean clear(double ring, double x, double z, double radius) {
        return Math.abs(Math.hypot(x, z) - ring) > radius + BELT;
    }

    /** Young stars are still in their dust; other suns roll for a belt. It lies between two orbits, clear of both. */
    static Optional<Belt> belt(Star star) {
        if (star.kind() == Star.Kind.BLACK_HOLE || star.kind() == Star.Kind.CENTRE) return Optional.empty();
        long seed = seed(star);
        if (star.kind() != Star.Kind.YOUNG && unit(mix(seed + 2)) >= 0.4) return Optional.empty();
        int inside = 1 + (int) (unit(mix(seed + 3)) * 5);
        return Optional.of(new Belt(orbit(inside) + STEP / 2, BELT, 20));
    }

    /** How big a generated planet's ball is, and how far over or under the plane any planet is. */
    static double radius(long seed) {
        return SMALLEST + (LARGEST - SMALLEST) * unit(mix(seed + 5));
    }

    static double height(long seed) {
        return (unit(mix(seed + 9)) - 0.5) * 100;
    }

    private static Body ball(Kind kind, String id, int index, String name, double mx, double mz, int orbit, int angle, double radius, long seed) {
        double a = StrictMath.toRadians(angle - 90), r = orbit(orbit);
        return new Body(kind, id, index, name, mx + StrictMath.cos(a) * r, height(seed), mz + StrictMath.sin(a) * r, radius, seed);
    }

    /** How far out an orbit is, counting from 1. */
    public static double orbit(int n) {
        return ORBIT + STEP * (n - 1);
    }

    /** The bearing of a planet its star's stubs say, on the galaxy map and in the Deep. */
    public static int angle(int star, int index) {
        return (star * 67 + index * 137) % 360;
    }

    private static double size(double gravity) {
        return Math.max(SMALLEST, Math.min(LARGEST, 96 + 40 * gravity));
    }

    /** The orbit asked for, or the next empty one out, or in; one too many has to share. */
    private static int free(Set<Integer> taken, int wanted) {
        wanted = Math.max(1, Math.min(ORBITS, wanted));
        for (int n = wanted; n <= ORBITS; n++) if (taken.add(n)) return n;
        for (int n = wanted - 1; n >= 1; n--) if (taken.add(n)) return n;
        return wanted;
    }

    /** A star's own number, from its place, so it differs between worlds as the galaxy does. */
    public static long seed(Star s) {
        return mix(Double.doubleToLongBits(s.x()) * 31 + Double.doubleToLongBits(s.y()));
    }

    /** The number a body's own look comes from, given its star's and something of its own. */
    public static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    /** A number as a share, 0 up to 1. */
    static double unit(long z) {
        return (z >>> 11) * 0x1.0p-53;
    }

    // ---- asking it --------------------------------------------------------------------------------------------

    public Body sun() {
        return bodies.get(0);
    }

    public Optional<Body> body(String id) {
        return id.isEmpty() ? Optional.empty() : bodies.stream().filter(b -> b.id().equals(id)).findFirst();
    }

    /** What a place is in the air of, if anything (or at the rim of a black hole). */
    public Optional<Body> holding(double x, double y, double z) {
        return bodies.stream().filter(b -> b.holds(x, y, z)).findFirst();
    }

    /**
     * Where a ship arriving from another star comes out: past the last planet, on the side it came from, and the yaw
     * that looks at the sun.
     *
     * @param dx,dz the way from this star to the one it left, in any length
     */
    public double[] arrival(double dx, double dz) {
        double last = belt.map(Belt::radius).orElse(ORBIT);
        for (Body b : bodies) if (b.planet()) last = Math.max(last, Math.hypot(b.x() - sun().x(), b.z() - sun().z()));
        double r = Math.min(EDGE - 60, last + 400), len = Math.hypot(dx, dz);
        double ux = len < 1e-9 ? 0 : dx / len, uz = len < 1e-9 ? 1 : dz / len;
        while (r < EDGE - 60 && !clear(sun().x() + ux * r, sun().z() + uz * r)) r = Math.min(EDGE - 60, r + 50); // a gas giant may be further out
        return new double[]{sun().x() + ux * r, 0, sun().z() + uz * r, yaw(-ux, -uz)};
    }

    /** Whether there is room for a ship at a place in the plane. */
    private boolean clear(double x, double z) {
        return bodies.stream().allMatch(b -> b.distance(x, 0, z) > b.air() + 60);
    }

    /**
     * Where a ship comes out above a planet, and the yaw that looks away from it.
     *
     * @param dir the way out from its middle ({@link #up}); one that would come out by the sun is turned to the night side
     */
    public double[] above(Body b, double[] dir) {
        double far = b.air() + 45;
        double[] at = {b.x() + dir[0] * far, b.y() + dir[1] * far, b.z() + dir[2] * far};
        if (b.planet() && sun().distance(at[0], at[1], at[2]) < sun().radius() * DeepRules.HOT + 20) {
            double ox = b.x() - sun().x(), oz = b.z() - sun().z(), len = Math.hypot(ox, oz);
            dir = new double[]{ox / len, 0, oz / len};
            at = new double[]{b.x() + dir[0] * far, b.y(), b.z() + dir[2] * far};
        }
        return new double[]{at[0], at[1], at[2], yaw(dir[0], dir[2])};
    }

    /** The yaw, in the game's degrees, that looks this way. */
    static double yaw(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    // ---- a ball and its ground --------------------------------------------------------------------------------

    /**
     * Where on a planet's square of land a place over its ball is: longitude is x and latitude is z, north up.
     *
     * @param half the land reaches this far each way from its middle
     */
    public static double[] ground(Body b, double px, double py, double pz, double half) {
        double dx = px - b.x(), dy = py - b.y(), dz = pz - b.z(), len = Math.max(1e-9, Math.sqrt(dx * dx + dy * dy + dz * dz));
        return new double[]{Math.atan2(dz, dx) / Math.PI * half, -Math.asin(Math.max(-1, Math.min(1, dy / len))) / (Math.PI / 2) * half};
    }

    /** How far each way from its middle a planet's land is spread round its ball: a little short of where ships are turned back. */
    public static double half(double edge) {
        return edge * 0.92;
    }

    /** The way out from a ball's middle over a spot of its land: the other way round of {@link #ground}. */
    public static double[] up(double gx, double gz, double half) {
        double lon = clamp(gx / half) * Math.PI, lat = -clamp(gz / half) * Math.PI / 2;
        return new double[]{Math.cos(lon) * Math.cos(lat), Math.sin(lat), Math.sin(lon) * Math.cos(lat)};
    }

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }
}
