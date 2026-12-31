package dev.primordia.core.voyage.fight;

/**
 * What a crew is told about the ship they fight: how it is doing, and what to do about it next. The rules of a fight (a
 * shield before the hull, engines out and shield empty to disable) are never on show anywhere else. Pure.
 */
public enum FoeState {
    /** Flying and fighting. */
    FIGHTING,
    /** Broken off to let its shield refill. */
    MENDING,
    /** Spooling to jump away. */
    RUNNING,
    /** Its engines are out, but its shield holds. */
    LIMPING,
    /** Engines out and shield empty, but a ship of its party still fights beside it: its engines will start again. */
    COVERED,
    /** It struck its colours: it will hear terms. */
    STRUCK,
    /** Disabled: engines out and shield empty. */
    ADRIFT,
    /** It took terms: nothing can hit it. */
    LEAVING,
    /** A raider that threw out its cargo: it fights no more. */
    GAVE_UP;

    /** The state sent as this number; {@link #FIGHTING} for one that isn't known. */
    public static FoeState of(int n) {
        return n >= 0 && n < values().length ? values()[n] : FIGHTING;
    }

    /** The first that fits, the most settled first. */
    public static FoeState of(boolean leaving, boolean adrift, boolean gaveUp, boolean struck, boolean running, boolean enginesOut, boolean covered, boolean mending) {
        return leaving ? LEAVING : adrift ? ADRIFT : gaveUp ? GAVE_UP : struck ? STRUCK : running ? RUNNING : covered ? COVERED : enginesOut ? LIMPING : mending ? MENDING : FIGHTING;
    }

    /** What to tell the crew to do, as the end of a language key. */
    public String advice(boolean shieldHolds, boolean canDisable, AimRules.Aim aim, boolean inRange) {
        return switch (this) {
            case LEAVING -> "leaving";
            case ADRIFT -> "adrift";
            case GAVE_UP -> "gave_up";
            case STRUCK -> "struck";
            case COVERED -> "covered";
            default -> !inRange ? "out_of_range" : this == RUNNING ? "running" : shieldHolds ? this == LIMPING ? "limping" : "shield"
                    : !canDisable ? "hull" : aim == AimRules.Aim.ENGINES ? "engines" : "open";
        };
    }
}
