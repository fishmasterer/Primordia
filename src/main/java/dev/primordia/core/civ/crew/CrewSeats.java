package dev.primordia.core.civ.crew;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.FishingRules;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.RoleAssignment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How ordinary citizens find their own work: each finished building of a town asks for hands, and so do the huts the
 * tribe brought along and the tools on the Job Boards. Food comes first, then guards in a raid, then building, then the
 * buildings in the order of {@link #ORDER}. Hands that no building asks for go after food and help the builders, so a
 * town with few buildings loses nothing. The numbers are ours, but for the Works' 5.
 */
public final class CrewSeats {
    private CrewSeats() {}

    /** Stands for whichever of {@link CrewShares#FOOD} the citizens' diet and water allow. */
    public static final String FOOD = "food";

    /** What each building asks for at level 1. The Works comes before the Workshop, because it earns by its workers. */
    private static final Map<TownBuilding, Map<String, Integer>> ASKS = new EnumMap<>(Map.of(
            TownBuilding.GRANARY, Map.of(FOOD, 6),
            TownBuilding.BARRACKS, Map.of(Roles.GUARD, 4),
            TownBuilding.WATCHTOWER, Map.of(Roles.GUARD, 2),
            TownBuilding.TEMPLE, Map.of(JobCatalogue.HEALER, 2),
            TownBuilding.WORKS, Map.of(JobCatalogue.MINER, 3, JobCatalogue.HAULER, 2),
            TownBuilding.WORKSHOP, Map.of(JobCatalogue.MINER, 1, JobCatalogue.HAULER, 2),
            TownBuilding.MARKET, Map.of(Roles.TRADER, 3),
            TownBuilding.PLAYHOUSE, Map.of(JobCatalogue.CRIER, 2),
            TownBuilding.SHAPER, Map.of(Roles.EARTHWORKS, 2)));

    /** The buildings in the order they get their hands. */
    public static final List<TownBuilding> ORDER = List.of(TownBuilding.GRANARY, TownBuilding.BARRACKS, TownBuilding.WATCHTOWER, TownBuilding.TEMPLE,
            TownBuilding.WORKS, TownBuilding.WORKSHOP, TownBuilding.MARKET, TownBuilding.PLAYHOUSE, TownBuilding.SHAPER);

    /** What each of the tribe's huts goes on asking for in a town. */
    private static final Map<HutKind, String> HUTS = Map.of(HutKind.WATCH_POST, Roles.GUARD, HutKind.MENDER, JobCatalogue.HEALER, HutKind.LARDER, Roles.TRADER);

    /** Citizens for each scout. No building asks for them. */
    public static final int SCOUT_PER = 40;
    /** The part of the hands on food at least: with enough in store, and with too little. */
    public static final double FOOD_LEAST = 0.25, FOOD_SHORT = 0.5;
    /** The part of the hands on guard at least in a raid. */
    public static final double RAID_GUARDS = 0.25;
    /** Of the hands no building asks for, one in this many helps the builders and the rest go after food. */
    public static final int SPARE_BUILDER = 3;

    /** Work left undone while food is short. */
    private static final Set<String> CAN_WAIT = Set.of(Roles.TRADER, JobCatalogue.SCOUT, JobCatalogue.CRIER, Roles.EARTHWORKS);

    /** So many hands for a job. */
    public record Ask(String job, int hands) {}

    /** The buildings that ask for a job, first filled first. */
    public static List<TownBuilding> buildings(String job) {
        String at = CrewShares.FOOD.contains(job) ? FOOD : job;
        return ORDER.stream().filter(b -> ASKS.get(b).containsKey(at)).toList();
    }

    /**
     * Everything the town asks for, first filled first.
     *
     * @param huts  the tribe's finished huts by {@link HutKind#id}
     * @param tools the tools on the Job Boards, by the job each is for
     */
    public static List<Ask> asks(Collection<TownBuilding.Placed> placed, Map<String, Integer> huts, Map<String, Integer> tools) {
        List<Ask> out = new ArrayList<>();
        // A tool is the player's own word, so it goes before the buildings.
        for (String job : JobCatalogue.tribeIds()) if (tools.getOrDefault(job, 0) > 0) out.add(new Ask(job, tools.get(job)));
        for (HutKind k : HutKind.values()) if (HUTS.containsKey(k) && huts.getOrDefault(k.id(), 0) > 0) out.add(new Ask(HUTS.get(k), huts.get(k.id())));
        for (TownBuilding kind : ORDER) for (String job : jobs(kind)) {
            int n = 0;
            for (TownBuilding.Placed b : placed) if (b.kind() == kind && b.done()) n += (int) Math.round(ASKS.get(kind).get(job) * BuildingLevels.factor(b.level()));
            if (n > 0) out.add(new Ask(job, n));
        }
        return out;
    }

    private static List<String> jobs(TownBuilding kind) {
        return ASKS.get(kind).size() == 1 ? List.copyOf(ASKS.get(kind).keySet()) : List.of(JobCatalogue.MINER, JobCatalogue.HAULER);
    }

    /** How many hands are asked for at a job; for a food job, at all of them together. */
    public static int asked(List<Ask> asks, String job) {
        return asks.stream().filter(a -> a.job().equals(job) || a.job().equals(FOOD) && CrewShares.FOOD.contains(job)).mapToInt(Ask::hands).sum();
    }

    /**
     * The head count for every crew. {@code locked} jobs keep their count in {@code current}, from worlds where the
     * player held them at a number. {@code most} is how many can do a job at all, where the body decides.
     */
    public static Map<String, Integer> targets(AutoCounts.Needs n, RoleAssignment.Unlocks u, Map<String, Integer> current, Set<String> locked,
                                               List<Ask> asks, Map<String, Integer> most) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String j : JobCatalogue.tribeIds()) out.put(j, 0);
        int left = Math.max(0, n.members());
        for (String j : locked) {
            int c = Math.max(0, current.getOrDefault(j, 0));
            out.put(j, c);
            left = Math.max(0, left - c);
        }
        boolean fed = n.foodDays() >= AutoCounts.TRADE_FOOD_DAYS, canFeed = CrewShares.FOOD.stream().anyMatch(j -> open(j, u, locked));
        int hands = left, food = canFeed ? (int) Math.ceil(hands * (fed ? FOOD_LEAST : FOOD_SHORT)) : 0;
        left -= food;
        if (n.raidThreat()) left -= give(out, Roles.GUARD, (int) Math.ceil(hands * RAID_GUARDS), left, u, locked, most);
        int guards = locked.contains(Roles.GUARD) ? 0 : out.get(Roles.GUARD);
        left -= give(out, Roles.BUILDER, n.openPlans() > 0 ? Math.max(1, Math.min(1 + n.openPlans() / 2, n.members() / 3)) : n.members() >= 5 ? 1 : 0, left, u, locked, most);
        for (Ask a : asks) {
            if (!fed && CAN_WAIT.contains(a.job())) continue;
            int want = a.hands();
            if (a.job().equals(FOOD)) {
                int c = canFeed ? Math.min(left, want) : 0;
                food += c;
                left -= c;
                continue;
            }
            if (a.job().equals(Roles.GUARD)) { // those the raid called up stand at these posts first
                int there = Math.min(guards, want);
                guards -= there;
                want -= there;
            }
            if (a.job().equals(Roles.EARTHWORKS)) want = Math.min(want, CrewShares.MOST_EARTHWORKS - out.get(Roles.EARTHWORKS));
            left -= give(out, a.job(), want, left, u, locked, most);
        }
        if (fed) left -= give(out, JobCatalogue.SCOUT, n.members() / SCOUT_PER, left, u, locked, most);
        left -= give(out, Roles.BUILDER, canFeed ? left / SPARE_BUILDER : left, left, u, locked, most);
        if (canFeed) feed(out, food + left, n, u, locked);
        return out;
    }

    private static boolean open(String job, RoleAssignment.Unlocks u, Set<String> locked) {
        return u.unlocked(job) && !locked.contains(job);
    }

    /** Adds up to {@code want} hands to a job, and returns how many it got. */
    private static int give(Map<String, Integer> out, String job, int want, int left, RoleAssignment.Unlocks u, Set<String> locked, Map<String, Integer> most) {
        if (!open(job, u, locked)) return 0;
        int c = Math.max(0, Math.min(Math.min(want, left), most.getOrDefault(job, Integer.MAX_VALUE) - out.get(job)));
        out.merge(job, c, Integer::sum);
        return c;
    }

    /** Shares the food hands out: a fisher for each spot the water has, then hunters by diet, and the rest gather. */
    private static void feed(Map<String, Integer> out, int food, AutoCounts.Needs n, RoleAssignment.Unlocks u, Set<String> locked) {
        boolean gather = open(Roles.GATHERER, u, locked), hunt = open(Roles.HUNTER, u, locked), fish = open(JobCatalogue.FISHER, u, locked);
        int fishers = !fish ? 0 : gather || hunt ? Math.min(food, Math.min(n.fishSpots(), n.members() / FishingRules.AUTO_MEMBERS_PER_FISHER)) : Math.min(food, n.fishSpots());
        // Only fishers are left to do it: what the water can't use stays free.
        int rest = food - fishers;
        int hunters = !hunt ? 0 : !gather ? rest : n.diet() == Diet.CARNIVORE ? (rest * 3 + 2) / 4 : n.diet() == Diet.OMNIVORE ? rest / 2 : 0;
        out.merge(JobCatalogue.FISHER, fishers, Integer::sum);
        out.merge(Roles.HUNTER, hunters, Integer::sum);
        if (gather) out.merge(Roles.GATHERER, rest - hunters, Integer::sum);
    }
}
