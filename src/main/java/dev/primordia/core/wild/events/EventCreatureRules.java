package dev.primordia.core.wild.events;

import dev.primordia.core.companion.BossPhases;

/**
 * The creatures and ships of wild events, pure: how strong the Night Lurker comes, what keeps it off, how the Tidemaw
 * lunges, and what the Visitors may lift. Numbers are starting values, to move after a playtest; a data file's
 * {@code numbers} can override the ones named there.
 */
public final class EventCreatureRules {
    private EventCreatureRules() {}

    // ---- the Night Lurker -----------------------------------------------------------------------------------------

    /** It circles this far out during the lead-in. */
    public static final int CIRCLE_MIN = 16, CIRCLE_MAX = 20;
    /** It won't step where the light is this bright or brighter: a ring of torches holds it off. */
    public static final int LIGHT_LIMIT = 10;
    /** Nor this close to a lit campfire or a fire. */
    public static final int FIRE_RANGE = 6;
    /** It only comes to a player this far from any Nest. */
    public static final int NEST_DISTANCE = 48;
    /** Its Might is this many times the strongest Creature-stage player's in the area ({@code might_factor}). */
    public static final double MIGHT_FACTOR = 1.3;
    /** It grows a third bigger than its body. */
    public static final double LURKER_SCALE = 0.35;
    /** DNA for each player who took part when it falls: an alpha's hunt. */
    public static final int LURKER_DNA = 40;

    /** The Might it should have, against the strongest player in the area. */
    public static double lurkerMight(double strongestPlayer, double factor) {
        return Math.max(1, strongestPlayer) * factor;
    }

    /**
     * What its health and attack are multiplied by so its Might comes to {@code target} from {@code current}. Might
     * goes with the root of health times attack, so scaling both by k scales Might by k. Never weaker than its body,
     * never more than eight times it.
     */
    public static double strengthFactor(double target, double current) {
        if (current <= 0) return 1;
        return Math.max(1, Math.min(8, target / current));
    }

    /** Whether a spot holds it off: bright, or by a fire. */
    public static boolean heldOff(int light, boolean fireNear) {
        return light >= LIGHT_LIMIT || fireNear;
    }

    // ---- the Tidemaw ----------------------------------------------------------------------------------------------

    /** The water it rises from: this deep and this wide at least. */
    public static final int MIN_DEPTH = 12, MIN_WIDTH = 16;
    /** It comes for a player this close to such water. */
    public static final int SHORE_RANGE = 6;
    /** Its lunge reaches this far inland from the water's edge. */
    public static final double REACH = 5;
    public static final int LUNGES = 3;
    /** Damage of one lunge that lands. */
    public static final float LUNGE_DAMAGE = 9;
    /** While its head is under, it takes this share of any hit: it can't be beaten from shore. */
    public static final double UNDER_SHARE = 0.1;
    /** A lunge braced or dodged pays this much DNA, the first time each day. */
    public static final int DODGE_DNA = 5;
    /** It grows this much bigger than its body. */
    public static final double TIDEMAW_SCALE = 1.5;

    public static boolean deepEnough(int depth, int width) {
        return depth >= MIN_DEPTH && width >= MIN_WIDTH;
    }

    /** What a hit of {@code amount} does to it. */
    public static float takes(boolean headUnder, float amount) {
        return headUnder ? (float) (amount * UNDER_SHARE) : amount;
    }

    /** Whether something {@code inland} blocks from the water's edge is in its reach. */
    public static boolean inReach(double inland) {
        return inland <= REACH;
    }

    // ---- the Visitors ---------------------------------------------------------------------------------------------

    /** They come for a herd within this many blocks of a player. */
    public static final int HERD_RANGE = 48;
    /** The whole visit. */
    public static final int VISIT_SECONDS = 40;
    /** Standing a species gives a player who drove the ship off its member, once a day. */
    public static final int DEFENDED_STANDING = 5;
    /** The ship hovers this high over the herd. */
    public static final int HOVER = 12;

    /**
     * Whether the ship may lift this creature: a grown wild one, and never a young one, an alpha, a boss, a pack or
     * Nest creature, a tribe member or a player.
     */
    public static boolean mayLift(boolean grown, boolean alpha, boolean boss, boolean owned, boolean tribe, boolean player) {
        return grown && !alpha && !boss && !owned && !tribe && !player;
    }

    // ---- every event creature -------------------------------------------------------------------------------------

    /** Extra health and stagger for each player after the first who hurts it, as for a boss. */
    public static double toughness(int players) {
        return BossPhases.toughness(players);
    }
}
