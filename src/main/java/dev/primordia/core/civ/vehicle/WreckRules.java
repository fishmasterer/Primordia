package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A wreck, and who may hurt a town's vehicle (docs/vehicles.md, "Wrecks" and "Who may do what"). Pure: every number is a starting point.
 */
public final class WreckRules {
    private WreckRules() {}

    public static final int DAY = 24000;
    /** How long a wreck stays, in ticks: 7 days in the game. */
    public static final long STAYS = 7L * DAY;
    /** How long before a town at war with its owners may open one, in ticks: 10 minutes. */
    public static final int ENEMY_WAITS = 10 * 60 * 20;
    /** The most wrecks a town has lying about; the oldest is brought home early to make room. */
    public static final int MOST = 20;
    /** How long an empty vehicle may stand on another town's pad or in its gate, in seconds. */
    public static final int IN_THE_WAY = 10 * 60;
    /** Of every {@code BROKEN} parts one is gone from a wreck, for how it looks. */
    private static final int BROKEN = 3;

    /** Days left, counting the one that has begun; 0 once its time is up. */
    public static int daysLeft(long until, long now) {
        return (int) Math.max(0, (until - now + DAY - 1) / DAY);
    }

    /**
     * Whether someone may open a wreck.
     *
     * @param owners whether they are of the town it was
     * @param war    whether their town is at war with it
     * @param age    ticks since it was wrecked
     */
    public static boolean mayOpen(boolean owners, boolean war, long age) {
        return owners || war && age >= ENEMY_WAITS;
    }

    /** Who strikes a vehicle: nobody in particular (fire, a trap), its own town, a player of another or their creature, or any other creature. */
    public enum Striker { NOBODY, OWN, PLAYER, CREATURE }

    /**
     * Whether a blow on a town's vehicle counts.
     *
     * @param fight  whether its town is in a siege, a raid or the like here
     * @param war    whether the player's town is at war with its own; for a blow that is nobody's, whether any is
     * @param home   whether it stands on its own town's land
     * @param parked whether nobody is aboard
     */
    public static boolean hurts(Striker by, boolean fight, boolean war, boolean home, boolean parked) {
        if (fight) return by != Striker.PLAYER || war;
        if (parked && home) return false; // whatever does it
        return switch (by) {
            case OWN -> true;
            case PLAYER -> war && !home;
            case NOBODY -> war || !parked; // or a stranger's bucket of lava would do in peace what their sword may not
            case CREATURE -> !parked;
        };
    }

    /** What is left of a design to be seen: every few parts one is gone, always the same ones, and never the last. */
    public static ShipLayout husk(ShipLayout l) {
        List<ShipLayout.Placed> left = new ArrayList<>();
        for (int i = 0; i < l.modules().size(); i++) if (i % BROKEN != BROKEN - 1) left.add(l.modules().get(i));
        return l.withModules(left);
    }

    /**
     * What one use of a mallet takes to mend a tenth of a vehicle's hull: some of what it is made of most, so that mending all of it
     * that way takes about the quarter of its cost that the Workshop asks.
     */
    public static Map.Entry<String, Integer> mend(VehicleDesign d) {
        Map<String, Integer> cost = VehicleRules.cost(d);
        String most = cost.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).orElse("#minecraft:planks");
        int all = cost.values().stream().mapToInt(n -> n).sum();
        return Map.entry(most, Math.max(1, (all + 39) / 40));
    }

    /** The share of its hull that one use mends, and the seconds between two. */
    public static final double MENDS = 0.1;
    public static final int MEND_EVERY = 1;
}
