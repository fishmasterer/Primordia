package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A tribe's work settings: role targets, the current order and the huts it has staked. Kept apart from {@link Tribe} (saved as
 * {@code primordia_tribe_work}) so the record the Totem and rival code share keeps its shape. Immutable.
 */
public record TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order, List<HutPlan> huts) {
    public TribeWork {
        targets = Map.copyOf(targets);
        huts = List.copyOf(huts);
        if (order == null) order = TribeOrder.WORK;
    }

    public static TribeWork fresh(UUID tribe, dev.primordia.core.progress.Diet diet) {
        return new TribeWork(tribe, RoleAssignment.defaultTargets(diet), TribeOrder.WORK, List.of());
    }

    public int target(String role) {
        return targets.getOrDefault(role, 0);
    }

    public TribeWork withTarget(String role, int n) {
        Map<String, Integer> t = new HashMap<>(targets);
        t.put(role, Math.max(0, n));
        return new TribeWork(tribe, t, order, huts);
    }

    public TribeWork withHut(HutPlan p) {
        List<HutPlan> h = new ArrayList<>(huts);
        h.removeIf(x -> x.order().equals(p.order()));
        h.add(p);
        return new TribeWork(tribe, targets, order, h);
    }

    public TribeWork withoutHut(UUID order) {
        List<HutPlan> h = new ArrayList<>(huts);
        h.removeIf(x -> x.order().equals(order));
        return new TribeWork(tribe, targets, this.order, h);
    }

    public int built(HutKind k) {
        return HutRules.built(huts, k);
    }

    /** Does a finished hut stock this role's tool? */
    public boolean hasTool(String role) {
        return HutKind.stocking(role).map(k -> built(k) > 0).orElse(false);
    }

    public TribeWork withOrder(TribeOrder o) {
        return new TribeWork(tribe, targets, o, huts);
    }
}
