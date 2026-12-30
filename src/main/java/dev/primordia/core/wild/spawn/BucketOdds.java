package dev.primordia.core.wild.spawn;

/**
 * The chance of rolling each rarity bucket, in percent. Primordia has six to ten niches per biome and spawns whole
 * herds, so the rare buckets are higher than in games with hundreds of species. A biome has only one or two common
 * niches, so common stays well under two herds in three: at 75 the same two species were 60% of all herds.
 */
public record BucketOdds(double common, double uncommon, double rare, double veryRare) {
    public static final BucketOdds DEFAULT = new BucketOdds(60, 30, 8.5, 1.5);

    public BucketOdds {
        if (common < 0 || uncommon < 0 || rare < 0 || veryRare < 0 || common + uncommon + rare + veryRare <= 0)
            throw new IllegalArgumentException("Bucket odds must be zero or more, and not all zero");
    }

    /** The chance (0 to 1) of rolling a bucket. */
    public double chance(Niche.Bucket b) {
        double total = common + uncommon + rare + veryRare;
        return switch (b) {
            case COMMON -> common;
            case UNCOMMON -> uncommon;
            case RARE -> rare;
            case VERY_RARE -> veryRare;
        } / total;
    }

    /** Rolls a bucket from a number in [0, 1). */
    public Niche.Bucket roll(double r) {
        double acc = 0;
        for (Niche.Bucket b : Niche.Bucket.values()) {
            acc += chance(b);
            if (r < acc) return b;
        }
        return Niche.Bucket.COMMON;
    }
}
