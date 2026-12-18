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
 * Who does which role (Tribe spec, "Roles"). The chief sets a target count per role on the Totem screen; each member
 * re-checks every {@link TribeWorkRules#ROLE_RECHECK_TICKS} and takes the role furthest below its target. When targets
 * tie, a member keeps its role, then takes the one it is best at. Members over every target stay idle.
 */
public final class RoleAssignment {
    private RoleAssignment() {}

    /**
     * What unlocks the jobs: each job's {@code unlock} ({@link JobDef}) read against the tribe's diet and finished huts.
     * Gatherers and builders always, hunters by diet, guards by a Watch Post, traders by a Larder.
     */
    public record Unlocks(Diet diet, Map<String, Integer> huts) {
        public Unlocks {
            huts = Map.copyOf(huts);
        }

        public Unlocks(Diet diet, int watchPosts, int larders) {
            this(diet, Map.of(HutKind.WATCH_POST.id(), watchPosts, HutKind.LARDER.id(), larders));
        }

        public boolean unlocked(String role) {
            return JobCatalogue.builtin(role).map(this::unlocked).orElse(false);
        }

        public boolean unlocked(JobDef job) {
            if (!job.tribe()) return false;
            String u = job.unlock();
            if (u.equals(JobDef.ALWAYS)) return true;
            if (u.equals(JobDef.MEAT)) return diet == Diet.CARNIVORE || diet == Diet.OMNIVORE;
            if (!job.unlockHut().isEmpty()) return huts.getOrDefault(job.unlockHut(), 0) > 0;
            return false;
        }

        /** The line the Roles tab shows on a locked row. */
        public String hint(String role) {
            JobDef d = JobCatalogue.builtin(role).orElse(null);
            if (d == null || d.unlock().equals(JobDef.ALWAYS)) return "";
            if (d.unlock().equals(JobDef.MEAT)) return "Needs a meat-eating tribe";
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

    /** The role {@code m} should have, given every member's current role. */
    public static String choose(Member m, List<Member> members, Map<String, Integer> targets, Unlocks u) {
        Map<String, Integer> counts = counts(members);
        counts.merge(m.role(), -1, Integer::sum); // the member doesn't count against the role it may leave
        String best = Roles.IDLE;
        int bestGap = 0;
        double bestSkill = -1;
        for (String r : RoleSkills.ROLES) {
            if (!eligible(m, r, u)) continue;
            int gap = targets.getOrDefault(r, 0) - counts.getOrDefault(r, 0);
            if (gap <= 0) continue;
            boolean better = gap > bestGap
                    || gap == bestGap && !best.equals(m.role()) && (r.equals(m.role()) || m.skill(r) > bestSkill);
            if (better) {
                best = r;
                bestGap = gap;
                bestSkill = m.skill(r);
            }
        }
        return best;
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
