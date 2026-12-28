package dev.primordia.core.tribe;

import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.sim.Roles;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Things a chief can buy with DNA at the Totem (0.17), so the Tribe stage's DNA has a use and the tribe visibly
 * improves: kin training (three tiers) and job mastery (two ranks per job). Modelled on Palworld's Pal
 * Condensation: spend a surplus for health and attack, and a point of work suitability. Since 0.26 each training tier
 * is 15% and shows on the kin themselves.
 * About 1,300 DNA in all for a typical chief who trains kin fully and masters three roles.
 *
 * <p>Citizen training (0.20): once the tribe has founded a town, two more kin tiers and a third mastery rank open, so
 * DNA keeps a use in the Civilization stage instead of piling up (Fable's 0.19 review, issue 4). About 3,150 DNA more
 * for everything. DNA is never turned into town money: the town's goods stay the town's own economy.
 */
public final class TribeUpgrades {
    private TribeUpgrades() {}

    /**
     * DNA for each kin training tier, and the health and attack it adds to every kin. The three Tribe tiers are 15%
     * each, big enough to feel, and each puts a mark on every kin you can see ({@link KinMark}); citizen training adds
     * 5% more a tier (Fable's gameplay review, step 1: a 5% step can't be felt).
     */
    public static final int[] KIN_TRAINING_DNA = {150, 250, 400, 650, 1000};
    public static final double[] KIN_TRAINING_BONUS = {0.15, 0.30, 0.45, 0.50, 0.55};

    /** What each Tribe training tier shows on every kin. */
    public enum KinMark {
        /** A crest on the head, in the tribe's accent colour. */
        CREST("A crest"),
        /** Two bands of war paint across each cheek. */
        WAR_PAINT("War paint"),
        /** A tenth larger. */
        LARGER("A larger build");

        public final String displayName;

        KinMark(String displayName) { this.displayName = displayName; }

        /** The mark a training tier adds, if it adds one (tiers 1 to 3). */
        public static Optional<KinMark> of(int kinTier) {
            return kinTier >= 1 && kinTier <= values().length ? Optional.of(values()[kinTier - 1]) : Optional.empty();
        }

        /** Whether kin trained to {@code kinTier} wear this mark. */
        public boolean worn(int kinTier) {
            return kinTier > ordinal();
        }
    }

    /** How much larger the {@link KinMark#LARGER} tier draws kin (and their hitbox). */
    public static final double KIN_SIZE_BONUS = 0.1;
    /** Kin tiers open in the Tribe stage; the rest need a founded town (citizen training). */
    public static final int TRIBE_KIN_TIERS = 3;
    /** DNA for each role mastery rank, and the role skill each rank adds to every member in that role. */
    public static final int[] MASTERY_DNA = {60, 120, 300};
    /** Mastery ranks open in the Tribe stage; the last needs a founded town. */
    public static final int TRIBE_MASTERY_RANKS = 2;
    public static final double MASTERY_SKILL = 0.1;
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

    /** A tribe's purchases, and its town's. */
    public record State(int kinTier, Map<String, Integer> mastery, int colonistTier) {
        public static final State NONE = new State(0, Map.of());

        public State(int kinTier, Map<String, Integer> mastery) {
            this(kinTier, mastery, 0);
        }

        public State {
            kinTier = Math.max(0, Math.min(KIN_TRAINING_DNA.length, kinTier));
            mastery = Map.copyOf(mastery);
            colonistTier = Math.max(0, Math.min(COLONIST_TRAINING_DNA.length, colonistTier));
        }

        /** DNA for the next colonist training tier, or -1 at the top. */
        public int nextColonistDna() {
            return colonistTier >= COLONIST_TRAINING_DNA.length ? -1 : COLONIST_TRAINING_DNA[colonistTier];
        }

        public State trainColonists() {
            return new State(kinTier, mastery, colonistTier + 1);
        }

        /** Health and attack added to colonists, as a share. */
        public double colonistBonus() {
            return colonistTier == 0 ? 0 : COLONIST_TRAINING_BONUS[colonistTier - 1];
        }

        /** As a tribe without a town uses it: ranks bought for a job it no longer has count for the one that does its work. */
        public State folded() {
            return new State(kinTier, dev.primordia.core.job.JobFold.ranks(mastery), colonistTier);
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

        /** Whether the next kin tier is citizen training, which needs a founded town. */
        public boolean kinNeedsTown() {
            return kinTier >= TRIBE_KIN_TIERS && kinTier < KIN_TRAINING_DNA.length;
        }

        /** Whether the next mastery rank in {@code role} needs a founded town. */
        public boolean masteryNeedsTown(String role) {
            int r = rank(role);
            return r >= TRIBE_MASTERY_RANKS && r < MASTERY_DNA.length;
        }

        public State trainKin() {
            return new State(kinTier + 1, mastery, colonistTier);
        }

        public State master(String role) {
            Map<String, Integer> m = new HashMap<>(mastery);
            m.merge(role, 1, Integer::sum);
            return new State(kinTier, m, colonistTier);
        }

        /** Health and attack added to kin, as a share (0.45 at tier 3, 0.55 at tier 5). */
        public double kinBonus() {
            return kinTier == 0 ? 0 : KIN_TRAINING_BONUS[kinTier - 1];
        }
    }

    /** Why a purchase can't go ahead now, if it can't. */
    public enum Refusal { TOP, NO_DNA, NOT_A_ROLE, NEEDS_TOWN }

    public static Optional<Refusal> kinRefusal(State s, int dna, boolean town) {
        int cost = s.nextKinDna();
        if (cost < 0) return Optional.of(Refusal.TOP);
        if (s.kinNeedsTown() && !town) return Optional.of(Refusal.NEEDS_TOWN);
        return dna < cost ? Optional.of(Refusal.NO_DNA) : Optional.empty();
    }

    /** Every job can be mastered, as the menus offer (0.39.0 playtest: only the first five could, and the rest were refused unseen). */
    public static Optional<Refusal> masteryRefusal(State s, String role, int dna, boolean town) {
        if (!RoleSkills.JOBS.contains(role)) return Optional.of(Refusal.NOT_A_ROLE);
        int cost = s.nextMasteryDna(role);
        if (cost < 0) return Optional.of(Refusal.TOP);
        if (s.masteryNeedsTown(role) && !town) return Optional.of(Refusal.NEEDS_TOWN);
        return dna < cost ? Optional.of(Refusal.NO_DNA) : Optional.empty();
    }

    /** What the Totem shows as the next price: the cost, -1 at the top, {@link #NEEDS_TOWN} while a town is missing. */
    public static final int NEEDS_TOWN = -2;

    public static int shownKinDna(State s, boolean town) {
        return s.kinNeedsTown() && !town ? NEEDS_TOWN : s.nextKinDna();
    }

    public static int shownMasteryDna(State s, String role, boolean town) {
        return s.masteryNeedsTown(role) && !town ? NEEDS_TOWN : s.nextMasteryDna(role);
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

    /** DNA to train kin fully and master the five first roles, tribe and town tiers together. The other jobs' mastery comes on top. */
    public static int total() {
        return tribeTotal() + townTotal();
    }

    /** The part of it open in the Tribe stage: three kin tiers and each role's first two ranks. */
    public static int tribeTotal() {
        int t = 0;
        for (int i = 0; i < TRIBE_KIN_TIERS; i++) t += KIN_TRAINING_DNA[i];
        for (int i = 0; i < TRIBE_MASTERY_RANKS; i++) t += MASTERY_DNA[i] * RoleSkills.ROLES.size();
        return t;
    }

    /** DNA for citizen training, which opens once the tribe has founded a town. */
    public static int townTotal() {
        int t = 0;
        for (int i = TRIBE_KIN_TIERS; i < KIN_TRAINING_DNA.length; i++) t += KIN_TRAINING_DNA[i];
        for (int i = TRIBE_MASTERY_RANKS; i < MASTERY_DNA.length; i++) t += MASTERY_DNA[i] * RoleSkills.ROLES.size();
        return t;
    }
}
