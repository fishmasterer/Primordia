package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;

/**
 * The galaxy: a spiral disc of stars worked out from the world seed. Nothing here is saved, so the same seed and size
 * must always give the same stars at the same addresses. {@code GalaxyTests} holds a fingerprint of one galaxy: if a
 * change here moves it, every world's charted stars would point somewhere else.
 *
 * <p>The disc grows with the number of stars, so stars are as far apart, and a drive reaches as many, at every size.
 */
public final class Galaxy {
    public static final int MIN_SIZE = 100, DEFAULT_SIZE = 300, MAX_SIZE = 1000;
    /** No two stars are closer than this. */
    public static final double SPACING = 7;
    /** The part of the disc round the centre that the Gloam hold: its inner seventh. */
    public static final double GLOAM = 1 / 7.0;
    /** How far from the home star the four empires' stars are looked for: past the Home Cluster. */
    static final double EMPIRES = 52;

    public static final int ARMS = 4;
    /** How far round an arm winds from the centre to the edge. */
    private static final double TWIST = Math.PI * 1.25;
    /** The home star's place, as a share of the way out along the first arm. */
    private static final double HOME_OUT = 2 / 3.0;

    private final int size;
    private final double radius;
    private final List<Star> stars;

    private Galaxy(int size, double radius, List<Star> stars) {
        this.size = size;
        this.radius = radius;
        this.stars = List.copyOf(stars);
    }

    public int size() { return size; }

    public double radius() { return radius; }

    /** Every star, in order of address. */
    public List<Star> stars() { return stars; }

    public Optional<Star> star(int address) {
        return address >= 0 && address < stars.size() ? Optional.of(stars.get(address)) : Optional.empty();
    }

    /** The star with this part in the story. */
    public Star role(Star.Role role) {
        return stars.get(role.ring); // the first four addresses, in the old rings' order
    }

    public Star home() { return role(Star.Role.HOME); }

    /** Each star's first place in the deal of finds, by address; worked out once. */
    private int[] deal;

    /**
     * Where a star's first planet comes in the deal of finds ({@link PlanetSites#cards}): count every planet of every
     * star nearer home, nearest first. A pilot going out from home meets planets about in this order, so the planets
     * they meet one after another are dealt cards one after another, and kinds don't come back for a while.
     */
    public synchronized int deal(Star star) {
        if (deal == null) {
            Star home = home();
            List<Star> out = new ArrayList<>(stars);
            out.sort(Comparator.comparingDouble((Star s) -> s.distance(home)).thenComparingInt(Star::address));
            int[] d = new int[stars.size()];
            int n = 0;
            for (Star s : out) {
                d[s.address()] = n;
                n += s.planets().size();
            }
            deal = d;
        }
        return deal[star.address()];
    }


    public Star centre() { return role(Star.Role.CENTRE); }

    /** Whether the Gloam hold this star. */
    public boolean gloam(Star s) {
        return s.distance(centre()) <= radius * GLOAM;
    }

    public static Galaxy generate(long seed, int wanted) {
        int size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, wanted));
        double radius = 200 * Math.sqrt(size / 300.0);
        SplittableRandom r = new SplittableRandom(seed ^ 0x6A09E667F3BCC909L);

        // Where they are: the centre, the Home Cluster at its fixed place, then the rest along the arms.
        List<double[]> at = new ArrayList<>();
        at.add(new double[]{0, 0});
        double homeR = radius * HOME_OUT, homeA = arm(0, HOME_OUT);
        double[] home = polar(homeR, homeA);
        at.add(home);
        at.add(plus(home, polar(DriveRange.NEAR, homeA + 0.9)));
        at.add(plus(home, polar(DriveRange.FAR, homeA - 1.4)));
        // The way out: a star drive two always reaches from the first neighbour, on the side away from home.
        at.add(plus(at.get(2), polar(20 + r.nextDouble() * 4, homeA + 0.5 + r.nextDouble() * 0.8)));
        while (at.size() < size) {
            double[] p = place(r, radius);
            boolean free = dist(p, home) > DriveRange.FAR + 1; // the home star's two nearest neighbours stay its nearest
            for (int i = 0; free && i < at.size(); i++) free = dist(p, at.get(i)) >= SPACING;
            if (free) at.add(p);
        }

        // What they are. Black holes come first, from stars with no other part to play.
        Star.Kind[] kind = new Star.Kind[size];
        int[] link = new int[size];
        java.util.Arrays.fill(link, -1);
        kind[0] = Star.Kind.CENTRE;
        kind[1] = Star.Kind.YELLOW;
        kind[2] = Star.Kind.RED;
        kind[3] = Star.Kind.BLUE;
        for (int pair = 0; pair < Math.max(2, size / 60); pair++) {
            int a = hole(r, at, kind, radius, -1), b = hole(r, at, kind, radius, a);
            kind[a] = kind[b] = Star.Kind.BLACK_HOLE;
            link[a] = b;
            link[b] = a;
        }
        for (int i = 4; i < size; i++) {
            if (kind[i] != null) continue;
            double k = r.nextDouble();
            kind[i] = k < 0.36 ? Star.Kind.RED : k < 0.68 ? Star.Kind.YELLOW : k < 0.86 ? Star.Kind.BLUE : k < 0.94 ? Star.Kind.BINARY : Star.Kind.YOUNG;
        }

        Set<String> names = new HashSet<>();
        List<Star> stars = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String name = StarNames.make(r);
            while (!names.add(name)) name = StarNames.make(r);
            Star.Role role = Star.Role.NONE;
            for (Star.Role x : Star.Role.values()) if (x.ring == i) role = x;
            List<Star.Stub> planets = new ArrayList<>();
            if (role == Star.Role.NONE && kind[i] != Star.Kind.BLACK_HOLE && kind[i] != Star.Kind.YOUNG) {
                double k = r.nextDouble();
                int n = k < 0.08 ? 0 : k < 0.28 ? 1 : k < 0.58 ? 2 : k < 0.85 ? 3 : 4;
                for (int p = 0, orbit = 0; p < n; p++) {
                    orbit += 1 + r.nextInt(2);
                    planets.add(new Star.Stub(p, orbit, r.nextLong()));
                }
            }
            stars.add(new Star(i, at.get(i)[0], at.get(i)[1], name, kind[i], role, link[i], planets));
        }
        return new Galaxy(size, radius, stars);
    }

    /**
     * The empires' home stars: for each, the free star nearest a point just past the Home Cluster on its bearing.
     *
     * @param bearings each empire's bearing from the home star, degrees clockwise from the top, by empire id. The
     *                 Gloam aren't among them: theirs are the stars round the centre ({@link #gloam})
     * @return empire id by star address
     */
    public Map<Integer, String> empireStars(Map<String, Integer> bearings) {
        Map<Integer, String> out = new HashMap<>();
        for (var e : new TreeMap<>(bearings).entrySet()) {
            double[] p = plus(new double[]{home().x(), home().y()}, polar(EMPIRES, Math.toRadians(e.getValue() - 90)));
            stars.stream().filter(s -> s.role() == Star.Role.NONE && s.kind() != Star.Kind.BLACK_HOLE && s.kind() != Star.Kind.YOUNG
                            && !gloam(s) && !out.containsKey(s.address()))
                    .min(Comparator.comparingDouble(s -> dist(p, new double[]{s.x(), s.y()})))
                    .ifPresent(s -> out.put(s.address(), e.getKey()));
        }
        return out;
    }

    /** A star to make a black hole of: a free one, and the far end of a pair well away from the near one. */
    private static int hole(SplittableRandom r, List<double[]> at, Star.Kind[] kind, double radius, int other) {
        for (int tries = 0; ; tries++) {
            int i = 4 + r.nextInt(at.size() - 4);
            if (kind[i] != null || i == other || dist(at.get(i), at.get(0)) <= radius * GLOAM) continue;
            if (other < 0 || tries > 200 || dist(at.get(i), at.get(other)) > radius * 0.6) return i;
        }
    }

    /** The angle of an arm this share of the way out. */
    public static double arm(int arm, double out) {
        return arm * 2 * Math.PI / ARMS + out * TWIST;
    }

    /** A random spot on the disc: denser toward the centre, and three in four along an arm. */
    private static double[] place(SplittableRandom r, double radius) {
        double out = StrictMath.pow(r.nextDouble(), 1.1);
        double a = r.nextDouble() * 2 * Math.PI;
        if (r.nextDouble() < 0.75) {
            double spread = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5; // about a bell curve, -1 to 1
            a = arm(r.nextInt(ARMS), out) + spread * 0.42;
        }
        return polar(out * radius, a);
    }

    // StrictMath, so every machine gets the same last digit.
    private static double[] polar(double r, double a) {
        return new double[]{StrictMath.cos(a) * r, StrictMath.sin(a) * r};
    }

    private static double[] plus(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1]};
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]));
    }
}
