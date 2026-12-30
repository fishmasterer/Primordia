package dev.primordia.core.tribe;

import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.sim.Roles;

import java.util.Map;
import java.util.Optional;

/**
 * What a tribe's town buys with DNA for its colonists, and the skill a chief's Creature mark gives its members. A tribe's own
 * kin get better through the bodies designed for their jobs ({@link JobBodies}); the kin training and job mastery that could
 * be bought until 0.45.0 were given back ({@link TrainingRefund}).
 */
public final class TribeUpgrades {
    private TribeUpgrades() {}

    /** Role skill from the Creature mark (Lineage): Hunters' hunters and Adaptive builders work better. */
    public static final double MARK_SKILL = 0.2;

    /**
     * Colonist training (the Space stage), bought at any of the town's Outpost blocks: DNA for each tier and the health
     * and attack it adds to every colonist, who start at their body's own. Trained colonists fight beside you when a blight comes, and
     * at {@link #COLONISTS_HOLD} they hold off what nobody answers as one more turret does. Four of the story planets pay
     * for both tiers ({@code VoyageTests.spacePays}).
     */
    public static final int[] COLONIST_TRAINING_DNA = {600, 1200};
    public static final double[] COLONIST_TRAINING_BONUS = {0.15, 0.30};
    /** The colonist tier from which they fight, and the one from which they count as a turret. */
    public static final int COLONISTS_FIGHT = 1, COLONISTS_HOLD = 2;

    /** What a town has bought. */
    public record State(int colonistTier) {
        public static final State NONE = new State(0);

        public State {
            colonistTier = Math.max(0, Math.min(COLONIST_TRAINING_DNA.length, colonistTier));
        }

        /** DNA for the next colonist training tier, or -1 at the top. */
        public int nextColonistDna() {
            return colonistTier >= COLONIST_TRAINING_DNA.length ? -1 : COLONIST_TRAINING_DNA[colonistTier];
        }

        public State trainColonists() {
            return new State(colonistTier + 1);
        }

        /** Health and attack added to colonists, as a share. */
        public double colonistBonus() {
            return colonistTier == 0 ? 0 : COLONIST_TRAINING_BONUS[colonistTier - 1];
        }
    }

    /** Adds what the chief's Creature mark gives to a member's skills, up to {@link RoleSkills#MAX}. */
    public static Map<String, Double> apply(Map<String, Double> skills, Optional<LineageRules.Mark> creatureMark) {
        LineageRules.Mark m = creatureMark.orElse(null);
        String better = m == LineageRules.Mark.HUNTER ? Roles.HUNTER : m == LineageRules.Mark.ADAPTIVE ? Roles.BUILDER : "";
        skills.replaceAll((role, v) -> Math.min(RoleSkills.MAX, role.equals(better) ? v + MARK_SKILL : v));
        return skills;
    }
}
