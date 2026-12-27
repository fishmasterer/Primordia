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

    /** Damage a biter takes from this body's back spikes, wherever it bites from. */
    public static float thorns(Genome g) {
        return Math.min(THORNS_MAX, count(g, "spikes_back") * THORNS_PER_PART);
    }

    /**
     * Placement matters (research/similar-games-routes-and-stage-links.md: Spore's designer says the cell editor was
     * the one where design changed play): a set of back spikes only guards the side it sits on. Spikes near the
     * tail guard against a hunter chasing from behind, spikes by the head against one met face on, spikes on top
     * against a strike from above, and so on. A set faces a bite when the direction to the biter is within about
     * 100 degrees of the way the spikes point ({@link #GUARD_DOT}), so one well-placed set covers a wide side.
     *
     * @param right, up, forward the direction to the biter in the body's frame (any length)
     */
    public static float thornsToward(Genome g, double right, double up, double forward) {
        double len = Math.sqrt(right * right + up * up + forward * forward);
        if (len < 1e-9) return thorns(g);
        double r = right / len, u = up / len, f = forward / len;
        int facing = 0;
        for (PartPlacement p : g.parts()) {
            if (!p.partId().equals("primordia:spikes_back")) continue;
            if (faces(p.seg(), p.angleDeg(), r, u, f) || p.mirror() && faces(p.seg(), 360 - p.angleDeg(), r, u, f)) facing++;
        }
        return Math.min(THORNS_MAX, facing * THORNS_PER_PART);
    }

    /** How far off the spikes' own direction a bite may come and still meet them, as a dot product (about 100 degrees). */
    public static final double GUARD_DOT = -0.2;

    /** Whether spikes at this spot point toward a unit direction (right, up, forward) in the body's frame. */
    static boolean faces(double seg, double angleDeg, double r, double u, double f) {
        double a = Math.toRadians(angleDeg);
        // Around the spine: 0 = top, 90 = right, 180 = underside. Along it: the tail end points back, the head forward.
        double sr = Math.sin(a), su = Math.cos(a), sf = (seg - 0.5) * 2;
        double n = Math.sqrt(sr * sr + su * su + sf * sf);
        return (sr * r + su * u + sf * f) / n > GUARD_DOT;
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
     * The guard posted by a bloom for a Spawnling at this step: the biggest that still hunts you, a Needlemaw at
     * step 1, a Ringfin at step 2 and a Lurkjaw after, none at full size (nothing but the Gulper is a threat by then).
     */
    public static MicroSwimmers.Kind bloomGuard(int step) {
        if (step < 1 || step >= TidePoolRules.STEPS) return null;
        if (MicroSwimmers.hunts(step)) return MicroSwimmers.Kind.HUNTER;
        return MicroSwimmers.Kind.RINGFIN.chases(step) ? MicroSwimmers.Kind.RINGFIN : MicroSwimmers.Kind.LURKJAW;
    }
}
