package dev.primordia.core.stage;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What each stage allows. Every system that only makes sense in some stages (Nest raids, migrations, ability keys,
 * impressing, the pack, the land editor...) asks here instead of checking "is the player hatched", so a Spawnling
 * in the Tide Pool never triggers creature-stage systems and later stages only have to add their row.
 *
 * <p>Players who have not hatched ({@link Stage#NONE}) and unknown stage ids are allowed nothing.
 */
public final class StageRules {
    private StageRules() {}

    public enum Feature {
        /** Night raids on your Nest. */
        RAIDS,
        /** Migration Scents and moving your Nest. */
        MIGRATION,
        /** The ability keys (Lunge, Roar, Dash) and part passives that act on others (bite, intimidate). */
        ACTIVE_ABILITIES,
        /** Social stance, displays, impressing wild creatures and the species reputation they change. */
        SOCIAL,
        /** Befriending, keeping and ordering a pack, and Nest herds. */
        PACK,
        /** The creature editor at a Nest. */
        LAND_EDITOR,
        /** The Swim Editor (Tide Pool only). */
        SWIM_EDITOR,
        /** Bonuses from worn armour and held weapons. A Spawnling's gear does nothing until it reaches land. */
        GEAR_BONUS,
        /** The creature-stage goal, goal tracker and species milestones. */
        CREATURE_GOALS,
        /** DNA, reputation and new-species bonuses from land wild creatures, kills, biomes, fossils and samples. */
        WILD_DNA,
        /** Drift Food, growth and DNA from micro-swimmers (Tide Pool only). */
        TIDE_POOL_LIFE,
        /** Co-op knock-down and revive. */
        REVIVE
    }

    private static final Set<Feature> LAND = EnumSet.of(Feature.RAIDS, Feature.MIGRATION, Feature.ACTIVE_ABILITIES,
            Feature.SOCIAL, Feature.PACK, Feature.LAND_EDITOR, Feature.GEAR_BONUS, Feature.CREATURE_GOALS,
            Feature.WILD_DNA, Feature.REVIVE);

    /**
     * The rows. Tribe and later stages keep the creature stage's systems until their own designs say otherwise;
     * only the creature goal is creature-stage only.
     */
    private static final Map<String, Set<Feature>> ALLOWED = Map.of(
            Stage.TIDE_POOL, EnumSet.of(Feature.SWIM_EDITOR, Feature.TIDE_POOL_LIFE, Feature.REVIVE),
            Stage.CREATURE, LAND,
            Stage.TRIBE, without(LAND, Feature.CREATURE_GOALS),
            Stage.CIVILIZATION, without(LAND, Feature.CREATURE_GOALS),
            Stage.VOYAGE, without(LAND, Feature.CREATURE_GOALS));

    private static Set<Feature> without(Set<Feature> s, Feature f) {
        EnumSet<Feature> copy = EnumSet.copyOf(s);
        copy.remove(f);
        return copy;
    }

    public static boolean allows(String stageId, Feature f) {
        Set<Feature> s = ALLOWED.get(stageId);
        return s != null && s.contains(f);
    }

    /** Whether a player in this stage is a tiny Spawnling: own size rules, own food, own dangers. */
    public static boolean isSpawnling(String stageId) {
        return Stage.TIDE_POOL.equals(stageId);
    }

    /**
     * Whether a player (or anything a player owns) in stage {@code attacker} may hurt a player in stage
     * {@code victim}. Spawnlings and bigger players never hurt each other: at a tenth of a block a Spawnling would
     * die to one hit, and a Spawnling should not be able to pester a chief. Unhatched players count as land players.
     */
    public static boolean canHurt(String attacker, String victim) {
        return isSpawnling(attacker) == isSpawnling(victim);
    }

    /**
     * The later of two stages, for records shared by several players (a species): a late joiner in an earlier
     * stage never drags the record back. Unknown or "none" counts as earliest.
     */
    public static String later(String a, String b) {
        return Stage.order(b) > Stage.order(a) ? b : a;
    }
}
