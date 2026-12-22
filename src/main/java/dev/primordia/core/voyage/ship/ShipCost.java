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

    /**
     * The items a refit takes and the items it gives back: what the new ship is worth against the old one, item by item, so
     * iron from a module taken off pays for iron in one put on.
     *
     * @param owed what is still held back after the refit
     */
    public record Change(Map<String, Integer> pay, Map<String, Integer> back, Map<String, Integer> owed) {}

    /** For a ship that owes nothing: everything that comes off comes back. */
    public static Change refit(ShipLayout from, ShipLayout to) {
        return refit(from, to, Map.of());
    }

    /** @param owed what the ship still owes; what comes off settles that first */
    public static Change refit(ShipLayout from, ShipLayout to, Map<String, Integer> owed) {
        Map<String, Integer> net = of(to), pay = new LinkedHashMap<>(), back = new LinkedHashMap<>(), left = new LinkedHashMap<>(owed);
        of(from).forEach((k, n) -> net.merge(k, -n, Integer::sum));
        net.forEach((k, n) -> {
            if (n > 0) pay.put(k, n);
            if (n >= 0) return;
            int held = Math.min(-n, left.getOrDefault(k, 0));
            if (-n > held) back.put(k, -n - held);
            if (held > 0) left.merge(k, -held, Integer::sum);
        });
        left.values().removeIf(n -> n <= 0);
        return new Change(pay, back, left);
    }
}
