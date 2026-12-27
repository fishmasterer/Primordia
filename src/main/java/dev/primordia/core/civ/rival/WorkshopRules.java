package dev.primordia.core.civ.rival;

import java.util.Optional;

/**
 * Workshops a player owns in rival cities (docs/city-prices.md, "Workshops"). As in Bannerlord, each day one takes what it needs from
 * its city's market and sells what it makes there on the spot, at that market's own prices and out of its keeper's purse. Money is
 * before the world's scale, and a fifth of theirs, as a caravan's is. Pure.
 */
public final class WorkshopRules {
    private WorkshopRules() {}

    /** What a workshop makes out of what: from one part of the first, two of the second. */
    public enum Kind {
        GLASS("minecraft:sand", "minecraft:glass", 200),
        WOOL("minecraft:string", "minecraft:white_wool", 200),
        LEATHER("minecraft:wheat", "minecraft:leather", 200),
        REDSTONE("minecraft:cobblestone", "minecraft:redstone", 600),
        COPPER("minecraft:coal", "minecraft:copper_ingot", 600),
        HONEY("minecraft:sugar_cane", "minecraft:honeycomb", 1_000),
        IRON("minecraft:coal", "minecraft:iron_ingot", 1_000);

        public final String from, to;
        /** What its tools cost. */
        public final int tools;

        Kind(String from, String to, int tools) {
            this.from = from;
            this.to = to;
            this.tools = tools;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.name().equalsIgnoreCase(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /** What one starts with, and what it costs a day whether it works or not. */
    public static final int CAPITAL = 2_000, COSTS = 20;
    /** Tries a day, and one more kept from a day whose first try failed; crates one takes, and crates one makes. */
    public static final int TRIES = 2;
    public static final double TAKES = 0.5, MAKES = 1;
    /** What a try has to bring over what it takes. */
    public static final int MARGIN = 2 * COSTS / TRIES;
    /** The part of what it has over its capital that its owner gets each day. */
    public static final double PAYS = 0.2;
    /** Workshops in one city, whoever owns them; a player owns one there at most. */
    public static final int IN_CITY = 4;
    /** The part of a keeper's cut a workshop pays. */
    public static final double CUT = 0.2;
    /** The part of what it sells that counts as its owner's profit for their trade rank. Bannerlord gives a tenth as experience, and half of a trader's profit. */
    public static final double TEACHES = 0.2;

    /** How prosperous a city of this level is, on Bannerlord's scale, where 4,000 is middling. */
    public static double prosperity(int level) {
        return 1_000 * Math.max(1, level);
    }

    public static int price(Kind kind, int level) {
        return (int) Math.round(kind.tools + (4 * prosperity(level) + 2_000) / 5);
    }

    /** What its owner gets for it, with what it holds. */
    public static int sells(Kind kind, int level, double capital) {
        return (int) Math.round((kind.tools + prosperity(level) / 2 / 5 + Math.max(0, capital)) / 2);
    }

    /** How many a player may own: one, and one more for each trade rank. */
    public static int most(int rank) {
        return 1 + Math.max(0, rank);
    }

    /** One day's work: tries that went well and those left over, what it paid and what it got, and why the last try didn't go. */
    public record Day(int tries, int left, double paid, double got, Stop stop) {
        public double made() {
            return got - paid;
        }
    }

    /** Why a workshop stood still. Saved by name: add at the end. */
    public enum Stop { NONE, NOTHING_TO_USE, TOO_CHEAP, EMPTY_PURSE, NO_MONEY, WAR, NEW, UNREST;

        public static Stop byId(String id) {
            for (Stop s : values()) if (s.name().equals(id)) return s;
            return NONE;
        }
    }

    /**
     * A day of work at a market. It stops at the first try that can't be made, which is used up, and keeps one of those after it for the next day.
     *
     * @param from    what it uses, as the market has it now, and {@code to} what it makes
     * @param kept    tries left over from the day before
     * @param capital what it has
     * @param purse   what the keeper has
     */
    public static Day day(CityGoods.Good from, CityGoods.Good to, double usualFrom, double usualTo, int kept, double capital, double purse) {
        double paid = 0, got = 0, cut = 1 + from.markUp() * CUT;
        int tries = TRIES + Math.min(1, Math.max(0, kept));
        for (int i = 0; i < tries; i++) {
            double cost = usualFrom * TAKES * from.ratioAt(-(i + 0.5) * TAKES) * cut, brings = usualTo * MAKES * to.ratioAt((i + 0.5) * MAKES) / cut;
            Stop stop = from.stock() < (i + 1) * TAKES - 1e-9 ? Stop.NOTHING_TO_USE : brings <= cost + MARGIN ? Stop.TOO_CHEAP : purse + paid - got < brings ? Stop.EMPTY_PURSE
                    : capital - paid + got < cost ? Stop.NO_MONEY : Stop.NONE;
            if (stop != Stop.NONE) return new Day(i, Math.min(1, tries - i - 1), paid, got, stop);
            paid += cost;
            got += brings;
        }
        return new Day(tries, 0, paid, got, Stop.NONE);
    }

    /** What it could make in a usual day at today's prices, with its costs taken off, for somebody thinking of one. */
    public static double hopes(CityGoods.Good from, CityGoods.Good to, double usualFrom, double usualTo, double purse) {
        return day(from, to, usualFrom, usualTo, 0, CAPITAL, purse).made() - COSTS;
    }

    /** What reaches the owner from what it has after a day. */
    public static double pays(double capital) {
        return Math.max(0, capital - CAPITAL) * PAYS;
    }
}
