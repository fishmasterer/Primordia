package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;

/** A town's three bars at one city (see {@link Bar}), each 0 to 100. */
public record Bars(int trade, int sway, int force) {
    public static final Bars NONE = new Bars(0, 0, 0);

    public Bars {
        trade = clamp(trade);
        sway = clamp(sway);
        force = clamp(force);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }

    public int get(Bar b) {
        return switch (b) {
            case TRADE -> trade;
            case SWAY -> sway;
            case FORCE -> force;
        };
    }

    public Bars with(Bar b, int v) {
        return new Bars(b == Bar.TRADE ? v : trade, b == Bar.SWAY ? v : sway, b == Bar.FORCE ? v : force);
    }

    /** The fullest bar; on a tie the first in {@link Bar}'s order. */
    public Bar lead() {
        Bar best = Bar.TRADE;
        for (Bar b : Bar.values()) if (get(b) > get(best)) best = b;
        return best;
    }

    /**
     * The bars behind the fullest one that have anything in them. The three are drawn as one bar: the fullest fills it in
     * its colour, and each of these is a mark on it, since the three never add up.
     */
    public List<Bar> behind() {
        List<Bar> out = new ArrayList<>();
        for (Bar b : Bar.values()) if (b != lead() && get(b) > 0) out.add(b);
        return out;
    }

    /** How full the fullest bar is. */
    public int most() {
        return get(lead());
    }
}
