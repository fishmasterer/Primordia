package dev.primordia.core.contest;

import dev.primordia.core.contest.TrialTuning.Key;

import java.util.Locale;
import java.util.Optional;

/** The class of a body by its complexity (docs/championships.md, "Classes"): a championship is held for the class of its host's people. */
public enum BodyClass {
    LIGHT, MIDDLE, HEAVY;

    public static BodyClass of(int complexity) {
        return complexity >= TrialTuning.now(Key.CLASS_HEAVY) ? HEAVY : complexity >= TrialTuning.now(Key.CLASS_MIDDLE) ? MIDDLE : LIGHT;
    }

    /** How many classes this one is above another; 0 for one that is no heavier. */
    public int above(BodyClass other) { return Math.max(0, ordinal() - other.ordinal()); }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<BodyClass> byId(String id) {
        for (BodyClass c : values()) if (c.id().equals(id)) return Optional.of(c);
        return Optional.empty();
    }

    // ---- what it costs a player, their hero or a guest to be above it -----------------------------------------

    /** What the harm of their blows is multiplied by, so many classes above. */
    public static double deals(int above) { return 1 - above * TrialTuning.now(Key.CLASS_HARM); }

    /** What the harm of a blow they take is multiplied by. */
    public static double takes(int above) { return 1 + above * TrialTuning.now(Key.CLASS_HARM); }

    /** Ticks each gate of a race costs them. */
    public static int gate(int above) { return (int) Math.round(above * TrialTuning.now(Key.CLASS_GATE) * 20); }

    /** What both are worth together for somebody in a match that nobody watches. */
    static double might(int above) { return Math.sqrt(deals(above) / takes(above)); }
}
