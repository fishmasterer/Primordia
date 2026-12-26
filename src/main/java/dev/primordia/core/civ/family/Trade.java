package dev.primordia.core.civ.family;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What a family is good at: a job, and what the family gives its town once it is {@link Step#ROOTED}. Guards have none
 * until there are squads for a family to train with.
 */
public enum Trade {
    GATHERER(Roles.GATHERER, Help.FEED),
    HUNTER(Roles.HUNTER, Help.FEED),
    FISHER(JobCatalogue.FISHER, Help.FEED),
    BUILDER(Roles.BUILDER, Help.MEND),
    MINER(JobCatalogue.MINER, Help.DIG),
    TRADER(Roles.TRADER, Help.STALL),
    HEALER(JobCatalogue.HEALER, Help.HEAL),
    CRIER(JobCatalogue.CRIER, Help.CHEER);

    /** What a Rooted family does besides its work. */
    public enum Help {
        /** Its House eats nothing from the store. */
        FEED,
        /** Damaged buildings in its ward and beside it are mended for no materials. */
        MEND,
        /** Its miners bring coal and raw iron twice as often. */
        DIG,
        /** Its stall earns the town money every day. */
        STALL,
        /** The wounded mend faster. */
        HEAL,
        /** It entertains some of the town. */
        CHEER;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Money a stall earns a day. */
    public static final int STALL_MONEY = 50;
    /** What a Crier family counts for beside a building that entertains, which counts 1 for its 10 citizens. */
    public static final double CHEER_LEISURE = 0.5;
    /** Only this many Rooted families of one trade give their help. */
    public static final int MOST = 2;

    /** The job's id. */
    public final String job;
    public final Help help;

    Trade(String job, Help help) {
        this.job = job;
        this.help = help;
    }

    public static Optional<Trade> byJob(String job) {
        return Stream.of(values()).filter(t -> t.job.equals(job)).findFirst();
    }

    /** Whether a body with this diet can do the work. */
    public boolean suits(Diet d) {
        return switch (this) {
            case GATHERER -> d.eatsPlants();
            case HUNTER, FISHER -> d.eatsMeat();
            default -> true;
        };
    }

    static List<Trade> of(Diet d) {
        return Stream.of(values()).filter(t -> t.suits(d)).toList();
    }
}
