package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * One hut a tribe has staked: which kind, the work order builders raise it from, and whether it is finished.
 *
 * @param order the work order's id ({@code dev.primordia.core.work.WorkOrder})
 */
public record HutPlan(HutKind kind, UUID order, boolean done, boolean repairing) {
    public HutPlan(HutKind kind, UUID order, boolean done) {
        this(kind, order, done, false);
    }

    public HutPlan finished() {
        return new HutPlan(kind, order, true, false);
    }

    /** Badly damaged: its bonuses stop until the builders put it back ({@code repairing} skips the first-build DNA). */
    public HutPlan damaged() {
        return new HutPlan(kind, order, false, true);
    }
}
