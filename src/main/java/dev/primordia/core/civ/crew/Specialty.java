package dev.primordia.core.civ.crew;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What a crew can be especially good at: one of two for each of five crews, picked once it met {@link CrewGoals#FULL}
 * goals under a leader. The crew keeps it for good, whoever leads it next.
 */
public enum Specialty {
    /** Plant a bare spot of farmland beside each crop they pick. */
    PLANTERS(Roles.GATHERER),
    /** Find twice the food in the wild, when no crop is ripe. */
    FORAGERS(Roles.GATHERER),
    /** Hunt half as far again. */
    TRACKERS(Roles.HUNTER),
    /** Catch an animal, take half as much and let it go, so they hunt where a herd is too small to thin. */
    TRAPPERS(Roles.HUNTER),
    /** A tenth of a new building's materials is left over. */
    MASONS(Roles.BUILDER),
    /** Put blocks up a quarter faster. */
    RAISERS(Roles.BUILDER),
    /** Bring raw iron twice as often. */
    DEEP(JobCatalogue.MINER),
    /** Bring half as much stone again. */
    BROAD(JobCatalogue.MINER),
    /** Carry twice as many stacks. */
    PORTERS(JobCatalogue.HAULER),
    /** Walk a quarter faster at work. */
    RUNNERS(JobCatalogue.HAULER);

    /** How much a specialty changes, where it isn't a plain double or half. */
    public static final double FARTHER = 1.5, LEFT_OVER = 0.1, RAISE = 0.25, STONE = 1.5, RUN = 1.25;

    /** The crew's job. */
    public final String job;

    Specialty(String job) {
        this.job = job;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The two a crew picks from; none for a crew that has no specialty. */
    public static List<Specialty> of(String job) {
        return Stream.of(values()).filter(s -> s.job.equals(job)).toList();
    }

    public static Optional<Specialty> byId(String id) {
        return Stream.of(values()).filter(s -> s.id().equals(id)).findFirst();
    }
}
