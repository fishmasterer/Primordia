package dev.primordia.core.anim;

import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.battle.Side;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * Plays a troop's moves: ticked by {@link RigAnimator} with what the fight says of it, and read between ticks. The fight has the
 * timing: a blow is wound up for as long as its {@link Phase#TELL} lasts, so that it lands when it is seen to. Everything else is the
 * troop's own, picked by its seed, its body and its {@link FightStyle.Kit}, so that two side by side seldom look alike.
 */
public final class FightMoves {
    /** Of a wind-up, the share that goes to drawing back; the rest is the blow itself. And the least and most of it for anyone. */
    static final double COILED = 0.62, COILED_LEAST = 0.5, COILED_MOST = 0.72;
    /** Ticks a blow follows through, and is recovered from after that. */
    static final int THROUGH = 3, BACK = 10;
    /** How a turn picks up speed on the way to the blow: hardly. */
    private static final double TURNS = 1.2;
    /** Ticks a hit is felt, and a fall takes. */
    private static final int FELT = 9, FALLS = 12;
    /** Sent for the ticks of a {@link Phase#GUARD} that has just taken a blow: either of the two, so that one blow after another is told apart. */
    public static final int JOLT = 1, JOLT_AGAIN = 2;
    private static final FightPose DOWN = FightPose.of(ON, 1, LEAN, -0.08, SINK, 0.4, HEAD, 0.45, YAW, 0.3, ROLL, 0.5, TAIL, -0.5, FLARE, -0.6);

    /** What else is known of it in a tick. */
    record Tick(boolean ready, boolean swung, boolean fallen, int hurtTime, boolean cheers, double gallop, long seed, GaitPlanner.GaitPlan plan, double length) {}

    private FightPose prev = FightPose.NONE, now = FightPose.NONE, from = FightPose.NONE;
    private FightStyle.Kit kit;
    private Phase was = Phase.NONE;
    private int after = -1, ticks, guarded, wasHurt;
    private boolean told;
    private double jolt, run;

    // Its own ways, from its seed.
    private long seed;
    private int stands, guards, cheers;
    private double quick, eases, snaps, restless, tempo;
    /** The blows it knows, and the shots, each as often as it likes it. */
    private List<FightBlow> strikes = List.of(), shots = List.of();

    // The blow it is making.
    private FightBlow blow;
    private int blows, flourish;
    private String wanted;
    private boolean wantedSide;
    private boolean side;
    private double force = 1, coiled = COILED;
    /** The side it was told to strike from, or null for whichever it likes, and how much of that it must add to a blow that isn't from there by itself. */
    private Side aimed;
    private double shows;

    // What it does besides.
    private int fidget = -1, fidgetAt, nextFidget, fidgets, felt = -1, hits, fallen;
    private double cheer;
    private boolean mirrored;

    // What a blow does to both: ticks left to hold still, ticks waited for the moment to, and since when it reels.
    private int held, waited, reels = -1;
    private double reel, prevReel;

    /** Ticks a hold waits at most for the pose of the blow, and a troop reels whose blow was turned aside. */
    private static final int WAITS = 3, REELS = 15;
    /** Thrown off its balance: up and back on its heels, with its head flung aside. */
    private static final FightPose REEL = FightPose.of(LEAN, 0.2, REACH, -0.2, STEP, -0.06, SINK, 0.08, HEAD, -0.3, YAW, 0.4, ROLL, 0.4, TAIL, -0.3);

    /** Whether a troop makes this move in its own way. The others look as they do on any creature. */
    static boolean owns(FightStyle.Kit kit, Kind k, Phase p) {
        if (kit == null) return false;
        return p == Phase.GUARD || p == Phase.STUNNED || k == Kind.SNAP || k == Kind.NIP || k == Kind.MAUL || shot(kit, k);
    }

    private static boolean shot(FightStyle.Kit kit, Kind k) {
        return !kit.shots().isEmpty() && (k == Kind.SPIT || k == Kind.QUILL_FAN || k == Kind.ACID_LOB);
    }

    /** A number that is always the same for the same body and thing, 0 to 1. */
    private double own(int salt) {
        long h = (seed ^ salt * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 30) * 0x9E3779B97F4A7C15L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) / (double) (1L << 53);
    }

    private void settle(FightStyle.Kit k, Tick t) {
        kit = k;
        seed = t.seed;
        after = fidget = felt = -1;
        fallen = blows = hits = fidgets = 0;
        stands = (int) (own(1) * FightGestures.STANCES.size());
        guards = (int) (own(2) * FightGestures.GUARDS.size());
        cheers = own(3) < 0.35 ? k.accent().cheer : (int) (own(4) * FightGestures.CHEERS.size());
        mirrored = own(5) < 0.5;
        quick = 0.8 + 0.45 * own(6);
        eases = 1.5 + 1.6 * own(7);
        snaps = 1.6 + 0.8 * own(8);
        tempo = (own(9) - 0.5) * 0.14 + k.accent().coiled;
        restless = 0.7 + 0.9 * own(10);
        nextFidget = 10 + (int) (60 * own(11));
        double reach = t.plan == null ? 0 : t.plan.legs().stream().mapToDouble(l -> l.leg().reach()).average().orElse(0);
        FightBlow.Suits body = t.length <= 0 || reach == 0 ? FightBlow.Suits.ANY : t.plan.legs().size() <= 2 || reach > 0.62 * t.length ? FightBlow.Suits.REARS : reach < 0.42 * t.length ? FightBlow.Suits.LOW : FightBlow.Suits.ANY;
        strikes = liked(k.knows(false), body, k.accent());
        shots = liked(k.knows(true), body, k.accent());
    }

    private static List<FightBlow> liked(List<FightBlow> all, FightBlow.Suits body, FightAccent land) {
        List<FightBlow> out = new ArrayList<>(all);
        for (FightBlow b : all) if (!FightStyle.BODILY.contains(b)) out.add(b); // its own part comes first
        for (FightBlow b : all) {
            if (b.suits() == FightBlow.Suits.ANY) continue;
            if (b.suits() == body) out.add(b);
            if (b.suits() == land.likes) out.add(b);
        }
        return out;
    }

    /**
     * @param kit    how it fights, or null for a body that is no troop
     * @param c      what it is doing
     * @param length the ticks its phase was sent with
     */
    void tick(FightStyle.Kit kit, RigAnimator.Combat c, int length, Tick t) {
        ticks++;
        prev = now;
        if (kit == null) {
            now = FightPose.NONE;
            reel = prevReel = 0;
            this.kit = null;
            return;
        }
        if (this.kit != kit || seed != t.seed) settle(kit, t);
        if (t.fallen) {
            fall();
            return;
        }
        fallen = 0;
        prevReel = reel;
        if (reels >= 0) {
            reel = reels < 3 ? smooth((reels + 1) / 3.0) : smooth(1 - (reels - 2) / (double) (REELS - 2));
            if (c.phase() == Phase.TELL || ++reels > REELS) {
                reels = -1;
                reel = 0;
            }
        }
        if (holds(c.phase())) {
            wasHurt = t.hurtTime;
            return;
        }
        Phase phase = owns(kit, c.kind(), c.phase()) ? c.phase() : Phase.NONE;
        boolean busy = c.phase() != Phase.NONE && phase == Phase.NONE; // a move of its species' own
        run += ((t.ready ? t.gallop : 0) - run) * 0.2;
        cheer += ((t.cheers && phase == Phase.NONE && !busy ? 1 : 0) - cheer) * 0.2;
        if (cheer < 0.01) cheer = 0;
        FightPose base = busy ? FightPose.NONE : cheer > 0 ? (t.ready ? stance() : FightPose.NONE).to(cheering(), cheer) : t.ready ? stance() : FightPose.NONE;
        if (phase == Phase.TELL) {
            if (was != Phase.TELL || !told) begin(shot(kit, c.kind()), c.blow(), c.side());
            told = true;
            now = wound(c.progress());
        } else {
            if (phase == Phase.STRIKE && (was == Phase.TELL || after < 0) || t.swung && after < 0 && phase != Phase.GUARD) {
                if (!told) begin(!kit.shots().isEmpty() && (phase != Phase.STRIKE || shot(kit, c.kind())), c.blow(), c.side());
                after = 0;
            }
            told = false;
            if (after >= 0) {
                now = after <= THROUGH ? hit().to(pose(blow.follow()), after / (double) THROUGH).key(after < 2 ? key(2) : key(3))
                        : pose(blow.follow()).to(base.with(SPIN, base.get(SPIN) + 360 * Math.rint(pose(blow.follow()).get(SPIN) / 360)), smooth((after - THROUGH) / (double) BACK));
                boolean holds = phase == Phase.STRIKE && c.blow() == BlowKind.HOLD && after == THROUGH; // for as long as it has hold of somebody
                if (!holds && ++after > THROUGH + BACK) {
                    after = -1;
                    unwind();
                }
            }
            if (phase == Phase.GUARD) {
                if (after >= 0) unwind();
                after = -1;
                if ((length == JOLT || length == JOLT_AGAIN) && length != guarded) jolt = 1;
                guarded = length;
                now = now.to(guard(c.side()), 0.55);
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
        flinch(t.hurtTime, phase, t.ready);
        if (phase != Phase.GUARD) guarded = 0;
        was = phase;
    }

    /**
     * A blow landed, its own or another's: it holds still for so many ticks in the pose of it. Never while it winds up, so that nobody
     * strikes later than it is seen to.
     */
    void hold(int ticks) {
        held = Math.max(held, ticks);
        waited = 0;
    }

    /** Its blow was turned aside: it is off its balance for a moment. */
    void reel() {
        reels = 0;
    }

    /** Whether this is a tick to stand still in. The pose of the last one is kept. */
    private boolean holds(Phase phase) {
        if (held == 0) return false;
        if (phase == Phase.TELL) held = 0;
        else if (after == 1 || felt > 0 || jolt > 0) {
            held--;
            waited = 0;
            return true;
        } else if (++waited > WAITS) held = 0;
        return false;
    }

    /** What the blow it is making, or made last, sounds like. */
    Thud thud() {
        if (blow == null) return Thud.BLUNT;
        for (FightStyle s : kit == null ? List.<FightStyle>of() : kit.strikes()) if (s.blows.contains(blow)) return Thud.of(s, blow.id());
        return Thud.of(null, blow.id());
    }

    /** Has it make this blow next, to this side, for a preview or a test. */
    void next(String id, boolean right) {
        wanted = id;
        wantedSide = right;
    }

    /** What it is making, or made last. */
    String making() {
        return blow == null ? "" : blow.id();
    }

    /**
     * @param kind what the fight says the blow does, and so which of them it can be; null for any
     * @param by   the side it says the blow comes from, or null for any
     */
    private void begin(boolean shoots, BlowKind kind, Side by) {
        List<FightBlow> all = shoots ? shots : strikes;
        if (kind != null && !shoots) {
            List<FightBlow> such = all.stream().filter(b -> b.kind() == kind).toList();
            if (!such.isEmpty()) all = such;
        }
        aimed = shoots ? null : by;
        if (aimed != null) {
            List<FightBlow> such = all.stream().filter(b -> b.from(aimed)).toList();
            if (!such.isEmpty()) all = such;
        }
        FightBlow last = blow;
        int at = (int) (own(100 + blows) * all.size());
        for (int i = 0; i < all.size(); i++) { // never the same twice running, if there is another
            blow = all.get((at + i) % all.size());
            if (blow != last) break;
        }
        side = own(300 + blows) < 0.5;
        flourish = (int) (own(1700 + blows) * FightGestures.STANCES.size());
        if (wanted != null) {
            for (FightBlow b : all) if (b.id().equals(wanted)) blow = b;
            side = wantedSide;
            wanted = null;
        }
        side = blow.asWritten(aimed, side);
        shows = aimed == null ? 0 : blow.from(aimed) ? OWN : 1;
        force = 0.88 + 0.26 * own(500 + blows);
        coiled = Math.max(COILED_LEAST, Math.min(COILED_MOST, COILED + tempo + blow.coiled()));
        blows++;
        fidget = -1;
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

    /** A pose of its blow, to the side and with the force it has this time. */
    private FightPose pose(FightPose p) {
        FightPose b = p.bolder(kit.bold() * force);
        return side ? b : b.mirrored();
    }

    /** Its blow as it lands. */
    private FightPose hit() {
        return aimed == null ? pose(blow.hit()) : pose(blow.hit()).plus(struck(aimed), shows);
    }

    /** How much of its side is added to a blow that comes from there by itself. */
    private static final double OWN = 0.3;
    /** Drawn back to a side, so that whoever faces it sees which: up on its hind feet, down on its elbows, or round to its left. And how it comes in from there. */
    private static final FightPose DRAWN_HIGH = FightPose.of(LEAN, 0.26, HEAD, -0.3), DRAWN_LOW = FightPose.of(LEAN, -0.12, SINK, 0.14, HEAD, 0.35), DRAWN_LEFT = FightPose.of(SPIN, -26, TWIST, -0.08, YAW, -0.55, ROLL, -0.3),
            STRUCK_HIGH = FightPose.of(LEAN, -0.08, HEAD, 0.2), STRUCK_LOW = FightPose.of(LEAN, 0.16, HEAD, -0.2), STRUCK_LEFT = FightPose.of(SPIN, 16, TWIST, 0.06, YAW, 0.3, ROLL, 0.2);

    private static FightPose drawn(Side s) {
        return switch (s) {
            case HIGH -> DRAWN_HIGH;
            case LOW -> DRAWN_LOW;
            case LEFT -> DRAWN_LEFT;
            case RIGHT -> DRAWN_LEFT.mirrored();
        };
    }

    private static FightPose struck(Side s) {
        return switch (s) {
            case HIGH -> STRUCK_HIGH;
            case LOW -> STRUCK_LOW;
            case LEFT -> STRUCK_LEFT;
            case RIGHT -> STRUCK_LEFT.mirrored();
        };
    }

    private FightPose wound(double progress) {
        FightPose coil = pose(blow.coil().plus(FightGestures.STANCES.get(flourish), aimed == null ? 0.55 : 0.2)).plus(kit.accent().holds.with(SPIN, 0), 0.4);
        if (aimed != null) coil = coil.plus(drawn(aimed), shows);
        if (progress < coiled) {
            double k = progress / coiled;
            return from.to(coil.key(k > 0.5 ? key(1) : from.key()), 1 - Math.pow(1 - k, eases));
        }
        double k = Math.min(1, (progress - coiled) / (1 - coiled));
        FightPose hit = hit();
        double turned = coil.get(SPIN) + (hit.get(SPIN) - coil.get(SPIN)) * Math.pow(k, TURNS); // evenly, or a whirl would be a blur
        return coil.key(key(1)).to(hit.key(key(2)), Math.pow(k, snaps)).with(SPIN, turned).plus(HOP, blow.up() * Math.sin(Math.PI * k));
    }

    /** Standing ready in its own way, never quite still, or running with its weapon down. */
    private FightPose stance() {
        double t = ticks / 20.0 * quick + (seed & 1023) / 100.0, slow = Math.sin(2 * Math.PI * 0.45 * t), beat = Math.sin(2 * Math.PI * 1.1 * t);
        FightStyle s = kit.stance();
        FightPose p = sided(s.ready.plus(FightGestures.STANCES.get(stands), 1).plus(kit.accent().holds, 1)).bolder(kit.bold()).plus(SINK, 0.02 * beat).plus(TWIST, 0.02 * slow);
        p = switch (s) {
            case JAWS -> p.plus(YAW, 0.22 * slow).plus(JAW, 0.1 * beat);
            case CLUB -> p.plus(CURL, 0.45 * slow);
            case PINCER -> p.plus(WORK, 0.45 * beat);
            case HACKLE -> p.plus(CURL, 0.3 * slow).plus(YAW, 0.08 * slow);
            case CREST -> p.plus(HEAD, 0.07 * beat).plus(YAW, 0.15 * slow);
            case SAC, VENT -> p.plus(FLARE, 0.2 * slow);
            case QUILL -> p.plus(FLARE, 0.12 * beat);
            case HORN -> p.plus(HEAD, 0.05 * beat);
            case TRUNK -> p.plus(WORK, 0.2 * slow);
            // It scrapes now and then, not all the time.
            case TUSK, HUMP -> p.with(PAW, Math.max(0, Math.min(1, 3 * Math.sin(2 * Math.PI * 0.2 * t)))).plus(HEAD, 0.05 * beat);
            default -> p;
        };
        return fidgeting(p).to(kit.strikes().get(0).charge.plus(kit.accent().holds.with(SPIN, 0), 0.6).bolder(kit.bold()), run).key(run > 0.5 ? 0 : 1);
    }

    private FightPose sided(FightPose p) {
        return mirrored ? p.mirrored() : p;
    }

    private FightPose fidgeting(FightPose p) {
        if (fidget < 0) {
            if (--nextFidget > 0) return p;
            fidget = (int) (own(700 + fidgets) * FightGestures.FIDGETS.size());
            fidgetAt = 0;
        }
        FightGestures.Fidget f = FightGestures.FIDGETS.get(fidget);
        double at = ++fidgetAt / (20 * f.seconds());
        if (at >= 1) {
            fidget = -1;
            nextFidget = (int) (restless * (25 + 70 * own(900 + fidgets++)));
            return p;
        }
        double k = Math.sin(Math.PI * at);
        if (f.beats() > 0) k *= Math.cos(2 * Math.PI * f.beats() * at);
        return p.plus(own(1100 + fidgets) < 0.5 ? f.to() : f.to().mirrored(), k * kit.bold());
    }

    /** Held to a side: up, down on its elbows, or round to its left. */
    private static final FightPose HELD_HIGH = FightPose.of(LEAN, 0.16, HEAD, -0.4), HELD_LOW = FightPose.of(LEAN, -0.1, SINK, 0.12, HEAD, 0.4), HELD_LEFT = FightPose.of(SPIN, -30, YAW, -0.45, ROLL, -0.35);

    private FightPose guard(Side to) {
        FightPose p = guard();
        if (to == null) return p;
        p = p.with(YAW, p.get(YAW) * 0.2).with(SPIN, p.get(SPIN) * 0.2).with(ROLL, p.get(ROLL) * 0.3);
        return p.plus(switch (to) {
            case HIGH -> HELD_HIGH;
            case LOW -> HELD_LOW;
            case LEFT -> HELD_LEFT;
            case RIGHT -> HELD_LEFT.mirrored();
        }, kit.bold());
    }

    private FightPose guard() {
        return sided(kit.stance().guard.plus(FightGestures.GUARDS.get(guards), 1.25)).bolder(kit.bold()).key(2);
    }

    /** A hit throws it, unless it is making a blow: that goes on as it was, for whoever has to dodge it. */
    private void flinch(int hurtTime, Phase phase, boolean ready) {
        if (hurtTime > wasHurt && ready) {
            felt = 0;
            hits++;
        }
        wasHurt = hurtTime;
        if (phase == Phase.TELL || after >= 0) felt = -1;
        if (felt < 0) return;
        FightPose h = FightGestures.HITS.get((int) (own(1300 + hits) * FightGestures.HITS.size()));
        double k = felt < 2 ? 0.7 * (felt + 1) / 2 : 0.7 * (1 - (felt - 1) / (double) (FELT - 1));
        now = now.plus(own(1500 + hits) < 0.5 ? h : h.mirrored(), k - (felt == 0 ? 0 : left(felt)));
        if (++felt >= FELT) felt = -1;
    }

    /** What is still there of a hit from the tick before, since a pose is only eased back a third of the way in one. */
    private static double left(int felt) {
        double before = felt - 1 < 2 ? 0.7 * felt / 2 : 0.7 * (1 - (felt - 2) / (double) (FELT - 1));
        return before * 0.65;
    }

    private FightPose cheering() {
        FightGestures.Cheer c = FightGestures.CHEERS.get(cheers);
        double k = 0.5 - 0.5 * Math.cos(2 * Math.PI * c.pace() * quick * ticks / 20.0 + own(12) * 6);
        return sided(c.down().to(c.up(), smooth(k))).bolder(kit.bold()).with(ON, 1).key(1);
    }

    private void fall() {
        reel = prevReel = 0;
        if (fallen == 0) {
            unwind();
            from = now;
        }
        fallen++;
        FightGestures.Fall f = FightGestures.FALLS.get((int) (own(13 + hits) * FightGestures.FALLS.size()));
        FightPose by = f.by().with(ON, 1), to = f.to().with(ON, 1);
        if (own(14 + hits) < 0.5) {
            by = by.mirrored();
            to = to.mirrored();
        }
        double k = Math.min(1, fallen / (double) FALLS);
        now = k < 0.4 ? from.to(by, smooth(k / 0.4)) : by.to(to, Math.pow((k - 0.4) / 0.6, 1.7));
        now = now.key(0);
    }

    // ---- far off --------------------------------------------------------------------------------------------------

    /** 1 ready, 2 on guard, and from there three for each blow: wound up, landing, following through. */
    private int key(int beat) {
        return 3 + blow.index() * 3 + beat - 1;
    }

    /** The one pose drawn for a key by everyone far off who looks alike. */
    static FightPose shared(FightStyle.Kit kit, int key) {
        if (kit == null || key <= 0) return FightPose.NONE;
        if (key <= 2) return (key == 1 ? kit.stance().ready : kit.stance().guard).bolder(kit.bold());
        for (boolean shoots : new boolean[]{false, true}) for (FightBlow b : kit.knows(shoots)) {
            if (b.index() != (key - 3) / 3) continue;
            FightPose p = switch ((key - 3) % 3) {
                case 0 -> b.coil();
                case 1 -> b.hit();
                default -> b.follow();
            };
            return p.bolder(kit.bold());
        }
        return FightPose.NONE;
    }

    FightPose pose(float pt) {
        FightPose p = prev == now ? now : prev.to(now, pt);
        return reel == 0 && prevReel == 0 ? p : p.plus(mirrored ? REEL.mirrored() : REEL, prevReel + (reel - prevReel) * pt);
    }

    FightStyle.Kit kit() {
        return kit;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
