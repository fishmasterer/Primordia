package dev.primordia.core.progress;

/**
 * Roaming giants, after the original's epic creatures (very rare, huge, hostile, can't be socialised, ignore
 * sneaking creatures, allied at once with players allied to their species; Spore Wiki, "Creature Stage"): rare, huge members of a biome's own wild species that wander the overworld for a few days.
 * They can't be befriended or calmed for good, they hit very hard and they pay well when felled.
 * Unlike the apex they are not tied to a lair or to the stage goal. Pure numbers, so the core tests can check them.
 */
public final class GiantRules {
    private GiantRules() {}

    // ---- spawning ------------------------------------------------------------------------------------------

    /** Each player is checked this often (ticks; a multiple of the 40-tick goal tick). */
    public static final int CHECK_TICKS = 1200;
    /** Chance per check that a giant appears near a player who may see one: about one every half hour of play. */
    public static final double SPAWN_CHANCE = 1.0 / 30;
    /** Giants only wander toward players at this evolution level or above. */
    public static final int MIN_LEVEL = 2;
    /** After a giant appears near you, none appears near you again for this long (ticks): an hour. */
    public static final int PLAYER_COOLDOWN_TICKS = 72_000;
    /** No new giant if one is already roaming this close (blocks). */
    public static final double NEARBY_RADIUS = 192;
    /** Most giants loaded in a world at once. */
    public static final int WORLD_CAP = 2;
    /** A new giant appears this far from the player (blocks): out of sight at first, but close enough to hear. */
    public static final int SPAWN_MIN = 48, SPAWN_MAX = 80;
    /** It roams for three days, then leaves once nobody is near. */
    public static final long ROAM_TICKS = 3 * 24_000L;
    public static final double LEAVE_RANGE = 64;

    /** Whether a giant should appear near this player on this check; {@code roamedStage} is Creature or Civilization, as in Spore, or Tribe, which is ours. {@code roll} is uniform in [0, 1). */
    public static boolean shouldSpawn(int level, boolean overworld, boolean roamedStage, int giantsInWorld,
                                      boolean giantNearby, boolean onCooldown, double roll) {
        return overworld && roamedStage && level >= MIN_LEVEL && giantsInWorld < WORLD_CAP && !giantNearby
                && !onCooldown && roll < SPAWN_CHANCE;
    }

    /** Whether a giant that appeared at {@code born} may leave now: its days are up and nobody is watching. */
    public static boolean mayLeave(long born, long now, boolean playerNear) {
        return now - born >= ROAM_TICKS && !playerNear;
    }

    // ---- size and fight ------------------------------------------------------------------------------------

    /** Size against a normal member of its species. Kept below 3 so its bulk can still find paths through the world. */
    public static final double SCALE = 2.5;
    /**
     * Fixed numbers (not part-based): a 30 to 75 second fight for a level-3 player in iron with a pack of two, by
     * {@code FightModel} in the tests. A stomp takes about a third of that player's health.
     */
    public static final double HEALTH = 300, ARMOUR = 12, TOUGHNESS = 6, ATTACK = 9;
    /** Strangers this close are trampled; players Allied with its species may walk alongside it. */
    public static final double TERRITORY = 12;

    /** Whether a giant goes for a player on sight: not if they sneak or are Allied with its species, else when close. */
    public static boolean notices(boolean allied, boolean sneaking, double distance) {
        return !allied && !sneaking && distance < TERRITORY;
    }

    /** Footsteps: a heavy step this often while it walks, felt as a tremor within 24 blocks (the research catalogue's cue). */
    public static final int STEP_TICKS = 16;
    public static final double TREMOR_RANGE = 24, STEP_SHAKE = 0.3;
    /** Wild creatures run from a giant this close. */
    public static final float FLEE_RANGE = 16;

    /** Screen shake from a giant's step or stomp: full strength at its feet, nothing at {@code range}. */
    public static double shake(double strength, double distance, double range) {
        if (distance >= range) return 0;
        double k = 1 - Math.max(0, distance) / range;
        return strength * k * k;
    }

    // ---- the Drifting Giant --------------------------------------------------------------------------------

    /** The niche whose species it is a giant of: it eats what drifts in the water, and hunts nobody. */
    public static final String DRIFTERS = "drifters";
    /** It is put only where the water is this deep, and this deep all round it, blocks. */
    public static final int SEA_DEPTH = 10, SEA_DEPTH_ROUND = 8, SEA_ROOM = 6;
    /** It swims this far under the surface, blocks. */
    public static final int SEA_DRAUGHT = 5;
    /** Its loop round where it came: how wide, how far on it aims each time, and its pace. */
    public static final double LOOP = 24, LOOP_STEP = Math.toRadians(35), LOOP_PACE = 0.6;
    /** It blows this often (ticks), and that is heard this far, blocks. */
    public static final int BLOW_TICKS = 300;
    /** With everyone it fights out of the water and out of its reach for this long it lets them be (20 s, ticks), as a boss on land that finds no way does. */
    public static final int LETS_BE_TICKS = 400;
    /** It hunts nobody, and has a gentler body than a giant on land. */
    public static final double SEA_HEALTH = 270;
    /** The wave off its tail is a wall in open water: this far over its back and under its belly too, blocks. Depth is no way out of it. */
    public static final double WAVE_TALL = 4;

    /** Where on its loop, as an angle round the middle, it heads next from here. */
    public static double next(double dx, double dz) { return Math.atan2(dz, dx) + LOOP_STEP; }

    // ---- the Burrowing Giant -------------------------------------------------------------------------------

    /** The niche whose species it is a giant of. */
    public static final String DIGGERS = "grub_diggers";
    /** Its claws give fewer openings than another giant's jaws, and nobody can strike it while it is under, so it has less to wear down. */
    public static final double CAVE_HEALTH = 230;
    /** It comes up only in a hall this high, with a floor this far round it that is nearly level, blocks. */
    public static final int HALL_HIGH = 8, HALL_ROUND = 3;
    /** A new one comes up this far from a player who is underground, and no further above or below them than this, blocks. */
    public static final int CAVE_MIN = 20, CAVE_MAX = 56, CAVE_UP = 16;
    /** Left alone it goes under about this often (ticks), and comes up this far off, blocks. */
    public static final int UNDER_EVERY = 500, UNDER_MIN = 8, UNDER_MAX = 40;
    /** Going under and coming up take this long, ticks, and it covers this many blocks a tick between them. */
    public static final int UNDER_SINKS = 20, UNDER_RISES = 20;
    public static final double UNDER_SPEED = 0.5;

    // ---- reward --------------------------------------------------------------------------------------------

    /** DNA for felling a giant (on top of the normal kill DNA), every time: they are rare. */
    public static final int DNA = 150;
    /** Part samples it leaves: parts you don't have yet, its own first. */
    public static final int SAMPLES = 1;
    /** Bones it leaves, for the Nest and for bragging. */
    public static final int BONES_MIN = 6, BONES_MAX = 12;

    // ---- messages ------------------------------------------------------------------------------------------

    /** Compass words for a direction in Minecraft's world (north is -z, east is +x). */
    public static String direction(double dx, double dz) {
        if (Math.abs(dx) < 1e-9 && Math.abs(dz) < 1e-9) return "right here";
        double deg = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, 90 = east
        String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        int i = (int) Math.floorMod(Math.round(deg / 45.0), 8L);
        return names[i];
    }
}
