package dev.primordia.core.companion;

import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * The power of a Minecraft mob in the part bred from it: one button, one of them ready at a time, and one wait for all of them.
 * All the numbers are here, to be tuned at a playtest; where they come from is in {@code docs/mob-powers.md}. Blocks, ticks and hearts' halves.
 */
public enum MobPower {
    FUSE("creeper_pods", 800),
    SWAP("ender_arms", 900),
    ROD_RING("blaze_rods", 800),
    SHED("woolly_fleece", 700),
    PLAY_DEAD("axolotl_gills", 900),
    WHIRL("breeze_coil", 600);

    /** The part that has it. */
    public final String part;
    /** Ticks no power can be used for, from the moment this one ends. */
    public final int rests;

    MobPower(String part, int rests) {
        this.part = "primordia:" + part;
        this.rests = rests;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Whether the button is held for it, and letting go is what does it. */
    public boolean held() { return this == FUSE; }

    /** Those of a body with these parts of any tier, in their order. */
    public static List<MobPower> of(Collection<String> parts) {
        List<MobPower> out = new ArrayList<>();
        var lines = parts.stream().map(PartTiers::baseOf).toList();
        for (MobPower m : values()) if (lines.contains(m.part)) out.add(m);
        return out;
    }

    /** The one that is ready: the one chosen last, or else the first; null with none. */
    public static MobPower ready(List<MobPower> has, String chosen) {
        for (MobPower m : has) if (m.name().equals(chosen)) return m;
        return has.isEmpty() ? null : has.get(0);
    }

    public static final int LONGEST_REST = 900;
    /** The most one use may do to one target, before a greater foe halves it. */
    public static final float MOST = 8;
    /** Half the angle before you in which a power finds its target, degrees. */
    public static final double CONE = 30;

    /** What is left of {@code damage} for one that this use has already done {@code done} to. */
    public static float under(float done, float damage) { return under(done, damage, 1); }

    /** The same when one use may do {@code more} times {@link #MOST}, as a part of a better tier lets it. */
    public static float under(float done, float damage, double more) { return Math.max(0, Math.min(damage, (float) (MOST * more) - done)); }

    // ---- Fuse -----------------------------------------------------------------------------------------------------------

    public static final int FUSE_LEAST = 10, FUSE_FULL = 30, FUSE_BURSTS = 40, FUSE_FOES = 8, FUSE_FALL_TICKS = 200;
    public static final double FUSE_WALK = 0.4, FUSE_SPARES = 3;

    /** How strong it is after so long a hold, 0 to 1; below 0 it was let go too soon to burst. */
    public static double fuse(int held) { return held < FUSE_LEAST ? -1 : Math.min(1, (held - FUSE_LEAST) / (double) (FUSE_FULL - FUSE_LEAST)); }

    public static double fuseRound(double k) { return 2.5 + 1.5 * k; }

    /** At so many blocks from the middle. */
    public static float fuseDamage(double k, double far) { return (float) ((4 + 4 * k) * (1 - 0.5 * Math.min(1, far / fuseRound(k)))); }

    public static double fuseBack(double k) { return 0.8 + 0.8 * k; }

    public static double fuseLift(double k) { return 0.30 + 0.20 * k; }

    /** Blocks a tick it sends you up. */
    public static double fuseJump(double k) { return 0.62 + 0.39 * k; }

    // ---- Swap -----------------------------------------------------------------------------------------------------------

    public static final int SWAP_TELL = 12, SWAP_DAZE = 20, SWAP_FIZZLE = 100;
    public static final double SWAP_REACH = 16, SWAP_NEAR = 10;
    /** How near lava or a drop may be, and how deep a drop is one. */
    public static final int SWAP_CLEAR = 2, SWAP_DROP = 3;

    // ---- Rod Ring ------------------------------------------------------------------------------------------------------

    public static final int RODS = 4, RING_TELL = 10, RING_LASTS = 200, BURN_EVERY = 20, BURN_FOES = 6, ROD_APART = 8, ROD_TICKS = 16;
    public static final double RING_ROUND = 1.5, BURN_REACH = 2, ROD_SPEED = 1, ROD_REACH = 16;
    public static final float BURN = 1, ROD = 2;

    // ---- Shed ----------------------------------------------------------------------------------------------------------

    public static final int SHED_TELL = 6, DECOY_TICKS = 120, DECOY_FOES = 4, DECOY_EVERY = 10, FLEECE_GROWS = 1200, FLEECE_LEAST = 400;
    public static final double DECOY_ROUND = 12, DECOY_HEALTH = 8;

    /** When a fleece shed then is back, if its player eats grass now. */
    public static long fleeceBack(long shed, long now) { return Math.min(shed + FLEECE_GROWS, Math.max(now, shed + FLEECE_LEAST)); }

    // ---- Play Dead -----------------------------------------------------------------------------------------------------

    public static final int DEAD_TELL = 10, DEAD_LASTS = 80, DEAD_LEAST = 20, DEAD_HEALS = 13, DEAD_GRACE = 20, DEAD_SPOILT = 200;
    public static final double DEAD_ROUND = 24, DEAD_DRIFT = 3;

    /** Whether this tick of lying there heals 1. */
    public static boolean heals(int down) { return down > 0 && down <= DEAD_LASTS && down % DEAD_HEALS == 0; }

    // ---- Whirl ---------------------------------------------------------------------------------------------------------

    public static final int WHIRL_TELL = 5, WHIRL_LASTS = 40, WHIRL_MOST = 8;
    public static final double WHIRL_ROUND = 3, WHIRL_FAR = 48, WHIRL_SPEED = 1;

    /** Blocks between a point and a segment: whether what flies along it this tick passes near enough to be turned. */
    public static double passes(double px, double py, double pz, double vx, double vy, double vz) {
        double v = vx * vx + vy * vy + vz * vz, t = v < 1e-9 ? 0 : Math.clamp(-(px * vx + py * vy + pz * vz) / v, 0, 1);
        double x = px + vx * t, y = py + vy * t, z = pz + vz * t;
        return Math.sqrt(x * x + y * y + z * z);
    }
}
