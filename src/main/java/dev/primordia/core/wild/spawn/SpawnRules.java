package dev.primordia.core.wild.spawn;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Choosing what spawns: which niches fit a column right now, how likely each is, and one weighted pick.
 *
 * <p>A pick rolls a rarity bucket first. If that bucket holds no niche that fits, it falls to the next more common
 * bucket; if none fits down to common, nothing spawns. Inside the bucket a niche is picked by weight.
 */
public final class SpawnRules {
    private SpawnRules() {}

    /** One niche checked against a column: the point it would use, or why it can't spawn. */
    public record Check(Niche niche, SpawnPoint point, String blocked) {
        public boolean fits() { return point != null; }
    }

    /** A chosen niche, its spawn point and herd size. */
    public record Pick(Niche niche, SpawnPoint point, int herd) {}

    /** Checks every niche against the column. */
    public static List<Check> check(List<Niche> niches, SpawnConditions c) {
        List<Check> out = new ArrayList<>(niches.size());
        for (Niche n : niches) out.add(check(n, c));
        return out;
    }

    public static Check check(Niche n, SpawnConditions c) {
        if (!n.times().isEmpty()) {
            if (c.time() == null) return new Check(n, null, "no day and night here");
            if (!n.times().contains(c.time())) return new Check(n, null, "wrong time (" + ids(n.times()) + ")");
        }
        if (!n.weather().isEmpty()) {
            boolean ok = false;
            for (Weather w : n.weather()) ok |= c.weather().satisfies(w);
            if (!ok) return new Check(n, null, "wrong weather (" + ids(n.weather()) + ")");
        }
        String reason = "no " + n.context().id() + " spot here";
        for (SpawnPoint p : c.points()) {
            if (p.context() != n.context()) continue;
            String why = blocked(n.where(), p);
            if (why == null) return new Check(n, p, null);
            reason = why;
        }
        return new Check(n, null, reason);
    }

    /** Why a point fails a niche's where-conditions, or null if it fits. */
    public static String blocked(Niche.Where w, SpawnPoint p) {
        if (w.sky() != null && w.sky() != p.sky()) return w.sky() ? "needs open sky" : "needs cover from the sky";
        if (w.minY() != null && p.y() < w.minY()) return "too low (needs y " + w.minY() + " or above)";
        if (w.maxY() != null && p.y() > w.maxY()) return "too high (needs y " + w.maxY() + " or below)";
        if (w.minLight() != null && p.light() < w.minLight()) return "too dark";
        if (w.maxLight() != null && p.light() > w.maxLight()) return "too bright";
        if (!w.on().isEmpty() && w.on().stream().noneMatch(p.ground())) return "wrong ground";
        for (String b : w.nearBlocks()) if (!p.nearBlock().test(b)) return "no " + b + " nearby";
        if (w.nearFluid() != null && !p.nearFluid().test(w.nearFluid())) return "no " + w.nearFluid() + " nearby";
        if (p.depth() < w.minDepth()) return p.context() == Niche.Context.CAVE ? "roof too low" : "water too shallow";
        if (w.perch() && !p.perch()) return "no perch";
        return null;
    }

    /**
     * The chance (0 to 1) that a pass in this column picks each fitting niche, given the bucket odds. Chances add
     * up to 1 when a common niche fits, less when only rarer ones do.
     */
    public static Map<Niche, Double> chances(List<Check> checks, BucketOdds odds) {
        Map<Niche.Bucket, List<Niche>> byBucket = byBucket(checks);
        Map<Niche, Double> out = new LinkedHashMap<>();
        for (Check ch : checks) if (ch.fits()) out.put(ch.niche(), 0.0);
        for (Niche.Bucket rolled : Niche.Bucket.values()) {
            Niche.Bucket landed = fallTo(rolled, byBucket);
            if (landed == null) continue;
            List<Niche> in = byBucket.get(landed);
            int total = in.stream().mapToInt(Niche::weight).sum();
            for (Niche n : in) out.merge(n, odds.chance(rolled) * n.weight() / total, Double::sum);
        }
        return out;
    }

    /** One pick: bucket, then niche by weight, then herd size. Empty when nothing fits. */
    public static Optional<Pick> pick(List<Check> checks, BucketOdds odds, RandomGenerator random) {
        return pick(checks, odds, id -> 0, random);
    }

    /** A niche with this many of its herds nearby counts as crowded: a crowded common bucket gives way to the uncommon one. */
    public static final int CROWDED = 1;
    /** Each herd of a niche nearby divides its weight by this much more (weight / (1 + this per herd)). */
    public static final double NEARBY_CUT = 3;

    /**
     * One pick, with variety: {@code nearby} says how many herds of each niche (by id) already live around the spot.
     * Within a bucket a niche's weight shrinks with each herd of it nearby (weight / (1 + {@link #NEARBY_CUT} per
     * herd)), and when every fitting common niche already has a herd nearby a common roll goes to the uncommon bucket
     * instead, so the same two common species don't fill the whole area. It goes no further than uncommon: a rare
     * niche stays rare however crowded the commons are.
     */
    public static Optional<Pick> pick(List<Check> checks, BucketOdds odds, java.util.function.ToIntFunction<String> nearby,
                                      RandomGenerator random) {
        Map<Niche.Bucket, List<Niche>> byBucket = byBucket(checks);
        Niche.Bucket landed = fallTo(odds.roll(random.nextDouble()), byBucket);
        if (landed == null) return Optional.empty();
        if (landed == Niche.Bucket.COMMON && crowded(byBucket.get(landed), nearby)) {
            List<Niche> rarer = byBucket.get(Niche.Bucket.UNCOMMON);
            if (rarer != null && !crowded(rarer, nearby)) landed = Niche.Bucket.UNCOMMON;
        }
        List<Niche> in = byBucket.get(landed);
        double total = 0;
        for (Niche n : in) total += share(n, nearby);
        double r = random.nextDouble() * total;
        Niche chosen = in.get(in.size() - 1);
        for (Niche n : in) {
            r -= share(n, nearby);
            if (r < 0) {
                chosen = n;
                break;
            }
        }
        SpawnPoint point = null;
        for (Check ch : checks) if (ch.niche() == chosen) point = ch.point();
        int herd = chosen.herdMin() + random.nextInt(chosen.herdMax() - chosen.herdMin() + 1);
        return Optional.of(new Pick(chosen, point, herd));
    }

    private static double share(Niche n, java.util.function.ToIntFunction<String> nearby) {
        return n.weight() / (1.0 + NEARBY_CUT * Math.max(0, nearby.applyAsInt(n.id())));
    }

    private static boolean crowded(List<Niche> niches, java.util.function.ToIntFunction<String> nearby) {
        for (Niche n : niches) if (nearby.applyAsInt(n.id()) < CROWDED) return false;
        return true;
    }

    private static Map<Niche.Bucket, List<Niche>> byBucket(List<Check> checks) {
        Map<Niche.Bucket, List<Niche>> m = new EnumMap<>(Niche.Bucket.class);
        for (Check ch : checks) if (ch.fits()) m.computeIfAbsent(ch.niche().bucket(), k -> new ArrayList<>()).add(ch.niche());
        return m;
    }

    /** The rolled bucket, or the next more common one that has a fitting niche; null if none does. */
    private static Niche.Bucket fallTo(Niche.Bucket rolled, Map<Niche.Bucket, List<Niche>> byBucket) {
        for (int i = rolled.ordinal(); i >= 0; i--) {
            Niche.Bucket b = Niche.Bucket.values()[i];
            if (byBucket.containsKey(b)) return b;
        }
        return null;
    }

    private static String ids(java.util.Set<? extends Enum<?>> set) {
        return set.stream().map(e -> e.name().toLowerCase(java.util.Locale.ROOT)).sorted()
                .reduce((a, b) -> a + ", " + b).orElse("");
    }
}
