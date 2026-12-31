package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.Yards;

import java.util.List;

/**
 * What a ship taken by boarding is worth (boarding design 6): a price for the hull at a yard, on top of its strongbox
 * ({@link DropRules#strongbox}) and its whole cargo. Never more than the few it takes a day to earn as much as an
 * ordinary spice run does. Pure.
 */
public final class PrizeRules {
    private PrizeRules() {}

    /** A pirate's ship that is taken counts this many times for a job that wants pirates beaten; one shot down counts once. */
    public static final int JOB_COUNTS = 2;
    /** A sound prize fetches this share of what a yard asks for a new ship of its class. */
    public static final double OF_NEW = 0.25;
    /** An empire at war with whose ship it was pays this much. */
    public static final double ENEMYS = 1.25;
    /** With no yard to buy it, scrappers give this share. */
    public static final double SCRAPPERS = 0.5;
    /** Every prize a town sold in the last {@link #GLUT_DAYS} days takes a fifth off the next, down to {@link #GLUT_LEAST}, whoever buys. */
    public static final double GLUT = 0.8, GLUT_LEAST = 0.4;
    public static final int GLUT_DAYS = 7;

    /** The base price of a ship of a class, by how much of its hull it had left when it was taken: half for the wreck, half for its state. */
    public static double worth(ShipClass c, double hull) {
        return OF_NEW * Yards.SHIP * (c.ordinal() + 1) * (0.5 + 0.5 * Math.max(0, Math.min(1, hull)));
    }

    /** What the prizes a town sold lately leave of a price. */
    public static double glut(int soldLately) {
        return Math.max(GLUT_LEAST, Math.pow(GLUT, Math.max(0, soldLately)));
    }

    /** What a yard pays. */
    public static int price(ShipClass c, double hull, boolean ownersEnemy, int soldLately) {
        return (int) Math.round(worth(c, hull) * (ownersEnemy ? ENEMYS : 1) * glut(soldLately));
    }

    /** What scrappers pay, who ask no questions. */
    public static int scrap(ShipClass c, double hull, int soldLately) {
        return (int) Math.round(worth(c, hull) * SCRAPPERS * glut(soldLately));
    }

    /** Whether an empire's yard buys a prize: never its own ship or a friend's, never from a town it is at war with, and one a day from each town. */
    public static boolean buys(boolean gloam, boolean owners, boolean ownersAlly, boolean atWarWithSeller, boolean boughtToday) {
        return !gloam && !owners && !ownersAlly && !atWarWithSeller && !boughtToday;
    }

    /** How many of these days, in which a prize was sold, still weigh on the price today. */
    public static int lately(List<Long> days, long today) {
        return (int) days.stream().filter(d -> today - d < GLUT_DAYS).count();
    }
}
