package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.LinkedHashMap;
import java.util.Map;

/** What a ship is worth in items, and what changing one costs or gives back. Paint, names and moving modules are free. */
public final class ShipCost {
    private ShipCost() {}

    /** A new ship: every module, and every tool on the belt. */
    public static Map<String, Integer> of(ShipLayout l) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Placed p : l.modules()) p.variant().ifPresent(v -> v.cost().forEach((k, n) -> m.merge(k, n, Integer::sum)));
        for (ShipPart t : l.belt()) if (t != ShipPart.WARD_SHIELD) t.cost.forEach((k, n) -> m.merge(k, n, Integer::sum)); // its module was counted
        return m;
    }

    /** Making a wrecked ship again: half of everything, rounded up (plan rule 10: no ship is lost). */
    public static Map<String, Integer> rebuild(ShipLayout l) {
        Map<String, Integer> m = new LinkedHashMap<>();
        of(l).forEach((k, v) -> m.put(k, (v + 1) / 2));
        return m;
    }

    /**
     * The items a refit takes and the items it gives back: what the new ship is worth against the old one, item by item, so
     * iron from a module taken off pays for iron in one put on.
     */
    public record Change(Map<String, Integer> pay, Map<String, Integer> back) {}

    public static Change refit(ShipLayout from, ShipLayout to) {
        Map<String, Integer> net = of(to), pay = new LinkedHashMap<>(), back = new LinkedHashMap<>();
        of(from).forEach((k, n) -> net.merge(k, -n, Integer::sum));
        net.forEach((k, n) -> {
            if (n > 0) pay.put(k, n);
            if (n < 0) back.put(k, -n);
        });
        return new Change(pay, back);
    }
}
