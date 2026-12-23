package dev.primordia.core.civ.rival;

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

    /** How full the fullest bar is. */
    public int most() {
        return get(lead());
    }
}
