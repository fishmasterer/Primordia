package dev.primordia.core.tribe;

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

    /** What unlocks the roles: gatherers and builders always, hunters by diet, guards by a Watch Post, traders by a Larder. */
    public record Unlocks(Diet diet, int watchPosts, int larders) {
        public boolean unlocked(String role) {
            return switch (role) {
                case Roles.GATHERER, Roles.BUILDER, Roles.EARTHWORKS -> true;
                case Roles.HUNTER -> diet == Diet.CARNIVORE || diet == Diet.OMNIVORE;
                case Roles.GUARD -> watchPosts > 0;
                case Roles.TRADER -> larders > 0;
                default -> false;
            };
        }

        /** The line the Roles tab shows on a locked row. */
        public String hint(String role) {
            return switch (role) {
                case Roles.HUNTER -> "Needs a meat-eating tribe";
                case Roles.GUARD -> "Build a Watch Post";
                case Roles.TRADER -> "Build a Larder";
                default -> "";
            };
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
        for (String r : RoleSkills.ASSIGNABLE) {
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
