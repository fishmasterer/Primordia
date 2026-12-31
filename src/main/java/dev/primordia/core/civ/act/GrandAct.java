package dev.primordia.core.civ.act;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.lineage.LineageRules.Mark;

import java.util.List;
import java.util.Optional;

/**
 * The twelve grand acts of a town (docs/grand-acts.md), four for each way of winning cities. As in Spore, how its people
 * played an earlier stage gives a town each of the first nine: three from the Tide Pool, three from the Creature stage and
 * three from the Tribe. They come back after some days. The last act of a route takes every city left, once ever, and only
 * by a vote. The numbers are {@link GrandActTuning}'s.
 */
public enum GrandAct {
    HARD_HULLS("hard_hulls", Bar.FORCE, Kind.HOME, false, Mark.STALKER),
    STONEFALL("stonefall", Bar.FORCE, Kind.CITY, true, Mark.HUNTER),
    BROKEN_GATES("broken_gates", Bar.FORCE, Kind.CITY, true, Mark.AGGRESSIVE),
    LAST_MARCH("last_march", Bar.FORCE, Kind.LAST, false),
    QUIET_DAY("quiet_day", Bar.SWAY, Kind.HOME, false, Mark.GRAZER),
    GOOD_WORD("good_word", Bar.SWAY, Kind.CITY, false, Mark.KINDRED),
    DARK_SKY("dark_sky", Bar.SWAY, Kind.CITY, true, Mark.FRIENDLY),
    GREAT_CHORUS("great_chorus", Bar.SWAY, Kind.LAST, false),
    /** The mixed eater's; one who hatched on land never ate in the Tide Pool, and counts as that. */
    DEAD_CALM("dead_calm", Bar.TRADE, Kind.CITY, true, Mark.FORAGER, Mark.LANDBORN),
    FAT_PURSE("fat_purse", Bar.TRADE, Kind.CITY, true, Mark.ADAPTIVE),
    GOLDEN_WEEK("golden_week", Bar.TRADE, Kind.CITY, false, Mark.INDUSTRIOUS),
    GRAND_BARGAIN("grand_bargain", Bar.TRADE, Kind.LAST, false);

    /** What an act is used on: its own town, a rival city, or all that are left. */
    public enum Kind { HOME, CITY, LAST }

    public final String id;
    public final Bar route;
    public final Kind kind;
    /** Whether it also helps in a siege of the town's own, where it falls when the fighting starts. */
    public final boolean siege;
    /** The marks of an earlier stage that give it. Empty for a last act. */
    public final List<Mark> past;

    GrandAct(String id, Bar route, Kind kind, boolean siege, Mark... past) {
        this.id = id;
        this.route = route;
        this.kind = kind;
        this.siege = siege;
        this.past = List.of(past);
    }

    public boolean last() {
        return kind == Kind.LAST;
    }

    /** Whether it is one of the three that open a capital: a town may call only one of them in so many days. */
    public boolean big() {
        return this == BROKEN_GATES || this == DARK_SKY || this == GOLDEN_WEEK;
    }

    /** Cities the town must have, itself among them. */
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
