package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

/**
 * How a Spawnling that doesn't hunt stays alive, so the plant-eater's way through the sea is a game of its own and
 * not just grazing. Three tools, each from the cell-stage games:
 * <ul>
 *   <li><b>Thorns.</b> Back spikes prick whatever bites you, and the biter backs off for a while. Spore's cell
 *       stage gives herbivores defensive parts that hurt attackers on contact.</li>
 *   <li><b>Poison.</b> Quills seep a sting into the water around you, hurting hunters that stay close. Spore's poison
 *       part "sprays a harmful poison around your cell" (Spore wiki, Poison).</li>
 *   <li><b>Cover.</b> Inside kelp or seagrass, hunters lose sight of you unless they are right on top of you, the
 *       way small cells in agar.io shelter by viruses, and real small fish by weed.</li>
 * </ul>
 * Rich food is guarded instead ({@code FeedingSpot}): a bloom comes with a hunter nearby, so reaching it is a choice.
 */
public final class SwimDefence {
    private SwimDefence() {}

    /** Damage back to a biter, in half-hearts, per pair of back spikes, and the most it can be. */
    public static final float THORNS_PER_PART = 1.5f, THORNS_MAX = 4f;
    /** Poison per second to a hunter within {@link #POISON_RANGE} blocks, per set of quills, and the most. */
    public static final float POISON_PER_PART = 1f, POISON_MAX = 3f;
    public static final double POISON_RANGE = 0.8;
    /** Ticks a pricked or poisoned hunter leaves Spawnlings alone (10 seconds). */
    public static final int WARY_TICKS = 200;
    /** In cover, a hunter only notices you this close, in blocks. */
    public static final double COVER_SIGHT = 1.5;

    /**
     * The Gulper's weak point, like the weak points of Spore's epic cells: a Gulper that bites a Spawnling armed with
     * back spikes or quills chokes on them. For {@link #CHOKE_TICKS} it can't move or bite and takes
     * {@link #CHOKE_DAMAGE} times the damage, a short window to strike back or get away.
     */
    public static final int CHOKE_TICKS = 60;
    public static final float CHOKE_DAMAGE = 2f;

    /** Whether a biter of this kind chokes on this body. */
    public static boolean chokes(MicroSwimmers.Kind biter, Genome g) {
        return biter == MicroSwimmers.Kind.GULPER && (count(g, "spikes_back") > 0 || count(g, "detail_quills") > 0);
    }

    static int count(Genome g, String part) {
        int n = 0;
        for (PartPlacement p : g.parts()) if (p.partId().equals("primordia:" + part)) n++;
        return n;
    }

    /** Damage a biter takes from this body's back spikes. */
    public static float thorns(Genome g) {
        return Math.min(THORNS_MAX, count(g, "spikes_back") * THORNS_PER_PART);
    }

    /** Poison per second this body's quills give hunters close by. */
    public static float poison(Genome g) {
        return Math.min(POISON_MAX, count(g, "detail_quills") * POISON_PER_PART);
    }

    /** Whether a hunter at this distance can see a Spawnling, in cover or not. */
    public static boolean seen(boolean inCover, double distance) {
        return !inCover || distance <= COVER_SIGHT;
    }

    /**
     * The guard posted by a bloom for a Spawnling at this step: a Needlemaw while they still hunt you, a Lurkjaw
     * after, none at full size (nothing but the Gulper is a threat by then).
     */
    public static MicroSwimmers.Kind bloomGuard(int step) {
        if (step < 1 || step >= TidePoolRules.STEPS) return null;
        return MicroSwimmers.hunts(step) ? MicroSwimmers.Kind.HUNTER : MicroSwimmers.Kind.LURKJAW;
    }
}
