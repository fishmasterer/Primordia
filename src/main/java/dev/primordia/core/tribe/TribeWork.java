package dev.primordia.core.tribe;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A tribe's work settings: role targets and the current order. Kept apart from {@link Tribe} (saved as
 * {@code primordia_tribe_work}) so the record the Totem and rival code share keeps its shape. Immutable.
 */
public record TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order) {
    public TribeWork {
        targets = Map.copyOf(targets);
        if (order == null) order = TribeOrder.WORK;
    }

    public static TribeWork fresh(UUID tribe, dev.primordia.core.progress.Diet diet) {
        return new TribeWork(tribe, RoleAssignment.defaultTargets(diet), TribeOrder.WORK);
    }

    public int target(String role) {
        return targets.getOrDefault(role, 0);
    }

    public TribeWork withTarget(String role, int n) {
        Map<String, Integer> t = new HashMap<>(targets);
        t.put(role, Math.max(0, n));
        return new TribeWork(tribe, t, order);
    }

    public TribeWork withOrder(TribeOrder o) {
        return new TribeWork(tribe, targets, o);
    }
}
