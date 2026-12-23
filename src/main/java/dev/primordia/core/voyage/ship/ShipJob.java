package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A ship being built in the dry dock, one module at a time: first everything that comes off, then everything that goes on,
 * from the bottom, the back and the middle outwards.
 *
 * <p>Items: what comes off is kept in the dock and used first. What is short of that is taken from the chests by the pad as each
 * module goes on, and {@code taken} remembers it. So a job that ends has taken and given back exactly what
 * {@link ShipCost#refit(ShipLayout, ShipLayout, Map)} says, and one that is stopped gives back what it took and nothing else.
 *
 * @param from    the ship as it was, which it is again if the job is stopped. Nothing for a new ship
 * @param done    how many steps are finished
 * @param taken   every item taken from chests and players so far
 * @param builder who pressed Build
 */
public record ShipJob(Kind kind, ShipLayout from, ShipLayout to, int done, Map<String, Integer> taken, UUID builder) {
    public enum Kind {
        /** A ship that flies is changed. */
        REFIT,
        /** A ship is built from nothing. */
        NEW
    }

    /** One thing to do: a module or a belt tool, on or off. One of the two is null. */
    public record Step(boolean on, Placed module, ShipPart tool) {
        Map<String, Integer> cost() {
            if (module != null) return module.variant().map(ModuleVariant::cost).orElse(Map.of());
            return tool.cost;
        }
    }

    /** What a finished job gives back, and what the ship then owes. */
    public record End(Map<String, Integer> back, Map<String, Integer> owed) {}

    public ShipJob {
        taken = Map.copyOf(taken);
        done = Math.max(0, done);
    }

    public static ShipJob refit(ShipLayout from, ShipLayout to, UUID builder) {
        return new ShipJob(Kind.REFIT, from, to, 0, Map.of(), builder);
    }

    public static ShipJob fresh(ShipLayout to, UUID builder) {
        return new ShipJob(Kind.NEW, bare(to), to, 0, Map.of(), builder);
    }

    private static ShipLayout bare(ShipLayout l) {
        return ShipLayout.empty(l.name()).withPaint(l.hullPaint(), l.trimPaint(), l.glowPaint());
    }

    private static final Comparator<Placed> ORDER = Comparator.comparingInt(Placed::y).thenComparingInt(Placed::z)
            .thenComparingInt(p -> Math.abs(p.x() - ShipLayout.MIDDLE)).thenComparingInt(Placed::x);

    /** Everything to do, in order. A module that has only moved comes off and goes on again, for nothing. */
    public List<Step> steps() {
        List<Step> out = new ArrayList<>();
        for (ShipPart t : less(from.carried(), to.belt())) out.add(new Step(false, null, t));
        from.modules().stream().filter(m -> !to.modules().contains(m)).sorted(ORDER.reversed()).forEach(m -> out.add(new Step(false, m, null)));
        to.modules().stream().filter(m -> !from.modules().contains(m)).sorted(ORDER).forEach(m -> out.add(new Step(true, m, null)));
        for (ShipPart t : less(to.carried(), from.carried())) out.add(new Step(true, null, t));
        return List.copyOf(out);
    }

    /** The belt tools {@code a} holds more of than {@code b}. The Ward shield comes and goes with its module. */
    private static List<ShipPart> less(List<ShipPart> a, List<ShipPart> b) {
        List<ShipPart> out = new ArrayList<>(a);
        b.forEach(out::remove);
        out.remove(ShipPart.WARD_SHIELD);
        return out;
    }

    /** Every item that must have been taken once this many steps are done. */
    private Map<String, Integer> due(int steps) {
        Map<String, Integer> on = new LinkedHashMap<>(), off = new LinkedHashMap<>();
        List<Step> all = steps();
        for (int i = 0; i < all.size(); i++) {
            Step s = all.get(i);
            if (!s.on()) s.cost().forEach((k, n) -> off.merge(k, n, Integer::sum));
            else if (i < steps) s.cost().forEach((k, n) -> on.merge(k, n, Integer::sum));
        }
        on.replaceAll((k, n) -> n - off.getOrDefault(k, 0));
        on.values().removeIf(n -> n <= 0);
        return on;
    }

    private static Map<String, Integer> minus(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> out = new LinkedHashMap<>();
        a.forEach((k, n) -> {
            int left = n - b.getOrDefault(k, 0);
            if (left > 0) out.put(k, left);
        });
        return out;
    }

    /** What is still missing for the next step. The step can be done when this is empty. */
    public Map<String, Integer> missing() {
        return finished() ? Map.of() : minus(due(done + 1), taken);
    }

    /** What is still missing for the whole job. */
    public Map<String, Integer> toCome() {
        return minus(due(steps().size()), taken);
    }

    /** With these items taken too. */
    public ShipJob with(Map<String, Integer> items) {
        Map<String, Integer> t = new LinkedHashMap<>(taken);
        items.forEach((k, n) -> t.merge(k, n, Integer::sum));
        return new ShipJob(kind, from, to, done, t, builder);
    }

    /** With the next step done. */
    public ShipJob next() {
        return new ShipJob(kind, from, to, Math.min(done + 1, steps().size()), taken, builder);
    }

    public boolean finished() {
        return done >= steps().size();
    }

    /**
     * Ends a finished job. What came off and wasn't used comes back, less what the ship owed.
     *
     * @param owed what the ship owed before
     */
    public End end(Map<String, Integer> owed) {
        Map<String, Integer> back = new LinkedHashMap<>(taken);
        ShipCost.of(from).forEach((k, n) -> back.merge(k, n, Integer::sum));
        back.replaceAll((k, n) -> n - ShipCost.of(to).getOrDefault(k, 0));
        back.values().removeIf(n -> n <= 0);
        return new End(minus(back, owed), minus(owed, back));
    }

    /** The ship as it stands after the steps done so far. */
    public ShipLayout shown() {
        List<Placed> modules = new ArrayList<>(from.modules());
        List<ShipPart> belt = new ArrayList<>(from.carried());
        List<Step> all = steps();
        for (int i = 0; i < Math.min(done, all.size()); i++) {
            Step s = all.get(i);
            if (s.module() != null) {
                if (s.on()) modules.add(s.module());
                else modules.remove(s.module());
            } else if (s.on()) belt.add(s.tool());
            else belt.remove(s.tool());
        }
        // The Ward shield and weapons that are modules come and go with those. What was on the belt keeps its order.
        ShipLayout l = new ShipLayout(to.name(), modules, belt, from.hullPaint(), from.trimPaint(), from.glowPaint(), from.coats());
        List<ShipPart> order = new ArrayList<>(l.belt());
        order.sort(java.util.Comparator.comparingInt(t -> from.belt().contains(t) ? from.belt().indexOf(t) : from.belt().size()));
        return new ShipLayout(l.name(), modules, order, l.hullPaint(), l.trimPaint(), l.glowPaint(), l.coats());
    }
}
