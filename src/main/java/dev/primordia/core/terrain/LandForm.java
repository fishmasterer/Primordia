package dev.primordia.core.terrain;

/**
 * The one big shape a rolled planet's ground is bent into (docs/generated-planets.md, "Land forms"): a rift, a basin,
 * a spine of peaks. {@link Land#at} works it in after the swells, hills and ranges and before the steps. Each kind
 * reads at most two more noises a column, and is the same to the block from the same numbers.
 *
 * <p>Every form keeps clear of the spots every rolled planet lands at ({@link #LANDING}): its lines thread between
 * them, and its scattered pits, towers and slots stay out of reach of a pad, so a pad is never in a pit or on a tower.
 *
 * @param kind which shape
 * @param a    its first number; what it means is the kind's own, below
 * @param b    its second
 * @param c    its third
 */
public record LandForm(Kind kind, double a, double b, double c) {
    /**
     * The shapes, and what their numbers mean. Heights and depths are in blocks.
     */
    public enum Kind {
        /** Today's ground; no numbers. */
        PLAIN,
        /** Two or three landmasses in a deep sea. a: the sea's level, b: how deep the open sea is under it, c: the cut that makes land (higher, less land). */
        CONTINENTS,
        /** One canyon winding right across. a: its depth, b: its width, c: which way it runs, in radians. */
        RIFT,
        /** One crater or caldera with a pad on its rim. a: how wide, b: how deep its floor is sunk, c: which way it lies from the pad, in radians. */
        BASIN,
        /** Tableland and lowland split by one escarpment. a: the escarpment's height, b: which side is high (above or below 0), c: which way it runs, in radians. */
        SHELVES,
        /** One chain of peaks across the map with two or three passes. a: the peaks' height, b: the chain's width, c: which way it runs, in radians. */
        SPINE,
        /** Level land full of round sinkholes. a: a hole's radius, b: its depth as a share of its width, c: the sea's level, so the deepest hold water. */
        SINKS,
        /** Flat-topped stone towers over a low floor. a: how tall, b: a tower's radius, c: how far apart they stand. */
        NEEDLES,
        /** Flat upland cut by narrow winding slots. a: how deep, b: how wide, c: how far apart they wind. */
        MAZE;

        /** Its name in a recipe. */
        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Kind byId(String id) {
            return valueOf(id.toUpperCase(java.util.Locale.ROOT));
        }

        /** Whether it has low ground that a region can have to itself. */
        public boolean low() {
            return this == RIFT || this == BASIN || this == SHELVES;
        }

        /** Whether it runs along a line across the map. */
        boolean line() {
            return this == RIFT || this == SHELVES || this == SPINE;
        }
    }

    public static final LandForm PLAIN = new LandForm(Kind.PLAIN, 0, 0, 0);

    /** The spots every rolled planet lands at, inside its charted edge. Never change them: saved planets' ground is shaped round them. */
    public static final int[][] LANDING = {{0, 0}, {500, 400}, {-600, -300}};
    /** The lowest any form digs: well above the bottom layers of a planet's world (y -64 to -59). */
    public static final double FLOOR = -40;
    /** The highest it builds: well under the top of a planet's world (y 320). */
    public static final double ROOF = 290;
    /** No pit, tower or slot comes nearer a landing spot than this; they are whole beyond {@link #CALM_OUT}. */
    static final double CALM_IN = 75, CALM_OUT = 115;
    /** How far a line form's line wanders either way of straight. */
    static final double WANDER = 110;

    public LandForm {
        if (kind == null) throw new IllegalArgumentException("A land form needs a kind");
    }

    // ---- how much room each needs, for whoever picks its numbers ----------------------------------------------

    /** How far a line form must keep from every landing spot, from its straight line, for its numbers. */
    public static double clearance(Kind kind, double a, double b) {
        return switch (kind) {
            case RIFT -> b / 2 + WANDER + 70 + 60; // its walls, the gullies off them, and a pad's ease
            case SHELVES -> WANDER + 70 + 50;
            case SPINE -> b / 2 + WANDER + 50;
            default -> 0;
        };
    }

    /** How far the line running at {@code turn} keeps from the nearest landing spot, threaded through the widest gap between them. */
    public static double room(double turn) {
        return line(turn)[3];
    }

    /** For a line at {@code turn}: its direction (x, z), its offset across, and how far that keeps from the nearest landing spot. */
    static double[] line(double turn) {
        double nx = -Math.sin(turn), nz = Math.cos(turn);
        double[] across = new double[LANDING.length];
        for (int i = 0; i < LANDING.length; i++) across[i] = LANDING[i][0] * nx + LANDING[i][1] * nz;
        java.util.Arrays.sort(across);
        // The best place is at either end of the room the line may use, or halfway between two spots.
        double[] tries = new double[across.length + 1];
        tries[0] = -420;
        tries[1] = 420;
        for (int i = 0; i + 1 < across.length; i++) tries[i + 2] = Math.max(-420, Math.min(420, (across[i] + across[i + 1]) / 2));
        double best = -1, at = 0;
        for (double m : tries) {
            double gap = 1e9;
            for (double s : across) gap = Math.min(gap, Math.abs(m - s));
            if (gap > best) {
                best = gap;
                at = m;
            }
        }
        return new double[]{Math.cos(turn), Math.sin(turn), at, best};
    }

    /** Where a basin's middle lies: out from one landing spot by its radius, so the spot is on its rim. */
    public static double[] basinMiddle(long seed, double wide, double turn) {
        int[] spot = LANDING[(int) Math.floorMod(StampField.mix(seed ^ 0x2545F4914F6CDD1DL), LANDING.length)];
        return new double[]{spot[0] + Math.cos(turn) * wide / 2, spot[1] + Math.sin(turn) * wide / 2};
    }

    /** Where this form is best seen, for looking at: the middle of its line nearest the planet's middle, a basin's middle, or the first landing spot. */
    public int[] showcase(long seed) {
        if (kind.line()) {
            double[] l = line(c);
            return new int[]{(int) (-l[1] * l[2]), (int) (l[0] * l[2])};
        }
        if (kind == Kind.BASIN) {
            double[] mid = basinMiddle(seed, a, c);
            return new int[]{(int) mid[0], (int) mid[1]};
        }
        return new int[]{LANDING[0][0] + 120, LANDING[0][1] + 120};
    }

    /** How near x, z is to a landing spot, as 0 within {@link #CALM_IN} and 1 beyond {@link #CALM_OUT}. */
    static double calm(double x, double z) {
        double near = 1e9;
        for (int[] s : LANDING) {
            double dx = x - s[0], dz = z - s[1];
            near = Math.min(near, dx * dx + dz * dz);
        }
        return StampShapes.step(CALM_IN, CALM_OUT, Math.sqrt(near));
    }

    // ---- the shapes --------------------------------------------------------------------------------------------

    /**
     * The ground at x, z with this form worked in.
     *
     * @param wx   x as the land's warp bends it
     * @param wz   z, likewise
     * @param h    the ground there before the form
     */
    double apply(Land land, double x, double z, double wx, double wz, double h) {
        return switch (kind) {
            case PLAIN -> h;
            case CONTINENTS -> continents(land, x, z, h);
            case RIFT -> rift(land, x, z, h);
            case BASIN -> basin(land, x, z, h);
            case SHELVES -> shelves(land, x, z, h);
            case SPINE -> spine(land, x, z, h);
            case SINKS -> sinks(land, x, z, h);
            case NEEDLES -> needles(land, x, z, h);
            case MAZE -> maze(land, x, z, wx, wz, h);
        };
    }

    /** The lowest it can make the ground, given the land's own lowest. */
    double min(Land land, double low) {
        return switch (kind) {
            case PLAIN -> low;
            case CONTINENTS -> Math.max(FLOOR, Math.min(low, a - b - 0.3 * (land.high() - land.low()) - land.hills()));
            case RIFT -> Math.max(FLOOR, Math.min(low, land.mid() - a - 0.1 * (land.mid() - land.low() + land.hills()) - 6));
            case BASIN -> Math.max(FLOOR, Math.min(low, land.mid() - b - 0.4 * (land.high() - land.low()) - land.hills()));
            case SHELVES, SPINE -> low;
            case SINKS -> Math.max(FLOOR, Math.min(low, low - 2 * a * b * 1.35));
            case NEEDLES -> Math.max(FLOOR, Math.min(low, land.mid() - 14 - 0.4 * (land.mid() - land.low()) - land.hills()));
            case MAZE -> Math.max(FLOOR, low - a - 2);
        };
    }

    /** The highest it can make the ground, given the land's own highest. */
    double max(Land land, double high) {
        return switch (kind) {
            case PLAIN, SINKS -> high;
            case CONTINENTS -> Math.min(ROOF, Math.max(high, a + 4 + (high - land.low() + land.hills())));
            case RIFT -> high;
            case BASIN -> Math.min(ROOF, high + 0.5 * b);
            case SHELVES -> Math.min(ROOF, high + Math.abs(a));
            case SPINE -> Math.min(ROOF, high + a);
            case NEEDLES -> Math.min(ROOF, Math.max(high, land.mid() + 0.4 * (land.high() - land.mid()) + land.hills() + a * 1.25));
            case MAZE -> high;
        };
    }

    private static double clamp(double h) {
        return Math.max(FLOOR, Math.min(ROOF, h));
    }

    /** Landmasses where a broad noise is over the cut, one of them always holding all three landing spots. */
    private double continents(Land land, double x, double z, double h) {
        double sea = a, deep = b, cut = c;
        double m = land.noise(20, x / 640, z / 640) * 0.72 + land.noise(21, x / 260, z / 260) * 0.28;
        // One landmass runs through the landing spots, so a team that lands apart can walk to each other.
        double spine = Math.min(segment(x, z, LANDING[2], LANDING[0]), segment(x, z, LANDING[0], LANDING[1]));
        m += 0.75 * (1 - StampShapes.step(140, 320, spine));
        double s = m - cut;
        double shore = StampShapes.step(-0.04, 0.1, s), shelf = StampShapes.step(-0.22, -0.06, s);
        double dry = sea + 3 + (h - (land.low() - land.hills())) * 0.85;
        double open = sea - deep + (h - land.mid()) * 0.3, edge = sea - 5 + (h - land.mid()) * 0.05;
        double wet = open + (edge - open) * shelf;
        return clamp(wet + (dry - wet) * shore);
    }

    /** How far x, z is from the segment from p to q. */
    private static double segment(double x, double z, int[] p, int[] q) {
        double dx = q[0] - p[0], dz = q[1] - p[1], t = ((x - p[0]) * dx + (z - p[1]) * dz) / (dx * dx + dz * dz);
        t = Math.max(0, Math.min(1, t));
        return Math.hypot(x - p[0] - t * dx, z - p[1] - t * dz);
    }

    /** Across and along the form's line at x, z, with its wander worked in: {across, along}. */
    private double[] onLine(Land land, double x, double z, int channel) {
        double[] l = line(c);
        double along = x * l[0] + z * l[1], across = x * -l[1] + z * l[0] - l[2];
        across -= WANDER * land.noise(channel, along / 420, 0.37);
        return new double[]{across, along};
    }

    /** A canyon with a flat floor and steep walls, and narrow gullies cut back into its rims. */
    private double rift(Land land, double x, double z, double h) {
        double[] p = onLine(land, x, z, 22);
        double half = b / 2, d = Math.abs(p[0]), wall = 8 + a * 0.12;
        if (d > half + wall + 80) return h;
        double floor = Math.max(FLOOR + 4, land.mid() - a) + (h - land.mid()) * 0.08;
        double in = 1 - StampShapes.step(half - wall, half + wall * 0.4, d);
        // Gullies: where a noise along the rift crosses nothing, a notch runs back from the rim and climbs out.
        double g = Math.max(0, 1 - 10 * Math.abs(land.noise(23, p[1] / 150, p[0] > 0 ? 3.1 : 5.3)));
        double reach = 40 + 40 * g, out = (d - half) / reach;
        if (g > 0 && out > -0.2 && out < 1) in = Math.max(in, StampShapes.smooth(g * 1.6) * (1 - StampShapes.smooth(out)) * 0.9);
        return clamp(h + (floor - h) * in);
    }

    /** A round crater: a steep inner wall, a rim range standing over the land, a sunken floor with a rise in its middle. */
    private double basin(Land land, double x, double z, double h) {
        double[] mid = basinMiddle(land.seed(), a, c);
        double radius = a / 2, dx = x - mid[0], dz = z - mid[1];
        double r0 = Math.sqrt(dx * dx + dz * dz);
        if (r0 > radius * 1.7) return h;
        double r = r0 * (1 + 0.05 * land.noise(24, dx / 130, dz / 130));
        double rim = 0.5 * b, wall = 26 + 0.25 * (b + rim), outer = radius * 0.55;
        double bump = r < radius ? 1 : 1 - StampShapes.smooth((r - radius) / outer);
        double floor = Math.max(FLOOR + 4, land.mid() - b) + (h - land.mid()) * 0.35;
        floor += 0.6 * b * (1 - StampShapes.smooth(r / (radius * 0.2)));
        double in = 1 - StampShapes.smooth((r - (radius - wall)) / wall);
        double up = h + rim * bump;
        return clamp(up + (floor - up) * in);
    }

    /** A high tableland and a lowland, split by one escarpment that wanders across the map, here and there broken by a ramp. */
    private double shelves(Land land, double x, double z, double h) {
        double[] p = onLine(land, x, z, 25);
        double side = b >= 0 ? p[0] : -p[0];
        // Mostly a cliff; where a noise along it runs high, a ramp a walker can climb.
        double ramp = StampShapes.step(0.25, 0.6, land.noise(26, p[1] / 160, 1.9));
        double w = 7 + (a * 1.6) * ramp;
        double up = StampShapes.step(-w / 2, w / 2, side);
        return clamp(h + a * up);
    }

    /** A chain of peaks along one line, with two or three low passes through it. */
    private double spine(Land land, double x, double z, double h) {
        double[] p = onLine(land, x, z, 27);
        double half = b / 2, d = Math.abs(p[0]);
        if (d >= half) return h;
        double k = 1 - d / half;
        double crest = 0.72 + 0.28 * land.noise(28, p[1] / 55, p[0] / 55);
        double ridge = a * Math.pow(StampShapes.smooth(k), 1.4) * crest;
        int passes = 2 + (int) Math.floorMod(StampField.mix(land.seed() ^ 0x3C6EF372FE94F82BL), 2);
        double gap = 1;
        for (int i = 0; i < passes; i++) {
            double at = -700 + 1400.0 * (i + 0.5) / passes + 90 * (StampField.unit(StampField.mix(land.seed() + i * 0x9E3779B97F4A7C15L)) - 0.5);
            gap = Math.min(gap, StampShapes.step(26, 95, Math.abs(p[1] - at)));
        }
        return clamp(h + ridge * (0.1 + 0.9 * gap));
    }

    /** Round pits, steep-walled, one at most to a cell, none near a landing spot. The deepest reach under the sea and hold water. */
    private double sinks(Land land, double x, double z, double h) {
        double level = land.mid() + (h - land.mid()) * 0.7;
        double cell = Math.max(56, a * 4.6);
        long cx = (long) Math.floor(x / cell), cz = (long) Math.floor(z / cell);
        long k = StampField.mix(land.seed() ^ 0x7137449123EF65CDL ^ StampField.mix(cx * 0x632BE59BD9B4E019L + cz * 0x85157AF5L));
        if (StampField.unit(k) > 0.7) return level;
        double r = a * (0.65 + 0.7 * StampField.unit(StampField.mix(k + 1)));
        double room = cell / 2 - r - 2;
        double px = (cx + 0.5) * cell + room * (2 * StampField.unit(StampField.mix(k + 2)) - 1);
        double pz = (cz + 0.5) * cell + room * (2 * StampField.unit(StampField.mix(k + 3)) - 1);
        double calm = calm(px, pz);
        if (calm <= 0) return level;
        double dx = x - px, dz = z - pz, d = Math.sqrt(dx * dx + dz * dz);
        if (d >= r * 1.25) return level;
        double turn = Math.atan2(dz, dx), phase = StampField.unit(StampField.mix(k + 4)) * 6.283;
        double edge = r * (1 + 0.1 * Math.sin(3 * turn + phase) + 0.06 * Math.sin(5 * turn + 2 * phase));
        double depth = 2 * r * b * calm;
        boolean wet = c > Dressing.NO_SEA && StampField.unit(StampField.mix(k + 5)) < 0.4;
        double bottom = wet ? Math.min(level - depth, c - 5) : level - depth;
        double t = d / edge;
        // Sheer walls, a rounded lip and a bowl of a floor.
        double in = 1 - StampShapes.step(0.78, 1.0, t);
        double lip = 0.12 * r * StampShapes.step(1.0, 1.25, 2.25 - t) * (1 - in);
        double floor = bottom + depth * 0.18 * t * t;
        return clamp(level + (floor - level) * in - lip * 0.2);
    }

    /** Flat-topped towers, one at most to a cell, in clusters, over a floor sunk below the land; none near a landing spot. */
    private double needles(Land land, double x, double z, double h) {
        double floor = land.mid() - 14 + (h - land.mid()) * 0.4;
        double cell = Math.max(2.6 * b + 10, c);
        long cx = (long) Math.floor(x / cell), cz = (long) Math.floor(z / cell);
        long k = StampField.mix(land.seed() ^ 0x59F111F13956C25BL ^ StampField.mix(cx * 0x632BE59BD9B4E019L + cz * 0x85157AF5L));
        double px0 = (cx + 0.5) * cell, pz0 = (cz + 0.5) * cell;
        double dense = 0.35 + 0.55 * StampShapes.step(-0.35, 0.35, land.noise(29, px0 / 300, pz0 / 300));
        if (StampField.unit(k) > dense) return floor;
        double r = b * (0.7 + 0.6 * StampField.unit(StampField.mix(k + 1)));
        double room = cell / 2 - r - 3;
        double px = px0 + room * (2 * StampField.unit(StampField.mix(k + 2)) - 1);
        double pz = pz0 + room * (2 * StampField.unit(StampField.mix(k + 3)) - 1);
        if (calm(px, pz) < 1) return floor;
        double dx = x - px, dz = z - pz, d = Math.sqrt(dx * dx + dz * dz);
        if (d >= r + 7) return floor;
        double tall = a * (0.5 + 0.75 * StampField.unit(StampField.mix(k + 4)));
        double top = floor + tall + 2 * (StampField.unit(StampField.mix(k + 5)) - 0.5);
        double turn = Math.atan2(dz, dx), phase = StampField.unit(StampField.mix(k + 6)) * 6.283;
        double edge = r * (1 + 0.12 * Math.sin(4 * turn + phase));
        double body = 1 - StampShapes.step(edge - 1.2, edge + 0.6, d);
        double scree = (1 - StampShapes.step(edge, edge + 7, d)) * 0.16 * tall;
        return clamp(Math.max(floor + scree, floor + (top - floor) * body));
    }

    /** Level upland cut by narrow slots that wind and break off, so the land between them joins up and their ends ramp down into them. */
    private double maze(Land land, double x, double z, double wx, double wz, double h) {
        double up = land.mid() + (h - land.mid()) * 0.3;
        double n = land.noise(20, wx / c, wz / c);
        // Near nothing, a noise climbs about 1.2 for each of its own widths: so half a slot is this much of it.
        double half = (b / 2) * 1.2 / c;
        double across = Math.abs(n) / half;
        if (across >= 1.2) return up;
        double open = StampShapes.step(-0.3, 0.02, land.noise(21, x / (c * 1.4), z / (c * 1.4)));
        double deep = a * open * calm(x, z);
        if (deep <= 0) return up;
        double in = 1 - StampShapes.step(0.8, 1.15, across);
        return clamp(up - deep * in);
    }
}
