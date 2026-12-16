package dev.primordia.core.companion;

/**
 * Numbers and the state machine for Stealth ({@link Abilities#STEALTH}), from soft-padded feet. Kept free of
 * Minecraft so it is tested and tuned in one place.
 *
 * <p>How it plays: crouch and keep it up for {@link #FADE_TICKS} to fade from sight. While hidden, mobs and wild
 * creatures only notice you up close (their sight range is multiplied by {@link #visibility}), hunters that were
 * already after you lose track unless they are right on you, and wild herbivores don't bolt until you're near.
 * Your first strike from hiding is an ambush and hits harder. Standing up, sprinting, swimming, attacking, being
 * hurt or using an ability key reveals you; being forced out (a hit either way, or an ability) waits
 * {@link #REVEAL_COOLDOWN_TICKS} before you can fade again.
 *
 * <p>Body size is a trade, as everywhere else: small creatures hide better, big ones are harder to miss.
 *
 * <p>Borrowed from other games: Spore's Sneak comes in levels 1 to 5 from feet and other parts, and a higher level
 * lets you get closer before creatures see you ({@link #level}). Skyrim makes light and running give you away and
 * multiplies a sneak attack (x2 unarmed). Spore and Skyrim both break stealth when you attack.
 */
public final class StealthRules {
    private StealthRules() {}

    /** Ticks of crouching before you're hidden (1.5 s): long enough that it can't be toggled mid-fight. */
    public static final int FADE_TICKS = 30;
    /** After an ambush, a hit taken or an ability, this long (5 s) before you can fade again. */
    public static final int REVEAL_COOLDOWN_TICKS = 100;
    /**
     * Damage multiplier on the first strike from hiding. Stacks with a bite. Skyrim's base sneak attack is x2 for
     * unarmed and two-handed hits (x3 for one-handed blades), so x2 matches a bare-bodied creature.
     */
    public static final double AMBUSH_MULTIPLIER = 2.0;
    /** Highest stealth level, as in Spore's Sneak 1 to 5. */
    public static final int MAX_LEVEL = 5;
    /** Hidden or not, anything this close (blocks) still notices you; vanilla's own floor is 2. */
    public static final double SPOT_FLOOR = 2.0;
    /** Light level at or below which the dark helps you hide. */
    public static final int DARK_LIGHT = 7;

    /** Stealth level from the number of part instances that grant Stealth (a pair of padded feet is 2), 0..5. */
    public static int level(int stealthPartInstances) {
        return Math.max(0, Math.min(MAX_LEVEL, stealthPartInstances));
    }

    /**
     * How visible a hidden creature is, as a multiplier on a watcher's sight range (1 = fully visible).
     * Level 1 is seen at about 40% of normal range, level 5 at about 15% (normal size, lit, still).
     *
     * @param level  stealth level 1..5 ({@link #level}); 0 is treated as 1
     * @param scale  player scale (1.0 = 1.8 blocks tall), see {@link CombatRules#MIN_SCALE}
     * @param light  raw light level 0..15 where it stands
     * @param moving whether it is creeping rather than keeping still
     */
    public static double visibility(int level, double scale, int light, boolean moving) {
        int l = Math.max(1, Math.min(MAX_LEVEL, level));
        double v = 0.4 - (l - 1) * 0.0625;
        v *= Math.sqrt(clamp(scale, CombatRules.MIN_SCALE, CombatRules.MAX_SCALE));
        if (light <= DARK_LIGHT) v *= 0.6;
        if (moving) v *= 1.4;
        return clamp(v, 0.06, 0.6);
    }

    /** How far (blocks) a watcher with sight range {@code range} notices a hidden creature. */
    public static double spotRange(double range, double visibility) {
        return Math.max(range * visibility, SPOT_FLOOR);
    }

    /** Why someone stopped being hidden; decides whether the cooldown applies. */
    public enum Reveal {
        /** Stood up, or never finished fading. No cooldown: you chose to. */
        STOOD_UP(false),
        /** Sprinting or swimming. No cooldown. */
        MOVED(false),
        /** Struck from hiding (the ambush). */
        STRUCK(true),
        /** Got hurt. */
        HURT(true),
        /** Used an ability key. */
        ABILITY(true);

        public final boolean cooldown;

        Reveal(boolean cooldown) { this.cooldown = cooldown; }
    }

    /** What changed on a {@link State#tick}. */
    public enum Change { NONE, HIDDEN, REVEALED }

    /** One creature's stealth. Mutable; the game keeps one per player. */
    public static final class State {
        private int fade;
        private boolean hidden;
        private long blockedUntil = Long.MIN_VALUE;

        public boolean hidden() { return hidden; }

        /** Ticks of fading so far (0..{@link #FADE_TICKS}). */
        public int fade() { return fade; }

        /** Whether fading is on cooldown at game tick {@code now}. */
        public boolean blocked(long now) { return now < blockedUntil; }

        public int cooldownLeft(long now) { return (int) Math.max(0, blockedUntil - now); }

        /**
         * One game tick.
         *
         * @param can       has the Stealth ability, is in a stage that allows it and isn't downed
         * @param crouching holding crouch
         * @param exposed   sprinting, swimming or flying: can't hide
         */
        public Change tick(boolean can, boolean crouching, boolean exposed, long now) {
            if (!can || !crouching || exposed) {
                fade = 0;
                if (hidden) {
                    hidden = false;
                    return Change.REVEALED;
                }
                return Change.NONE;
            }
            if (hidden || blocked(now)) return Change.NONE;
            if (++fade >= FADE_TICKS) {
                hidden = true;
                return Change.HIDDEN;
            }
            return Change.NONE;
        }

        /** Breaks stealth (and any fade in progress). Returns true if it was hidden. */
        public boolean reveal(Reveal why, long now) {
            boolean was = hidden;
            hidden = false;
            fade = 0;
            if (why.cooldown && (was || why == Reveal.HURT || why == Reveal.ABILITY))
                blockedUntil = now + REVEAL_COOLDOWN_TICKS;
            return was;
        }
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
