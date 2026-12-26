package dev.primordia.core.civ.crew;

import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.FishingRules;
import dev.primordia.core.tribe.RoleAssignment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a town's hands are shared out among its crews. A crew is everyone at one job, and the player gives it a share
 * of 0 to {@link #MAX} blocks in place of a head count, so the counts follow the town as it grows. The big crews split
 * the town by their shares. The small ones ({@link #SMALL}) grow slowly, because a town needs only so many healers.
 * While food is short the food crews get at least half the hands. A tribe without a town keeps {@link AutoCounts}.
 */
public final class CrewShares {
    private CrewShares() {}

    /** The largest share, in blocks. */
    public static final int MAX = 4;
    /** Citizens for each one a small crew's block adds past its first. */
    public static final int SMALL_PER = 40;
    /** At most one hand in this many is in the small crews together. */
    public static final int SMALL_PART = 4;
    /** Diggers of streets and ground, however large the share: they get in each other's way. */
    public static final int MOST_EARTHWORKS = 4;

    /** The crews that split the town by their shares, first filled first in a town too small for all of them. */
    public static final List<String> BIG = List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.GUARD, JobCatalogue.FISHER,
            JobCatalogue.HAULER, JobCatalogue.MINER);
    /** The crews a town needs a few of, first filled first. */
    public static final List<String> SMALL = List.of(JobCatalogue.HEALER, Roles.TRADER, JobCatalogue.SCOUT, JobCatalogue.CRIER, Roles.EARTHWORKS);
    /** The crews that bring food in. */
    public static final Set<String> FOOD = Set.of(Roles.GATHERER, Roles.HUNTER, JobCatalogue.FISHER);

    /** A new town's share for a job. */
    public static int normal(String job, Diet diet) {
        return switch (job) {
            case Roles.GATHERER -> diet == Diet.CARNIVORE ? 1 : diet == Diet.OMNIVORE ? 2 : 3;
            case Roles.HUNTER -> diet == Diet.CARNIVORE ? 3 : diet == Diet.OMNIVORE ? 2 : 0;
            case Roles.BUILDER -> 2;
            case Roles.EARTHWORKS -> 0;
            default -> 1;
        };
    }

    /** The share a job has: the player's, or a new town's. */
    public static int share(Map<String, Integer> shares, String job, Diet diet) {
        return clamp(shares.getOrDefault(job, normal(job, diet)));
    }

    public static int clamp(int share) {
        return Math.max(0, Math.min(MAX, share));
    }

    /**
     * The head count for every crew. {@code locked} jobs keep their count in {@code current}: the player holds them at
     * a number. {@code most} is how many can do a job at all, where the body decides (a builder needs arms).
     */
    public static Map<String, Integer> targets(AutoCounts.Needs n, RoleAssignment.Unlocks u, Map<String, Integer> current, Set<String> locked,
                                               Map<String, Integer> shares, Map<String, Integer> most) {
        Map<String, Integer> out = new LinkedHashMap<>();
        int left = Math.max(0, n.members());
        for (String j : locked) {
            int c = Math.max(0, current.getOrDefault(j, 0));
            out.put(j, c);
            left = Math.max(0, left - c);
        }
        boolean fed = n.foodDays() >= AutoCounts.TRADE_FOOD_DAYS;
        int few = left / SMALL_PART;
        for (String j : SMALL) {
            if (locked.contains(j)) continue;
            int s = u.unlocked(j) ? share(shares, j, n.diet()) : 0;
            if (!fed && !j.equals(JobCatalogue.HEALER)) s = 0; // nobody is spared to trade, scout or cry the news while food is short
            int want = s * (1 + n.members() / SMALL_PER);
            if (j.equals(Roles.EARTHWORKS)) want = Math.min(want, MOST_EARTHWORKS);
            int c = Math.min(few, want);
            out.put(j, c);
            few -= c;
            left -= c;
        }
        Map<String, Double> weight = new LinkedHashMap<>();
        for (String j : BIG) {
            if (locked.contains(j)) continue;
            int s = u.unlocked(j) ? share(shares, j, n.diet()) : 0;
            weight.put(j, (double) s);
            out.put(j, 0);
        }
        if (!fed) atLeast(weight, FOOD, 0.5);
        if (n.raidThreat()) atLeast(weight, Set.of(Roles.GUARD), 0.25);
        // Fishers can't outnumber the water, nor builders those with arms: what they can't use goes to the others.
        Map<String, Integer> caps = new LinkedHashMap<>(most);
        caps.put(JobCatalogue.FISHER, Math.min(n.fishSpots(), n.members() / FishingRules.AUTO_MEMBERS_PER_FISHER));
        split(left, weight, out);
        for (boolean over = true; over; ) {
            over = false;
            for (var e : caps.entrySet()) {
                if (weight.getOrDefault(e.getKey(), 0.0) <= 0 || out.get(e.getKey()) <= e.getValue()) continue;
                weight.put(e.getKey(), 0.0); // this many, and the rest shared out again without it
                left -= e.getValue();
                weight.keySet().stream().filter(j -> weight.get(j) > 0).forEach(j -> out.put(j, 0));
                out.put(e.getKey(), e.getValue());
                if (!fed) atLeast(weight, FOOD, 0.5);
                split(left, weight, out);
                over = true;
            }
        }
        return out;
    }

    /** Raises these crews' weights together to at least {@code part} of the whole, if any of them has a share. */
    private static void atLeast(Map<String, Double> weight, Set<String> crews, double part) {
        double mine = 0, others = 0;
        for (var e : weight.entrySet()) if (crews.contains(e.getKey())) mine += e.getValue(); else others += e.getValue();
        if (mine <= 0 || mine >= part * (mine + others)) return;
        double by = part * others / (1 - part) / mine;
        weight.replaceAll((j, w) -> crews.contains(j) ? w * by : w);
    }

    /** Splits {@code hands} by weight, the largest remainders first; every crew with a share gets someone while there are enough. */
    private static void split(int hands, Map<String, Double> weight, Map<String, Integer> out) {
        List<String> crews = new ArrayList<>();
        double sum = 0;
        for (var e : weight.entrySet()) if (e.getValue() > 0) {
            crews.add(e.getKey());
            sum += e.getValue();
        }
        if (crews.isEmpty() || hands <= 0) return;
        if (hands <= crews.size()) { // too few to go round: one each, down the list
            for (int i = 0; i < hands; i++) out.put(crews.get(i), 1);
            return;
        }
        int spare = hands - crews.size();
        Map<String, Double> rest = new LinkedHashMap<>();
        int given = 0;
        // One each first, then the others so that the whole comes out by weight as nearly as it can.
        double over = 0;
        Map<String, Double> above = new LinkedHashMap<>();
        for (String j : crews) {
            double a = Math.max(0, hands * weight.get(j) / sum - 1);
            above.put(j, a);
            over += a;
        }
        for (String j : crews) {
            double exact = over <= 0 ? 0 : spare * above.get(j) / over;
            int whole = (int) Math.floor(exact + 1e-9);
            out.put(j, 1 + whole);
            given += whole;
            rest.put(j, exact - whole);
        }
        List<String> byRest = new ArrayList<>(crews);
        byRest.sort((a, b) -> Double.compare(rest.get(b), rest.get(a)));
        for (int i = 0; i < spare - given; i++) out.merge(byRest.get(i % byRest.size()), 1, Integer::sum);
    }

    // ---- leaders ----------------------------------------------------------------------------------------------

    /** What any leader adds to the skill of its crew, and what the best possible one adds. */
    public static final double LEAD_LEAST = 0.05, LEAD_MOST = 0.15;

    /** The skill a leader adds to everyone in its crew, by its own skill at the work ({@code RoleSkills.MIN} to {@code MAX}). */
    public static double leaderBonus(double skill) {
        double part = (skill - dev.primordia.core.tribe.RoleSkills.MIN) / (dev.primordia.core.tribe.RoleSkills.MAX - dev.primordia.core.tribe.RoleSkills.MIN);
        return LEAD_LEAST + (LEAD_MOST - LEAD_LEAST) * Math.max(0, Math.min(1, part));
    }

    /** The group id of the crew at a job. Groups of other kinds (a town's squad) have their own prefix. */
    public static String group(String job) {
        return "crew/" + job;
    }

    /** The group id of a town's squad. Its leader is a guard as its members are. */
    public static String squad(java.util.UUID id) {
        return SQUAD + id;
    }

    public static final String SQUAD = "squad/";

    /** The job of a crew's group id (a squad's is guarding), or "" for a group of another kind. */
    public static String jobOf(String group) {
        if (group.startsWith(SQUAD)) return Roles.GUARD;
        return group.startsWith("crew/") ? group.substring(5) : "";
    }
}
