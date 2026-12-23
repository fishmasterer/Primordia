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
    /**
     * Its Might is this many times the middle one of the players it may hunt ({@code might_factor}): the median, so one
     * strong player standing by doesn't make it too much for the rest. Until brief M's grades replace this.
     */
    public static final double MIGHT_FACTOR = 1.3;
    /** It grows a third bigger than its body. */
    public static final double LURKER_SCALE = 0.35;
    /** DNA for each player who took part when it falls: an alpha's hunt. */
    public static final int LURKER_DNA = 40;

    /** The Might it should have, against the median Might of the players it may hunt. */
    public static double lurkerMight(java.util.List<Double> huntable, double factor) {
        if (huntable.isEmpty()) return factor;
        double[] m = huntable.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        int n = m.length;
        double median = n % 2 == 1 ? m[n / 2] : (m[n / 2 - 1] + m[n / 2]) / 2;
        return Math.max(1, median) * factor;
    }

    // ---- who an event may touch ----------------------------------------------------------------------------------

    /**
     * Whether a hunting event's creature may go for a player: one whose stage the event lists, or one who struck it
     * first. Anyone else may watch, or join in by choice.
     */
    public static boolean mayHunt(boolean stageListed, boolean struckIt) {
        return stageListed || struckIt;
    }

    /** What stands where an event's blow lands. */
    public enum Bystander {
        /** A player (whose own rules, such as stage and creative, are checked first). */
        PLAYER,
        /** A wild creature or animal no one owns. */
        WILD,
        /** A creature of the event itself. */
        EVENT,
        /** A pack, Nest or tamed creature. */
        OWNED,
        /** A villager, or a tribe's or town's member. */
        MEMBER
    }

    /** An owned creature counts as with its owner while they are this close. */
    public static final double OWNER_NEAR = 32;

    /**
     * Whether a blow that hits everything in its reach (a falling star, a lunge) may hurt this: never a villager or a
     * tribe's or town's member, and an owned creature only while its owner is near, so nothing of an absent team's
     * is hurt.
     */
    public static boolean mayHurt(Bystander b, boolean ownerNear) {
        return switch (b) {
            case PLAYER, WILD, EVENT -> true;
            case OWNED -> ownerNear;
            case MEMBER -> false;
        };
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

    /**
     * Out at sea (its Spore job): a swimmer this many blocks or more from any shore, over water deep enough to hold it,
     * gets its shadow and then its lunge, wherever the area is.
     */
    public static final int OFFSHORE = 24;
    /** How much likelier a check is for a swimmer that far out than for someone on a shore ({@code deep_factor}). */
    public static final double DEEP_FACTOR = 3;

    /**
     * Whether a swimmer is out at sea: no land within {@link #OFFSHORE} blocks ({@code nearestLand} is -1 when none
     * was found that close) and the water under them deep enough.
     */
    public static boolean offshore(int nearestLand, int depthBelow) {
        return (nearestLand < 0 || nearestLand >= OFFSHORE) && depthBelow >= MIN_DEPTH;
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

    /** One creature the Visitors could come for: how far off, and whether a player's pack holds its kin. */
    public record Candidate<T>(T who, double distance, boolean packKin) {}

    /**
     * Who the Visitors come for: the nearest whose kin walks in a player's pack (they take what you care about, as in
     * Spore), or else the nearest of all. Null when there is no one.
     */
    public static <T> T visitorsPick(java.util.List<Candidate<T>> candidates) {
        Candidate<T> best = null;
        for (Candidate<T> c : candidates) {
            if (best == null || c.packKin() && !best.packKin() || c.packKin() == best.packKin() && c.distance() < best.distance()) best = c;
        }
        return best == null ? null : best.who();
    }

    // ---- the creature attack --------------------------------------------------------------------------------------

    /** The pack comes in from this far off, half from each side. */
    public static final int ATTACK_MIN = 20, ATTACK_MAX = 26;
    /** Each hunter's Might against the median of the players it may hunt: two to four of them make a real fight. */
    public static final double ATTACK_MIGHT_SHARE = 0.6;
    /** They give up on a target this far off, or once it reaches claimed land. */
    public static final int ATTACK_GIVE_UP = 48;
    /** DNA for each player who took part when the whole pack is down. */
    public static final int ATTACK_DNA = 20;

    /**
     * How many come: two, one more on half the rolls, one more again when more than one player may be hunted; never
     * more than four. Until brief M's grades for the place replace this.
     */
    public static int attackPack(int huntable, double roll) {
        int n = 2 + (roll >= 0.5 ? 1 : 0) + (huntable > 1 ? 1 : 0);
        return Math.max(2, Math.min(4, n));
    }

    /** Only players this close to the one they hunt make the hunters more: the rest of the area isn't in this fight. */
    public static final double ATTACK_GROUP = 16;

    /**
     * Each hunter's Might: 0.6 of the weaker of the hunted player and the median of the huntable players near them, so
     * a new player whose strong friends stand nearby is never sent hunters built for the friends.
     */
    public static double attackMight(double preyMight, java.util.List<Double> nearMights) {
        double median = nearMights.isEmpty() ? preyMight : lurkerMight(nearMights, 1);
        return Math.max(1, Math.min(Math.max(1, preyMight), median)) * ATTACK_MIGHT_SHARE;
    }

    /** How many of a pack of {@code n} come from the first side; the rest come from the other. */
    public static int firstSide(int n) {
        return (n + 1) / 2;
    }

    // ---- summoned help --------------------------------------------------------------------------------------------

    /** A player is in trouble below this share of their health, with a foe on them. */
    public static final double SUMMON_HEALTH_SHARE = 1.0 / 3;
    /** Allied creatures come from this far. */
    public static final double SUMMON_RANGE = 64;
    /** At most this many come. */
    public static final int SUMMON_HELPERS = 3;
    /** They fight beside the player this long. */
    public static final int SUMMON_TICKS = 60 * 20;

    public static boolean inTrouble(float health, float max, boolean foeNear) {
        return foeNear && max > 0 && health > 0 && health < max * SUMMON_HEALTH_SHARE;
    }

    /** Which Allied species comes: the one with most grown members within reach, ties to the lower id. Null for none. */
    public static String summonSpecies(java.util.Map<String, Integer> alliedNear) {
        String best = null;
        int most = 0;
        for (var e : new java.util.TreeMap<>(alliedNear).entrySet())
            if (e.getValue() > most) { most = e.getValue(); best = e.getKey(); }
        return best;
    }
}
