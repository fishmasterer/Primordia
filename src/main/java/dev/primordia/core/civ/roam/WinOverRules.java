package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.rival.RivalTrait;

import java.util.Optional;

/**
 * Winning a lord over ({@code docs/winning-a-lord-over.md}): a town's leader asks a lord who is no ruler to leave his side and go with
 * them, as a clan is talked over to another kingdom in Bannerlord. Ours becomes a hero of the town. None of the numbers is playtested.
 */
public final class WinOverRules {
    private WinOverRules() {}

    /** Days a lord who said no hears nobody on it again, and days one who has just followed another is not asked at all. */
    public static final int ASK_AGAIN = 5, NEW = 10;
    /** What his ruler thinks less of a town that asked him while they are at peace, and of one he followed. */
    public static final int ASKED = 10, TAKEN = 30;
    /** What he costs before the world's money scale, by the level of his city or his family: never nothing. */
    public static final int PRICE = 150, PRICE_A_LEVEL = 100;
    /** The least a lord who can be won at all says yes, and the most. */
    public static final double LEAST = 0.05, MOST = 0.85;

    public static int price(int level) {
        return PRICE + PRICE_A_LEVEL * Math.max(1, level);
    }

    /**
     * How likely he says yes. Nobody who thinks ill of the town does. Otherwise what he thinks of it counts most; a lord at war
     * with the town is harder, a Martial one holds to his word, and a Merchant can be bought.
     *
     * @param thinks what his city thinks of the town, -100 to 100
     * @param war    whether his side and the town are at war
     */
    public static double chance(int thinks, boolean war, RivalTrait trait) { return chance(thinks, war, trait, false); }

    /** @param beaten whether the one who asks has beaten him at his people's own contest (docs/roaming-parties.md) */
    public static double chance(int thinks, boolean war, RivalTrait trait, boolean beaten) {
        if (thinks < 0) return 0;
        double c = 0.1 + thinks / 100.0 * 0.7 - (war ? 0.2 : 0) + (trait == RivalTrait.MARTIAL ? -0.1 : trait == RivalTrait.MERCHANT ? 0.1 : 0) + (beaten ? dev.primordia.core.contest.TrialTuning.now().of(dev.primordia.core.contest.TrialTuning.Key.LORD_LIKES) / 100 : 0);
        return Math.max(LEAST, Math.min(MOST, c));
    }

    /** How a chance is put to the player: 0 none, 1 slim, 2 fair, 3 good. */
    public static int odds(double chance) {
        return chance <= 0 ? 0 : chance < 0.25 ? 1 : chance < 0.55 ? 2 : 3;
    }

    /** Why a lord is not asked. */
    public enum No { RULER, NEW, ASKED, BUSY, CAPTIVES, FULL, POOR }

    /**
     * Whether a lord can be asked now, and if not, the first reason.
     *
     * @param ruler    he rules a side
     * @param led      days since he took over
     * @param asked    days since he last said no to anybody, or -1
     * @param busy     he is at a siege, in an army, or beaten and on his way home
     * @param captives he holds captives
     * @param room     whether the one who asks has room for one more companion
     * @param fund     the town's fund, and {@code price} what he costs
     */
    public static Optional<No> refusal(boolean ruler, long led, long asked, boolean busy, boolean captives, boolean room, int fund, int price) {
        if (ruler) return Optional.of(No.RULER);
        if (led < NEW) return Optional.of(No.NEW);
        if (asked >= 0 && asked < ASK_AGAIN) return Optional.of(No.ASKED);
        if (busy) return Optional.of(No.BUSY);
        if (captives) return Optional.of(No.CAPTIVES);
        if (!room) return Optional.of(No.FULL);
        if (fund < price) return Optional.of(No.POOR);
        return Optional.empty();
    }

    /** How many of his troops offer to serve the town: as many as its Jail has room to keep until somebody takes them in. The rest go home. */
    public static int troops(int his, int room) {
        return Math.max(0, Math.min(his, room));
    }
}
