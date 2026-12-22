package dev.primordia.core.tidepool;

import dev.primordia.core.companion.MoveRules;

/**
 * The Old One: the Tide Pool's optional boss and Spore's dragon cell (brief O). One giant swimmer per pool. From step 3
 * it passes in the deep as a shadow and never attacks; from step 4 a Spawnling can pick the fight by biting it. The
 * fight is three weak spots on its side that open in turn after each of its moves (a gulp, a tail sweep, a charge),
 * each telegraphed with a boss's {@link MoveRules} timing. Beaten, it pays everyone who hurt it and comes back after
 * three days. A Spawnling who never fights it loses nothing. All numbers are starting values for a playtest.
 */
public final class OldOneRules {
    private OldOneRules() {}

    /** The step from which it is seen passing, and the step from which a bite starts the fight. */
    public static final int SHADOW_STEP = 3, FIGHT_STEP = 4;
    /** Health with one fighter, and how much more for each Spawnling after the first that hurts it. */
    public static final float BASE_HEALTH = 90;
    public static final double COOP = 0.6;
    /** DNA for everyone who hurt it, the chance each rolls for the crest, and the days before it comes back. */
    public static final int DNA = 60, RETURN_DAYS = 3;
    public static final double CREST_CHANCE = 0.4;
    /** The part it leaves. */
    public static final String CREST = "primordia:old_ones_crest";
    /** Weak spots on its side, and how long one stays open after a move, in ticks. */
    public static final int SPOTS = 3, OPEN_TICKS = 60;
    /** How close a bite must land to the open spot, in blocks. */
    public static final double SPOT_REACH = 1.3;
    /** Where the weak spots sit along its body, from tail (0) to mouth (1). */
    public static final double[] SPOT_AT = {0.3, 0.5, 0.7};

    /** Its health with this many Spawnlings fighting it. */
    public static float health(int fighters) {
        return (float) (BASE_HEALTH * (1 + COOP * Math.max(0, fighters - 1)));
    }

    /** Whether a Spawnling at this step sees it pass. */
    public static boolean shows(int step) {
        return step >= SHADOW_STEP;
    }

    /** Whether a Spawnling at this step starts the fight by biting it. */
    public static boolean canPickFight(int step) {
        return step >= FIGHT_STEP;
    }

    /** Whether it hurts a Spawnling: only in a fight, or one that swims into its mouth. */
    public static boolean hurts(boolean fighting, boolean inMouth) {
        return fighting || inMouth;
    }

    /** Whether a hit counts: only from a Spawnling at the fight step, while a weak spot is open, close to that spot. */
    public static boolean takes(boolean spawnling, int step, boolean open, double toSpot) {
        return spawnling && canPickFight(step) && open && toSpot <= SPOT_REACH;
    }

    /** Whether it is back in a pool last beaten on {@code beatenDay} ({@code -1}: never). */
    public static boolean back(long beatenDay, long today) {
        return beatenDay < 0 || today - beatenDay >= RETURN_DAYS;
    }

    /** Whether a reward roll in [0, 1) wins the crest. */
    public static boolean crest(double roll) {
        return roll < CREST_CHANCE;
    }

    /** The weak spot that opens after this many moves. */
    public static int spot(int moves) {
        return Math.floorMod(moves, SPOTS);
    }

    /** Its moves, in the order it uses them. */
    public enum Move {
        /** A cone of pull toward its mouth: swim sideways out of it. */
        GULP(MoveRules.Weight.SIGNATURE, 40, 4f),
        /** A wide tail sweep at its own depth: go over or under. */
        SWEEP(MoveRules.Weight.HEAVY, 10, 3f),
        /** A charge along a line: get off the line. */
        CHARGE(MoveRules.Weight.SIGNATURE, 24, 4f);

        public final MoveRules.Weight weight;
        /** Ticks the move lasts once it starts, and the damage it does (half-hearts). */
        public final int acts;
        public final float damage;

        Move(MoveRules.Weight weight, int acts, float damage) {
            this.weight = weight;
            this.acts = acts;
            this.damage = damage;
        }

        /** Ticks of warning before it lands: a boss's tell. */
        public int tell() {
            return weight.tell(MoveRules.Tempo.BOSS);
        }

        public Move next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** The gulp's reach and half-angle: a Spawnling ahead of its mouth within this cone is pulled in. */
    public static final double GULP_RANGE = 6, GULP_HALF_ANGLE = 35, GULP_PULL = 0.08;
    /** The sweep's reach and the depth band it covers. */
    public static final double SWEEP_RANGE = 3.5, SWEEP_BAND = 0.7;
    /** How far off its charge line a Spawnling is safe, and the charge's speed in blocks a tick. */
    public static final double CHARGE_WIDTH = 1.2, CHARGE_SPEED = 0.35;

    /** Whether a point {@code ahead} blocks in front of its mouth and {@code aside} blocks off its line is in the gulp's cone. */
    public static boolean inGulp(double ahead, double aside) {
        if (ahead <= 0 || ahead > GULP_RANGE) return false;
        return Math.toDegrees(Math.atan2(Math.abs(aside), ahead)) <= GULP_HALF_ANGLE;
    }

    /** Whether the sweep hits something this far away and this far above or below it. */
    public static boolean sweepHits(double distance, double dy) {
        return distance <= SWEEP_RANGE && Math.abs(dy) < SWEEP_BAND;
    }

    /** Whether the charge hits something this far off its line. */
    public static boolean chargeHits(double offLine) {
        return Math.abs(offLine) < CHARGE_WIDTH;
    }
}
