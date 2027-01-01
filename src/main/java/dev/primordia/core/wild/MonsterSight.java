package dev.primordia.core.wild;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Elements;

import java.util.Set;

/**
 * What a Minecraft monster makes of the body a player has: how far off it notices them, whether it goes in alone, and how
 * long it thinks about it ({@code docs/monsters.md}). Pure rules; {@code neoforge/vanilla/MonsterReads} acts on them.
 *
 * <p>Whether a player is prey is the food chain's own question ({@link FoodChain#takesOn}), so a valley's hunters and the
 * night's monsters weigh a body the same way.
 */
public final class MonsterSight {
    private MonsterSight() {}

    // ---- who reads a body -----------------------------------------------------------------------------------------

    /** Bosses by name, as not every one of them is in the {@code c:bosses} tag. */
    private static final Set<String> BOSSES = Set.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden", "minecraft:elder_guardian");
    /** Piglins and hoglins have minds of their own and are left as they are. */
    private static final Set<String> NETHER_PEOPLES = Set.of("minecraft:piglin", "minecraft:piglin_brute", "minecraft:zombified_piglin", "minecraft:hoglin", "minecraft:zoglin");

    /**
     * Whether a monster reads bodies at all.
     *
     * @param id      its entity type, such as {@code minecraft:zombie}
     * @param bossTag whether it is in the {@code c:bosses} tag
     * @param raiding whether it belongs to a raid that is going on
     */
    public static boolean reads(String id, boolean bossTag, boolean raiding) {
        return !bossTag && !raiding && !BOSSES.contains(id) && !NETHER_PEOPLES.contains(id) && !id.startsWith("primordia:");
    }

    /** Whether it is Minecraft's own. Another mod's monster notices and weighs a body, and that is all. */
    public static boolean vanilla(String id) { return id.startsWith("minecraft:"); }

    // ---- how far a body is noticed --------------------------------------------------------------------------------

    /** The height that is noticed from as far as ever: a human's. */
    public static final double HUMAN = 1.8;
    public static final double LEAST = 0.6, MOST = 1.6;
    /** What quiet feet take off. Hiding has numbers of its own ({@code StealthRules}) and is not counted here. */
    public static final double QUIET = 0.8;
    /** What a light gives away: the same as for everything else that looks for a glowing body. */
    public static final double GLOW = Elements.GLOW_NOTICED;
    /** To a drowned, a swimmer in the water is one more shape in it. */
    public static final double SWIMMER = 0.6;
    /** A body under this height is a spider's meal: noticed from further off, and leapt at from further off. */
    public static final double SMALL = 1.0, SPIDER = 1.25;
    /** Minecraft's spiders leap from 2 to 4 blocks away, and at a small body from this far. */
    public static final double LEAP_FROM = 4, LEAP_TO = 4 * SPIDER;

    /** Which monster looks, where that matters. */
    public enum Eyes { ANY, SPIDER, DROWNED }

    public static boolean small(double height) { return height < SMALL; }

    /**
     * How far off a body is noticed, as a share of the usual distance.
     *
     * @param height  in blocks
     * @param inWater whether the player is in water
     */
    public static double noticed(double height, Set<String> abilities, boolean inWater, Eyes eyes) {
        double v = height / HUMAN;
        if (abilities.contains(Abilities.STEALTH)) v *= QUIET;
        if (abilities.contains(Abilities.GLOW)) v *= GLOW;
        v = clamp(v);
        if (eyes == Eyes.SPIDER && small(height)) v *= SPIDER;
        if (eyes == Eyes.DROWNED && inWater && (abilities.contains(Abilities.GILLS) || abilities.contains(Abilities.SWIM))) v *= SWIMMER;
        return clamp(v);
    }

    private static double clamp(double v) { return Math.max(LEAST, Math.min(MOST, v)); }

    // ---- prey or not ----------------------------------------------------------------------------------------------

    /** How many it takes before they go for a body none of them would alone, and how near the player they have to be. */
    public static final int PACK = FoodChain.MAX_PACK;
    public static final double PACK_RANGE = 12;
    /** One that holds back stays between these, and fights whoever comes closer than {@link #TOO_CLOSE}. */
    public static final double HOLD_NEAR = 6, HOLD_FAR = 8, TOO_CLOSE = 3;
    /** It follows on once the player is this far off. */
    public static final double HOLD_LET_GO = 10;
    /** One that backs away stops here, just inside most monsters' sight, and follows on once the player is further off than the second. */
    public static final double BACKED_OFF = 14, BACKED_LET_GO = 16;
    /** The longest it holds back from one player in one encounter, and how long it must have lost them for the next encounter. */
    public static final int HOLD_TICKS = 20 * 20, HOLD_TICKS_HARD = 5 * 20, FORGET_TICKS = 30 * 20;

    /** Whether this body is more than such a monster takes on by itself. */
    public static boolean tooBigAlone(double monsterHealth, double playerHealth) { return !FoodChain.takesOn(monsterHealth, 1, playerHealth); }

    /** Whether it holds back with {@code pack} monsters there, itself counted. */
    public static boolean holdsBack(double monsterHealth, int pack, double playerHealth) {
        return pack < PACK && tooBigAlone(monsterHealth, playerHealth);
    }

    public static int holdTicks(boolean hard) { return hard ? HOLD_TICKS_HARD : HOLD_TICKS; }

    /** Whether it backs away while it holds back: fear is for the living. */
    public static boolean backsAway(boolean undead, boolean vanilla, Set<String> abilities) {
        return !undead && vanilla && abilities.contains(Abilities.INTIMIDATE);
    }

    /**
     * One monster and one player, from first sight until it has lost them for {@link #FORGET_TICKS}. Once it has gone in it
     * doesn't think again, and it goes in at the latest when its time is up, so it is never harmless for good.
     */
    public static final class Meeting {
        private long since = -1, seen;
        private boolean in;

        public Meeting(long now) { seen = now; }

        /** Call while it is after the player. */
        public void seen(long now) { seen = now; }

        public boolean over(long now) { return now - seen > FORGET_TICKS; }

        /** It was hurt by the player, and goes in. */
        public void hurt() { in = true; }

        public boolean in() { return in; }

        /**
         * Whether it holds back now, in sight of the player and near enough to choose.
         *
         * @param pack how many monsters there are, itself counted
         */
        public boolean holds(long now, double monsterHealth, int pack, double playerHealth, double distance, boolean hard) {
            if (in || !tooBigAlone(monsterHealth, playerHealth)) return false;
            if (since < 0) since = now;
            if (pack >= PACK || distance < TOO_CLOSE || now - since >= holdTicks(hard)) in = true;
            return !in;
        }
    }

    // ---- a Flare --------------------------------------------------------------------------------------------------

    public static final double FLARE_RANGE = 8;
    public static final int FLARE_TICKS = 5 * 20, FLARE_REST = 30 * 20;

    /** Whether a Flare turns a monster that is after the player. */
    public static boolean flinches(boolean undead, boolean vanilla, double monsterHealth, double playerHealth) {
        return !undead && vanilla && playerHealth >= monsterHealth;
    }

    // ---- in words -------------------------------------------------------------------------------------------------

    /** A zombie's health: what the body's line in the editor is measured by. */
    public static final double ZOMBIE = 20;

    /** How far off the night sees a body: {@code near}, {@code human} or {@code far}. */
    public static String seen(double height, Set<String> abilities) {
        double v = noticed(height, abilities, false, Eyes.ANY);
        return v < 0.85 ? "near" : v > 1.15 ? "far" : "human";
    }

    /** What the night does about it: {@code left} alone by one zombie, or {@code hunted}. */
    public static String prey(double playerHealth) { return tooBigAlone(ZOMBIE, playerHealth) ? "left" : "hunted"; }
}
