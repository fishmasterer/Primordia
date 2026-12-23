package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A player's Ledger ({@code docs/ship-interiors.md}, Chart room): what each trade post and colony bought, sold and held
 * the last time they opened its screen there, and on which day. It is a memory, not a feed: a line is written only by
 * being there and is only as fresh as that visit. Spore left players to keep this in their heads or on paper. Pure.
 *
 * @param lines newest first, one a place, at most {@link #KEPT}
 */
public record Ledger(List<Line> lines) {
    /** The most places a Ledger remembers; the oldest visit goes first. */
    public static final int KEPT = 48;
    public static final Ledger EMPTY = new Ledger(List.of());

    public Ledger {
        lines = List.copyOf(lines.size() > KEPT ? lines.subList(0, KEPT) : lines);
    }

    /**
     * What was seen at a place.
     *
     * @param place  {@code post:} and a planet id or star address, or {@code colony:} and the colony's key
     * @param name   what the place is called, as it was then
     * @param day    the world's day of the visit
     * @param colony whether it is one of your town's colonies, not an empire's post
     * @param buys   the spices it buys, each with what it paid a lot then
     * @param sells  the spice it sells or a colony makes, or "" for none
     * @param price  what it asked for a lot of that spice (0 for a colony)
     * @param stock  how many lots it had of it
     */
    public record Line(String place, String name, long day, boolean colony, Map<String, Integer> buys, String sells, int price, int stock) {
        public Line {
            buys = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(buys));
            price = Math.max(0, price);
            stock = Math.max(0, stock);
        }
    }

    /** The Ledger after a visit: that place's line replaced by what was seen now, at the front. Nothing else changes. */
    public Ledger seen(Line now) {
        List<Line> out = new ArrayList<>(lines.size() + 1);
        out.add(now);
        for (Line l : lines) if (!l.place().equals(now.place())) out.add(l);
        return new Ledger(out);
    }

    /** How many days ago a line was written, never less than none. */
    public static long ago(long today, Line l) {
        return Math.max(0, today - l.day());
    }

    /**
     * The lines sorted by one spice: the places that buy it, best price first, then those that sell it, cheapest first,
     * then the rest as they were. With "" the lines stay newest first.
     */
    public List<Line> by(String spice) {
        if (spice == null || spice.isEmpty()) return lines;
        List<Line> buy = new ArrayList<>(), sell = new ArrayList<>(), rest = new ArrayList<>();
        for (Line l : lines) {
            if (l.buys().containsKey(spice)) buy.add(l);
            else if (l.sells().equals(spice)) sell.add(l);
            else rest.add(l);
        }
        buy.sort(Comparator.comparingInt((Line l) -> l.buys().get(spice)).reversed());
        sell.sort(Comparator.comparingInt(l -> l.colony() ? Integer.MAX_VALUE : l.price()));
        List<Line> out = new ArrayList<>(buy);
        out.addAll(sell);
        out.addAll(rest);
        return out;
    }
}
