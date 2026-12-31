package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.mood.TownMood;

import java.util.List;

/**
 * What decides how open a city is to each way of winning it, for one who looks at it: a town of players, or a rival nation. Its card says
 * it at the gate, the crowd and the market. Pure.
 *
 * @param defenders its Defenders, and {@code army} what whoever looks can bring against them
 * @param mood      its people's Mood, 0 to 100
 * @param standing  what its ruler thinks of whoever looks
 */
public record Doors(int defenders, int army, double mood, int standing) {
    /** Which way is named first of those that are as open: the one that needs no more than going there. */
    private static final List<Bar> ORDER = List.of(Bar.FORCE, Bar.SWAY, Bar.TRADE);

    public WayIn way(Bar b) {
        return switch (b) {
            case FORCE -> WayIn.force(army, defenders);
            case SWAY -> WayIn.influence(lit());
            case TRADE -> WayIn.trade(standing);
        };
    }

    /** The lit pips of its Mood. */
    public int lit() { return TownMood.lit(mood); }

    /** The most open way. All of them may be shut. */
    public Bar best() {
        Bar best = ORDER.getFirst();
        for (Bar b : ORDER) if (way(b).ordinal() < way(best).ordinal()) best = b;
        return best;
    }

    /** The army that opens Force, or half opens it, which is enough for whoever leads it in person. */
    public int needed(boolean led) {
        var w = CivTuning.now().bars().defenders();
        return Math.max(1, (int) Math.ceil((led ? w.half() : w.open()) * defenders));
    }
}
