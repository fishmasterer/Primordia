package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.tribe.TribeRules;

/**
 * Soldiers of a town's garrison posted to one of its colonies: how many, what they are worth there and what they eat. Ours, and
 * every number of it is here. They are the same troops as at home and learn, heal and go hungry by the same rules
 * ({@link RosterRules}), but the colony feeds them, all of them: the town's free guard stands at home. Pure.
 */
public final class PostRules {
    private PostRules() {}

    /** The most soldiers one colony has, those on their way there among them. */
    public static final int MOST = 12;
    /** Strength in Guards that holds off as much as one Turret or Watchtower: 8 Guards settle a raid nobody came to, as two Turrets do. */
    public static final double PER_TURRET = 4;
    /** What the colony grows them a dawn for each row of life its planet has. */
    public static final int ROW_GROWS = 6;
    /** The food one spice from the colony's store buys when there is too little. Goods would make it nearly free: they bring no money. */
    public static final int SPICE_FEEDS = 6;
    /** The most food kept there, and with a Granary. */
    public static final int FOOD_ROOM = 64, GRANARY_ROOM = 256;
    /** How near the Outpost block they stay, and how far they shoot at ships. */
    public static final int STANDS = 5, LEASH = 24, REACH = 32;
    /** Seconds between a Fighter's bursts at the soldiers, and what one hurts. */
    public static final int BURST_SECONDS = 4;
    public static final float BURST_HURTS = 3;

    /** How many more fit. */
    public static int room(int there, int coming) {
        return Math.max(0, MOST - there - coming);
    }

    /** The most food this colony keeps. */
    public static int foodRoom(Outpost o) {
        return o.has(TownBuilding.GRANARY) ? GRANARY_ROOM : FOOD_ROOM;
    }

    /** Turrets' worth of these. */
    public static int turrets(double strength) {
        return (int) Math.floor(strength / PER_TURRET + 1e-9);
    }

    /** What so many eat a dawn, each as one of a garrison at home. */
    public static int eats(int soldiers) {
        return (int) Math.ceil(TribeRules.UPKEEP_IN_A_CROWD * Math.max(0, soldiers) * SquadTuning.now().eats());
    }

    public static int grows(int rows) {
        return ROW_GROWS * Math.max(0, rows);
    }

    /** One dawn's meal: the food left, the spice that went for it, and whether there was enough. */
    public record Meal(int food, int spice, boolean fed) {}

    /**
     * What is in store and what grew is eaten first. The colony's spice buys the rest if there is enough of it; if not, it keeps
     * the spice, and the soldiers go hungry on what there was.
     */
    public static Meal meal(int food, int room, int rows, int soldiers, int spice) {
        int have = Math.max(0, food) + grows(rows), need = eats(soldiers);
        if (have >= need) return new Meal(Math.min(Math.max(room, food), have - need), 0, true);
        int more = (need - have + SPICE_FEEDS - 1) / SPICE_FEEDS;
        return more <= spice ? new Meal(have + more * SPICE_FEEDS - need, more, true) : new Meal(0, 0, false);
    }
}
