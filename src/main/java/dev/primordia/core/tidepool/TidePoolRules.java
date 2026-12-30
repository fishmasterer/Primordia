package dev.primordia.core.tidepool;

/**
 * The numbers of the Tide Pool stage: growth, size, food and DNA. A Spawnling eats Drift Food to grow through
 * {@link #STEPS} steps; each step makes it bigger, pays DNA and unlocks new swim parts ({@link SwimParts}). At full
 * size it can crawl onto land ({@link SwimToLand}).
 *
 * <p>Balance target: 30 to 60 minutes from hatching to crawling out, earning about what a land start earns in the
 * same time (see {@link #expectedDna}), so neither start is the better deal.
 */
public final class TidePoolRules {
    private TidePoolRules() {}

    /** Growth steps from hatchling to full size. */
    public static final int STEPS = 5;
    /**
     * Growth needed to finish each step, in order. 600 in all, about 100 morsels of any kind: with food always near (0.16 sea
     * life) that is a 12 to 16 minute run, like Spore's cell stage.
     */
    private static final int[] GROWTH_PER_STEP = {60, 90, 120, 150, 180};
    /** What each step took up to save version 1 (750 in all), to read an old save by ({@link #fromOldGrowth}). Never edit. */
    private static final int[] OLD_GROWTH_PER_STEP = {60, 90, 135, 195, 270};

    /** Growth saved under the old steps, as the same step and the same share of the way to the next one. */
    public static int fromOldGrowth(int old) {
        int lo = 0;
        for (int s = 0; s < STEPS; s++) {
            int need = OLD_GROWTH_PER_STEP[s];
            if (old < lo + need) return growthFor(s) + Math.max(0, old - lo) * GROWTH_PER_STEP[s] / need;
            lo += need;
        }
        return fullGrowth();
    }
    /** Body height in blocks at each step, from hatchling (0) to full size ({@link #STEPS}). Ends where land bodies start. */
    private static final double[] HEIGHT = {0.18, 0.24, 0.30, 0.36, 0.43, 0.50};
    /** DNA for reaching each step (1 to 5). */
    private static final int[] STEP_DNA = {20, 25, 30, 35, 40};
    /** DNA for crawling onto land at full size. */
    public static final int CRAWL_OUT_DNA = 60;

    /**
     * Growth from one plant morsel (kelp, seagrass, sea pickles) and one meat morsel (fish, micro-swimmers): the same, so
     * every fifth bite is a size-up ({@link #SIZE_GROWTH}) whatever you eat, and about 100 bites are full size.
     */
    public static final int PLANT_GROWTH = 6, MEAT_GROWTH = 6;

    // ---- the small size-ups --------------------------------------------------------------------------------
    /*
     * A growth step is up to 30 bites apart, a long time with nothing to show for it. So a Spawnling grows a little every
     * five bites, 20 times to full size: 2, 3, 4, 5 and 6 times in the five steps, the last of each being the step itself.
     */
    /** Growth between two size-ups: five bites. Every step's growth is a whole number of these. */
    public static final int SIZE_GROWTH = 30;

    /** Size-ups a Spawnling with this much growth has had, 0 to {@link #sizes}. */
    public static int size(int growth) {
        return Math.max(0, Math.min(sizes(), growth / SIZE_GROWTH));
    }

    /** Size-ups from hatchling to full size. */
    public static int sizes() {
        return fullGrowth() / SIZE_GROWTH;
    }

    /** Which size-up of its growth step this one is, from 1: the note it plays, one higher each time through a step. */
    public static int sizeInStep(int size) {
        int s = 0;
        while (s < STEPS - 1 && size * SIZE_GROWTH > growthFor(s + 1)) s++;
        return size - growthFor(s) / SIZE_GROWTH;
    }

    /** The least growth that keeps the size reached. Nothing takes a size-up back, so none is ever earned twice. */
    public static int sizeFloor(int growth) {
        return size(growth) * SIZE_GROWTH;
    }

    /** Body height in blocks at this much growth: it goes up with each size-up, evenly from one step's to the next's. */
    public static double heightAt(int growth) {
        int s = step(growth);
        if (s >= STEPS) return HEIGHT[STEPS];
        double share = (sizeFloor(growth) - growthFor(s)) / (double) GROWTH_PER_STEP[s];
        return HEIGHT[s] + (HEIGHT[s + 1] - HEIGHT[s]) * share;
    }

    /** The vanilla scale attribute value at this much growth. */
    public static double scaleAt(int growth) {
        return heightAt(growth) / 1.8;
    }

    /** Bits of food more than a swimmer's own that one you kill or drive off leaves, so a hunter grows as fast as a grazer. */
    public static final int KILL_EXTRA = 4;

    /** How many bits a swimmer killed or driven off by a Spawnling leaves. One that can't be eaten leaves none. */
    public static int killBits(int own) {
        return own <= 0 ? 0 : own + KILL_EXTRA;
    }

    /**
     * DNA every size-up is worth. Hunting pays as it goes, so a size-up only adds what hunting since the last one fell short of
     * ({@link #sizeDna}): a grazer is paid at a hunter's pace, and nobody is paid twice.
     */
    public static final int SIZE_DNA = 4;

    /** The DNA a size-up adds for a Spawnling that has hunted this much of it since the last one. */
    public static int sizeDna(int hunted) {
        return Math.max(0, SIZE_DNA - Math.max(0, hunted));
    }

    /** Half-hearts a bite of food gives back. */
    public static final float BITE_HEAL = 1f;

    /** How near food is pulled into the mouth, in blocks past the body: further on a phone, where a thumb steers less finely. */
    public static final double PULL = 0.9, PULL_PHONE = 1.8;
    /** Blocks a tick that food is pulled at. */
    public static final double PULL_SPEED = 0.16;
    /** DNA from one morsel: none since 0.16 (growth steps and kills pay instead), so plentiful food is no DNA farm. */
    public static final int PLANT_DNA = 0, MEAT_DNA = 0;

    /** Growth for a swimmer killed by a Spawnling's spikes, quills, zap, ink or a Pebbleshell it knocked, besides the hunt DNA: a plant bit's worth. */
    public static final int PART_KILL_GROWTH = 6;

    /** Ticks a Spawnling can stay out of water before it starts drying out, and the damage each second after. */
    public static final int DRY_TICKS = 200;
    public static final float DRY_DAMAGE = 1.0f;

    /**
     * Evolving takes a mate, as in the cell stage of the original game: with this much DNA a Spawnling can call
     * one. It appears a short swim away ({@link #MATE_MIN} to {@link #MATE_MAX} blocks) and waits; swimming
     * within {@link #MATE_MEET} blocks of it (or of a teammate's Spawnling) opens the Swim Editor for one save.
     */
    public static final int MATE_CALL_DNA = 20;
    public static final int MATE_MIN = 6, MATE_MAX = 10;
    public static final double MATE_MEET = 1.6;

    /**
     * A mate that has waited this long swims to its caller instead ({@link #MATE_APPROACH} blocks a tick), so a
     * call never turns into a hunt for a glow behind the kelp (0.19 review: a mate for every save risks a chore).
     */
    public static final int MATE_PATIENCE = 200;
    public static final double MATE_APPROACH = 0.08;

    /** Whether a waiting mate, this many ticks after the call, swims to its caller. */
    public static boolean mateApproaches(int ticksWaited) {
        return ticksWaited >= MATE_PATIENCE;
    }

    /** Whether a Spawnling with this much DNA, and no mate already waiting or met, can call one. */
    public static boolean canCallMate(int dna, boolean waiting, boolean met) {
        return !waiting && !met && dna >= MATE_CALL_DNA;
    }

    // ---- moisture ----------------------------------------------------------------------------------------
    /*
     * A Spawnling out of water dries out on a moisture meter, the way Minecraft's dolphins and axolotls and
     * Maneater's shark work, instead of taking damage. A damage race could be out-healed (Peaceful, food), paused
     * (rain) or reset (a splash from a bucket), and a teammate could revive a dried-out Spawnling forever. The
     * meter drains on land, pauses in rain or shallow water, and refills only in real water (a pool, not a
     * puddle). At zero the Spawnling is washed back to its pool: no damage, no death, like Spore never letting the
     * cell stage reach land.
     */
    /** Full moisture, in ticks on dry land: 30 seconds. */
    public static final int MOISTURE_MAX = 600;
    /** Refill per tick in real water: empty to full in 6 seconds. */
    public static final int MOISTURE_REFILL = 5;
    /** Water blocks needed around a Spawnling for the water to refill it (a pool, not a puddle or a bucket splash). */
    public static final int DEEP_WATER = 12;
    /** Below this the HUD warns, and the Spawnling is told to head back. */
    public static final int MOISTURE_LOW = 200;

    /** One tick of moisture: refills in deep water, holds in shallow water or rain, drains otherwise. */
    public static int moisture(int m, boolean deepWater, boolean shallowWater, boolean rain) {
        if (deepWater) return Math.min(MOISTURE_MAX, m + MOISTURE_REFILL);
        if (shallowWater || rain) return m;
        return Math.max(0, m - 1);
    }

    /** Growth lost when a Spawnling dies: a small cost, never a size-up. */
    public static final int DEATH_GROWTH_LOSS = 20;

    public static int afterDeath(int growth) {
        return Math.max(sizeFloor(growth), growth - DEATH_GROWTH_LOSS);
    }

    // ---- playing together ------------------------------------------------------------------------------
    /*
     * The pool's food and life are spawned around each Spawnling. Without care, friends swimming together split
     * one Spawnling's share. As Minecraft did with per-player mob caps in 1.18, caps count per Spawnling nearby.
     */
    /** A cap for {@code spawnlings} Spawnlings in the same water (at least one). */
    public static int sharedCap(int base, int spawnlings) {
        return base * Math.max(1, spawnlings);
    }

    /** Teammates within this many blocks of a kill get an assist share of its DNA. */
    public static final double HUNT_SHARE_RANGE = 16;

    /** A teammate's assist share of a kill's DNA: half, rounded up. */
    public static int huntAssist(int dna) {
        return (dna + 1) / 2;
    }

    /** Revive by touch: a teammate staying this close to a downed Spawnling for this long brings it back. */
    public static final double REVIVE_TOUCH_RANGE = 1.2;
    public static final int REVIVE_TOUCH_TICKS = 40;

    /** A teammate's pool this close to your Nest is shared, so friends hatch and respawn together. */
    public static final int TEAM_POOL_RANGE = 32;

    /** How far from a Nest the water for a sea start may be, in blocks. */
    public static final int SEA_START_RANGE = 12;
    /** How many water blocks a sea start needs around the start point, so it is a pool and not a puddle. */
    public static final int SEA_START_MIN_WATER = 24;

    /** Total growth needed to reach {@code step} (0 for step 0). */
    public static int growthFor(int step) {
        int total = 0;
        for (int i = 0; i < Math.min(step, STEPS); i++) total += GROWTH_PER_STEP[i];
        return total;
    }

    /** Total growth to full size. */
    public static int fullGrowth() {
        return growthFor(STEPS);
    }

    /** The step a Spawnling with this much growth has reached, 0 to {@link #STEPS}. */
    public static int step(int growth) {
        int s = 0;
        while (s < STEPS && growth >= growthFor(s + 1)) s++;
        return s;
    }

    public static boolean fullSize(int growth) {
        return step(growth) >= STEPS;
    }

    /** Progress through the current step, 0 to 1 (1 at full size), for the growth meter. */
    public static double stepProgress(int growth) {
        int s = step(growth);
        if (s >= STEPS) return 1;
        int lo = growthFor(s), hi = growthFor(s + 1);
        return Math.max(0, Math.min(1, (growth - lo) / (double) (hi - lo)));
    }

    /** Body height in blocks at the start of a step ({@link #heightAt} between them). */
    public static double height(int step) {
        return HEIGHT[Math.max(0, Math.min(STEPS, step))];
    }

    /** The vanilla scale attribute value for a step (a player is 1.8 blocks tall at scale 1). */
    public static double scale(int step) {
        return height(step) / 1.8;
    }

    /**
     * A Spawnling's bite in half-hearts at a step, whatever it holds. Every melee bite lands this in full: a strike
     * ({@link SwimHunting#STRIKE}) kills a Glimmerfry in one bite and a Needlemaw in two, from hatching on.
     */
    public static float bite(int step) {
        return 2.0f + 0.5f * Math.max(0, Math.min(STEPS, step));
    }

    /** What a Spawnling's body takes off a player's 3 blocks of reach to creatures: it bites from 2 blocks. */
    public static final double REACH = -1.0;

    /** Hitbox width at a step: a swimmer is about as wide as it is tall. */
    public static double width(int step) {
        return height(step) * 0.9;
    }

    /** DNA for reaching {@code step} (1 to {@link #STEPS}); 0 otherwise. */
    public static int stepDna(int step) {
        return step >= 1 && step <= STEPS ? STEP_DNA[step - 1] : 0;
    }

    /** Steps newly reached when growth goes from {@code before} to {@code after}, oldest first. */
    public static int[] stepsReached(int before, int after) {
        int a = step(before), b = step(after);
        if (b <= a) return new int[0];
        int[] out = new int[b - a];
        for (int i = 0; i < out.length; i++) out[i] = a + 1 + i;
        return out;
    }

    /**
     * DNA a whole Tide Pool run pays, whatever is eaten: every step, every size-up and crawling out, 290 in all. Hunting counts toward
     * the size-ups ({@link #sizeDna}), so only a run of hard fights pays a little more. A hunter's run came to about this
     * before, and a grazer's to 210. Land pays 100 to 230 in the same 12 to 16 minutes; the extra is the sea start's head start.
     */
    public static int expectedDna(int plantMorsels, int meatMorsels) {
        int dna = plantMorsels * PLANT_DNA + meatMorsels * MEAT_DNA + sizes() * SIZE_DNA + CRAWL_OUT_DNA;
        for (int s = 1; s <= STEPS; s++) dna += stepDna(s);
        return dna;
    }
}
