package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.roam.Roamer.Goal;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who is on the roads, and why (docs/roaming-parties.md). As in Bannerlord, a party weighs everything it could do, each by what it
 * is worth and how far off it is, and does the best of them: its own needs first, then what threatens its ruler's cities, and a
 * patrol only when nothing else asks for it. Distances in blocks, times in ticks. Every number is ours and a first guess.
 */
public final class RoamRules {
    private RoamRules() {}

    // ---- how many ---------------------------------------------------------------------------------------------------

    /** The most parties out in a world besides caravans, lords of one civilization, and bands: every city's lord may be out at once, in a world with a few players' towns too. */
    public static final int MOST = 24, EACH = 12, BANDS = 2;
    /** A party thinks again this often, and one party at most sets out each time. */
    public static final int LOOK = 10 * 20;
    /** Days a lord stays at home between two rides, and days out after which they look in at home whatever goes on. As in Bannerlord, need ends most tours before that. */
    public static final int REST = 1, TOUR = 30;
    /** With less than this share of their troops fit, and nobody near to hire, a lord goes home. */
    public static final double WORN = 0.4;
    /** Cities further apart than this have no road that a lord would keep. */
    public static final int REACH = 1500;
    /** Troops: a lord's least and most, and a band's. */
    public static final int LEAST = 30, FULL = 120, BAND_LEAST = 4, BAND_MOST = 8;

    /** How many troops ride with the lord of a city of this level, 1 to 5; a ruler brings more. */
    public static int troops(int cityLevel, boolean ruler) {
        return Math.max(LEAST, Math.min(FULL, 15 + 15 * cityLevel + (ruler ? 30 : 0)));
    }

    /** What tiers so many troops are, the first for tier 1: higher ones the higher the city's level, and most always of the lowest. */
    public static int[] tiers(int troops, int cityLevel) {
        int top = Math.max(1, Math.min(5, cityLevel));
        int[] out = new int[top];
        int left = troops;
        for (int t = top; t > 1; t--) {
            out[t - 1] = Math.max(0, Math.min(left - 1, Math.max(1, troops / (2 + 2 * t))));
            left -= out[t - 1];
        }
        out[0] = left;
        return out;
    }

    /** A band's size, the same for the same seed. */
    public static int band(long seed) {
        return BAND_LEAST + (int) Math.floorMod((seed * 0x9E3779B97F4A7C15L) >>> 40, (long) (BAND_MOST - BAND_LEAST + 1));
    }

    /** Whether another lord of a civilization, another band or another caravan may set out while these are on the roads. */
    public static boolean room(Collection<Roamer> out, Roamer.Kind kind, Collection<UUID> civilization) {
        return room(out, kind, civilization, STAGE);
    }

    /**
     * The most parties on the roads of a world.
     *
     * @param all  lords and bands together without deserters, and {@code each} the lords of one civilization
     */
    public record Limits(int all, int each, int bands, int caravans) {}

    /** The Civilization stage, and the full map of a conquest: about a lord for each city and half as many again for the castles. */
    public static final Limits STAGE = new Limits(MOST, EACH, BANDS, CaravanRules.MOST), CONQUEST = new Limits(90, 12, 15, 60);

    /** The same within other limits. */
    public static boolean room(Collection<Roamer> out, Roamer.Kind kind, Collection<UUID> civilization, Limits most) {
        if (kind == Roamer.Kind.CARAVAN) return out.stream().filter(Roamer::caravan).count() < most.caravans();
        if (out.stream().filter(r -> r.lord() || r.band() && !r.deserters()).count() >= most.all()) return false;
        if (kind == Roamer.Kind.DESERTERS) return out.stream().filter(Roamer::deserters).count() < Deserters.room(most); // however many robbers there are
        if (kind == Roamer.Kind.BAND) return out.stream().filter(Roamer::band).count() < most.bands();
        return out.stream().filter(r -> r.lord() && civilization.contains(r.city())).count() < most.each();
    }

    // ---- what a lord does -------------------------------------------------------------------------------------------

    /**
     * Dawns of food a party carries from a city; who joins it there is in {@link StopRules}. Bannerlord's lords carry 30 days and besiege for
     * about eight. A siege here takes two, so they carry a third as much: with less than a quarter they went home hungry from nearly every siege.
     */
    public static final int FOOD = 10;
    /** With this many dawns of food left a lord besieges with a full heart, and under it with less and less. */
    public static final int FED = 3;
    /** How long a visit to a city takes. */
    public static final int STAY = 60 * 20;
    /** A way this long halves what something at its end is worth. */
    public static final double HALVES = 300;
    /** What a party is already about counts this much more, so that it doesn't turn round at every look. */
    public static final double KEEPS = 1.3;
    /** Trouble on a road is remembered this long, and robbers are looked for where they were seen for this long. */
    public static final int TROUBLED = 2 * 24000, FRESH = 24000;
    /** A lord goes after robbers only with this many times their strength, and gives up after this long. */
    public static final double HUNTS = 1.5;
    public static final int CHASE = 90 * 20;
    /** Nobody begins to hunt a player's army this near their Hall. */
    public static final int HALL = 128;
    /** A lord sees robbers, and robbers a lord, this near; they fight this near, by {@link dev.primordia.core.civ.war.UnseenFight}. */
    public static final int SEES = 64, CATCH = 12;
    /** A lord raiding a tribe is known to its side once he is this near to it. In Bannerlord a village calls for help when the raid begins, and who sees the raider before that may stop him. */
    public static final int ALARM = 64;
    /** A lord this near a city when raiders arrive meets them; raiders come this many strong, as a full squad of Guards. */
    public static final int DEFENDS = 80, RAIDERS = 5;

    /** Something a party could do, and what it is worth to it now. */
    public record Want(Goal goal, UUID target, double x, double z, double worth) {}

    /** What the way to something takes off its worth: nothing at the door, half at {@link #HALVES} blocks. */
    public static double near(double far) {
        return 1 / (1 + Math.max(0, far) / HALVES);
    }

    /** Food at a city this far off: pressing with a dawn left, everything with none. */
    public static double supply(int food, double far) {
        return (food <= 0 ? 12 : food == 1 ? 6 : 0) * near(far);
    }

    /** New troops at a place this far off: before nearly everything with under a quarter, pressing with under half of those a lord should have, before any patrol with under three quarters, and with under nine tenths only if little else is to do. */
    public static double recruit(int troops, int full, double far) {
        double left = full <= 0 ? 1 : (double) troops / full;
        return (left < 0.25 ? 11 : left < 0.5 ? 8 : left < 0.75 ? 4 : left < 0.9 ? 1 : 0) * near(far);
    }

    /** Going home: worn down, or after a very long tour, and then more with every day. {@code left} is the share of their troops who are fit. */
    public static double home(long daysOut, double left) {
        return Math.max(daysOut < TOUR ? 0 : 5 + (daysOut - TOUR), left < WORN ? 4 + 5 * (WORN - Math.max(0, left)) : 0);
    }

    /**
     * Standing at a city raiders are coming to, if the lord can be there first; the ruler's own city matters more. It counts by the
     * lord's strength over the raiders', up to twice: a thin party thinks twice. {@code blocks} is the real way there, for the time it
     * takes, and {@code far} the same as every score counts it ({@link #far}).
     */
    public static double defend(double blocks, double far, double pace, long ticksUntilTheyCome, boolean capital, double odds) {
        if (blocks / Math.max(0.1, pace) * 20 > ticksUntilTheyCome) return 0; // a lord who comes after the raiders stops nothing
        return (capital ? 4.5 : 3.5) * Math.max(0, Math.min(2, odds)) * near(far);
    }

    /** The least and most the usual gap between neighbouring cities counts as. */
    public static final double GAP_LEAST = 150, GAP_MOST = 1500;

    /**
     * The usual gap between neighbouring cities: for each, how far its nearest neighbour is, on average. Distances are weighed
     * against it, as Bannerlord weighs its own against the gap between towns, so that next door is as near on a wide map as on a small one.
     */
    public static double gap(List<double[]> cities) {
        double sum = 0;
        int n = 0;
        for (double[] a : cities) {
            double least = Double.MAX_VALUE;
            for (double[] b : cities) if (a != b) least = Math.min(least, Math.hypot(a[0] - b[0], a[1] - b[1]));
            if (least < Double.MAX_VALUE) {
                sum += least;
                n++;
            }
        }
        return n == 0 ? HALVES : Math.max(GAP_LEAST, Math.min(GAP_MOST, sum / n));
    }

    /** A way of so many blocks as the scores count it, where cities stand {@code gap} apart: one gap halves a score. */
    public static double far(double blocks, double gap) {
        return Math.max(0, blocks) * HALVES / Math.max(GAP_LEAST, Math.min(GAP_MOST, gap));
    }

    /**
     * How much of a friend's strength counts for a party in a fight, by how far off the friend is: all of it within {@link #CATCH}
     * blocks, fading to nothing at three times that.
     */
    public static double beside(double far) {
        return Math.max(0, Math.min(1, (3 * CATCH - far) / (2.0 * CATCH)));
    }

    /** What friends beside the other side count for: a little less than one's own. */
    public static final double THEIR_FRIENDS = 0.9;

    /**
     * Going after robbers seen so long ago, so far off. A lord too weak for them leaves them be, one who has chased long enough gives up,
     * and one who is slower than they run tries less, down to half: {@code speed} is the lord's pace over theirs. Robbers in sight
    // ---- in a war (docs/wars.md) -----------------------------------------------------------------------------------

    /** A lord raids a city only with this share of the strength that would meet them there: its garrison and the lords beside it. */
    public static final double RAIDS = 0.75;
    /** A lord beaten down to fewer than this goes home for good, and whoever is at war with them hears of it. */
    public static final int BROKEN = 6;

    /**
     * Going after an enemy lord in sight: by the lord's strength over theirs, their friends counted on both sides. One who wouldn't
     * dare the fight doesn't go, more than half again as strong adds nothing, and a slower one tries less, down to half.
     */
    public static double huntLord(double own, double theirs, double far, long chasedFor, double speed) {
        if (own < theirs * dev.primordia.core.civ.war.UnseenFight.DARES || chasedFor > CHASE) return 0;
        return 6 * near(far) * Math.min(1, own / Math.max(0.01, theirs) / 1.5) * (0.5 + 0.5 * Math.pow(Math.max(0, Math.min(1, speed)), 4));
    }

    /** How much of an enemy's strength it takes to help a place against them. */
    public static final double NEEDED = 1.1;
    /** The longest a lord rides after an army they can't see yet, before they leave it. */
    public static final int RIDES = 5 * 60 * 20;

    /**
     * How a lord's help for a place stands against whoever threatens it: with everyone who comes too, for a few who are too weak alone are
     * enough together. Under what it takes it is worth a little less, and so it is for one who is weaker than the enemy by themselves. As in
     * Bannerlord. Once enough are nearer than they are, they stay away: 0. Theirs makes it a quarter then.
     *
     * @param own    the lord's strength with those beside them
     * @param others everybody else who is on the way there
     * @param sooner those of them who are nearer to it
     */
    public static double helps(double own, double others, double sooner, double foes) {
        double foe = Math.max(0.01, foes), all = own + others;
        if (sooner >= NEEDED * foe) return 0;
        return all / foe * (all < NEEDED * foe ? 0.9 : 1) * (own < foe ? Math.pow(Math.max(0, own / foe), 0.25) : 1);
    }

    /** Raiding an enemy city: only with {@link #RAIDS} of what stands there, and more the stronger the lord is, up to twice. */
    public static double raid(double own, double opposition, double far) {
        if (own < RAIDS * opposition) return 0;
        return 5 * Math.min(2, own / Math.max(0.01, opposition)) / 2 * near(far);
    }

    /** Bannerlord's lords raid within five gaps between cities, and keep at a raid begun half as much again. */
    public static final double RAID_GAPS = 5, RAID_KEEPS = 1.5;

    /**
     * Raiding a tribe of an enemy's city: as a city, but not from far off, and only with food left for the way back.
     *
     * @param already whether they are about it: then it counts for {@link #RAID_KEEPS}, in place of the {@link #KEEPS} of {@link #best}
     */
    public static double raidTribe(double own, double opposition, double far, int food, boolean already) {
        if (food < 1 || far > RAID_GAPS * HALVES) return 0;
        return raid(own, opposition, far) * (already ? RAID_KEEPS / KEEPS : 1);
    }

    /** Coming to help a tribe an enemy lord raids or is on the way to: for less than a city, as 1.28 to 1.75 in Bannerlord. */
    public static double defendTribe(double blocks, double far, double pace, long ticksUntilDone, double odds) {
        return defend(blocks, far, pace, ticksUntilDone, false, odds) * 1.28 / 1.75;
    }

    /** Whether a lord runs from an enemy lord in sight: when that one would dare to fight them. */
    public static boolean runs(double own, double theirs) {
        return dev.primordia.core.civ.war.UnseenFight.dares(theirs, own);
    }

    /** What going after robbers a lord can see is worth, before distance. */
    public static final double IN_SIGHT = 10;

    /**
     * Going after robbers seen so long ago, so far off. A lord too weak for them leaves them be, one who has chased long enough gives up,
     * and one who is slower than they run tries less, down to half: {@code speed} is the lord's pace over theirs. Robbers in sight
     * ({@code seenAgo} 0) come before everything but hunger and a city to defend: no lord walks past them.
     */
    public static double hunt(double own, double theirs, double far, long seenAgo, long chasedFor, double speed) {
        if (own < theirs * HUNTS || seenAgo > FRESH || chasedFor > CHASE) return 0;
        return (seenAgo == 0 ? IN_SIGHT : 5) * near(far) * (1 - 0.5 * seenAgo / FRESH) * (0.5 + 0.5 * Math.pow(Math.max(0, Math.min(1, speed)), 4));
    }

    /** Walking beside the city's traders: only on a road that had trouble lately. */
    public static double escort(double far, long troubleAgo) {
        return troubleAgo > TROUBLED ? 0 : 3.5 * near(far);
    }

    /**
     * Walking a road to be seen on it: what a lord does when nothing else asks for them. Roads not walked for days, and troubled ones,
     * first, and those with enemies near their end ({@link TargetRules#seen}); and a road other lords walk already counts for less with each of them, so that lords spread out.
     */
    public static double patrol(double far, long daysSinceWalked, long troubleAgo, double seen, int others) {
        return (1 + seen + 0.5 * Math.min(4, Math.max(0, daysSinceWalked)) + (troubleAgo <= TROUBLED ? 1 : 0)) * near(far) / (1 + Math.max(0, others));
    }

    /** The best of what a party could do. What it is about already counts for more; of two as good, always the same one. */
    public static Optional<Want> best(List<Want> wants, Optional<Roamer.Purpose> now) {
        return wants.stream().filter(w -> w.worth() > 0).max(Comparator.comparingDouble((Want w) -> w.worth() * (now.filter(p -> p.same(w.goal(), w.target())).isPresent() ? KEEPS : 1))
                .thenComparing(w -> w.goal().ordinal(), Comparator.reverseOrder()).thenComparing(Want::target));
    }

    // ---- what robbers do --------------------------------------------------------------------------------------------

    /** Robbers stay this long at most, see traders this far off, and take what traders carry this near. */
    public static final int WAITS = 24000, SPIES = 96, TAKES = 10;
    /** Traders with a lord this near are left alone. */
    public static final int GUARDED = 48;
    /** How far beside its road a band hides, and how far from there it runs before it is gone for good. */
    public static final int BESIDE = 14, GONE = 220;
    /** What carrying crates does to a band's pace. */
    public static final double LADEN = 0.75;
    /** The chance, at each look by night, that robbers come to a road with traders and no lord. */
    public static final double COME = 0.25;

    /**
     * What a band does now. It runs from a lord who is the stronger, carries home what it has, goes for traders nobody guards,
     * and waits otherwise.
     *
     * @param lordFar    how far the nearest lord stronger than it is, or more than {@link #SEES} if none
     * @param tradersFar how far the nearest traders with no lord beside them are from where it hides, or more than {@link #SPIES}
     */
    public static Goal band(boolean laden, double lordFar, double tradersFar) {
        if (lordFar <= SEES) return Goal.FLEE;
        if (laden) return Goal.CARRY;
        return tradersFar <= SPIES ? Goal.AMBUSH : Goal.LURK;
    }

    /** Where a band hides by a road: somewhere in its middle third, a little to one side. {@code roll} is from 0 to 1. */
    public static double[] hideout(RouteLine line, double roll) {
        double len = line.length(), t = len * (1 + Math.max(0, Math.min(1, roll))) / 3;
        RouteLine.Point a = line.at(Math.max(0, t - 8)), b = line.at(Math.min(len, t + 8)), p = line.at(t);
        double dx = b.x() - a.x(), dz = b.z() - a.z(), l = Math.max(1e-6, Math.hypot(dx, dz));
        return new double[]{p.x() - dz / l * BESIDE, p.z() + dx / l * BESIDE};
    }

    // ---- the way ----------------------------------------------------------------------------------------------------

    /** A party keeps to a road that passes this near both where it is and where it is going. */
    public static final int ROAD = 48;
    /** How far ahead on a road it looks for its next step. */
    public static final int AHEAD = 24;
    /** It has come to a place this near. */
    public static final int THERE = 10;

    /** A step away from something, as far as {@code go}. */
    public static double[] away(double x, double z, double fx, double fz, double go) {
        double dx = x - fx, dz = z - fz, l = Math.hypot(dx, dz);
        if (l < 1e-6) return new double[]{x + go, z};
        return new double[]{x + dx / l * go, z + dz / l * go};
    }
}
