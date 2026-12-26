package dev.primordia.core.anim;

import java.util.Arrays;

/**
 * How many creatures may be drawn in full at once. {@link MeshLod}'s distances alone let a whole crowd stand within
 * {@link MeshLod#FULL_DISTANCE}, each rebuilt every frame. This keeps full detail for the nearest {@link #FULL}, the
 * once-a-tick mesh for the nearest {@link #REDUCED} and gives the rest the species' shared poses. The cut is where the last
 * frame's crowd put it, so nothing is sorted while drawing. Fewer creatures than that see no change at all.
 */
public final class DetailBudget {
    public static final int FULL = 14, REDUCED = 40;
    /** A creature this near (at scale 1) is never cut down to shared poses, whatever the crowd. */
    public static final double ALWAYS_REDUCED = 8;

    private double[] seen = new double[128];
    private int count;
    private double fullSq = Double.MAX_VALUE, reducedSq = Double.MAX_VALUE;

    /** A new frame begins: the last one's crowd sets this one's cut. */
    public void frame() {
        Arrays.sort(seen, 0, count);
        fullSq = count > FULL ? seen[FULL] : Double.MAX_VALUE;
        reducedSq = count > REDUCED ? Math.max(seen[REDUCED], ALWAYS_REDUCED * ALWAYS_REDUCED) : Double.MAX_VALUE;
        count = 0;
    }

    /** As {@link MeshLod#tier}, within the budget. Call it once for each creature drawn. */
    public MeshLod.Tier tier(double distanceSq, double scale) {
        MeshLod.Tier tier = MeshLod.tier(distanceSq, scale);
        if (tier == MeshLod.Tier.KEYFRAME) return tier;
        double s = Math.max(1, scale), d = distanceSq / (s * s);
        if (count == seen.length) seen = Arrays.copyOf(seen, count * 2);
        seen[count++] = d;
        if (d >= reducedSq) return MeshLod.Tier.KEYFRAME;
        return tier == MeshLod.Tier.FULL && d >= fullSq ? MeshLod.Tier.REDUCED : tier;
    }
}
