package dev.primordia.core.voyage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Room for newcomers at the home star, the only one a first drive reaches. On its planets each town has the colony room
 * of the planet's level to itself, so no town can fill a planet for another; at every other star the room is
 * shared, first come, first served. And the town's own jobs always include one a first-drive ship can do. Pure.
 */
public final class HomeStar {
    private HomeStar() {}

    /** Colonies of different towns stand at least this far apart here: their lands ({@link TerraRules#REACH}) only touch. */
    public static final int SPACING = 2 * TerraRules.REACH;
    /** What a town's own job at the home star pays at least. */
    public static final int JOB_PAY = 20;
    /** What the Trade Posts of the home star ask for the parts of a Far drive: five such jobs, less the spice they may cost. */
    public static final int FAR_DRIVE_PARTS = 60;
    /** How finely a planet is searched for free ground, in blocks. */
    private static final int STEP = 32;

    // ---- colonies ---------------------------------------------------------------------------------------------

    /** The colonies that take up a town's room on a planet: every town's, or at the home star its own. */
    public static List<Outpost> sharing(Collection<Outpost> there, UUID town, boolean home) {
        return there.stream().filter(o -> !home || o.town().equals(town)).toList();
    }

    /** Whether a colony on a planet is awake: it is among the oldest that share its room, as many as the level holds. */
    public static boolean awake(Collection<Outpost> there, Outpost o, TerraRules.Stage stage, boolean home) {
        List<Outpost> order = TerraRules.inOrder(sharing(there, o.town(), home));
        for (int i = 0; i < order.size(); i++)
            if (order.get(i).town().equals(o.town()) && order.get(i).number() == o.number()) return TerraRules.awake(i, stage);
        return false;
    }

    /** Why a town can't found a colony at this spot of a home-star planet, or empty. */
    public static Optional<ColonyRules.Refusal> refusal(Collection<Outpost> there, UUID town, TerraRules.Stage stage, int x, int z, int edge) {
        if (sharing(there, town, true).size() >= stage.colonies) return Optional.of(ColonyRules.Refusal.TOWN_FULL);
        if (clear(there, town, x, z)) return Optional.empty();
        return Optional.of(freeGround(there, town, edge) ? ColonyRules.Refusal.TOWN_TOO_CLOSE : ColonyRules.Refusal.NO_GROUND);
    }

    /** Whether a spot is far enough from every colony: a town's own keep the distance they keep anywhere. */
    static boolean clear(Collection<Outpost> there, UUID town, int x, int z) {
        for (Outpost o : there) {
            double apart = o.town().equals(town) ? ColonyRules.SPACING : SPACING;
            if (o.distanceSq(x, z) < apart * apart) return false;
        }
        return true;
    }

    /** Whether a town has a spot left anywhere in the charted area, {@code edge} blocks each way; 0 is a planet with no edge. */
    static boolean freeGround(Collection<Outpost> there, UUID town, int edge) {
        if (edge <= 0) return true;
        for (int x = -edge; x <= edge; x += STEP) for (int z = -edge; z <= edge; z += STEP) if (clear(there, town, x, z)) return true;
        return false;
    }

    /**
     * Whether a home-star planet is shared by two towns or more, asleep or not. Then its climate never slips, however
     * its rows empty: wild herds are anybody's to hunt, so no town may lose its level by what another does. It can rise.
     */
    public static boolean shared(Collection<Outpost> there) {
        return there.stream().map(Outpost::town).distinct().count() > 1;
    }

    // ---- the way out ------------------------------------------------------------------------------------------

    /** The mark a pilot keeps, among their finds, of having bought the parts. */
    public static final String PARTS_FIND = "far_drive_parts";

    /**
     * Whether a pilot may still buy a Far drive's parts: once ever, and not when they have had a drive some other way, by
     * a maker's licence, a bought ship, or the drive after it.
     */
    public static boolean sellsParts(Set<String> finds) {
        return !finds.contains(PARTS_FIND) && !finds.contains(ShipPart.DEEP_DRIVE.unlock)
                && finds.stream().noneMatch(f -> f.startsWith(dev.primordia.core.voyage.ship.Makers.LICENCE) && f.endsWith(":" + ShipPart.FAR_DRIVE.id));
    }

    // ---- jobs -------------------------------------------------------------------------------------------------

    /**
     * Whether a ship that never leaves the home star can do a job.
     *
     * @param planets the home star's planets, by id
     */
    public static boolean near(EmpireJob j, Set<String> planets) {
        return switch (j.kind()) {
            case SURVEY -> planets.contains(j.target());
            case DELIVER -> Spice.byId(j.target()).filter(s -> planets.stream().anyMatch(id -> Spice.bare(id).equals(s.planet))).isPresent();
            default -> false;
        };
    }

    /** A town's own job as it pays: one at the home star pays {@link #JOB_PAY} at least. */
    public static EmpireJob paid(EmpireJob j, Set<String> planets) {
        return near(j, planets) && j.pay() < JOB_PAY ? new EmpireJob(j.kind(), j.target(), j.need(), JOB_PAY, j.standing()) : j;
    }

    /**
     * The job that makes room for a near one when a full board from an older save has none: the last of those with
     * the least done.
     */
    public static int givesWay(List<EmpireJob> open) {
        int best = open.size() - 1;
        for (int i = open.size() - 1; i >= 0; i--) if (open.get(i).done() < open.get(best).done()) best = i;
        return best;
    }
}
