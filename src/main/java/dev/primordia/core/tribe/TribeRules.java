package dev.primordia.core.tribe;

import dev.primordia.core.claim.ChunkRef;

import java.util.ArrayList;
import java.util.List;

/**
 * The Tribe stage's numbers, from the Tribe stage spec ("Numbers"). Most are invented and are checked at the
 * play-test checkpoints; where a source exists the spec names it.
 */
public final class TribeRules {
    private TribeRules() {}

    /** DNA taken when the chief confirms founding on the Totem screen (not on placement). */
    public static final int FOUNDING_DNA = 300;
    /** A Nest the player may use must be this close to the Totem, in the same dimension. */
    public static final int NEST_RANGE = 48;
    /** Pack members this close to the Totem join as companions at founding. */
    public static final int COMPANION_RANGE = 24;

    /** Population cap before any Den. */
    public static final int BASE_POPULATION = 6;
    /** Each finished Den adds this much, up to {@link #MAX_DENS}. */
    public static final int POPULATION_PER_DEN = 3;
    public static final int MAX_DENS = 2;
    /** The hard cap whatever the huts give (server config tribe.maxMembers). */
    public static final int MAX_MEMBERS = 12;

    /** Free kin after founding, hatched one at a time. */
    public static final int FREE_KIN = 4;
    public static final int FREE_HATCH_TICKS = 2_000;
    /** A later kin hatch: food points and DNA. Hearthbound tribes pay {@link #HATCH_FOOD_HEARTHBOUND}. */
    public static final int HATCH_FOOD = 40, HATCH_FOOD_HEARTHBOUND = 32, HATCH_DNA = 25;

    /** Food store cap, and what a Larder adds. */
    public static final int BASE_FOOD_CAP = 300, FOOD_PER_LARDER = 300, MAX_LARDERS = 1;
    /** Food points each member eats a day, at dusk. */
    public static final int UPKEEP_PER_MEMBER = 6;
    /** Days at 0 food before the newest kin leaves. Companions are never lost to hunger. */
    public static final int STARVING_DAYS_TO_LEAVE = 2;

    /** Claim radius in chunks around the Totem's chunk: 3x3, then 5x5 from the second finished hut. */
    public static final int CLAIM_RADIUS = 1, CLAIM_RADIUS_GROWN = 2, HUTS_TO_GROW_CLAIM = 2;

    /** Population cap for this many finished Dens, never above {@code maxMembers}. */
    public static int populationCap(int dens, int maxMembers) {
        return Math.min(BASE_POPULATION + POPULATION_PER_DEN * Math.max(0, Math.min(dens, MAX_DENS)), maxMembers);
    }

    public static int populationCap(int dens) {
        return populationCap(dens, MAX_MEMBERS);
    }

    public static int foodCap(int larders) {
        return BASE_FOOD_CAP + FOOD_PER_LARDER * Math.max(0, Math.min(larders, MAX_LARDERS));
    }

    /**
     * How many companions may join at founding: the room left under the cap once the free kin have hatched, so the
     * tribe always gets its own kind. The rest of the pack and herd stay as they are and can join when Dens add room.
     */
    public static int companionsAtFounding(int cap) {
        return Math.max(0, cap - FREE_KIN);
    }

    public static int claimRadius(int finishedHuts) {
        return finishedHuts >= HUTS_TO_GROW_CLAIM ? CLAIM_RADIUS_GROWN : CLAIM_RADIUS;
    }

    /** The chunks a claim of {@code radius} covers around the Totem at block (x, z). */
    public static List<ChunkRef> claimChunks(String dim, int blockX, int blockZ, int radius) {
        ChunkRef centre = ChunkRef.ofBlock(dim, blockX, blockZ);
        List<ChunkRef> out = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++) out.add(new ChunkRef(dim, centre.x() + dx, centre.z() + dz));
        return out;
    }

    /**
     * Food points one item gives the tribe, by Minecraft's own hunger: half its hunger plus saturation, rounded, so
     * steak gives 10 and bread 6. Food that harms who eats it (rotten flesh, spider eyes, raw chicken) gives a
     * quarter. Anything edible gives at least 1.
     */
    public static int foodValue(int nutrition, float saturation, boolean harmful) {
        if (nutrition <= 0) return 0;
        double v = (nutrition + saturation) / 2.0;
        if (harmful) v /= 4;
        return Math.max(1, (int) Math.round(v));
    }

    /** What a paid kin hatch costs in food for a tribe of this trait. */
    public static int hatchFood(boolean hearthbound) {
        return hearthbound ? HATCH_FOOD_HEARTHBOUND : HATCH_FOOD;
    }
}
