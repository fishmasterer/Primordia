package dev.primordia.core.civ;

import dev.primordia.core.sim.Resource;

import java.util.Collection;
import java.util.Optional;

/**
 * Resource nodes and Claim Posts (civilization-stage-research.md sections 5 and 9.3): a node is a real place found by
 * looking at the land where a Claim Post goes, an ore-rich cave, farmland, a river crossing or a coast. Claiming one
 * pays a little of its good every day, less the further it is from the Town Hall, and costs a little money a day in upkeep.
 * A post nobody from the town visits for 5 online days fades: it stops paying and counting, and anyone may take it.
 */
public final class ClaimNodes {
    private ClaimNodes() {}

    /** What a node gives. */
    public enum Kind {
        ORE_CAVE("ore_cave", "Ore cave", Resource.MATERIALS, 4),
        FARMLAND("farmland", "Farmland", Resource.FOOD, 4),
        CROSSING("crossing", "River crossing", Resource.WEALTH, 2),
        COAST("coast", "Coast", Resource.WEALTH, 2);

        public final String id, displayName;
        public final Resource good;
        public final int base;

        Kind(String id, String displayName, Resource good, int base) {
            this.id = id;
            this.displayName = displayName;
            this.good = good;
            this.base = base;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /** Posts a town may hold: 2 + citizens / 4. */
    public static int cap(int citizens) {
        return 2 + TownScale.counted(citizens) / 4;
    }

    /** Money a day each post costs. */
    public static final int UPKEEP = 50;
    /** Online days without a visit before a post fades. */
    public static final int FADE_DAYS = 5;
    /** A town member this close to a post counts as a visit. */
    public static final int VISIT_RANGE = 16;
    /** Posts stand at least this far apart (any town's). */
    public static final int SPACING = 48;
    /** Yield falls by a quarter of the base for each this many blocks past the first this many. */
    public static final int FALLOFF = 256;

    /** A node's daily yield {@code distance} blocks from the Town Hall: a quarter less per 256 past 256, never below 1. */
    public static int dailyYield(Kind kind, double distance) {
        int steps = distance <= FALLOFF ? 0 : (int) Math.ceil((distance - FALLOFF) / FALLOFF);
        double y = kind.base * (1 - 0.25 * steps);
        return Math.max(1, (int) Math.floor(y));
    }

    /**
     * What the land around a post holds: ore blocks in the ground below, farmland and grown crops, water blocks at
     * the surface, and whether the biome is a river or a beach/ocean.
     */
    public record Survey(int ores, int farmland, int water, boolean river, boolean coast) {}

    /** Ore blocks a cave needs within the survey. */
    public static final int CAVE_ORES = 12;
    /** Farmland (or crop) blocks a field needs. */
    public static final int FIELD = 16;
    /** Surface water a crossing or coast needs. */
    public static final int SHORE_WATER = 12;

    /** The node a survey finds, best first: an ore cave, then farmland, then a coast, then a crossing. */
    public static Optional<Kind> classify(Survey s) {
        if (s.ores() >= CAVE_ORES) return Optional.of(Kind.ORE_CAVE);
        if (s.farmland() >= FIELD) return Optional.of(Kind.FARMLAND);
        if (s.coast() && s.water() >= SHORE_WATER) return Optional.of(Kind.COAST);
        if (s.river() && s.water() >= SHORE_WATER) return Optional.of(Kind.CROSSING);
        return Optional.empty();
    }

    /** One what's-missing line for a survey that found nothing, so players learn what a node is. */
    public static String missing(Survey s) {
        return "No node here. An ore cave needs " + CAVE_ORES + " ore blocks below (" + s.ores() + "), a field "
                + FIELD + " farmland (" + s.farmland() + "), a coast or river crossing " + SHORE_WATER + " water (" + s.water() + ").";
    }

    /**
     * A claimed node: where it stands, what it gives, the online day it was last visited, and whether placing it
     * claimed its chunk (so breaking it gives the chunk back).
     */
    public record Post(java.util.UUID id, String dim, int x, int y, int z, Kind kind, long lastVisit, boolean ownChunk) {
        public double distanceTo(int hx, int hz) {
            double dx = x - hx, dz = z - hz;
            return Math.sqrt(dx * dx + dz * dz);
        }

        public boolean faded(long onlineDay) {
            return onlineDay - lastVisit >= FADE_DAYS;
        }

        public Post visited(long onlineDay) {
            return new Post(id, dim, x, y, z, kind, Math.max(lastVisit, onlineDay), ownChunk);
        }
    }

    /** Why a post can't go here, checked in this order. */
    public enum Refusal { NOT_LEADER, AT_CAP, TOO_CLOSE, CLAIMED, NO_NODE }

    /** Posts that still count: not faded. */
    public static long active(Collection<Post> posts, long onlineDay) {
        return posts.stream().filter(p -> !p.faded(onlineDay)).count();
    }

    /** The checks that don't need the world: the cap (faded posts don't count) and spacing from every other post. */
    public static Optional<Refusal> refusal(Collection<Post> own, Collection<Post> everyone, long onlineDay, int citizens,
                                            String dim, int x, int z) {
        if (active(own, onlineDay) >= cap(citizens)) return Optional.of(Refusal.AT_CAP);
        for (Post p : everyone) {
            if (!p.dim().equals(dim)) continue;
            double dx = p.x() - x, dz = p.z() - z;
            if (dx * dx + dz * dz < (double) SPACING * SPACING) return Optional.of(Refusal.TOO_CLOSE);
        }
        return Optional.empty();
    }

    /** One day's yield from a town's posts, and the upkeep due: faded posts give nothing and cost nothing. */
    public record Day(java.util.Map<Resource, Integer> yields, int upkeep) {}

    /** What a tap rig parked by a post adds to its day: a quarter more, and at least 1. */
    public static int rigBonus(int yield) {
        return yield <= 0 ? 0 : Math.max(1, yield / 4);
    }

    /** How near a post a tap rig is parked to work it, in blocks. */
    public static final int RIG_RANGE = 12;

    public static Day day(Collection<Post> posts, long onlineDay, int hallX, int hallZ) {
        return day(posts, onlineDay, hallX, hallZ, p -> false);
    }

    /** As above, with a tap rig parked by some of the posts. One rig a post counts. */
    public static Day day(Collection<Post> posts, long onlineDay, int hallX, int hallZ, java.util.function.Predicate<Post> rigged) {
        return day(posts, onlineDay, hallX, hallZ, rigged, p -> false);
    }

    /** As above, with some of the posts on wellsprings: they cost their upkeep, but what they give has to be fetched. */
    public static Day day(Collection<Post> posts, long onlineDay, int hallX, int hallZ, java.util.function.Predicate<Post> rigged,
                          java.util.function.Predicate<Post> fetched) {
        java.util.Map<Resource, Integer> out = new java.util.EnumMap<>(Resource.class);
        int upkeep = 0;
        for (Post p : posts) {
            if (p.faded(onlineDay)) continue;
            upkeep += UPKEEP;
            if (fetched.test(p)) continue;
            int pays = dailyYield(p.kind(), p.distanceTo(hallX, hallZ));
            out.merge(p.kind().good, pays + (rigged.test(p) ? rigBonus(pays) : 0), Integer::sum);
        }
        return new Day(out, upkeep);
    }
}
