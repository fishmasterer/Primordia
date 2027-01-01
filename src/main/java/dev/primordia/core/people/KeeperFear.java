package dev.primordia.core.people;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.progress.Diet;

/**
 * What a market keeper adds to the cut for a trader of a kind its people fear (docs/city-prices.md, "Whose body"): who eats no meat fears who eats
 * nothing else, and a frightening body is feared more. It goes away as the city comes to trust the trader's town.
 */
public final class KeeperFear {
    private KeeperFear() {}

    /** Added to the cut, each way: the usual one is 0.06. A hunter trades on at a little less. */
    public static final double HUNTER = 0.02, FRIGHTENING = 0.01;
    /** At this standing nobody is feared any more: Friendly. */
    public static final int TRUST = 30;

    public static double adds(Diet keeper, People.Body trader, int relation) {
        if (keeper.eatsMeat() || trader.diet() != Diet.CARNIVORE) return 0;
        double left = 1 - Math.max(0, Math.min(1, relation / (double) TRUST));
        return left * (HUNTER + (trader.has(Abilities.INTIMIDATE) ? FRIGHTENING : 0));
    }
}
