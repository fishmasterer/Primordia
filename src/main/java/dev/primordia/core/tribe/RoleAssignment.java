package dev.primordia.core.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.JobDef;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who may take which job, and the default counts (Tribe spec, "Roles"). Who actually gets which job is
 * {@link dev.primordia.core.job.Allocation} (job system redesign: best fit, pins, job order).
 */
public final class RoleAssignment {
    private RoleAssignment() {}

    /**
     * What unlocks the jobs: each job's {@code unlock} ({@link JobDef}) read against the tribe's diet and finished huts.
     * Gatherers and builders always, hunters by diet, guards by a Watch Post, traders by a Larder. {@code held} jobs are
     * open whatever the huts: a member is pinned to one, having brought the role with it from a Nest.
     */
    public record Unlocks(Diet diet, Map<String, Integer> huts, java.util.Set<String> held) {
        public Unlocks {
            huts = Map.copyOf(huts);
            held = java.util.Set.copyOf(held);
        }

        public Unlocks(Diet diet, Map<String, Integer> huts) {
            this(diet, huts, java.util.Set.of());
        }

        public Unlocks(Diet diet, int watchPosts, int larders) {
            this(diet, Map.of(HutKind.WATCH_POST.id(), watchPosts, HutKind.LARDER.id(), larders));
        }

        public boolean unlocked(String role) {
            return JobCatalogue.builtin(role).map(this::unlocked).orElse(false);
        }

        public boolean unlocked(JobDef job) {
            if (!job.tribe()) return false;
            if (held.contains(job.id())) return true;
            String u = job.unlock();
            if (u.equals(JobDef.ALWAYS)) return true;
            if (u.equals(JobDef.MEAT)) return diet == Diet.CARNIVORE || diet == Diet.OMNIVORE;
            if (u.equals(JobDef.TOWN)) return huts.getOrDefault(JobDef.TOWN, 0) > 0;
            if (!job.unlockHut().isEmpty()) return huts.getOrDefault(job.unlockHut(), 0) > 0;
            return false;
        }

        /** The line the Roles tab shows on a locked row. */
        public String hint(String role) {
            JobDef d = JobCatalogue.builtin(role).orElse(null);
            if (d == null || d.unlock().equals(JobDef.ALWAYS)) return "";
            if (d.unlock().equals(JobDef.MEAT)) return "Needs a meat-eating tribe";
            if (d.unlock().equals(JobDef.TOWN)) return "Found a town";
            for (HutKind k : HutKind.values()) if (k.id().equals(d.unlockHut())) return "Build a " + k.title();
            return "";
        }
    }

    /** A member as the assignment sees it. */
    public record Member(UUID id, String role, Map<String, Double> skills, boolean hasArms, boolean kin) {
        public double skill(String r) {
            return skills.getOrDefault(r, 1.0);
        }
    }

    /** May this member take the role at all? Kin can take every role; a companion builds only with arm parts. */
    public static boolean eligible(Member m, String role, Unlocks u) {
        if (!u.unlocked(role)) return false;
        return !role.equals(Roles.BUILDER) || m.kin() || m.hasArms();
    }

    /** Members in each role. */
    public static Map<String, Integer> counts(List<Member> members) {
        Map<String, Integer> out = new HashMap<>();
        for (Member m : members) out.merge(m.role(), 1, Integer::sum);
        return out;
    }

    /** Clamps a target to what the screen allows: 0 to the tribe's hard cap. */
    public static int clampTarget(int n, int maxMembers) {
        return Math.max(0, Math.min(n, maxMembers));
    }

    /** The targets a new tribe starts with: food first. */
    public static Map<String, Integer> defaultTargets(Diet diet) {
        boolean meat = diet == Diet.CARNIVORE;
        return Map.of(Roles.GATHERER, meat ? 1 : 3, Roles.BUILDER, 1, Roles.HUNTER, meat ? 2 : diet == Diet.OMNIVORE ? 1 : 0,
                Roles.GUARD, 1, Roles.TRADER, 0);
    }
}
