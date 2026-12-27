package dev.primordia.core.civ.sheet;

import java.util.Map;

/**
 * What a town keeps for its sheet (docs/town-sheet.md). Everything else on the sheet is worked out from what the town has.
 *
 * @param security how safe it was at the last dawn, 0 to 100, or {@link #UNSEEN} for a town that hasn't had one since there is such a number: it starts where it is heading
 * @param work     what its builders do when there is nothing to build
 * @param food     what each job brought into the store on the day before, by job
 */
public record TownSheet(double security, StandingWork work, Map<String, Integer> food) {
    public static final double UNSEEN = -1;
    /** What a town has that never had a sheet. */
    public static final TownSheet NEW = new TownSheet(UNSEEN, StandingWork.FIELDS, Map.of());

    public TownSheet {
        security = security < 0 || !Double.isFinite(security) ? UNSEEN : Math.min(100, security);
        food = Map.copyOf(food);
    }

    public double security(double target) {
        return security < 0 ? target : security;
    }

    public TownSheet withWork(StandingWork w) {
        return new TownSheet(security, w, food);
    }

    /** After a dawn. */
    public TownSheet dawn(double target, Map<String, Integer> brought) {
        return new TownSheet(Security.dawn(security(target), target), work, brought);
    }
}
