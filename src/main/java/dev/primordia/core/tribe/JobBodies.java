package dev.primordia.core.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.sim.Roles;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The bodies a chief designs for its tribe's jobs (docs/job-bodies.md): one for its fighters and one for its workers. Kin grow into the
 * body of the job they hold ({@link BodyMorph}); a job without a design keeps the chief's own body, so those kin follow the
 * chief's body instead.
 *
 * <p>A design starts as a copy of the chief's body with nothing spent on it, and every part put on it costs DNA as on any
 * body. What comes back for a part taken off is held to what was spent on this design
 * ({@link dev.primordia.core.part.StatCalculator#editCost}), so the copied parts are never worth DNA.
 */
public record JobBodies(Map<Plan, Genome> designs) {
    public static final JobBodies NONE = new JobBodies(Map.of());

    public JobBodies { designs = Map.copyOf(designs); }

    /** Whom a body is for. */
    public enum Plan {
        FIGHTER, WORKER;

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Plan> byId(String id) {
            for (Plan p : values()) if (p.id().equals(id)) return Optional.of(p);
            return Optional.empty();
        }

        /** The body a job is done in; empty for somebody without a job, who stays as they are. */
        public static Optional<Plan> of(String job) {
            if (job == null || job.isEmpty() || job.equals(Roles.IDLE)) return Optional.empty();
            return Optional.of(TribeCombatRules.fighter(job) ? FIGHTER : WORKER);
        }
    }

    public Optional<Genome> design(Plan p) { return Optional.ofNullable(designs.get(p)); }

    public JobBodies with(Plan p, Genome body) {
        Map<Plan, Genome> m = new EnumMap<>(Plan.class);
        m.putAll(designs);
        m.put(p, body);
        return new JobBodies(m);
    }

    /** What the editor opens for a job: its design, or the chief's body with nothing spent on it yet. */
    public Genome draft(Plan p, Genome chief) {
        return design(p).map(d -> own(d, chief)).orElseGet(() -> unspent(chief));
    }

    /** The body kin at this job grow into. */
    public Genome body(Optional<Plan> p, Genome chief) {
        return p.flatMap(this::design).map(d -> own(d, chief)).orElse(chief);
    }

    /** A design under the tribe's own name and line, whichever body its chief has worn since. */
    private static Genome own(Genome d, Genome chief) {
        return new Genome(d.format(), chief.id(), chief.name(), chief.author(), d.segments(), d.spineLength(), d.parts(), d.paint(), d.generation(), d.dnaSpent(), d.build());
    }

    /** The same body with nothing spent on it, so that no part of it can be turned back into DNA. */
    public static Genome unspent(Genome g) {
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), 0, g.build());
    }

    /** Whether two bodies look and work alike, whatever was spent on them. */
    public static boolean alike(Genome a, Genome b) {
        return a.segments().equals(b.segments()) && a.spineLength() == b.spineLength() && a.parts().equals(b.parts()) && a.build().equals(b.build())
                && (a.paint() == null ? Paint.DEFAULT : a.paint()).equals(b.paint() == null ? Paint.DEFAULT : b.paint());
    }
}
