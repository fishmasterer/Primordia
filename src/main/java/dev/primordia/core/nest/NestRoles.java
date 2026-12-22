package dev.primordia.core.nest;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleSkills;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The seven Nest roles (Nest system design, 22 Dec 2026) and how good any body is at each, in work pips: one to three,
 * or none when the body can't do it at all (a Hunter eats meat, a Builder has arms). The skill is the tribe's own
 * ({@link RoleSkills}, weights from the job files), so a creature reads the same wild, in the pack, at a Nest and in a
 * tribe. This is Palworld's work suitability: you can see what a creature would be good at before you befriend it.
 */
public final class NestRoles {
    private NestRoles() {}

    /** The roles in the order screens list them: the order the Nest's levels open them. */
    public static final List<String> ALL = List.of(Roles.GUARD, JobCatalogue.HAULER, Roles.GATHERER, Roles.HUNTER, Roles.BUILDER,
            JobCatalogue.SCOUT, JobCatalogue.HEALER);

    public static final int MAX_PIPS = 3;

    /**
     * The least skill (0.5 to 1.5) for two and for three pips, by role. Bodies reach different heights in each role, so
     * each has its own marks, set over the generated wild species: about one in eight has three pips, two in five have
     * two or more ({@code ./gradlew nestRoleTests -Pspread} prints the spread).
     */
    private static final Map<String, double[]> MARKS = Map.of(
            Roles.GUARD, new double[] {0.98, 1.16}, JobCatalogue.HAULER, new double[] {0.72, 0.91},
            Roles.GATHERER, new double[] {0.88, 0.94}, Roles.HUNTER, new double[] {0.70, 0.75},
            Roles.BUILDER, new double[] {0.95, 1.12}, JobCatalogue.SCOUT, new double[] {0.82, 1.03},
            JobCatalogue.HEALER, new double[] {0.82, 0.93});

    /** The Nest level that opens a role. */
    public static int opensAt(String role) {
        return switch (role) {
            case Roles.GUARD, JobCatalogue.HAULER -> 1;
            case Roles.GATHERER, Roles.HUNTER -> 2;
            case Roles.BUILDER -> 3;
            case JobCatalogue.SCOUT -> 4;
            default -> 5;
        };
    }

    /** One role's rating: its skill, and the pips shown for it (0: this body can't do it). */
    public record Rating(String role, double skill, int pips) {}

    /** Pips for a skill of a body that can do the role. */
    public static int pips(String role, double skill) {
        double[] m = MARKS.get(role);
        return m == null ? 1 : skill >= m[1] - 1e-9 ? 3 : skill >= m[0] - 1e-9 ? 2 : 1;
    }

    /** Whether a body can do the role at all. */
    public static boolean can(String role, Diet diet, Map<String, Double> features) {
        return switch (role) {
            case Roles.HUNTER -> diet.eatsMeat();
            case Roles.BUILDER -> RoleSkills.hasArms(features);
            default -> true;
        };
    }

    /** Every role's rating for a body, in {@link #ALL} order. {@code weights} by job id; a missing one uses the shipped weights. */
    public static Map<String, Rating> rate(Genome body, PartLookup parts, Map<String, RoleSkills.Weights> weights) {
        Map<String, Rating> out = new LinkedHashMap<>();
        if (body == null) return out;
        Map<String, Double> f = RoleSkills.features(body, parts);
        Diet diet = Diet.of(body, parts);
        for (String role : ALL) {
            RoleSkills.Weights w = weights.getOrDefault(role, JobCatalogue.BUILTIN.get(role).weights());
            double skill = RoleSkills.skill(w, f);
            out.put(role, new Rating(role, skill, can(role, diet, f) ? pips(role, skill) : 0));
        }
        return out;
    }

    /** The {@code n} roles a body is best at: most pips, then most skill, then role order. Roles it can't do are left out. */
    public static List<Rating> best(Map<String, Rating> ratings, int n) {
        List<Rating> out = new ArrayList<>(ratings.values());
        out.removeIf(r -> r.pips() == 0);
        out.sort(Comparator.comparingInt(Rating::pips).thenComparingDouble(Rating::skill).reversed());
        return out.size() > n ? List.copyOf(out.subList(0, n)) : out;
    }

    /** What a small card shows: the best two roles, without a one-pip one unless it has nothing better. */
    public static List<Rating> shown(Map<String, Rating> ratings) {
        List<Rating> two = best(ratings, 2);
        return two.size() == 2 && two.get(0).pips() > 1 && two.get(1).pips() == 1 ? two.subList(0, 1) : two;
    }

    /** Sorts creatures by how good they are at {@code role}, best first; equals keep their place, and ones that can't do it go last. */
    public static <T> List<T> bestAt(List<T> creatures, java.util.function.Function<T, Map<String, Rating>> ratings, String role) {
        Map<T, Double> key = new java.util.IdentityHashMap<>();
        for (T c : creatures) {
            Rating r = ratings.apply(c).get(role);
            key.put(c, r == null || r.pips() == 0 ? -1.0 : r.skill());
        }
        List<T> out = new ArrayList<>(creatures);
        out.sort(Comparator.comparingDouble((T c) -> key.get(c)).reversed());
        return out;
    }
}
