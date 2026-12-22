package dev.primordia.core.voyage;

import java.util.Set;

/** What a town does that empires hear about. A {@link Temperament} says how each one feels to it. */
public final class EmpireDeeds {
    private EmpireDeeds() {}

    public static final String CHART_STAR = "chart_star", SURVEY_SPECIES = "survey_species", WORLD_RAISED = "world_raised", WORLD_LOWERED = "world_lowered",
            HERD_LIFTED = "herd_lifted", RARE_GIFT = "rare_gift", VISIT = "visit", DECLARE_WAR = "declare_war", MAKE_PEACE = "make_peace",
            /** The town beat this empire's own war party. */
            BEAT_THEM = "beat_them";

    public static final Set<String> ALL = Set.of(CHART_STAR, SURVEY_SPECIES, WORLD_RAISED, WORLD_LOWERED, HERD_LIFTED, RARE_GIFT, VISIT, DECLARE_WAR, MAKE_PEACE, BEAT_THEM);

    /** A lot of spice worth at least this much is a rare gift. */
    public static final int RARE_BASE = 8;
}
