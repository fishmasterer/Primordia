package dev.primordia.core.faction;


import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Standing made of memories, as Spore's relationship manager keeps it for every stage: a pair's meter is a fixed part
 * (for an empire, its nature and the fit of the town's philosophy) plus the sum of what one side remembers of the
 * other, clamped to -100..100. Pure, and kept beside {@link RelationLedger} so that every kind of pair can use it;
 * empires and towns are the first (brief G). Each kind of deed is one memory that new events add to, as far as its row's caps allow
 * ({@link DeedTuning}), and each fades back toward 0 a little every dawn by its row's decay. Pure; the game side is
 * {@code neoforge.voyage.Standing}. The kinds are named by each stage ({@code core.voyage.EmpireDeeds} for empires).
 */
public final class Memories {
    private Memories() {}

    /** Values are kept to this many places, so that sums don't wander. */
    private static final double PLACES = 1e6;

    /**
     * What one event did.
     *
     * @param raw    what it was worth before the caps
     * @param added  what it really added to its memory
     * @param capped whether the caps took some or all of it
     */
    public record Added(double raw, double added, boolean capped) {
        public static final Added NOTHING = new Added(0, 0, false);

        /** Something that would have moved standing moved nothing, because the kind is at its limit. */
        public boolean noEffect() {
            return raw != 0 && Math.abs(added) < 1e-9;
        }
    }

    /** Everything one empire keeps of one town. */
    public static final class Bond {
        /** The fixed term that is not a memory (for an empire, the fit of the town's philosophy), once known; null until then. */
        public Integer fit;
        /** The meter last written to the relations ledger from this bond, or null if never. */
        public Integer synced;
        /** One memory per kind, by kind. */
        public final Map<String, Memory> memories = new LinkedHashMap<>();
        /** The days the town demanded tribute, for pushing them too far. */
        public final List<Long> asked = new ArrayList<>();

        public int fitOr0() {
            return fit == null ? 0 : fit;
        }
    }

    // ---- caps --------------------------------------------------------------------------------------------------

    /** Whether a memory is as far as its row lets it go. */
    public static boolean capped(Memory m, DeedTuning t) {
        return (m.value() > 0 && m.value() >= t.max() - 1e-9) || (m.value() < 0 && m.value() <= t.min() + 1e-9);
    }

    // ---- events ------------------------------------------------------------------------------------------------

    /**
     * An event of a kind: worth its row's base times its size, less for each one before it today, and only as far as
     * the row's caps allow.
     *
     * @param size 1 for most; a gift's worth, a job's standing or a tool's number for those that carry one
     * @param by   who of the town did it, by name, or ""
     */
    public static Added add(Map<String, Memory> m, String kind, DeedTuning t, double size, long day, String by) {
        Memory old = m.get(kind);
        int times = old != null && old.day() == day ? old.times() : 0;
        double raw = round(t.worth(size) * Math.pow(t.repeat(), times));
        if (raw == 0) return Added.NOTHING;
        double before = old == null ? 0 : old.value(), after = before + raw;
        // An event never pulls a memory back from past its cap, and never pushes it further.
        if (raw > 0) after = Math.min(after, Math.max(before, t.max()));
        else after = Math.max(after, Math.min(before, t.min()));
        after = round(after);
        double added = round(after - before);
        if (after == 0 && old == null) return new Added(raw, 0, true);
        if (after == 0) m.remove(kind);
        else m.put(kind, new Memory(kind, after, day, times + 1, added == 0 && old != null ? old.by() : by));
        return new Added(raw, added, Math.abs(added) < Math.abs(raw) - 1e-9);
    }

    // ---- dawn --------------------------------------------------------------------------------------------------

    /**
     * A dawn: every memory moves its row's {@code decay} toward 0, and goes when it gets there. A town with nobody on
     * keeps its good memories ({@code goodToo} false), so it never loses what it did nothing to lose; its grudges
     * still fade. Kinds in {@code fed} were added to this dawn and don't fade as well.
     *
     * @return whether anything moved
     */
    public static boolean fade(Map<String, Memory> m, Function<String, DeedTuning> rows, boolean goodToo, Set<String> fed) {
        boolean moved = false;
        for (var it = m.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Memory x = e.getValue();
            double decay = rows.apply(x.kind()).decay();
            if (decay <= 0 || fed.contains(x.kind()) || (x.value() > 0 && !goodToo)) continue;
            double v = round(x.value() > 0 ? Math.max(0, x.value() - decay) : Math.min(0, x.value() + decay));
            moved = true;
            if (v == 0) it.remove();
            else e.setValue(x.withValue(v));
        }
        return moved;
    }

    /**
     * Peace wipes the slate, as in Spore: every memory goes, even one that never fades, and the war is remembered
     * as one grudge.
     */
    public static Added peace(Map<String, Memory> m, String wasAtWar, DeedTuning row, long day) {
        m.clear();
        return add(m, wasAtWar, row, 1, day, "");
    }

    /**
     * Peace that leaves the pair no lower than {@code floor} (the war memory is softened, never made good), so an
     * empire does not go straight back to war over the memory of the last one.
     */
    public static Added peace(Map<String, Memory> m, String wasAtWar, DeedTuning row, long day, int fixed, int floor) {
        Added a = peace(m, wasAtWar, row, day);
        Memory w = m.get(wasAtWar);
        if (w != null && fixed + w.value() < floor) {
            double soft = Math.min(0, floor - fixed);
            if (soft == 0) m.remove(wasAtWar);
            else m.put(wasAtWar, w.withValue(soft));
            return new Added(a.raw(), soft, a.capped());
        }
        return a;
    }

    // ---- the sum -----------------------------------------------------------------------------------------------

    /** The meter: the fixed part and every memory, clamped to its range. */
    public static int total(int fixed, Collection<Memory> memories) {
        double sum = fixed;
        for (Memory x : memories) sum += x.value();
        return RelationRules.clamp((int) Math.round(sum));
    }

    /**
     * The memories of a pair from before memories: its whole meter, less the fixed part, as one memory that wears off
     * slowly ({@code good} or {@code grudge}, which may fade at different paces), so nothing changes on the day a
     * world is updated.
     */
    public static Map<String, Memory> migrate(int meter, int fixed, long day, String good, String grudge) {
        Map<String, Memory> out = new LinkedHashMap<>();
        int rest = meter - fixed;
        if (rest > 0) out.put(good, new Memory(good, rest, day));
        else if (rest < 0) out.put(grudge, new Memory(grudge, rest, day));
        return out;
    }

    /** The memories as the screen lists them, strongest first. */
    public static List<Memory> strongest(Collection<Memory> memories) {
        List<Memory> out = new ArrayList<>(memories);
        out.sort(Comparator.comparingDouble((Memory x) -> -Math.abs(x.value())).thenComparing(Memory::kind));
        return out;
    }

    /** Demands of an empire in the last this many days that count toward pushing it too far, and how many do. */
    public static final int PUSH_DAYS = 30, PUSH_AT = 3;

    /** A demand is made: whether it is the one too many. Days older than {@link #PUSH_DAYS} are forgotten. */
    public static boolean pushedTooFar(List<Long> asked, long today) {
        asked.removeIf(d -> today - d >= PUSH_DAYS);
        asked.add(today);
        return asked.size() >= PUSH_AT;
    }

    static double round(double v) {
        return Math.round(v * PLACES) / PLACES;
    }
}
