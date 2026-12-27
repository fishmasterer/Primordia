package dev.primordia.core.anim;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;

import java.util.List;

import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * Plays a troop's {@link FightStyle}s: ticked by {@link RigAnimator} with what the fight says of it, and read between ticks. The
 * fight has the timing: a blow is wound up for as long as its {@link Phase#TELL} lasts, so that it lands when it is seen to.
 */
public final class FightMoves {
    /** Of a wind-up, the share that goes to drawing back; the rest is the blow itself. */
    static final double COILED = 0.62;
    /** Ticks a blow follows through, and is recovered from after that. */
    static final int THROUGH = 3, BACK = 10;
    /** How high a leap goes, of the body's height, and how much a whirl lifts it. */
    private static final double LEAP = 0.45, WHIRL = 0.08;
    /** Sent for the ticks of a {@link Phase#GUARD} that has just taken a blow: either of the two, so that one blow after another is told apart. */
    public static final int JOLT = 1, JOLT_AGAIN = 2;
    private static final FightPose DOWN = FightPose.of(ON, 1, LEAN, -0.08, SINK, 0.4, HEAD, 0.45, YAW, 0.3, ROLL, 0.5, TAIL, -0.5, FLARE, -0.6);

    private FightPose prev = FightPose.NONE, now = FightPose.NONE, from = FightPose.NONE;
    private FightStyle.Kit kit;
    private FightStyle style;
    private Phase was = Phase.NONE;
    private int blows, after = -1, ticks, guarded;
    private boolean told, side;
    private double jolt, run;

    /** Whether a troop makes this move in its own way. The others look as they do on any creature. */
    static boolean owns(FightStyle.Kit kit, Kind k, Phase p) {
        if (kit == null) return false;
        return p == Phase.GUARD || p == Phase.STUNNED || k == Kind.SNAP || k == Kind.NIP || k == Kind.MAUL || shot(kit, k);
    }

    private static boolean shot(FightStyle.Kit kit, Kind k) {
        return !kit.shots().isEmpty() && (k == Kind.SPIT || k == Kind.QUILL_FAN || k == Kind.ACID_LOB);
    }

    /**
     * @param kit    how it fights, or null for a body that is no troop
     * @param ready  whether there is a fight on, so that it stands ready between blows
     * @param c      what it is doing
     * @param length the ticks its phase was sent with
     * @param swung  its arm began to swing this tick: a blow or a shot that nothing told of before
     * @param gallop how much it runs, 0 to 1
     */
    void tick(FightStyle.Kit kit, boolean ready, RigAnimator.Combat c, int length, boolean swung, double gallop, long seed) {
        ticks++;
        prev = now;
        if (kit == null) {
            now = FightPose.NONE;
            this.kit = null;
            return;
        }
        if (this.kit != kit) {
            this.kit = kit;
            blows = (int) (seed & 7);
            after = -1;
        }
        Phase phase = owns(kit, c.kind(), c.phase()) ? c.phase() : Phase.NONE;
        boolean busy = c.phase() != Phase.NONE && phase == Phase.NONE; // a move of its species' own
        run += ((ready ? gallop : 0) - run) * 0.2;
        FightPose base = ready && !busy ? stance(seed) : FightPose.NONE;
        if (phase == Phase.TELL) {
            if (was != Phase.TELL || !told) begin(shot(kit, c.kind()));
            told = true;
            now = wound(c.progress());
        } else {
            if (phase == Phase.STRIKE && (was == Phase.TELL || after < 0) || swung && after < 0 && phase != Phase.GUARD) {
                if (!told) begin(!kit.shots().isEmpty() && (phase != Phase.STRIKE || shot(kit, c.kind())));
                after = 0;
            }
            told = false;
            if (after >= 0) {
                now = after <= THROUGH ? pose(style.hit).to(pose(style.follow), after / (double) THROUGH).key(after < 2 ? key(3) : key(4))
                        : pose(style.follow).to(base.with(SPIN, base.get(SPIN) + 360 * Math.rint(pose(style.follow).get(SPIN) / 360)), smooth((after - THROUGH) / (double) BACK));
                if (++after > THROUGH + BACK) {
                    after = -1;
                    unwind();
                }
            }
            if (phase == Phase.GUARD) {
                if (after >= 0) unwind();
                after = -1;
                if ((length == JOLT || length == JOLT_AGAIN) && length != guarded) jolt = 1;
                guarded = length;
                now = now.to(guard(seed), 0.55);
            } else if (phase == Phase.STUNNED) {
                if (after >= 0) unwind();
                after = -1;
                now = now.to(DOWN, 0.4);
            } else if (after < 0) now = now.to(base, 0.35);
        }
        if (jolt > 0) {
            // A blow taken on the guard: knocked back on its heels and up again.
            now = now.plus(REACH, -0.1 * jolt).plus(SINK, 0.08 * jolt).plus(HEAD, 0.12 * jolt);
            jolt = jolt < 0.15 ? 0 : jolt * 0.6;
        }
        if (phase != Phase.GUARD) guarded = 0;
        was = phase;
    }

    private void begin(boolean shoots) {
        List<FightStyle> all = shoots ? kit.shots() : kit.strikes();
        style = all.get(blows % all.size());
        side = (blows / all.size() & 1) == 0;
        blows++;
        unwind();
        from = now;
        after = -1;
    }

    /** Whole turns are forgotten, in this tick and the one before, so that nothing turns back. */
    private void unwind() {
        double s = now.get(SPIN), u = now.unwound().get(SPIN);
        prev = prev.plus(SPIN, u - s);
        now = now.plus(SPIN, u - s);
    }

    /** Every other blow is to the other side. */
    private FightPose pose(FightPose p) {
        FightPose b = p.bolder(kit.bold());
        return side ? b : b.mirrored();
    }

    private FightPose wound(double progress) {
        if (progress < COILED) {
            double k = progress / COILED;
            return from.to(pose(style.coil).key(k > 0.5 ? key(2) : key(1)), 1 - (1 - k) * (1 - k));
        }
        double k = Math.min(1, (progress - COILED) / (1 - COILED));
        double up = style == FightStyle.HACKLE ? LEAP : style == FightStyle.CLUB ? WHIRL : 0;
        return pose(style.coil).key(key(2)).to(pose(style.hit).key(key(3)), k * k).plus(HOP, up * Math.sin(Math.PI * k));
    }

    /** Standing ready, never quite still, or running with its weapon down. */
    private FightPose stance(long seed) {
        double t = ticks / 20.0 + (seed & 1023) / 100.0, slow = Math.sin(2 * Math.PI * 0.45 * t), quick = Math.sin(2 * Math.PI * 1.1 * t);
        FightStyle s = kit.stance();
        FightPose p = s.ready.bolder(kit.bold()).plus(SINK, 0.02 * quick).plus(TWIST, 0.02 * slow);
        p = switch (s) {
            case JAWS -> p.plus(YAW, 0.22 * slow).plus(JAW, 0.1 * quick);
            case CLUB -> p.plus(CURL, 0.45 * slow);
            case PINCER -> p.plus(WORK, 0.45 * quick);
            case HACKLE -> p.plus(CURL, 0.3 * slow).plus(YAW, 0.08 * slow);
            case CREST -> p.plus(HEAD, 0.07 * quick).plus(YAW, 0.15 * slow);
            case SAC, VENT -> p.plus(FLARE, 0.2 * slow);
            case QUILL -> p.plus(FLARE, 0.12 * quick);
            case HORN -> p.plus(HEAD, 0.05 * quick);
            case TRUNK -> p.plus(WORK, 0.2 * slow);
            // It scrapes now and then, not all the time.
            case TUSK, HUMP -> p.with(PAW, Math.max(0, Math.min(1, 3 * Math.sin(2 * Math.PI * 0.2 * t)))).plus(HEAD, 0.05 * quick);
            default -> p;
        };
        return p.to(kit.strikes().get(0).charge.bolder(kit.bold()), run).key(run > 0.5 ? 0 : 1);
    }

    private FightPose guard(long seed) {
        FightPose g = kit.stance().guard.bolder(kit.bold()).key(2);
        return (seed & 1) == 0 ? g : g.mirrored();
    }

    // ---- far off --------------------------------------------------------------------------------------------------

    /** 1 ready, 2 on guard, and from there four for each style: drawing back, wound up, landing, following through. */
    private int key(int beat) {
        return 3 + style.ordinal() * 4 + beat - 1;
    }

    /** The one pose drawn for a key by everyone far off who looks alike. */
    static FightPose shared(FightStyle.Kit kit, int key) {
        if (kit == null || key <= 0) return FightPose.NONE;
        if (key <= 2) return (key == 1 ? kit.stance().ready : kit.stance().guard).bolder(kit.bold());
        FightStyle s = FightStyle.values()[(key - 3) / 4];
        FightPose p = switch ((key - 3) % 4) {
            case 0 -> kit.stance().ready.to(s.coil, 0.5);
            case 1 -> s.coil;
            case 2 -> s.hit;
            default -> s.follow;
        };
        return p.bolder(kit.bold());
    }

    FightPose pose(float pt) {
        return prev == now ? now : prev.to(now, pt);
    }

    FightStyle.Kit kit() {
        return kit;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
