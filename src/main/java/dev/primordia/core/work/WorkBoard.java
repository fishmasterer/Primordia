package dev.primordia.core.work;

import dev.primordia.core.ownership.Owner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Every work order in a world, and which builder is on which order. Orders are saved; assignments are not (workers
 * pick an order again after a restart).
 */
public final class WorkBoard {
    /** Why an order couldn't be placed. */
    public enum Refusal { TOO_MANY, OVERLAPS }

    private final Map<UUID, WorkOrder> orders = new LinkedHashMap<>();
    private final Map<UUID, UUID> assigned = new HashMap<>();

    public Collection<WorkOrder> all() { return orders.values(); }

    public Optional<WorkOrder> get(UUID id) { return Optional.ofNullable(orders.get(id)); }

    public List<WorkOrder> open(Owner owner) {
        List<WorkOrder> out = new ArrayList<>();
        for (WorkOrder o : orders.values()) if (o.status().open() && o.owner().equals(owner)) out.add(o);
        return out;
    }

    /**
     * Adds an order unless the owner already has {@link JobRules#ORDERS_PER_OWNER} open, or another open order in the
     * same dimension starts within {@code minSpacing} blocks of it.
     */
    public Optional<Refusal> add(WorkOrder order, int minSpacing) {
        if (open(order.owner()).size() >= JobRules.ORDERS_PER_OWNER) return Optional.of(Refusal.TOO_MANY);
        for (WorkOrder o : orders.values()) {
            if (o.status().open() && o.dimension().equals(order.dimension())
                    && o.distanceSq(order.x() + 0.5, order.y(), order.z() + 0.5) < (double) minSpacing * minSpacing)
                return Optional.of(Refusal.OVERLAPS);
        }
        orders.put(order.id(), order);
        return Optional.empty();
    }

    /** Restores a saved order as it was. */
    public void restore(WorkOrder order) { orders.put(order.id(), order); }

    /** Drops finished and cancelled orders; the newest {@code keep} of them stay for the record. */
    public void prune(int keep) {
        List<UUID> closed = new ArrayList<>();
        for (WorkOrder o : orders.values()) if (!o.status().open()) closed.add(o.id());
        for (int i = 0; i < closed.size() - keep; i++) orders.remove(closed.get(i));
        assigned.values().removeIf(id -> !orders.containsKey(id) || !orders.get(id).status().open());
    }

    public int workersOn(UUID orderId) {
        int n = 0;
        for (UUID o : assigned.values()) if (o.equals(orderId)) n++;
        return n;
    }

    /**
     * The order this worker should build: the one it's on if still open and allowed, else the nearest open order it
     * may serve that has room for another builder ({@link JobRules#BUILDERS_PER_ORDER}). Orders waiting for
     * materials are kept but not newly picked.
     */
    public Optional<WorkOrder> assign(UUID worker, Predicate<WorkOrder> mayServe, ToDoubleFunction<WorkOrder> distanceSq,
                                      double maxDistance) {
        UUID current = assigned.get(worker);
        if (current != null) {
            WorkOrder o = orders.get(current);
            if (o != null && o.status().open() && mayServe.test(o)) return Optional.of(o);
            assigned.remove(worker);
        }
        WorkOrder best = null;
        double bestD = maxDistance * maxDistance;
        for (WorkOrder o : orders.values()) {
            if (o.status() != WorkOrder.Status.ACTIVE || !mayServe.test(o)) continue;
            if (workersOn(o.id()) >= JobRules.BUILDERS_PER_ORDER) continue;
            double d = distanceSq.applyAsDouble(o);
            if (d <= bestD) {
                best = o;
                bestD = d;
            }
        }
        if (best != null) assigned.put(worker, best.id());
        return Optional.ofNullable(best);
    }

    public void release(UUID worker) { assigned.remove(worker); }

    /** A copy with the same orders (shared: an order is changed only inside the world store's edit) and assignments. */
    public WorkBoard copy() {
        WorkBoard out = new WorkBoard();
        out.orders.putAll(orders);
        out.assigned.putAll(assigned);
        return out;
    }

    /** The orders worth saving: every open one, and the newest {@code keep} closed ones. */
    public List<WorkOrder> kept(int keep) {
        List<WorkOrder> closed = new ArrayList<>();
        for (WorkOrder o : orders.values()) if (!o.status().open()) closed.add(o);
        java.util.Set<WorkOrder> dropped = new java.util.HashSet<>(closed.subList(0, Math.max(0, closed.size() - keep)));
        List<WorkOrder> out = new ArrayList<>();
        for (WorkOrder o : orders.values()) if (!dropped.contains(o)) out.add(o);
        return out;
    }

    public Optional<UUID> assignment(UUID worker) { return Optional.ofNullable(assigned.get(worker)); }
}
