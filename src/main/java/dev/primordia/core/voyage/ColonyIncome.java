package dev.primordia.core.voyage;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodValue;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The spice a colony makes a dawn: what its colonists gather, and what its Works make if they stand by a vent and have
 * hands to run them, at the speed its {@link ColonyMood} sets. A governor and the Spice Savant power add a share. The best
 * colony a town has at a star pays in full, its others there half. Pure.
 */
public final class ColonyIncome {
    private ColonyIncome() {}

    /** What a governor may add, and what all that adds may add together, as a share of what the colony makes. */
    public static final double GOVERNOR_MOST = 0.5, EXTRAS_MOST = 0.75;
    /** What a town's colonies at a star pay beside its best there. */
    public static final double OTHERS_PAY = 0.5;

    /** Whether a colony stands on a vent, which feeds every Works in it. */
    public static boolean onVent(Outpost o, List<int[]> vents) {
        return Vents.reaches(vents, o.x(), o.z());
    }

    /** Works that a vent feeds: all of them on a vent, else those near enough to one by themselves. */
    public static int fedWorks(Outpost o, List<int[]> vents) {
        int n = 0;
        for (TownBuilding.Placed p : o.buildings()) if (fed(o, p, vents)) n++;
        return n;
    }

    private static boolean fed(Outpost o, TownBuilding.Placed p, List<int[]> vents) {
        if (p.kind() != TownBuilding.WORKSHOP || !p.done()) return false;
        int half = CityPlan.PLOT / 2;
        return onVent(o, vents) || Vents.reaches(vents, o.x() + p.plot().minX() + half, o.z() + p.plot().minZ() + half);
    }

    /** The share of its Works that have the colonists they need, as a town's have: 1 with enough for all. */
    public static double staffed(Outpost o, int colonists) {
        int works = o.count(TownBuilding.WORKSHOP);
        return works == 0 ? 1 : Math.min(1, colonists / (works * MoodValue.WORKS_WORKERS.get()));
    }

    /** What a Works on this plot makes with all its workers: 1, and 1 more for each level of the planet and each House beside it. */
    private static int works(Outpost o, TownBuilding.Placed p, TerraRules.Stage stage) {
        int n = 1 + stage.ordinal();
        var next = p.plot().neighbours(ColonyRules.RINGS);
        for (TownBuilding.Placed q : o.buildings()) if (q.kind() == TownBuilding.HOUSE && q.done() && next.contains(q.plot())) n++;
        return n;
    }

    /** Houses beside Works that a vent feeds, counted once for each Works. */
    public static int housesBeside(Outpost o, List<int[]> vents) {
        int n = 0;
        for (TownBuilding.Placed p : o.buildings()) if (fed(o, p, vents)) n += works(o, p, TerraRules.Stage.BARREN) - 1;
        return n;
    }

    /** Spice a dawn before extras. */
    public static int made(Outpost o, Optional<Spice> spice, TerraRules.Stage stage, List<int[]> vents, boolean flooded, double mood, int colonists) {
        int gathered = SpiceRules.gathers(spice, stage), works = 0;
        if (gathered == 0) return 0;
        for (TownBuilding.Placed p : o.buildings()) if (fed(o, p, vents)) works += works(o, p, stage);
        int out = (int) Math.round((gathered + works * staffed(o, colonists)) * ColonyMood.work(mood));
        return flooded ? WaterRules.flooded(out) : out;
    }

    /** The same with a governor's share and Spice Savant's, which add up: at least 1 more, as a young colony makes too little for a share of it to show. */
    public static int extras(int made, double governor, boolean savant) {
        double share = Math.clamp(governor, 0, GOVERNOR_MOST) + (savant ? StagePower.SAVANT_PERCENT / 100.0 - 1 : 0);
        return made <= 0 || share <= 0 ? made : made + Math.max(1, (int) (made * Math.min(EXTRAS_MOST, share) + 1e-9));
    }

    /** The colony that pays in full, of a town's at one star by what each makes: the most, and of equals the oldest. */
    public static Optional<Outpost> best(Map<Outpost, Integer> made) {
        Outpost best = null;
        for (Outpost o : TerraRules.inOrder(made.keySet())) if (best == null || made.get(o) > made.get(best)) best = o;
        return Optional.ofNullable(best);
    }

    /** What one that isn't the best at its star pays. */
    public static int other(int made) {
        return (int) Math.ceil(made * OTHERS_PAY);
    }

    // ---- colonies from before 2027 ------------------------------------------------------------------------------

    /** How much of what an old colony made it may lose each dawn someone of its town is on. */
    public static final double OLD_FALLS = 0.1;

    /** What an old colony makes at least, that many dawns after its town was told. */
    public static int oldFloor(int old, int dawns) {
        return (int) Math.ceil(old * Math.max(0, 1 - OLD_FALLS * Math.max(0, dawns)) - 1e-9);
    }

    /** Spice a dawn as it was counted until then: no workers needed, every extra on top of the last, and half for an unhappy Hall. {@code cheer} came from elsewhere. */
    public static int old(Outpost o, Optional<Spice> spice, TerraRules.Stage stage, List<int[]> vents, boolean flooded, int cheer, double governor, boolean savant) {
        if (SpiceRules.gathers(spice, stage) == 0) return 0;
        int half = CityPlan.PLOT / 2, out = 2 + stage.lots;
        for (TownBuilding.Placed p : o.buildings())
            if (p.kind() == TownBuilding.WORKSHOP && p.done() && Vents.reaches(vents, o.x() + p.plot().minX() + half, o.z() + p.plot().minZ() + half)) out += works(o, p, stage);
        if (ColonyRules.beside(o, TownBuilding.TEMPLE, TownBuilding.HOUSE) - ColonyRules.beside(o, TownBuilding.TEMPLE, TownBuilding.WORKSHOP) + cheer < 0) out /= 2;
        if (flooded) out = WaterRules.flooded(out);
        out = StagePower.gathered(out, savant);
        return out <= 0 || governor <= 0 ? out : out + Math.max(1, (int) (out * Math.min(GOVERNOR_MOST, governor) + 1e-9));
    }
}
