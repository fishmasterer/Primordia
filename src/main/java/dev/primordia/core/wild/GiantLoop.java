package dev.primordia.core.wild;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.terrain.Ground;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The way a planet's roaming giant walks (docs/generated-planets.md, "Life in grades"): a closed line round part of the
 * map, a day to a lap, worked out from the recipe. Where the giant is follows from the time alone, so it is a number
 * until somebody is near. The line bends round held ground: the pads, the finds and a people's places, and whatever
 * claims and colonies there are, which the caller gives.
 *
 * <p>The line is a distance from its middle for each direction, so that bending it can't make it cross itself.
 */
public final class GiantLoop {
    /** How long the line is before it bends, in blocks. */
    public static final int SHORTEST = 1200, LONGEST = 2000;
    /** Ticks to a lap. */
    public static final int LAP = 24_000;
    /** Somebody this near sees the giant itself, and past {@link #GONE} from everybody it is a number again. */
    public static final int NEAR = 128, GONE = 160;
    /** How far from its line a fight may lead it. */
    public static final int LEASH = 48;
    /** Killed, another walks the line after this many dawns. */
    public static final int DAWNS = 10;
    /** The free ground it leaves between its line and held ground. */
    static final int MARGIN = 12;
    /** Blocks between two of its prints. */
    static final int STRIDE = 5;
    private static final int POINTS = 256, MIDDLES = 16, FROM_MIDDLE = 350;

    /** A round piece of ground it keeps out of. */
    public record Held(int x, int z, int radius) {}

    /** A spot on the line. {@code dx, dz} is the way it is walking, one block long. */
    public record Spot(double x, double z, double dx, double dz) {}

    private final double[] xs = new double[POINTS], zs = new double[POINTS], upTo = new double[POINTS + 1];
    private final double phase;
    private final List<Held> held;

    /** The line with nothing on the planet but what its recipe put there. Its tracks lie along this one. */
    public static GiantLoop of(PlanetRecipe planet) {
        return of(planet, List.of());
    }

    /** @param more what people hold there now */
    public static GiantLoop of(PlanetRecipe planet, List<Held> more) {
        return new GiantLoop(planet, more);
    }

    /** What the recipe itself holds: its pads, its finds and its people's places. */
    static List<Held> own(PlanetRecipe planet) {
        List<Held> out = new ArrayList<>();
        for (var pad : planet.script().pads()) out.add(new Held(pad.x(), pad.z(), pad.radius()));
        for (Site s : planet.sites()) out.add(new Held(s.x(), s.z(), s.kind().radius));
        planet.character().people().ifPresent(people -> {
            for (PlanetCharacter.Place p : people.places()) out.add(new Held(p.x(), p.z(), p.size()));
        });
        return out;
    }

    private GiantLoop(PlanetRecipe planet, List<Held> more) {
        SplittableRandom r = new SplittableRandom(planet.seed() ^ 0x3956C25BF348B538L);
        double length = SHORTEST + r.nextDouble() * (LONGEST - SHORTEST);
        double[] wave = new double[6];
        for (int i = 0; i < 3; i++) {
            wave[i * 2] = 0.1 * r.nextDouble();
            wave[i * 2 + 1] = r.nextDouble() * 2 * Math.PI;
        }
        double[] out = new double[POINTS];
        double round = 0;
        for (int i = 0; i < POINTS; i++) {
            out[i] = 1;
            for (int w = 0; w < 3; w++) out[i] += wave[w * 2] * StrictMath.cos((w + 2) * angle(i) + wave[w * 2 + 1]);
        }
        for (int i = 0; i < POINTS; i++) {
            double a = out[i], b = out[(i + 1) % POINTS];
            round += Math.sqrt(a * a + b * b - 2 * a * b * StrictMath.cos(angle(1)));
        }
        for (int i = 0; i < POINTS; i++) out[i] *= length / round;

        // Where most of it is dry. What people hold plays no part, or a claim would send it to another part of the map.
        double[] middle = middle(planet, r, out);
        phase = r.nextDouble();
        held = new ArrayList<>(own(planet));
        held.addAll(more);
        bend(out, middle);
        for (int i = 0; i < POINTS; i++) {
            xs[i] = middle[0] + StrictMath.cos(angle(i)) * out[i];
            zs[i] = middle[1] + StrictMath.sin(angle(i)) * out[i];
        }
        for (int i = 0; i < POINTS; i++) upTo[i + 1] = upTo[i] + Math.hypot(xs[(i + 1) % POINTS] - xs[i], zs[(i + 1) % POINTS] - zs[i]);
    }

    private static double angle(int i) {
        return i * 2 * Math.PI / POINTS;
    }

    private static double[] middle(PlanetRecipe planet, SplittableRandom r, double[] out) {
        boolean fluid = !planet.fluid().equals("minecraft:air") && planet.script().land() != null;
        Ground ground = fluid ? new Ground(planet.script()) : null;
        double[] best = null;
        int most = -1;
        for (int m = 0; m < MIDDLES; m++) {
            double a = r.nextDouble() * 2 * Math.PI, far = r.nextDouble() * FROM_MIDDLE;
            double[] at = {StrictMath.cos(a) * far, StrictMath.sin(a) * far};
            int dry = 0;
            for (int i = 0; fluid && i < POINTS; i += 8)
                if (ground.height((int) (at[0] + StrictMath.cos(angle(i)) * out[i]), (int) (at[1] + StrictMath.sin(angle(i)) * out[i])) > planet.seaLevel()) dry++;
            if (dry > most) {
                most = dry;
                best = at;
            }
        }
        return best;
    }

    // ---- round held ground ------------------------------------------------------------------------------------

    /** Moves each point of the line that lies on held ground along its direction to the near side of it or the far side. */
    private void bend(double[] out, double[] middle) {
        List<List<Held>> lumps = lumps(held);
        double usual = 0;
        for (double d : out) usual += d / POINTS;
        // One side for the whole of a lump, or the line would cut through it to change sides.
        boolean[] outside = new boolean[lumps.size()];
        for (int k = 0; k < outside.length; k++) {
            double near = Double.MAX_VALUE, far = 0;
            for (Held h : lumps.get(k)) {
                double d = Math.hypot(h.x() - middle[0], h.z() - middle[1]);
                near = Math.min(near, d - h.radius() - MARGIN);
                far = Math.max(far, d + h.radius() + MARGIN);
            }
            outside[k] = near < 60 || (near + far) / 2 < usual;
        }
        for (int i = 0; i < POINTS; i++) {
            double cos = StrictMath.cos(angle(i)), sin = StrictMath.sin(angle(i));
            double[][] on = new double[lumps.size()][];
            double last = 0;
            for (int k = 0; k < on.length; k++) {
                on[k] = across(lumps.get(k), middle, cos, sin);
                if (on[k] != null) last = Math.max(last, on[k][1]);
            }
            boolean[] been = new boolean[on.length];
            for (int k = 0; k < on.length; k++) {
                if (on[k] == null || out[i] <= on[k][0] || out[i] >= on[k][1]) continue;
                if (been[k]) { // two lumps send it to and fro: past them all
                    out[i] = last;
                    break;
                }
                been[k] = true;
                out[i] = outside[k] ? on[k][1] : on[k][0];
                k = -1; // it may have come out on another
            }
        }
    }

    /** From where to where a direction crosses a lump, or null. */
    private static double[] across(List<Held> lump, double[] middle, double cos, double sin) {
        double from = Double.MAX_VALUE, to = -1;
        for (Held h : lump) {
            double x = h.x() - middle[0], z = h.z() - middle[1], along = x * cos + z * sin, off = x * sin - z * cos, r = h.radius() + MARGIN;
            if (Math.abs(off) >= r) continue;
            double half = Math.sqrt(r * r - off * off);
            if (along + half <= 0) continue;
            from = Math.min(from, along - half);
            to = Math.max(to, along + half);
        }
        return to < 0 ? null : new double[]{from, to};
    }

    /** Held ground sorted into lumps with no way through between their pieces. */
    private static List<List<Held>> lumps(List<Held> held) {
        List<List<Held>> out = new ArrayList<>();
        List<Held> left = new ArrayList<>(held);
        while (!left.isEmpty()) {
            List<Held> lump = new ArrayList<>(List.of(left.remove(left.size() - 1)));
            for (int i = 0; i < lump.size(); i++) {
                Held a = lump.get(i);
                for (var it = left.iterator(); it.hasNext(); ) {
                    Held b = it.next();
                    if (Math.hypot(a.x() - b.x(), a.z() - b.z()) >= a.radius() + b.radius() + 2 * MARGIN) continue;
                    lump.add(b);
                    it.remove();
                }
            }
            out.add(lump);
        }
        return out;
    }

    // ---- where it is ------------------------------------------------------------------------------------------

    public double length() {
        return upTo[POINTS];
    }

    /** How far round the line it is at a game time. */
    public double along(long time) {
        return wrap((phase + Math.floorMod(time, (long) LAP) / (double) LAP) * length());
    }

    private double wrap(double along) {
        double l = length();
        return ((along % l) + l) % l;
    }

    /** How much further round {@code to} is than {@code from}, the short way: below zero when it is behind. */
    public double ahead(double from, double to) {
        double d = wrap(to - from);
        return d > length() / 2 ? d - length() : d;
    }

    /** The spot this far round the line. */
    public Spot at(double along) {
        double s = wrap(along);
        int lo = 0, hi = POINTS - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (upTo[mid] <= s) lo = mid;
            else hi = mid - 1;
        }
        int next = (lo + 1) % POINTS;
        double step = Math.max(1e-6, upTo[lo + 1] - upTo[lo]), t = Math.min(1, (s - upTo[lo]) / step);
        double dx = (xs[next] - xs[lo]) / step, dz = (zs[next] - zs[lo]) / step;
        return new Spot(xs[lo] + (xs[next] - xs[lo]) * t, zs[lo] + (zs[next] - zs[lo]) * t, dx, dz);
    }

    /** How far round the line its nearest spot to a place is. */
    public double nearest(double x, double z) {
        double best = Double.MAX_VALUE, at = 0;
        for (int i = 0; i < POINTS; i++) {
            int next = (i + 1) % POINTS;
            double dx = xs[next] - xs[i], dz = zs[next] - zs[i], l2 = Math.max(1e-9, dx * dx + dz * dz);
            double t = Math.max(0, Math.min(1, ((x - xs[i]) * dx + (z - zs[i]) * dz) / l2));
            double d = Math.hypot(xs[i] + dx * t - x, zs[i] + dz * t - z);
            if (d < best) {
                best = d;
                at = upTo[i] + t * (upTo[i + 1] - upTo[i]);
            }
        }
        return at;
    }

    /** How far a place is from the line. */
    public double from(double x, double z) {
        Spot s = at(nearest(x, z));
        return Math.hypot(s.x() - x, s.z() - z);
    }

    /** Whether a place is on ground it keeps out of, or within {@code more} blocks of some. */
    public boolean held(double x, double z, double more) {
        for (Held h : held) if (Math.hypot(h.x() + 0.5 - x, h.z() + 0.5 - z) <= h.radius() + more) return true;
        return false;
    }

    /** Whether a giant walks the line today, the last one having fallen on {@code fell} (below zero for never). */
    public static boolean walks(long fell, long today) {
        return fell < 0 || today - fell >= DAWNS || today < fell;
    }

    private record Key(long seed, List<Site> sites, java.util.Optional<PlanetCharacter.People> people) {}

    /** The prints of the last few planets asked for: a planet's chunks are dressed one by one, on several threads. */
    private static final java.util.Map<Key, java.util.Map<Long, List<int[]>>> TRACKS = new java.util.LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Key, java.util.Map<Long, List<int[]>>> e) {
            return size() > 8;
        }
    };

    /** The {x, z} of each block of a chunk that a planet's giant has pressed down. None where no giant roams. */
    public static List<int[]> tracks(PlanetRecipe planet, int chunkX, int chunkZ) {
        if (!planet.character().giant() || PlanetNatives.giant(planet).isEmpty()) return List.of();
        java.util.Map<Long, List<int[]>> all;
        synchronized (TRACKS) {
            all = TRACKS.computeIfAbsent(new Key(planet.seed(), planet.sites(), planet.character().people()), k -> {
                java.util.Map<Long, List<int[]>> out = new java.util.HashMap<>();
                for (int[] p : of(planet).prints()) out.computeIfAbsent(chunk(p[0] >> 4, p[1] >> 4), c -> new ArrayList<>()).add(p);
                return out;
            });
        }
        return all.getOrDefault(chunk(chunkX, chunkZ), List.of());
    }

    private static long chunk(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Its prints: the {x, z} of each block it has pressed down, left foot and right, all the way round. */
    List<int[]> prints() {
        List<int[]> out = new ArrayList<>();
        int steps = (int) (length() / STRIDE);
        for (int i = 0; i < steps; i++) {
            Spot s = at(i * length() / steps);
            double side = (i & 1) == 0 ? 1.6 : -1.6;
            int x = (int) Math.floor(s.x() - s.dz() * side), z = (int) Math.floor(s.z() + s.dx() * side);
            for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) out.add(new int[]{x + dx, z + dz});
        }
        return out;
    }
}
