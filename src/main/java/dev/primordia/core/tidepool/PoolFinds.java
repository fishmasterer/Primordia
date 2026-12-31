package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * What lies about in the Tide Pool to be opened, as in Spore's cell stage: a lump of food too big to swallow, a cluster of eggs,
 * and in cold water a swimmer frozen in ice. Each can be opened by force, and each has a way for who would rather not bite. One
 * is near a Spawnling at a time. No Minecraft imports.
 */
public final class PoolFinds {
    private PoolFinds() {}

    public enum Find {
        /** Too big for a small mouth: charge it, crack it with fangs or a barb, or let something bigger gnaw it and eat its crumbs. */
        LUMP(0, 0.42, 3),
        /** Eat them, or keep by them until they hatch. */
        EGGS(1, 0.3, 3),
        /** Only in cold water. Break it, or melt it by keeping against it, faster with a spark gland. */
        ICE(1, 0.46, 9);

        /** The growth step from which there is one. */
        public final int fromStep;
        /** How big it is, in blocks. */
        public final double size;
        /** What it takes to open. */
        public final int tough;

        Find(int fromStep, double size, int tough) {
            this.fromStep = fromStep;
            this.size = size;
            this.tough = tough;
        }
    }

    /** From this step a mouth is big enough to bite pieces off a lump just so, and to chip ice with a charge. */
    public static final int LUMP_STEP = 2, ICE_STEP = 4;
    /** Bits a lump gives for each crack, and more when it falls apart; bits of each egg eaten; bits in the ice. */
    public static final int CRACK_BITS = 1, BROKEN_BITS = 2, EGG_BITS = 1, ICE_BITS = 3;
    /** A swimmer that gnaws a lump cracks it this often, in ticks, from this near. It comes to one from this far. */
    public static final int GNAW_TICKS = 80;
    public static final double GNAW_RANGE = 0.9, SMELL_RANGE = 8;
    /** Eggs hatch once someone has kept this near for this many ticks in all; so many come out. */
    public static final double KEEP_RANGE = 3;
    public static final int HATCH_TICKS = 20 * 20, HATCHLINGS = 2;
    /** Ice melts by 1 each second somebody keeps against it, and by this much more for a zap. By day in shallow water it melts by 1 every {@link #SUN_TICKS}. */
    public static final int ZAP_MELT = 5, SUN_TICKS = 200;
    public static final double TOUCH = 0.35;
    /** Who did something for it within this many ticks of its opening has their own chance at a part. */
    public static final int HELPED_TICKS = 20 * 10;
    /** After one is opened, the next comes no sooner than this. */
    public static final int WAIT_TICKS = 20 * 120;

    /**
     * What a bite does to a find: how much nearer it is to open, 0 when it bounces off.
     *
     * @param step   the biter's growth step
     * @param charge whether it came at speed
     */
    public static int bite(Find f, int step, boolean charge, Genome body) {
        boolean cracks = SwimHunting.cracksShells(body);
        return switch (f) {
            case LUMP -> (step >= LUMP_STEP ? 1 : 0) + (charge ? 1 : 0) + (cracks ? 1 : 0);
            case EGGS -> 1;
            case ICE -> charge && (step >= ICE_STEP || cracks) ? 3 : 0;
        };
    }

    /** What can lie in the water of a Spawnling at this step. */
    public static List<Find> at(int step, boolean cold) {
        List<Find> out = new ArrayList<>();
        for (Find f : Find.values()) if (step >= f.fromStep && (cold || f != Find.ICE)) out.add(f);
        return out;
    }

    public static Find roll(int step, boolean cold, RandomGenerator rng) {
        List<Find> all = at(step, cold);
        return all.get(rng.nextInt(all.size()));
    }

    /** Whose eggs they are: only of kinds that hurt nobody, so that keeping by them never ends badly. */
    public static Kind eggsOf(int step, RandomGenerator rng) {
        List<Kind> all = new ArrayList<>(List.of(Kind.GRAZER));
        if (step >= Kind.SHELLMITE.fromStep) all.add(Kind.SHELLMITE);
        if (step >= Kind.BLOATFIN.fromStep) all.add(Kind.BLOATFIN);
        return all.get(rng.nextInt(all.size()));
    }

    /** Who is in the ice: any that has a part to find and lives in this water by now, or will a step from now. */
    public static Kind frozen(int step, RandomGenerator rng) {
        List<Kind> all = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.fromStep <= step + 1 && !k.hazard() && k.role != MicroSwimmers.Role.LEAK && k != Kind.DRIFTJAW && k.role != MicroSwimmers.Role.APEX) all.add(k);
        return all.get(rng.nextInt(all.size()));
    }
}
