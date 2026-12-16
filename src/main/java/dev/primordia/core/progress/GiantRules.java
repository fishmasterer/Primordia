package dev.primordia.core.progress;

/**
 * Roaming giants: rare, huge members of a biome's own wild species that wander the overworld for a few days.
 * They can't be befriended or calmed for good, they stamp the ground around them and they pay well when felled.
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

    /** Whether a giant should appear near this player on this check. {@code roll} is uniform in [0, 1). */
    public static boolean shouldSpawn(int level, boolean overworld, boolean creatureStage, int giantsInWorld,
                                      boolean giantNearby, boolean onCooldown, double roll) {
        return overworld && creatureStage && level >= MIN_LEVEL && giantsInWorld < WORLD_CAP && !giantNearby
                && !onCooldown && roll < SPAWN_CHANCE;
    }

    /** Whether a giant that appeared at {@code born} may leave now: its days are up and nobody is watching. */
    public static boolean mayLeave(long born, long now, boolean playerNear) {
        return now - born >= ROAM_TICKS && !playerNear;
    }

    // ---- size and fight ------------------------------------------------------------------------------------

    /** Size against a normal member of its species. Kept below 3 so its bulk can still find paths through the world. */
    public static final double SCALE = 2.5;
    /** Fixed numbers (not part-based): a 30 to 75 second fight for a level-3 player in iron with a pack of two. */
    public static final double HEALTH = 450, ARMOUR = 12, TOUGHNESS = 6, ATTACK = 15;
    /** Strangers this close are trampled; players Allied with its species may walk alongside it. */
    public static final double TERRITORY = 12;

    /** The stomp: a short rear-up, then a slam that hits everything around it. */
    public static final int STOMP_COOLDOWN_TICKS = 120, STOMP_WINDUP_TICKS = 14;
    public static final double STOMP_RADIUS = 5, STOMP_DAMAGE = 0.7, STOMP_LIFT = 0.55, STOMP_PUSH = 1.4;
    /** How close (beyond its own half-width) a target must be for it to rear up. */
    public static final double STOMP_TRIGGER = 3;

    /** Footsteps: a heavy step this often while it walks, felt as a light tremor this far away. */
    public static final int STEP_TICKS = 16;
    public static final double TREMOR_RANGE = 28, STEP_SHAKE = 0.18, STOMP_SHAKE = 0.8, STOMP_SHAKE_RANGE = 20;

    /** Seconds to fell a giant, by the same model as the apex. */
    public static double fightSeconds(double playerHit, double playerInterval, int packSize, double packHit) {
        double dps = StageGoals.afterArmour(playerHit, ARMOUR, TOUGHNESS) / playerInterval
                + packSize * StageGoals.afterArmour(packHit, ARMOUR, TOUGHNESS);
        return HEALTH / dps;
    }

    /** Screen shake from a giant's step or stomp: full strength at its feet, nothing at {@code range}. */
    public static double shake(double strength, double distance, double range) {
        if (distance >= range) return 0;
        double k = 1 - Math.max(0, distance) / range;
        return strength * k * k;
    }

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
