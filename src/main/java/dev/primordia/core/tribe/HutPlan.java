package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * One hut a tribe has staked: which kind, the work order builders raise it from, and whether it is finished.
 *
 * @param order the work order's id ({@code dev.primordia.core.work.WorkOrder})
 */
public record HutPlan(HutKind kind, UUID order, boolean done) {
    public HutPlan finished() {
        return new HutPlan(kind, order, true);
    }
}
