package dev.primordia.core.wild.spawn;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A slot in a habitat: where, when and how often a creature appears, how big its herd is and what kind of body
 * fills it. The generator makes one species per niche per biome, the same every time in a given world.
 *
 * @param id      with the biome and world seed, fixes which species fills the niche
 * @param slot    0 to 3 maps the niche onto one of the biome's four original species (so old worlds keep theirs); -1 none
 * @param times   when it may spawn; empty means any time
 * @param weather which weather it may spawn in; empty means any
 * @param since   0 for a niche whose species are made the way the world's own are. Any other number is a newcomer's: its species are
 *                made the way number {@code since} of WildLooks says even in a world begun before it, and wear the parts asked for by
 *                the draw. Nothing that picks among a biome's species by number may count newcomers, or it would pick others
 */
public record Niche(String id, int slot, Context context, Bucket bucket, int weight, int herdMin, int herdMax,
                    Set<TimeOfDay> times, Set<Weather> weather, Where where, Rhythm rhythm, Body body, int since) {
    public Niche {
        times = Set.copyOf(times);
        weather = Set.copyOf(weather);
    }

    public Niche(String id, int slot, Context context, Bucket bucket, int weight, int herdMin, int herdMax,
                 Set<TimeOfDay> times, Set<Weather> weather, Where where, Rhythm rhythm, Body body) {
        this(id, slot, context, bucket, weight, herdMin, herdMax, times, weather, where, rhythm, body, 0);
    }

    /** Whether its species came to worlds that had theirs already. */
    public boolean newcomer() { return since > 0; }

    /** This niche spawning on the given ground blocks. */
    public Niche withGround(List<String> on) {
        Where w = where;
        return new Niche(id, slot, context, bucket, weight, herdMin, herdMax, times, weather,
                new Where(w.sky(), w.minY(), w.maxY(), w.minLight(), w.maxLight(), on, w.nearBlocks(), w.nearFluid(), w.minDepth(), w.perch()),
                rhythm, body, since);
    }

    /** This niche filled by one of the biome's original species. */
    public Niche withSlot(int s) {
        return new Niche(id, s, context, bucket, weight, herdMin, herdMax, times, weather, where, rhythm, body, since);
    }

    /** Where a spawn point is looked for. A {@code CAVE} spot is a floor deep under the ground; a flooded cave is {@code WATER} without sky. */
    public enum Context {
        LAND, WATER, SURFACE, AIR, CAVE;

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Rarity: the bucket is rolled first, then a niche is picked by weight inside it. Most common first. */
    public enum Bucket {
        COMMON, UNCOMMON, RARE, VERY_RARE;

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** How a herd spends its day (step 4 of the wild spawning design). */
    public enum Rhythm {
        DIURNAL, NOCTURNAL, CREPUSCULAR, RESTLESS;

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /**
     * Conditions on the spawn point. Ids or {@code #tags} for blocks; fluids are {@code water} or {@code lava}.
     * A null bound is no bound.
     */
    public record Where(Boolean sky, Integer minY, Integer maxY, Integer minLight, Integer maxLight, List<String> on,
                        List<String> nearBlocks, String nearFluid, int minDepth, boolean perch) {
        public static final Where ANY = new Where(null, null, null, null, null, List.of(), List.of(), null, 0, false);

        public Where {
            on = List.copyOf(on);
            nearBlocks = List.copyOf(nearBlocks);
        }
    }

    /** Limits on what the generator may build for this niche. Empty lists mean no limit. {@code parts} are always worn, a mouth among them in place of its own. */
    public record Body(List<String> diet, List<String> plans, List<String> abilities, String move, double maxScale, List<String> parts) {
        public static final Body ANY = new Body(List.of(), List.of(), List.of(), "walker", 0);

        public Body(List<String> diet, List<String> plans, List<String> abilities, String move, double maxScale) {
            this(diet, plans, abilities, move, maxScale, List.of());
        }

        public Body {
            diet = List.copyOf(diet);
            plans = List.copyOf(plans);
            abilities = List.copyOf(abilities);
            parts = List.copyOf(parts);
        }
    }
}
