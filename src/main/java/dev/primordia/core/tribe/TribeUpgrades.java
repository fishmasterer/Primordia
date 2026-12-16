package dev.primordia.core.tribe;

import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.sim.Roles;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Things a chief can buy with DNA at the Totem (0.17), so the Tribe stage's DNA has a use and the tribe visibly
 * improves: kin training (three tiers) and role mastery (two ranks per role). Modelled on Palworld's Pal
 * Condensation: spend a surplus for a few percent of health and attack, and a point of work suitability.
 * About 1,300 DNA in all for a typical chief who trains kin fully and masters three roles.
 */
public final class TribeUpgrades {
    private TribeUpgrades() {}

    /** DNA for each kin training tier, and the health and attack it adds to every kin. */
    public static final int[] KIN_TRAINING_DNA = {150, 250, 400};
    public static final double[] KIN_TRAINING_BONUS = {0.05, 0.10, 0.15};
    /** DNA for each role mastery rank, and the role skill each rank adds to every member in that role. */
    public static final int[] MASTERY_DNA = {60, 120};
    public static final double MASTERY_SKILL = 0.1;
    /** Role skill from the Creature mark (Lineage): Hunters' hunters and Adaptive builders work better. */
    public static final double MARK_SKILL = 0.2;

    /** A tribe's purchases. */
    public record State(int kinTier, Map<String, Integer> mastery) {
        public static final State NONE = new State(0, Map.of());

        public State {
            kinTier = Math.max(0, Math.min(KIN_TRAINING_DNA.length, kinTier));
            mastery = Map.copyOf(mastery);
        }

        public int rank(String role) {
            return mastery.getOrDefault(role, 0);
        }

        /** DNA for the next kin training tier, or -1 at the top. */
        public int nextKinDna() {
            return kinTier >= KIN_TRAINING_DNA.length ? -1 : KIN_TRAINING_DNA[kinTier];
        }

        /** DNA for the next mastery rank in {@code role}, or -1 at the top. */
        public int nextMasteryDna(String role) {
            int r = rank(role);
            return r >= MASTERY_DNA.length ? -1 : MASTERY_DNA[r];
        }

        public State trainKin() {
            return new State(kinTier + 1, mastery);
        }

        public State master(String role) {
            Map<String, Integer> m = new HashMap<>(mastery);
            m.merge(role, 1, Integer::sum);
            return new State(kinTier, m);
        }

        /** Health and attack added to kin, as a share (0.15 at tier 3). */
        public double kinBonus() {
            return kinTier == 0 ? 0 : KIN_TRAINING_BONUS[kinTier - 1];
        }
    }

    /** Why a purchase can't go ahead now, if it can't. */
    public enum Refusal { TOP, NO_DNA, NOT_A_ROLE }

    public static Optional<Refusal> kinRefusal(State s, int dna) {
        int cost = s.nextKinDna();
        if (cost < 0) return Optional.of(Refusal.TOP);
        return dna < cost ? Optional.of(Refusal.NO_DNA) : Optional.empty();
    }

    public static Optional<Refusal> masteryRefusal(State s, String role, int dna) {
        if (!RoleSkills.ROLES.contains(role)) return Optional.of(Refusal.NOT_A_ROLE);
        int cost = s.nextMasteryDna(role);
        if (cost < 0) return Optional.of(Refusal.TOP);
        return dna < cost ? Optional.of(Refusal.NO_DNA) : Optional.empty();
    }

    /** Extra role skill for every member in {@code role}: mastery ranks plus the chief's Creature mark. */
    public static double skillBonus(State s, String role, Optional<LineageRules.Mark> creatureMark) {
        double bonus = s.rank(role) * MASTERY_SKILL;
        LineageRules.Mark m = creatureMark.orElse(null);
        if (m == LineageRules.Mark.HUNTER && Roles.HUNTER.equals(role)) bonus += MARK_SKILL;
        if (m == LineageRules.Mark.ADAPTIVE && Roles.BUILDER.equals(role)) bonus += MARK_SKILL;
        return bonus;
    }

    /** Adds the bonuses to a member's skills, inside the 0.5 to 1.5 range. */
    public static Map<String, Double> apply(Map<String, Double> skills, State s, Optional<LineageRules.Mark> creatureMark) {
        skills.replaceAll((role, v) -> Math.min(RoleSkills.MAX, v + skillBonus(s, role, creatureMark)));
        return skills;
    }

    /** DNA to buy everything: all kin tiers and every role's two ranks. */
    public static int total() {
        int t = 0;
        for (int c : KIN_TRAINING_DNA) t += c;
        for (int c : MASTERY_DNA) t += c * RoleSkills.ROLES.size();
        return t;
    }
}
