package dev.primordia.core.job;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Auto head counts (job system redesign, "Auto"): with the switch on, the tribe sets its own counts from what it
 * needs. A job the chief set by hand is locked to that number; Auto shares out the rest. Food comes first, then
 * defence when raids are about, then building when plans are open.
 */
public final class AutoCounts {
    private AutoCounts() {}

    /** Below this many days of food, nobody is spared for trade. */
    public static final double TRADE_FOOD_DAYS = 2;

    /** Grown members before Auto spares one to haul, and one to scout. Food first, as for a trader. */
    public static final int HAULER_FROM = 7, SCOUT_FROM = 9;

    /** In a town, one of each for every so many citizens; a tribe is never big enough for a second. */
    public static final int GUARD_EACH = 12, HEALER_EACH = 20, HAULER_EACH = 20, TRADER_EACH = 25, SCOUT_EACH = 40;

    private static int each(int members, int per) {
        return Math.max(1, members / per);
    }

    /**
     * What the tribe needs.
     *
     * @param members    grown members to share out
     * @param foodDays   days of food in the stores at the tribe's upkeep
     * @param openPlans  hut plans still being built or repaired
     * @param raidThreat a raid was seen lately or is expected
     * @param fishSpots  fishing spots with fish left in reach of the Totem (pinned or found), for the Fisher
     */
    public record Needs(int members, double foodDays, int openPlans, boolean raidThreat, Diet diet, int fishSpots) {
        public Needs(int members, double foodDays, int openPlans, boolean raidThreat, Diet diet) {
            this(members, foodDays, openPlans, raidThreat, diet, 0);
        }
    }

    /** The counts for every tribe job. {@code locked} jobs keep their count in {@code current}. */
    public static Map<String, Integer> targets(Needs n, RoleAssignment.Unlocks u, Map<String, Integer> current, Set<String> locked) {
        Map<String, Integer> out = new LinkedHashMap<>();
        int budget = n.members();
        for (String j : locked) {
            int c = Math.max(0, current.getOrDefault(j, 0));
            out.put(j, c);
            budget -= c;
        }
        budget = Math.max(0, budget);
        // At least one pair of hands stays on food while anyone is free.
        int spare = Math.max(0, budget - 1);
        int guards = 0, builders = 0, traders = 0;
        if (want(Roles.GUARD, u, locked)) guards = Math.min(spare, n.raidThreat() ? Math.max(1, n.members() / 4) : n.members() >= 4 ? each(n.members(), GUARD_EACH) : 0);
        spare -= guards;
        if (want(Roles.BUILDER, u, locked)) builders = Math.min(spare, n.openPlans() > 0
                ? Math.max(1, Math.min(1 + n.openPlans() / 2, n.members() / 3)) : n.members() >= 5 ? 1 : 0);
        spare -= builders;
        if (want(Roles.TRADER, u, locked)) traders = Math.min(spare, n.members() >= 6 && n.foodDays() >= TRADE_FOOD_DAYS ? each(n.members(), TRADER_EACH) : 0);
        spare -= traders;
        int healers = 0;
        if (want(JobCatalogue.HEALER, u, locked)) healers = Math.min(spare, n.members() >= 4 ? each(n.members(), HEALER_EACH) : 0);
        spare -= healers;
        boolean fed = n.foodDays() >= TRADE_FOOD_DAYS;
        int haulers = 0, scouts = 0;
        if (want(JobCatalogue.HAULER, u, locked)) haulers = Math.min(spare, fed && n.members() >= HAULER_FROM ? each(n.members(), HAULER_EACH) : 0);
        spare -= haulers;
        if (want(JobCatalogue.SCOUT, u, locked)) scouts = Math.min(spare, fed && n.members() >= SCOUT_FROM ? each(n.members(), SCOUT_EACH) : 0);
        int food = budget - guards - builders - traders - healers - haulers - scouts;
        // Fishers come out of the food hands: one per spot of water, as the water allows (brief T3 extra).
        int fishers = want(JobCatalogue.FISHER, u, locked)
                ? dev.primordia.core.tribe.FishingRules.autoFishers(food, n.members(), n.fishSpots()) : 0;
        food -= fishers;
        int hunters = 0;
        if (want(Roles.HUNTER, u, locked)) hunters = switch (n.diet()) {
            case CARNIVORE -> (food * 2 + 2) / 3;
            case OMNIVORE -> food / 2;
            default -> 0;
        };
        int gatherers = want(Roles.GATHERER, u, locked) ? food - hunters : 0;
        if (!want(Roles.GATHERER, u, locked) && want(Roles.HUNTER, u, locked)) hunters = food;
        put(out, Roles.GATHERER, gatherers, locked);
        put(out, Roles.HUNTER, hunters, locked);
        put(out, Roles.BUILDER, builders, locked);
        put(out, Roles.GUARD, guards, locked);
        put(out, Roles.TRADER, traders, locked);
        put(out, JobCatalogue.HEALER, healers, locked);
        put(out, JobCatalogue.HAULER, haulers, locked);
        put(out, JobCatalogue.SCOUT, scouts, locked);
        put(out, JobCatalogue.FISHER, fishers, locked);
        return out;
    }

    private static boolean want(String job, RoleAssignment.Unlocks u, Set<String> locked) {
        return !locked.contains(job) && u.unlocked(job);
    }

    private static void put(Map<String, Integer> out, String job, int n, Set<String> locked) {
        if (!locked.contains(job)) out.put(job, Math.max(0, n));
    }

    /** Days the stored food lasts a tribe or town of this many ({@link dev.primordia.core.tribe.TribeRules#upkeep}). */
    public static double foodDays(int food, int members) {
        return members <= 0 ? 99 : food / (double) dev.primordia.core.tribe.TribeRules.upkeep(members);
    }

    /** Days the stored food lasts at {@code upkeep} points per member a day. */
    public static double foodDays(int food, int members, int upkeep) {
        if (members <= 0 || upkeep <= 0) return 99;
        return food / (double) (members * upkeep);
    }
}
