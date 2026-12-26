package dev.primordia.core.tribe;

import dev.primordia.core.claim.ChunkRef;

import java.util.ArrayList;
import java.util.List;

/**
 * The Tribe stage's numbers, from the Tribe stage spec ("Numbers"). Most are invented and are checked at the
 * play-test checkpoints; where a source exists the spec names it.
 */
public final class TribeRules {
    private TribeRules() {}

    /** DNA taken when the chief confirms founding on the Totem screen (not on placement). */
    public static final int FOUNDING_DNA = 300;
    /** A Nest the player may use must be this close to the Totem, in the same dimension. */
    public static final int NEST_RANGE = 48;
    /** Pack members this close to the Totem join as companions at founding. */
    public static final int COMPANION_RANGE = 24;

    /** Population cap before any Den. */
    public static final int BASE_POPULATION = 6;
    /** Each finished Den adds this much, up to {@link #MAX_DENS}. */
    public static final int POPULATION_PER_DEN = 4;
    public static final int MAX_DENS = 2;
    /** The hard cap whatever the huts give (server config tribe.maxMembers): 6 + 4 + 4, main's town size. */
    public static final int MAX_MEMBERS = 14;
    /**
     * Members a tribe must have reached, at least once, to be ready to found a town (matches Simulation.TIER_UP_POP).
     * The 14 latches: losing members afterwards does not undo it.
     */
    public static final int TOWN_MEMBERS = 14;
    /** Population milestones that pay the chief DNA once per tribe (spec, "DNA in the tribe stage"). */
    public static final int MILESTONE_MEMBERS = 8, MILESTONE_DNA = 100, TOWN_MEMBERS_DNA = 150;

    /** Free kin after founding, hatched one at a time. */
    public static final int FREE_KIN = 4;
    public static final int FREE_HATCH_TICKS = 2_000;
    /**
     * How long a free kin stays a hatchling: a minute, so the first members are at work in the tribe's first minutes
     * (0.19.0 playtest: kin hatched as day-long hatchlings and only played by the Totem).
     */
    public static final int FREE_KIN_GROWTH_TICKS = 1_200;
    /** How long a kin the chief pays for stays a hatchling in a tribe: a quarter of a day. In a town it is a whole day. */
    public static final int PAID_KIN_GROWTH_TICKS = 6_000;
    /** A later kin hatch: food points and DNA. Hearthbound tribes pay {@link #HATCH_FOOD_HEARTHBOUND}. */
    public static final int HATCH_FOOD = 40, HATCH_FOOD_HEARTHBOUND = 32, HATCH_DNA = 25;

    /** Food store cap, and what a Larder adds. */
    public static final int BASE_FOOD_CAP = 300, FOOD_PER_LARDER = 300, MAX_LARDERS = 1;
    /** Food points each member eats a day, at dusk. */
    public static final int UPKEEP_PER_MEMBER = 6;
    /** Members who eat in full. Past them a town cooks for many at once, and each eats {@link #UPKEEP_IN_A_CROWD}. */
    public static final int FULL_MEALS = 20, UPKEEP_IN_A_CROWD = 3;

    /** Food points this many members eat a day, at dusk. */
    public static int upkeep(int members) {
        int m = Math.max(0, members);
        return UPKEEP_PER_MEMBER * Math.min(m, FULL_MEALS) + UPKEEP_IN_A_CROWD * Math.max(0, m - FULL_MEALS);
    }
    /** Days at 0 food before the newest kin leaves. Companions are never lost to hunger. */
    public static final int STARVING_DAYS_TO_LEAVE = 2;

    /** Claim radius in chunks around the Totem's chunk: 3x3, then 5x5 from the second finished hut. */
    public static final int CLAIM_RADIUS = 1, CLAIM_RADIUS_GROWN = 2, HUTS_TO_GROW_CLAIM = 2;

    /**
     * Food points a tribe takes in a day from food put on or into the Totem by hand or by hopper: one day's upkeep per
     * member, never less than {@link #INTAKE_FLOOR_MEMBERS} members' worth. Gatherers', hunters' and trade food is not
     * counted. Like the Civilization Town Chest's intake cap, it stops a vanilla food farm from replacing the tribe's
     * work; extra food waits in the Totem's store for the next day.
     */
    public static int dailyIntakeCap(int population) {
        return upkeep(Math.max(INTAKE_FLOOR_MEMBERS, population));
    }

    public static final int INTAKE_FLOOR_MEMBERS = 4;

    /** Intake room left today, given what was taken in already on {@code intakeDay} (another day starts at 0). */
    public static int intakeRoom(int population, long today, long intakeDay, int takenOnIntakeDay) {
        int taken = intakeDay == today ? takenOnIntakeDay : 0;
        return Math.max(0, dailyIntakeCap(population) - taken);
    }

    /** A population milestone: reaching {@code members} pays the chief {@code dna}, once. */
    public record Milestone(int members, int dna) {}

    public static final List<Milestone> MILESTONES = List.of(new Milestone(MILESTONE_MEMBERS, MILESTONE_DNA),
            new Milestone(TOWN_MEMBERS, TOWN_MEMBERS_DNA));

    /**
     * The milestones a tribe whose most members at once is {@code peak} has earned and not been paid for, smallest
     * first. {@code paid} is the largest milestone already paid to this chief (0 for none), on any tribe they led.
     */
    public static List<Milestone> milestonesDue(int paid, int peak) {
        List<Milestone> out = new ArrayList<>();
        for (Milestone m : MILESTONES) if (m.members() > paid && peak >= m.members()) out.add(m);
        return out;
    }

    /**
     * Population cap for this many finished Dens, never above {@code maxMembers}. A {@code maxMembers} over
     * {@link #MAX_MEMBERS} is the town's Houses: that extra is added on top of the Dens' cap.
     */
    public static int populationCap(int dens, int maxMembers) {
        int dened = Math.min(BASE_POPULATION + POPULATION_PER_DEN * Math.max(0, Math.min(dens, MAX_DENS)), Math.min(maxMembers, MAX_MEMBERS));
        return dened + Math.max(0, maxMembers - MAX_MEMBERS);
    }

    public static int populationCap(int dens) {
        return populationCap(dens, MAX_MEMBERS);
    }

    public static int foodCap(int larders) {
        return BASE_FOOD_CAP + FOOD_PER_LARDER * Math.max(0, Math.min(larders, MAX_LARDERS));
    }

    /**
     * How many companions may join at founding: the room left under the cap once the free kin have hatched, so the
     * tribe always gets its own kind. The rest of the pack and herd stay as they are and can join when Dens add room.
     */
    public static int companionsAtFounding(int cap) {
        return Math.max(0, cap - FREE_KIN);
    }

    public static int claimRadius(int finishedHuts) {
        return finishedHuts >= HUTS_TO_GROW_CLAIM ? CLAIM_RADIUS_GROWN : CLAIM_RADIUS;
    }

    /** The chunks a claim of {@code radius} covers around the Totem at block (x, z). */
    public static List<ChunkRef> claimChunks(String dim, int blockX, int blockZ, int radius) {
        ChunkRef centre = ChunkRef.ofBlock(dim, blockX, blockZ);
        List<ChunkRef> out = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++) out.add(new ChunkRef(dim, centre.x() + dx, centre.z() + dz));
        return out;
    }

    /**
     * Food points one item gives the tribe, by Minecraft's own hunger: half its hunger plus saturation, rounded, so
     * steak gives 10 and bread 6. Food that harms who eats it (rotten flesh, spider eyes, raw chicken) gives a
     * quarter. Anything edible gives at least 1.
     */
    public static int foodValue(int nutrition, float saturation, boolean harmful) {
        if (nutrition <= 0) return 0;
        double v = (nutrition + saturation) / 2.0;
        if (harmful) v /= 4;
        return Math.max(1, (int) Math.round(v));
    }

    /** What a paid kin hatch costs in food for a tribe of this trait. */
    public static int hatchFood(boolean hearthbound) {
        return hearthbound ? HATCH_FOOD_HEARTHBOUND : HATCH_FOOD;
    }
    // ---- the chief's staff and Show (brief T5, T6) --------------------------------------------------------------

    /**
     * The Chief's Staff: members within this many blocks of the chief (or of the Totem, where the kin hold it while the
     * chief is away) work {@link #STAFF_WORK} better and hold {@link #STAFF_HOLD} longer in a fight.
     */
    public static final double STAFF_RANGE = 16, STAFF_WORK = 0.10, STAFF_HOLD = 0.10;

    /** What a member under the staff takes from a blow: holding 10% longer is a tenth more blows to fall. */
    public static float staffedDamage(float damage) {
        return (float) (damage / (1 + STAFF_HOLD));
    }

    /** Show for each rack or instrument stand, each member, and the raised staff. Outfit points count as they are. */
    public static final double SHOW_PER_TOOL = 1, SHOW_PER_MEMBER = 0.5, SHOW_STAFF = 2;

    /**
     * Show: how a tribe sizes up to others by its tools, numbers and dress (Spore's tribal gear score). Racks and stands
     * owned, members, the party's average outfit points ({@link OutfitRules}) and the chief's staff. Never part of any
     * fight number.
     */
    public static double standingShow(int tools, int members, double outfitAverage, boolean staff) {
        return SHOW_PER_TOOL * Math.max(0, tools) + SHOW_PER_MEMBER * Math.max(0, members)
                + Math.max(0, Math.min(OutfitRules.MAX_POINTS, outfitAverage)) + (staff ? SHOW_STAFF : 0);
    }

    /** A wild rival's Show: its members, the instruments it plays ({@link MusicRules#kinds}) and its chief's staff. */
    public static double rivalShow(int members, int size) {
        return standingShow(MusicRules.kinds(size), members, 0, true);
    }

    /** The most a first meeting can warm a rival, and the Show that earns a meter point. */
    public static final int FIRST_IMPRESSION_MAX = 15;
    public static final double SHOW_PER_IMPRESSION = 2;

    /** The meter shift a rival starts with when it first meets a tribe of this Show: 0 to {@link #FIRST_IMPRESSION_MAX}. */
    public static int firstImpression(double show) {
        return (int) Math.max(0, Math.min(FIRST_IMPRESSION_MAX, Math.floor(show / SHOW_PER_IMPRESSION)));
    }

    /** Show a tribe needs before a full band's performance may count for two ({@link MusicRules#worth}). */
    public static final double SHOW_FOR_DOUBLE = 8;

    /** How many performances a good one may count for at most, by Show: a plain tribe can't impress twice at once. */
    public static int performanceCap(double show) {
        return show >= SHOW_FOR_DOUBLE ? 2 : 1;
    }

    // ---- the firepit and the food pile (brief T4) ----------------------------------------------------------------

    /** Logs the firepit burns each night, taken from the stores at dusk; without them it goes out. */
    public static final int FIRE_LOGS = 2;
    /** Dawn meals cooked on a lit firepit heal this much more. */
    public static final double FIRE_MEAL = 1.25;

    /** The dawn meal's heal, more when the firepit burned through the night. */
    public static float mealHeal(float heal, boolean lit) {
        return (float) (lit ? heal * FIRE_MEAL : heal);
    }

    /** Blocks in a full food pile at the Larder: one for each tenth of the store. */
    public static final int PILE_BLOCKS = 10;

    /** How many blocks the food pile shows for this store: 0 when empty, at least 1 while any food is kept. */
    public static int pileBlocks(int food, int cap) {
        if (food <= 0 || cap <= 0) return 0;
        return Math.max(1, Math.min(PILE_BLOCKS, (int) Math.round(PILE_BLOCKS * (double) food / cap)));
    }

    /** A rival yields to the chief's demand without a fight when the tribe's Show is this many times its own. */
    public static final double YIELD_RATIO = 1.5;
    /** Food a yielding rival hands over (at most what it has), and the meter it costs either way. */
    public static final int TRIBUTE_FOOD = 30, TRIBUTE_METER = -3, REFUSED_METER = -6;

    /** Whether a rival of {@code theirs} Show yields to a demand from a tribe of {@code ours}. */
    public static boolean yieldsToDemand(double ours, double theirs) {
        return ours >= theirs * YIELD_RATIO;
    }
}
