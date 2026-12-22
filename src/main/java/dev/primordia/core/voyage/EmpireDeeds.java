package dev.primordia.core.voyage;

import java.util.Set;

/** What a town does that empires hear about. A {@link Temperament} says how each one feels to it. */
public final class EmpireDeeds {
    private EmpireDeeds() {}

    public static final String CHART_STAR = "chart_star", SURVEY_SPECIES = "survey_species", WORLD_RAISED = "world_raised", WORLD_LOWERED = "world_lowered",
            HERD_LIFTED = "herd_lifted", RARE_GIFT = "rare_gift", VISIT = "visit", DECLARE_WAR = "declare_war", MAKE_PEACE = "make_peace",
            /** The town beat this empire's own war party. */
            BEAT_THEM = "beat_them",
            /** The first words a town chose for this empire: friendly, or proud. Felt by that empire alone. */
            GREET_WARM = "greet_warm", GREET_PROUD = "greet_proud";

    public static final Set<String> ALL = Set.of(CHART_STAR, SURVEY_SPECIES, WORLD_RAISED, WORLD_LOWERED, HERD_LIFTED, RARE_GIFT, VISIT, DECLARE_WAR, MAKE_PEACE, BEAT_THEM, GREET_WARM, GREET_PROUD);
    /** Deeds an empire never calls a town about: they happen in the middle of a talk with it. */
    public static final Set<String> QUIET = Set.of(VISIT, RARE_GIFT, GREET_WARM, GREET_PROUD);

    /** A lot of spice worth at least this much is a rare gift. */
    public static final int RARE_BASE = 8;
}
