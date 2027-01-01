package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers on the Journal's Records page that the journal itself doesn't hold: what a player did in every stage, one group to a
 * stage and one for their whole life. Most are kept by the game anyway, so an old world has them at once. The {@code counted} ones are
 * only counted since {@link #since}, and the page says so. A number of 0 is left out. Pure; the world side is
 * {@code neoforge.progress.PlayerStats}, and {@code docs/records.md} tells how to add one.
 *
 * @param rows  what there is to show
 * @param since the world day the counted ones begin on, or -1 for a player who had them from their first day
 */
public record LifeStats(List<Row> rows, long since) {
    public static final LifeStats NONE = new LifeStats(List.of(), -1);

    public LifeStats {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** The headings of the page, in its order. The ones after LIFE are the stages'. */
    public enum Group {
        LIFE("life"), TIDE_POOL("tide_pool"), CREATURE("creature"), TRIBE("tribe"), CIVILIZATION("civilization"), SPACE("voyage");

        public final String id;

        Group(String id) { this.id = id; }
    }

    /** How a number is written. */
    public enum Form {
        /** A plain number. */
        COUNT,
        /** Ticks, as hours and minutes. */
        TIME,
        /** Centimetres, as blocks and thousands of blocks. */
        WAY,
        /** A skill's id is the row's text, and its level the number. */
        SKILL,
        /** Somebody's name is the row's text, with the number after it. */
        NAME
    }

    /** Everything that can be shown. The lang key is {@code journal.records.} and the name in small letters. */
    public enum Stat {
        PLAYED(Group.LIFE, Form.TIME), ON_FOOT(Group.LIFE, Form.WAY), IN_WATER(Group.LIFE, Form.WAY), IN_AIR(Group.LIFE, Form.WAY),
        KILLS(Group.LIFE), HEARTS_LOST(Group.LIFE), BLOCKS_DUG(Group.LIFE), THINGS_MADE(Group.LIFE), BEST_SKILL(Group.LIFE, Form.SKILL),

        POOL_FED(Group.TIDE_POOL), POOL_HUNTS(Group.TIDE_POOL), OLD_ONES(Group.TIDE_POOL),

        LANDS(Group.CREATURE), APEXES(Group.CREATURE), ALPHAS(Group.CREATURE), GIANTS(Group.CREATURE), FOSSILS(Group.CREATURE), MIGRATIONS(Group.CREATURE),
        NEST_RAIDS(Group.CREATURE), COMPANIONS(Group.CREATURE), BEST_BOND(Group.CREATURE, Form.NAME),

        KIN(Group.TRIBE), KIN_MOST(Group.TRIBE), HUTS(Group.TRIBE), TRIBES_FRIENDS(Group.TRIBE), TRIBES_BEATEN(Group.TRIBE), CONTRACTS(Group.TRIBE, true),

        TOWN_LEVEL(Group.CIVILIZATION), CITIZENS(Group.CIVILIZATION), BUILDINGS(Group.CIVILIZATION), CITIES_NOW(Group.CIVILIZATION), CITIES_TRADE(Group.CIVILIZATION),
        CITIES_INFLUENCE(Group.CIVILIZATION), CITIES_FORCE(Group.CIVILIZATION), CITIES_LOST(Group.CIVILIZATION, true), BATTLES_WON(Group.CIVILIZATION, true),
        BATTLES_LOST(Group.CIVILIZATION, true), SIEGES_WON(Group.CIVILIZATION, true), RAIDS_BEATEN(Group.CIVILIZATION, true), RAIDS_LOST(Group.CIVILIZATION, true),
        GRAND_ACTS(Group.CIVILIZATION, true), TROOPS(Group.CIVILIZATION), HEROES(Group.CIVILIZATION), VEHICLES_BUILT(Group.CIVILIZATION),
        VEHICLES_LOST(Group.CIVILIZATION, true), MONEY(Group.CIVILIZATION), MONEY_EARNED(Group.CIVILIZATION, true), MONEY_SPENT(Group.CIVILIZATION, true),

        RANK(Group.SPACE), STARS(Group.SPACE), FIRST_CHARTS(Group.SPACE), PLANETS(Group.SPACE), SPACE_SPECIES(Group.SPACE), BLACK_HOLES(Group.SPACE), COLONIES(Group.SPACE),
        LIVING_WORLDS(Group.SPACE), EMPIRES(Group.SPACE), ALLIANCES(Group.SPACE), PEOPLES(Group.SPACE), SPACE_CITIES(Group.SPACE), JOBS(Group.SPACE), SPICE(Group.SPACE),
        WAR_PARTIES(Group.SPACE), CORSAIRS(Group.SPACE), GLOAM(Group.SPACE), HULKS(Group.SPACE), ADVENTURES(Group.SPACE),
        ADVENTURE_GREEN(Group.SPACE), ADVENTURE_BLUE(Group.SPACE), ADVENTURE_RED(Group.SPACE), ADVENTURE_FLOODED(Group.SPACE), ADVENTURE_GAP(Group.SPACE), ADVENTURE_CRAWL(Group.SPACE), ADVENTURE_DARK(Group.SPACE), ADVENTURE_FOUL(Group.SPACE), ADVENTURE_DOOR(Group.SPACE), ADVENTURE_GUARDED(Group.SPACE), RELIC_SETS(Group.SPACE);

        public final Group group;
        public final Form form;
        /** Counted only since this page has it, not kept before. */
        public final boolean counted;

        Stat(Group group) { this(group, Form.COUNT, false); }

        Stat(Group group, Form form) { this(group, form, false); }

        Stat(Group group, boolean counted) { this(group, Form.COUNT, counted); }

        Stat(Group group, Form form, boolean counted) {
            this.group = group;
            this.form = form;
            this.counted = counted;
        }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        /** The running count in {@link JournalExtras} behind a counted one. */
        public String tally() { return "stat." + id(); }
    }

    /** One number. {@code atLeast}: the game stopped counting there, so it is that or more. */
    public record Row(Stat stat, long n, boolean atLeast, String text) {
        public Row {
            if (text == null) text = "";
        }
    }

    /** The rows of one group, in the order of {@link Stat}. */
    public List<Row> of(Group g) {
        return rows.stream().filter(r -> r.stat().group == g).toList();
    }

    /** Whether the page has to say that some of a group's numbers are younger than the player. */
    public boolean young(Group g) {
        return since >= 0 && of(g).stream().anyMatch(r -> r.stat().counted);
    }

    /** Collects the numbers; the order they come in doesn't matter. */
    public static final class Builder {
        private final Map<Stat, Row> rows = new EnumMap<>(Stat.class);

        public Builder put(Stat s, long n) { return put(s, n, false, ""); }

        public Builder put(Stat s, long n, boolean atLeast, String text) {
            if (n > 0) rows.put(s, new Row(s, n, atLeast, text));
            return this;
        }

        /** All the counted ones, from the player's running counts. */
        public Builder counted(JournalExtras x) {
            for (Stat s : Stat.values()) if (s.counted) put(s, x.tally(s.tally()));
            return this;
        }

        public LifeStats build(long since) { return new LifeStats(new ArrayList<>(rows.values()), since); }
    }

    // ---- writing them ------------------------------------------------------------------------------------------

    /** Ticks as "12h 5m", or "5m" under an hour. */
    public static String time(long ticks) {
        long minutes = Math.max(0, ticks) / 1200;
        return minutes < 60 ? minutes + "m" : String.format(java.util.Locale.ROOT, "%,dh %dm", minutes / 60, minutes % 60);
    }

    /** Centimetres as "850 m", or "12.4 km" from a kilometre on. */
    public static String way(long cm) {
        long m = Math.max(0, cm) / 100;
        return m < 1000 ? m + " m" : String.format(java.util.Locale.ROOT, "%,.1f km", Math.floor(m / 100.0) / 10);
    }
}
