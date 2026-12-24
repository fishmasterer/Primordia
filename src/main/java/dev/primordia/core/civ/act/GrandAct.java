package dev.primordia.core.civ.act;

import dev.primordia.core.civ.rival.Bar;

import java.util.Optional;

/**
 * The nine grand acts a town may call at its Unity Spire (docs/grand-acts.md), three for each way of winning cities. The
 * first two of a route come back after some days. The last act takes every city left, once ever, and only by a vote.
 * The numbers are {@link GrandActTuning}'s.
 */
public enum GrandAct {
    STONEFALL("stonefall", Bar.FORCE, Kind.SIEGE),
    BROKEN_GATES("broken_gates", Bar.FORCE, Kind.SIEGE),
    LAST_MARCH("last_march", Bar.FORCE, Kind.LAST),
    QUIET_DAY("quiet_day", Bar.SWAY, Kind.HOME),
    DARK_SKY("dark_sky", Bar.SWAY, Kind.SIEGE),
    GREAT_CHORUS("great_chorus", Bar.SWAY, Kind.LAST),
    FAT_PURSE("fat_purse", Bar.TRADE, Kind.SIEGE),
    GOLDEN_WEEK("golden_week", Bar.TRADE, Kind.CITY),
    GRAND_BARGAIN("grand_bargain", Bar.TRADE, Kind.LAST);

    /** What an act is used on: a city under the town's siege, its own town, a city nobody holds, or all that are left. */
    public enum Kind { SIEGE, HOME, CITY, LAST }

    public final String id;
    public final Bar route;
    public final Kind kind;

    GrandAct(String id, Bar route, Kind kind) {
        this.id = id;
        this.route = route;
        this.kind = kind;
    }

    public boolean last() {
        return kind == Kind.LAST;
    }

    /** Cities the town must hold. */
    public int cities() {
        return GrandActTuning.now().whole(last() ? "last_cities" : id + "_cities");
    }

    /** What it costs; for a last act, for each city it would take. */
    public int price() {
        return GrandActTuning.now().money(last() ? "last_price" : id + "_price");
    }

    /** The town's online days before it may be called again. */
    public int rest() {
        return last() ? 0 : GrandActTuning.now().whole(id + "_rest");
    }

    public static Optional<GrandAct> byId(String id) {
        for (GrandAct a : values()) if (a.id.equals(id)) return Optional.of(a);
        return Optional.empty();
    }
}
