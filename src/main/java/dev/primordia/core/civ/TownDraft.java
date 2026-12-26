package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's draft: buildings pencilled in on its plan, in the order they are to go up. Pencilling is free; each is paid for
 * when the builders start on it. It may reach past the town's edge, onto plots it has yet to grow to.
 *
 * @param entries  what is pencilled in, first to be built first
 * @param building whether the builders work through it
 */
public record TownDraft(List<Entry> entries, boolean building) {
    public static final TownDraft NONE = new TownDraft(List.of(), false);
    /** The most a draft holds: a plan of the whole of the largest town fits. */
    public static final int MOST = 200;
    /** The queue starts nothing more while the town's builders have this many plans open, so there is room for a building placed by hand and for repairs. */
    public static final int AT_ONCE = 4;

    /** One building: on its plot, or across the plot's whole ward. */
    public record Entry(TownBuilding kind, CityPlan.Plot plot, boolean ward) {
        public List<CityPlan.Plot> plots() {
            return ward ? plot.ward().orElse(List.of(plot)) : List.of(plot);
        }

        /** It as it will stand, to work out what it would do. */
        public TownBuilding.Placed built() {
            return new TownBuilding.Placed(kind, plot, new UUID(plot.hashCode(), kind.ordinal()), true, ward);
        }
    }

    /** Buildings of one kind that go up one after the other, as the order shows them. {@code from} counts from 0. */
    public record Run(TownBuilding kind, int from, int size) {}

    public TownDraft {
        entries = List.copyOf(entries);
        building &= !entries.isEmpty();
    }

    public Optional<Entry> on(CityPlan.Plot p) {
        return entries.stream().filter(e -> e.plots().contains(p)).findFirst();
    }

    /** Why a building can't be pencilled in there, given what stands; the size of the town and the prices don't matter yet. */
    public Optional<TownBuilding.Refusal> refusal(Entry e, Collection<TownBuilding.Placed> built) {
        for (CityPlan.Plot p : e.plots()) {
            if (!p.real()) return Optional.of(TownBuilding.Refusal.NO_PLOT);
            if (on(p).isPresent() || built.stream().anyMatch(b -> b.plots().contains(p))) return Optional.of(TownBuilding.Refusal.TAKEN);
        }
        if (e.kind().unique() && (entries.stream().anyMatch(x -> x.kind() == e.kind()) || built.stream().anyMatch(b -> b.kind() == e.kind())))
            return Optional.of(TownBuilding.Refusal.ONE_ONLY);
        return Optional.empty();
    }

    /** With one more at the end; the same when it is full. */
    public TownDraft with(Entry e) {
        if (entries.size() >= MOST) return this;
        List<Entry> l = new ArrayList<>(entries);
        l.add(e);
        return new TownDraft(l, building);
    }

    /** Without what is pencilled on a plot. The builders stop once nothing is left. */
    public TownDraft without(CityPlan.Plot p) {
        List<Entry> l = entries.stream().filter(e -> !e.plots().contains(p)).toList();
        return new TownDraft(l, building && !l.isEmpty());
    }

    /** Without what can never be built any more, since something else stands there or the town has its one already. */
    public TownDraft fitting(Collection<TownBuilding.Placed> built) {
        List<Entry> l = entries.stream().filter(e -> NONE.refusal(e, built).isEmpty()).toList();
        return l.size() == entries.size() ? this : new TownDraft(l, building && !l.isEmpty());
    }

    public TownDraft building(boolean on) {
        return new TownDraft(entries, on && !entries.isEmpty());
    }

    public List<Run> runs() {
        List<Run> out = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Run last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.kind() == entries.get(i).kind()) out.set(out.size() - 1, new Run(last.kind(), last.from(), last.size() + 1));
            else out.add(new Run(entries.get(i).kind(), i, 1));
        }
        return out;
    }

    /** With the run that holds a plot's building moved one run earlier ({@code by} -1) or later (1). */
    public TownDraft moved(CityPlan.Plot p, int by) {
        List<Run> runs = new ArrayList<>(runs());
        int at = -1;
        for (int i = 0; i < runs.size(); i++) {
            Run r = runs.get(i);
            if (entries.subList(r.from(), r.from() + r.size()).stream().anyMatch(e -> e.plots().contains(p))) at = i;
        }
        int to = at + Integer.signum(by);
        if (at < 0 || to < 0 || to >= runs.size()) return this;
        java.util.Collections.swap(runs, at, to);
        List<Entry> l = new ArrayList<>();
        for (Run r : runs) l.addAll(entries.subList(r.from(), r.from() + r.size()));
        return new TownDraft(l, building);
    }

    /** What the builders start on next: the first the town is large enough for. Later ones never overtake it for being cheaper. */
    public Optional<Entry> next(int rings) {
        return entries.stream().filter(e -> rings >= e.kind().minRings() && e.plots().stream().allMatch(p -> p.ex() < rings && p.ez() < rings)).findFirst();
    }

    public int materials() {
        return entries.stream().mapToInt(e -> e.kind().materials).sum();
    }

    public int money() {
        return entries.stream().mapToInt(e -> e.kind().money()).sum();
    }
}
