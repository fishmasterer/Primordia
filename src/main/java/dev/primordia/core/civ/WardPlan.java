package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a town's wards are for. A leader paints a ward of four plots for a purpose, and may leave the rest to the citizens: they
 * put up buildings that suit it, one after the other, as long as the stockpile and the fund keep a reserve. Whatever somebody
 * places there by hand stays, suited or not.
 *
 * @param wards   the painted wards, by their first plot
 * @param reserve materials the citizens leave in the stockpile; they leave {@link #MONEY} times as much money in the fund
 * @param own     whether the citizens may choose an empty ward for homes themselves, from town level {@link #OWN_LEVEL}
 */
public record WardPlan(Map<CityPlan.Plot, Ward> wards, int reserve, boolean own) {
    public static final WardPlan NONE = new WardPlan(Map.of(), 100, true);
    /** The town level from which the citizens choose wards, and how many times the reserve is there before they start on one. */
    public static final int OWN_LEVEL = 3, OWN_RESERVE = 5;
    /** Money kept for each material kept, and the steps and the most the reserve goes by. */
    public static final int MONEY = 10, STEP = 50, MOST = 1000;

    /** What a ward is for. */
    public enum Purpose {
        HOMES, TRADE, CRAFT, LEISURE, ARMS, GREEN;

        public final String id = name().toLowerCase(Locale.ROOT);

        public static Optional<Purpose> byId(String id) {
            for (Purpose p : values()) if (p.id.equals(id)) return Optional.of(p);
            return Optional.empty();
        }

        /** Whether it is too loud to live in: a House there costs a point of mood. */
        public boolean loud() {
            return this == CRAFT || this == ARMS;
        }

        /** Whether a building belongs in such a ward. */
        public boolean suits(TownBuilding kind) {
            return switch (this) {
                case HOMES -> kind == TownBuilding.HOUSE || kind == TownBuilding.GRANARY;
                case TRADE -> kind == TownBuilding.MARKET;
                case CRAFT -> kind == TownBuilding.WORKS || kind == TownBuilding.WORKSHOP || kind == TownBuilding.SHAPER;
                case LEISURE -> kind.leisure() || kind == TownBuilding.SPIRE;
                case ARMS -> kind == TownBuilding.BARRACKS || kind == TownBuilding.WATCHTOWER;
                case GREEN -> kind.civic();
            };
        }
    }

    /** {@code fill} when the citizens build there by themselves; {@code named} once it was complete and got its name and its sign. */
    public record Ward(Purpose purpose, boolean fill, boolean named) {
        public Ward(Purpose purpose, boolean fill) {
            this(purpose, fill, false);
        }

        public Ward withName() {
            return new Ward(purpose, fill, true);
        }

        /** The same ward, left to somebody else to fill. */
        public Ward fill(boolean on) {
            return new Ward(purpose, on, named);
        }
    }

    /** Only this many complete wards of one purpose give their help: the ones nearest the Hall. */
    public static final int COUNTED = 2;
    /** What a complete ward gives: guard posts, Cheer for watching the show, and days between market days. */
    public static final int POSTS = 2, SHOW = 2, MARKET_DAYS = 3;

    public WardPlan {
        wards = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(wards));
        reserve = Math.max(0, Math.min(MOST, reserve));
    }

    /** The first plot of the ward a plot is in; empty round the square, where there are only single plots. */
    public static Optional<CityPlan.Plot> key(CityPlan.Plot p) {
        return p.real() ? p.ward().map(w -> w.get(0)) : Optional.empty();
    }

    public Optional<Ward> at(CityPlan.Plot p) {
        return key(p).map(wards::get);
    }

    /** With a ward painted, or cleared for {@code null}. The same where there is no ward. */
    public WardPlan with(CityPlan.Plot p, Ward w) {
        Optional<CityPlan.Plot> key = key(p);
        if (key.isEmpty()) return this;
        Map<CityPlan.Plot, Ward> m = new LinkedHashMap<>(wards);
        if (w == null) m.remove(key.get());
        else m.put(key.get(), w);
        return new WardPlan(m, reserve, own);
    }

    public WardPlan reserve(int n) {
        return new WardPlan(wards, n, own);
    }

    public WardPlan own(boolean on) {
        return new WardPlan(wards, reserve, on);
    }

    /**
     * The empty ward the citizens build homes in next when nobody told them to, by its first plot: the nearest to the Hall of
     * those they keep for it ({@link TownGardens#homes}) that isn't painted and has nothing on it.
     */
    public Optional<CityPlan.Plot> choose(Collection<CityPlan.Plot> taken, int rings, int level) {
        if (!own || level < OWN_LEVEL) return Optional.empty();
        return TownGardens.nearest(rings).stream().filter(k -> TownGardens.homes(k) && !wards.containsKey(k) && TownGardens.empty(k.ward().orElseThrow(), taken)).findFirst();
    }

    /**
     * What counts as the town's districts toward its next size: the purposes of painted wards in which something that suits them
     * stands (never decorations), or the quarters with a finished building in them, whichever are more. The quarters still count so that no town
     * from before there were wards gets smaller.
     */
    public int districts(List<TownBuilding.Placed> placed) {
        Set<Purpose> used = EnumSet.noneOf(Purpose.class);
        for (TownBuilding.Placed b : placed) if (b.done() && !b.kind().civic()) at(b.plot()).map(Ward::purpose).filter(p -> p.suits(b.kind())).ifPresent(used::add);
        return Math.max(used.size(), TownEffects.namedDistricts(placed));
    }

    /** Plots, the ones nearest the Hall first. */
    static final java.util.Comparator<CityPlan.Plot> NEAREST = java.util.Comparator.<CityPlan.Plot>comparingInt(p -> Math.max(p.ex(), p.ez()))
            .thenComparingInt(p -> p.ex() + p.ez()).thenComparing(CityPlan.Plot::quarter).thenComparingInt(CityPlan.Plot::ex);

    private List<CityPlan.Plot> nearestFirst() {
        List<CityPlan.Plot> keys = new ArrayList<>(wards.keySet());
        keys.sort(NEAREST);
        return keys;
    }

    /**
     * Whether the ward with this first plot is complete: a finished building on each of its plots, all of them suited to it or
     * decorations, and at least one of them suited.
     */
    public boolean complete(CityPlan.Plot key, Collection<TownBuilding.Placed> placed) {
        Ward w = wards.get(key);
        if (w == null) return false;
        Set<CityPlan.Plot> left = new HashSet<>(key.ward().orElseThrow());
        boolean suited = false;
        for (TownBuilding.Placed b : placed) {
            if (java.util.Collections.disjoint(left, b.plots())) continue;
            if (!b.done() || !w.purpose().suits(b.kind()) && !b.kind().civic()) return false;
            suited |= w.purpose().suits(b.kind());
            left.removeAll(b.plots());
        }
        return suited && left.isEmpty();
    }

    /** The complete wards of a purpose that give the town their help, by their first plots. */
    public List<CityPlan.Plot> helping(Purpose purpose, Collection<TownBuilding.Placed> placed) {
        return nearestFirst().stream().filter(k -> wards.get(k).purpose() == purpose && complete(k, placed)).limit(COUNTED).toList();
    }

    /** Whether a plot is in a ward that gives this help. */
    public boolean helped(CityPlan.Plot p, Purpose purpose, Collection<TownBuilding.Placed> placed) {
        return at(p).filter(w -> w.purpose() == purpose).isPresent() && helping(purpose, placed).contains(key(p).orElseThrow());
    }

    /** The words of a Capital's outer wards. */
    static final List<String> OUTER_WORDS = List.of("acorn", "aspen", "badger", "barley", "basalt", "beech", "bluebell", "bracken", "burdock", "chalk", "cedar", "chestnut", "cinder",
            "clover", "copper", "cornel", "cricket", "crocus", "curlew", "daisy", "elder", "elm", "falcon", "finch", "foxglove", "garnet",
            "gorse", "granite", "hawthorn", "heron", "holly", "hornbeam", "iris", "ivy", "jasper", "kestrel", "larch", "lark", "laurel",
            "linden", "magpie", "mallow", "marigold", "mint", "nettle", "oak", "onyx", "opal", "osprey", "pine", "plover", "poplar",
            "primrose", "rook", "rush", "saffron", "sage", "slate", "sparrow", "spruce", "swift", "teal", "thistle", "walnut");

    /**
     * The word in a ward's name, one of {@link dev.primordia.core.civ.crew.HouseNames#WORDS} or for a Capital's outer wards of
     * {@link #OUTER_WORDS}: each of the city plan's wards has its own, so no two in a town are alike.
     */
    public static String word(CityPlan.Plot key) {
        int x = key.ex() / 2, z = key.ez() / 2;
        if (x > 2 || z > 2) // sixteen to a quarter
            return OUTER_WORDS.get(key.quarter().ordinal() * 16 + (x > 2 ? (x - 3) * 5 + z : 10 + (z - 3) * 3 + x));
        int cell = z * 3 + x - 1; // the one at the square is no ward
        List<String> words = dev.primordia.core.civ.crew.HouseNames.WORDS;
        return words.get(Math.floorMod((key.quarter().ordinal() * 8 + cell) * 13 + 5, words.size()));
    }

    /**
     * What the citizens put up next: the first painted ward left to them, nearest the Hall first, that has room for something it
     * needs. {@code taken} are plots that are spoken for besides {@code placed}; {@code citizens} staff the Works.
     */
    public Optional<TownDraft.Entry> next(Collection<TownBuilding.Placed> placed, Collection<CityPlan.Plot> taken, int rings, int citizens) {
        for (CityPlan.Plot k : nearestFirst()) {
            if (!wards.get(k).fill()) continue;
            Optional<TownDraft.Entry> e = next(k, placed, taken, rings, citizens);
            if (e.isPresent()) return e;
        }
        return Optional.empty();
    }

    /** The same for the one ward a plot is in, whether or not it is left to the citizens. */
    public Optional<TownDraft.Entry> next(CityPlan.Plot in, Collection<TownBuilding.Placed> placed, Collection<CityPlan.Plot> taken, int rings, int citizens) {
        Optional<Ward> w = at(in);
        if (w.isEmpty()) return Optional.empty();
        List<CityPlan.Plot> plots = in.ward().orElseThrow();
        if (plots.stream().anyMatch(p -> p.ex() >= rings || p.ez() >= rings)) return Optional.empty();
        Set<CityPlan.Plot> used = new HashSet<>(taken);
        List<TownBuilding> here = new ArrayList<>();
        for (TownBuilding.Placed b : placed) {
            used.addAll(b.plots());
            if (plots.contains(b.plot())) here.add(b.kind());
        }
        List<CityPlan.Plot> free = plots.stream().filter(p -> !used.contains(p)).toList();
        if (free.isEmpty()) return Optional.empty();
        TownBuilding kind = wants(w.get().purpose(), here, free.size() == plots.size(), placed, citizens);
        if (kind == null) return Optional.empty();
        boolean whole = TownForms.wardSized(kind) && free.size() == plots.size();
        return Optional.of(new TownDraft.Entry(kind, whole ? plots.get(0) : free.get(0), whole));
    }

    /** What a ward of a purpose still lacks, given what is in it, or null. */
    private static TownBuilding wants(Purpose purpose, List<TownBuilding> here, boolean empty, Collection<TownBuilding.Placed> placed, int citizens) {
        return switch (purpose) {
            // Three Houses for each decoration.
            case HOMES -> here.stream().filter(k -> k == TownBuilding.HOUSE).count() >= 3 && here.stream().noneMatch(TownBuilding::civic) ? least(placed) : TownBuilding.HOUSE;
            case TRADE -> here.contains(TownBuilding.MARKET) ? least(placed) : TownBuilding.MARKET;
            case CRAFT -> here.stream().anyMatch(purpose::suits) ? null
                    : any(placed, TownBuilding.WORKSHOP) == 0 && any(placed, TownBuilding.WORKS) > 0 ? TownBuilding.WORKSHOP
                    : jobs(placed) < citizens ? TownBuilding.WORKS : null; // no Works nobody has time for
            case LEISURE -> here.stream().anyMatch(TownBuilding::leisure) ? least(placed)
                    : any(placed, TownBuilding.TEMPLE) == 0 && any(placed, TownBuilding.PLAYHOUSE) > 0 ? TownBuilding.TEMPLE : TownBuilding.PLAYHOUSE;
            case ARMS -> empty ? TownBuilding.BARRACKS : here.stream().anyMatch(purpose::suits) ? null : TownBuilding.WATCHTOWER;
            case GREEN -> least(placed);
        };
    }

    private static int any(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        return (int) placed.stream().filter(b -> b.kind() == kind).count();
    }

    /** The jobs in the Works that stand or are going up. */
    private static int jobs(Collection<TownBuilding.Placed> placed) {
        return any(placed, TownBuilding.WORKS) * dev.primordia.core.civ.mood.MoodValue.WORKS_WORKERS.whole();
    }

    /** The decoration the town has fewest of. */
    private static TownBuilding least(Collection<TownBuilding.Placed> placed) {
        TownBuilding best = TownBuilding.GARDEN;
        for (TownBuilding k : List.of(TownBuilding.FOUNTAIN, TownBuilding.STATUE)) if (any(placed, k) < any(placed, best)) best = k;
        return best;
    }
}
