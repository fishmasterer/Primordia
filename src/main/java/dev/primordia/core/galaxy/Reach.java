package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * The stars past the galaxy's core (docs/big-galaxy.md). The plane is cut into square sectors, taken in order of how far
 * out they are, and {@link #SHELL} sectors one after another are a shell. A shell is worked out from the world seed, its
 * number and the stars before it, never from how many shells there are. So a galaxy given more shells later keeps every
 * star it had, at the address it had. {@code GalaxyTests} holds a fingerprint of this too.
 */
final class Reach {
    private Reach() {}

    /** The most stars a galaxy is asked for. */
    static final int MOST = 100_000;
    static final int SHELL = 64;
    private static final double SECTOR = 64;
    /** Spots tried in each sector, and how likely each is to be kept between the arms and at an arm's middle. */
    private static final int TRIES = 22;
    private static final double BETWEEN = 0.27, ARM = 0.66, ARM_WIDE = 0.6;
    /** One pair of black holes for about this many stars, as in the core. */
    private static final int HOLES = 60;

    /** @param from the address of each shell's first star, and after the last shell the number of stars */
    record Made(List<Star> stars, List<Integer> from) {}

    private record Spot(double x, double y) {}

    /** The core's stars and the Reach's after them: at least this many shells, and more until there are {@code wanted} stars. */
    static Made of(long seed, Galaxy core, int shells, int wanted) {
        List<Star> out = new ArrayList<>(core.stars());
        Map<Long, List<Spot>> taken = new HashMap<>();
        Set<String> names = new HashSet<>();
        int turn = 0, living = 0;
        for (Star s : out) {
            taken.computeIfAbsent(key(cell(s.x()), cell(s.y())), k -> new ArrayList<>(2)).add(new Spot(s.x(), s.y()));
            names.add(s.name());
            turn += s.planets().size();
            if (s.turn() >= 0) living += living(s.planets());
        }
        wanted = Math.min(MOST, wanted);
        int made = 0;
        List<Integer> from = new ArrayList<>(List.of(out.size()));
        Sectors sectors = new Sectors(core.radius());
        for (; made < shells || out.size() < wanted; made++) {
            SplittableRandom r = new SplittableRandom((seed ^ 0x510E527FADE682D1L) + made * 0x9E3779B97F4A7C15L);
            List<Spot> at = new ArrayList<>();
            for (int i = 0; i < SHELL; i++) {
                int[] sector = sectors.get(made * SHELL + i);
                for (int t = 0; t < TRIES; t++) {
                    double x = (sector[0] + r.nextDouble()) * SECTOR, y = (sector[1] + r.nextDouble()) * SECTOR, keep = r.nextDouble();
                    if (Math.sqrt(x * x + y * y) < core.radius() || keep >= share(x, y, core.radius()) || !free(taken, x, y)) continue;
                    Spot s = new Spot(x, y);
                    taken.computeIfAbsent(key(cell(x), cell(y)), k -> new ArrayList<>(2)).add(s);
                    at.add(s);
                }
            }
            int n = at.size(), first = out.size();
            Star.Kind[] kind = new Star.Kind[n];
            int[] link = new int[n];
            Arrays.fill(link, -1);
            for (int pair = 0; pair < n / HOLES; pair++) {
                int a = free(r, kind), b = free(r, kind);
                kind[a] = kind[b] = Star.Kind.BLACK_HOLE;
                link[a] = first + b;
                link[b] = first + a;
            }
            for (int i = 0; i < n; i++) {
                if (kind[i] == null) kind[i] = Galaxy.kind(r);
                String name = StarNames.two(r);
                while (!names.add(name)) name = StarNames.two(r);
                List<Star.Stub> planets = kind[i] == Star.Kind.BLACK_HOLE || kind[i] == Star.Kind.YOUNG ? List.of() : Galaxy.planets(r);
                boolean none = planets.isEmpty();
                out.add(new Star(first + i, at.get(i).x(), at.get(i).y(), name, kind[i], Star.Role.NONE, link[i], planets, none ? -1 : turn, none ? -1 : living));
                turn += planets.size();
                living += living(planets);
            }
            from.add(out.size());
        }
        return new Made(out, from);
    }

    private static int living(List<Star.Stub> planets) {
        return (int) planets.stream().filter(p -> PlanetLives.alive(p.seed())).count();
    }

    /** A star of the shell that isn't a black hole yet. */
    private static int free(SplittableRandom r, Star.Kind[] kind) {
        while (true) {
            int i = r.nextInt(kind.length);
            if (kind[i] == null) {
                kind[i] = Star.Kind.BLACK_HOLE;
                return i;
            }
        }
    }

    /** How likely a spot is to be kept. The arms go on from the core's, opening wider the further out they are. */
    private static double share(double x, double y, double radius) {
        double out = Math.sqrt(x * x + y * y) / radius;
        double a = StrictMath.atan2(y, x) - Galaxy.TWIST * (1 + StrictMath.log(out)), apart = 2 * Math.PI / Galaxy.ARMS;
        double off = Math.abs(a / apart - Math.rint(a / apart)) * apart / ARM_WIDE; // from the middle of the nearest arm
        double k = off >= 1 ? 0 : 1 - off * off;
        return BETWEEN + ARM * k * k;
    }

    // ---- no two too close -------------------------------------------------------------------------------------

    private static int cell(double at) {
        return (int) Math.floor(at / Galaxy.SPACING);
    }

    private static long key(int cx, int cy) {
        return (long) cx << 32 | cy & 0xFFFFFFFFL;
    }

    private static boolean free(Map<Long, List<Spot>> taken, double x, double y) {
        int cx = cell(x), cy = cell(y);
        for (int i = cx - 1; i <= cx + 1; i++) for (int j = cy - 1; j <= cy + 1; j++)
            for (Spot s : taken.getOrDefault(key(i, j), List.of()))
                if (Math.sqrt((s.x() - x) * (s.x() - x) + (s.y() - y) * (s.y() - y)) < Galaxy.SPACING) return false;
        return true;
    }

    // ---- the sectors ------------------------------------------------------------------------------------------

    /** The sectors with some of the Reach in them, nearest the centre first. */
    private static final class Sectors {
        private static final double RING = 256;
        private final double radius;
        private final List<int[]> order = new ArrayList<>();
        private int rings;

        Sectors(double radius) {
            this.radius = radius;
        }

        int[] get(int i) {
            while (order.size() <= i) ring();
            return order.get(i);
        }

        /** The next lot: the sectors whose middles are in the next ring of this width, sorted. */
        private void ring() {
            double in = rings * RING, to = ++rings * RING;
            int most = (int) (to / SECTOR) + 1;
            List<int[]> lot = new ArrayList<>();
            for (int i = -most; i <= most; i++) for (int j = -most; j <= most; j++) {
                double d = Math.sqrt(far(i, j)) / 2 * SECTOR;
                double corner = Math.sqrt(Math.pow(Math.max(Math.abs(i), Math.abs(i + 1)), 2) + Math.pow(Math.max(Math.abs(j), Math.abs(j + 1)), 2)) * SECTOR;
                if (d >= in && d < to && corner > radius) lot.add(new int[]{i, j});
            }
            lot.sort(Comparator.comparingLong((int[] s) -> far(s[0], s[1])).thenComparingInt(s -> s[0]).thenComparingInt(s -> s[1]));
            order.addAll(lot);
        }

        /** Its middle's distance from the centre, twice over and squared: a whole number, so the order is the same everywhere. */
        private static long far(int i, int j) {
            return (2L * i + 1) * (2L * i + 1) + (2L * j + 1) * (2L * j + 1);
        }
    }
}
