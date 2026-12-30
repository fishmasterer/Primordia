package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * One hut a tribe has staked: which kind, the work order builders raise it from, and whether it is finished.
 *
 * @param order the work order's id ({@code dev.primordia.core.work.WorkOrder})
 * @param helped what the chief put towards it: {@link HutRules#LOGS} and {@link HutRules#STONE}
 */
public record HutPlan(HutKind kind, UUID order, boolean done, boolean repairing, int helped) {
    public HutPlan(HutKind kind, UUID order, boolean done, boolean repairing) {
        this(kind, order, done, repairing, 0);
    }

    public HutPlan(HutKind kind, UUID order, boolean done) {
        this(kind, order, done, false);
    }

    public HutPlan finished() {
        return new HutPlan(kind, order, true, false, helped);
    }

    /** Badly damaged: its bonuses stop until the builders put it back ({@code repairing} skips the first-build DNA). */
    public HutPlan damaged() {
        return new HutPlan(kind, order, false, true, helped);
    }
}
