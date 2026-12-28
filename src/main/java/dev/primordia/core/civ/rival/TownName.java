package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The name a town has made for itself by what it did (docs/town-name.md): whether it spares the beaten, keeps its word, gives, and dares. Each
 * side runs both ways, -{@link #MOST} to {@link #MOST}, and moves by deeds alone: it never fades, so a town known for one thing gets rid of that
 * only by doing the other. None of the numbers is playtested. Immutable.
 *
 * @param points how far each side stands from nothing; those at 0 are left out
 * @param last   the day each small deed last counted, since those count once a day
 */
public record TownName(Map<Side, Integer> points, Map<Deed, Long> last) {
    public static final TownName NONE = new TownName(Map.of(), Map.of());

    public static final int MOST = 100;
    /** From here on people speak of it, and from {@link #FAMED} everybody has heard. */
    public static final int KNOWN = 25, FAMED = 60;
    /** What one level is worth to a voice with a temper for it, or to a ruler whose temperament goes by it. */
    public static final int VOICE = 5, RULER = 5;

    /** What a town is known for. Saved by {@link #id}. */
    public enum Side {
        MERCY, FAITH, GIVING, COURAGE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Side> byId(String id) {
            for (Side s : values()) if (s.id().equals(id)) return Optional.of(s);
            return Optional.empty();
        }

        /** The side a voice's mark is about. Nobody in a city has a temper for courage: that is for those who lead troops. */
        public static Side of(Voice.Mark m) {
            return switch (m) {
                case MERCY -> MERCY;
                case FAITH -> FAITH;
                case GIVING -> GIVING;
            };
        }

        /** What a ruler or lord looks at in a town. A hermit hears nothing of what is said. */
        public static Optional<Side> of(RivalTrait t) {
            return switch (t) {
                case MARTIAL -> Optional.of(COURAGE);
                case MERCHANT -> Optional.of(FAITH);
                case DEVOUT -> Optional.of(MERCY);
                case BUILDER -> Optional.of(GIVING);
                case HERMIT -> Optional.empty();
            };
        }
    }

    /** What a town did. {@code small}: it happens often, and counts once a day. Saved by {@link #id}. */
    public enum Deed {
        SPARED_CITY(Side.MERCY, 15, false), PILLAGED(Side.MERCY, -15, false), DEVASTATED(Side.MERCY, -35, false), RAIDED_TRIBE(Side.MERCY, -8, false),
        RAIDED_CITY(Side.MERCY, -8, false), FREED_LEADER(Side.MERCY, 8, false), RESCUED(Side.MERCY, 3, true),
        BURIED_FOES(Side.MERCY, 3, true), STRIPPED_FOES(Side.MERCY, -4, false),
        BROKE_TREATY(Side.FAITH, -35, false), BROKE_AGREEMENT(Side.FAITH, -25, false), BROKE_PROMISE(Side.FAITH, -20, false), LET_DOWN(Side.FAITH, -8, false),
        ROBBED(Side.FAITH, -6, false), KEPT_WORD(Side.FAITH, 4, true),
        SOLVED_TROUBLE(Side.GIVING, 5, true), GAVE(Side.GIVING, 3, true), DEMANDED(Side.GIVING, -8, false), UNPAID(Side.GIVING, -3, true), HUNGRY(Side.GIVING, -3, true), TURNED_AWAY(Side.GIVING, -4, false),
        BEAT_THE_ODDS(Side.COURAGE, 6, false), TOOK_CITY(Side.COURAGE, 10, false), CALLED_OFF(Side.COURAGE, -5, false), PAID_TO_PASS(Side.COURAGE, -5, false);

        public final Side side;
        public final int by;
        public final boolean small;

        Deed(Side side, int by, boolean small) {
            this.side = side;
            this.by = by;
            this.small = small;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Deed> byId(String id) {
            for (Deed d : values()) if (d.id().equals(id)) return Optional.of(d);
            return Optional.empty();
        }
    }

    /** Foes this many times as strong as the party that beat them make a win one that is told of. */
    public static final double ODDS = 1.5;

    public TownName {
        Map<Side, Integer> p = new EnumMap<>(Side.class);
        points.forEach((s, n) -> { if (n != 0) p.put(s, Math.max(-MOST, Math.min(MOST, n))); });
        points = Map.copyOf(p);
        last = Map.copyOf(last);
    }

    public int points(Side s) {
        return points.getOrDefault(s, 0);
    }

    /** 0 while nobody speaks of it, 1 or 2 once they do, below 0 for the bad end. */
    public int level(Side s) {
        int n = points(s), far = Math.abs(n) >= FAMED ? 2 : Math.abs(n) >= KNOWN ? 1 : 0;
        return n < 0 ? -far : far;
    }

    /** After a deed on a day. A small one of a kind that counted that day already changes nothing. */
    public TownName did(Deed d, long day) {
        if (d.small && last.getOrDefault(d, -1L) == day) return this;
        Map<Side, Integer> p = new EnumMap<>(Side.class);
        p.putAll(points);
        p.merge(d.side, d.by, Integer::sum);
        Map<Deed, Long> l = new EnumMap<>(Deed.class);
        l.putAll(last);
        if (d.small) l.put(d, day);
        return new TownName(p, l);
    }

    /** What it is known for, the strongest first, by {@link #word}. */
    public List<String> known() {
        List<Side> out = new ArrayList<>();
        for (Side s : Side.values()) if (level(s) != 0) out.add(s);
        out.sort(java.util.Comparator.comparingInt(s -> -Math.abs(points(s))));
        return out.stream().map(s -> word(s, level(s))).toList();
    }

    /** The key of the word for a level of a side: "mercy.good", or "mercy.best" for one everybody has heard of; "bad" and "worst" for the other end. */
    public static String word(Side s, int level) {
        return s.id() + "." + (level >= 2 ? "best" : level == 1 ? "good" : level == -1 ? "bad" : "worst");
    }

    /** What a temper thinks of the name, -2 to 2. */
    public int pleases(Voice.Temper t) {
        return t.way * level(Side.of(t.mark));
    }

    /** What the name does to a voice's opinion of the town. */
    public int moves(Voice v) {
        return VOICE * v.tempers().stream().mapToInt(this::pleases).sum();
    }

    /** What it does to what a ruler or lord of this temperament thinks of the town. */
    public int moves(RivalTrait t) {
        return RULER * Side.of(t).map(this::level).orElse(0);
    }

    /** What of the name somebody would bring up: the temper they feel most about, if any. */
    public Optional<Voice.Temper> remarks(Voice v) {
        return v.tempers().stream().filter(t -> pleases(t) != 0).max(java.util.Comparator.comparingInt(t -> Math.abs(pleases(t))));
    }
}
