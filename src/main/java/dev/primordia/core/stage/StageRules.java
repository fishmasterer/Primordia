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
        /** Night raids on your Nest. Off once you lead a tribe: tribe raids replace them. */
        NEST_RAIDS,
        /** Migration Scents and moving your Nest. Off once you lead a tribe (the Totem stays by the Nest). */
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
        REVIVE,
        /**
         * Living in a tribe: opening a Totem, adding materials, using its storage and being defended by its members.
         * Any land player may; the tribe itself checks that they are its chief's teammate.
         */
        TRIBE_LIVE,
        /**
         * Commanding a tribe: roles, whistle orders. Needs the player to have finished the creature stage themselves,
         * as Monster Hunter gates by each hunter's own rank. The tribe checks the team.
         */
        TRIBE_COMMAND,
        /** Leading a tribe: hatching, planning huts, breaking the Totem. Only while the player holds one. */
        TRIBE_CHIEF,
        /**
         * Flying your own ship (Voyage): building it at the Launch Pad and taking the helm. Needs the player to have
         * finished Civilization themselves and their team to own a Launch Pad. Anyone the ship's owner lets aboard may
         * ride as a passenger without it.
         */
        VOYAGE_PILOT,
        /**
         * Voyage's tools: sampling alien parts, taking Waymarks, founding colonies, emitters and seeding. Needs the player
         * to have finished Civilization themselves, as {@link #TRIBE_COMMAND} needs the creature stage.
         */
        VOYAGE_TOOLS
    }

    /**
     * What a player has, which is what systems switch on by. A stage adds a layer and never takes one away, so the
     * stage name alone isn't enough: a Spawnling of a new generation has reached the creature stage, and a chief
     * whose tribe died out is still in the tribe stage but leads nothing.
     *
     * @param furthest     the furthest stage reached ({@link StageFlow#furthest}); never goes back
     * @param spawnling    whether their body is a Spawnling (Tide Pool rules) rather than a land body
     * @param leadsTribe   whether they lead a tribe now
     * @param creatureDone whether they finished the creature stage themselves
     * @param civDone      whether they finished Civilization themselves
     * @param hasLaunchPad whether their team owns a Launch Pad
     */
    public record Holdings(String furthest, boolean spawnling, boolean leadsTribe, boolean creatureDone, boolean civDone,
                           boolean hasLaunchPad) {
        /** Holdings before Voyage: Civilization not finished, no Launch Pad. */
        public Holdings(String furthest, boolean spawnling, boolean leadsTribe, boolean creatureDone) {
            this(furthest, spawnling, leadsTribe, creatureDone, false, false);
        }

        /** The holdings a stage id implies on its own: its body, nothing led, earlier stages finished. */
        public static Holdings of(String stageId) {
            return new Holdings(stageId, isSpawnling(stageId), false, Stage.order(stageId) > Stage.order(Stage.CREATURE),
                    Stage.order(stageId) > Stage.order(Stage.CIVILIZATION), false);
        }

        public boolean hatched() {
            return Stage.byId(furthest).isPresent();
        }
    }

    private static final Set<Feature> LAND = EnumSet.of(Feature.NEST_RAIDS, Feature.MIGRATION, Feature.ACTIVE_ABILITIES,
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

    /** {@link #allows(Holdings, Feature)} for the holdings a stage id implies on its own ({@link Holdings#of}). */
    public static boolean allows(String stageId, Feature f) {
        return allows(Holdings.of(stageId), f);
    }

    /**
     * Whether a player with these holdings has a system. The body picks the row (a Spawnling gets the Tide Pool's,
     * whatever stage it has reached); the tribe layer then switches on by what the player holds.
     */
    public static boolean allows(Holdings h, Feature f) {
        if (!h.hatched()) return false;
        Set<Feature> row = ALLOWED.get(h.spawnling() ? Stage.TIDE_POOL : h.furthest());
        if (row == null) return false;
        return switch (f) {
            case TRIBE_LIVE -> !h.spawnling();
            case TRIBE_COMMAND -> !h.spawnling() && h.creatureDone();
            case TRIBE_CHIEF -> !h.spawnling() && h.leadsTribe();
            case VOYAGE_PILOT -> !h.spawnling() && h.civDone() && h.hasLaunchPad();
            case VOYAGE_TOOLS -> !h.spawnling() && h.civDone();
            case NEST_RAIDS, MIGRATION -> !h.leadsTribe() && row.contains(f);
            default -> row.contains(f);
        };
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
