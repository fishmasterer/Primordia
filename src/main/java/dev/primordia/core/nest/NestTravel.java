package dev.primordia.core.nest;

/**
 * Travelling between Nests (Nest system design): from inside one Nest's ring to another you have already been to, in
 * the same world. It is free; the cap on Nests ({@link NestLevels#maxNests}) is what keeps it from replacing the walk.
 * The world side is {@code nest/NestTravels}.
 */
public final class NestTravel {
    private NestTravel() {}

    /** How long the player lies curled up before they wake at the other Nest. */
    public static final int CURL_TICKS = 60;
    /** An enemy this close (blocks) keeps you here, and so does a hit taken this lately. */
    public static final double ENEMY_RANGE = 16;
    public static final int HIT_TICKS = 200;
    /** Getting up and walking this far (blocks) ends the curl-up. */
    public static final double STIR = 1.5;

    /** Why a trip can't be made, by what stands in the way. {@link #key} is a lang key under {@code primordia.msg.}. */
    public enum Refusal {
        /** Not in a ring you may use, or the other Nest is not one you may travel to. */
        NO_NEST, HERE, OTHER_WORLD, CLOSED, NOT_VISITED, MIGRATING, RAID, BOSS, HURT, ENEMY;

        public String key() { return "nest.travel." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** What is known of the Nest one would travel to. */
    public record Target(boolean here, boolean sameWorld, boolean own, boolean ally, boolean open, boolean visited, boolean raided) {}

    /** What keeps the traveller where they are. */
    public record Traveller(boolean inRing, boolean migrating, boolean raided, boolean bossFight, long sinceHit, boolean enemyNear) {}

    /** The first thing in the way, or null. The place comes before the moment, so a tab says what waiting won't change. */
    public static Refusal refusal(Traveller who, Target to) {
        if (!who.inRing || !to.own && !to.ally) return Refusal.NO_NEST;
        if (to.here) return Refusal.HERE;
        if (!to.sameWorld) return Refusal.OTHER_WORLD;
        if (!to.own && !to.open) return Refusal.CLOSED;
        if (!to.own && !to.visited) return Refusal.NOT_VISITED;
        if (who.migrating) return Refusal.MIGRATING;
        if (who.raided || to.raided) return Refusal.RAID;
        if (who.bossFight) return Refusal.BOSS;
        if (who.sinceHit < HIT_TICKS) return Refusal.HURT;
        return who.enemyNear ? Refusal.ENEMY : null;
    }
}
