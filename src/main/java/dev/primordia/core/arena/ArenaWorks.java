package dev.primordia.core.arena;

import dev.primordia.core.arena.ThingRule.Touch;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The things of one arena at work while a fight goes on in it (docs/arenas.md): what state each is in, what sets it off and whom it takes.
 * It knows no game classes. Whoever runs the arena tells it once a tick who is where, passes on what touches a thing, and does what
 * {@link Out} asks for. Heights and places are the plan's own.
 */
public final class ArenaWorks {
    /** How far a thing that goes one way reaches, in blocks, and how far to each side of that. A log on its ropes swings {@code SWING} both ways. */
    public static final double LINE = 24, HALF_WIDE = 2.2, SWING = 8;
    /** How far a blow may land from a thing's middle and still be one to it, past its {@link #grip}. */
    private static final double NEAR = 1.5;
    /** How many blows running into something is worth. */
    private static final int RAM = 3;
    /** How far bees go for somebody. */
    private static final double BEES = 18;
    /** How far the flash of a crystal blinds. */
    private static final double FLASH = 14;

    public enum State { /** Can be used. */ READY, /** About to strike. */ WARNING, /** At work. */ ACTING, /** Used, and not back yet. */ RESTING, /** Used up. */ SPENT }

    /**
     * Somebody in the arena.
     *
     * @param wide     half as wide as they are, in blocks
     * @param charging whether they run hard enough to ram something
     * @param dug      whether they are under the ground
     */
    public record Body(int id, boolean apex, double x, double y, double z, double wide, boolean charging, boolean crouching, boolean dug) {}

    /** What the arena does with it. {@code by} is whoever set the thing off, or -1 for nobody. */
    public interface Out {
        /** A thing changed: its blocks, its sound and what is seen of it. */
        void state(int thing, ArenaThing what, State now);

        /** It strikes somebody. The caps on what an apex can lose to things are the caller's. */
        void strike(int thing, ArenaThing what, Body who, int by);

        /** Somebody is in it this tick. */
        void zone(int thing, ArenaThing what, ThingRule.Zone zone, Body who);
    }

    private final List<ArenaThing> things = new ArrayList<>();
    private final State[] state;
    private final int[] left, hits, by;
    /** Who was in each thing the tick before, so that only stepping into it counts. */
    private final List<Set<Integer>> in = new ArrayList<>(), ran = new ArrayList<>();
    private boolean begun;

    /** @param players how many go in: things that need a larger group are used up from the start */
    public ArenaWorks(List<ArenaThing> things, int players) {
        this.things.addAll(things);
        int n = things.size();
        state = new State[n];
        left = new int[n];
        hits = new int[n];
        by = new int[n];
        for (int i = 0; i < n; i++) {
            ThingRule r = ThingRule.of(things.get(i).kind());
            state[i] = !things.get(i).ready(players) ? State.SPENT : r.clock() ? State.RESTING : State.READY;
            left[i] = r.clock() ? r.rest() : 0;
            by[i] = -1;
            in.add(new HashSet<>());
            ran.add(new HashSet<>());
        }
    }

    public List<ArenaThing> things() { return Collections.unmodifiableList(things); }

    /** A thing goes elsewhere or is turned, as a barrel that rolls or a bale that is pushed. */
    public void move(int thing, int x, int y, int z, int turn) {
        ArenaThing t = things.get(thing);
        things.set(thing, new ArenaThing(t.kind(), x, y, z, t.reach(), Math.floorMod(turn, 360), t.from()));
    }

    /** Whether it would take somebody who stays where they are, if it were set off now. */
    public boolean wouldTake(int thing, Body who) {
        ThingRule r = ThingRule.of(things.get(thing).kind());
        return state[thing] == State.READY && switch (r.shape()) {
            case ROUND, UNDER, LINE, NEAREST -> !taken(thing, r, List.of(who)).isEmpty();
            default -> false;
        };
    }

    /** Somebody touches this very thing. Whether that did anything. */
    public boolean touch(Touch how, int thing, int who, Out out) {
        return state[thing] == State.READY && ThingRule.of(things.get(thing).kind()).by().contains(how) && set(thing, who, out);
    }

    public State state(int thing) { return state[thing]; }

    /** Who set a thing off the last time, or -1. */
    public int by(int thing) { return by[thing]; }

    /** Ticks until a warning, an act or a rest is over. */
    public int left(int thing) { return left[thing]; }

    // ---- what sets things off ----------------------------------------------------------------------------------------

    /** Somebody touched the thing at a spot, such as a block of it. Whether that did anything. */
    public boolean touch(Touch how, double x, double y, double z, int who, Out out) {
        int best = -1;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < things.size(); i++) {
            ArenaThing t = things.get(i);
            double off = Math.hypot(x - t.x(), z - t.z());
            if (state[i] != State.READY || !ThingRule.of(t.kind()).by().contains(how) || off > grip(t) + NEAR || off >= nearest || !level(t, y)) continue;
            best = i;
            nearest = off;
        }
        return best >= 0 && set(best, who, out);
    }

    /** A roar, a stamp or fire over some of the ground: everything that heeds it and lies within {@code far} of the spot. How many did. */
    public int over(Touch how, double x, double z, double far, int who, Out out) {
        int n = 0;
        for (int i = 0; i < things.size(); i++) {
            ArenaThing t = things.get(i);
            if (state[i] == State.READY && ThingRule.of(t.kind()).by().contains(how) && Math.hypot(x - t.x(), z - t.z()) <= far + t.reach() && set(i, who, out)) n++;
        }
        return n;
    }

    private boolean set(int i, int who, Out out) {
        ThingRule r = ThingRule.of(things.get(i).kind());
        by[i] = who;
        if (++hits[i] < r.hits()) return true;
        hits[i] = 0;
        to(i, State.WARNING, r.warn(), out);
        return true;
    }

    private void to(int i, State s, int ticks, Out out) {
        state[i] = s;
        left[i] = ticks;
        out.state(i, things.get(i), s);
    }

    // ---- a tick ------------------------------------------------------------------------------------------------------

    public void tick(List<Body> all, Out out) {
        if (!begun) for (int i = 0; i < things.size(); i++) if (state[i] == State.SPENT) out.state(i, things.get(i), State.SPENT);
        begun = true;
        for (int i = 0; i < things.size(); i++) {
            ArenaThing t = things.get(i);
            ThingRule r = ThingRule.of(t.kind());
            Set<Integer> now = new HashSet<>(), runs = new HashSet<>();
            for (Body b : all) if (within(t, b)) {
                now.add(b.id());
                if (b.charging()) runs.add(b.id());
            }
            if (state[i] == State.READY) step(i, r, all, now, out);
            in.set(i, now);
            ran.set(i, runs);
            if (state[i] != State.READY && state[i] != State.SPENT && left[i]-- <= 0) next(i, r, all, out);
            boolean on = r.zone() != null && switch (r.when()) {
                case READY -> state[i] == State.READY || state[i] == State.WARNING;
                case ACTING -> state[i] == State.ACTING;
                case SPENT -> state[i] == State.SPENT;
            };
            if (on) for (Body b : all) if (now.contains(b.id()) || everywhere(r.zone())) out.zone(i, t, r.zone(), b);
        }
    }

    /** Things that somebody sets off by where they are. */
    private void step(int i, ThingRule r, List<Body> all, Set<Integer> now, Out out) {
        for (Body b : all) {
            if (state[i] != State.READY) return;
            if (!now.contains(b.id())) continue;
            boolean came = !in.get(i).contains(b.id());
            boolean rams = r.by().contains(Touch.RAMMED) && b.charging() && !ran.get(i).contains(b.id());
            boolean steps = came && !b.dug() && (r.by().contains(Touch.ENTERED) || b.apex() && r.by().contains(Touch.WEIGHT));
            if (rams) hits[i] += RAM - 1; // a run at it is worth more than a bite
            if (rams || steps) set(i, b.id(), out);
        }
    }

    private void next(int i, ThingRule r, List<Body> all, Out out) {
        switch (state[i]) {
            case WARNING -> {
                for (Body b : taken(i, r, all)) out.strike(i, things.get(i), b, by[i]);
                if (r.act() > 0) to(i, State.ACTING, r.act(), out);
                else done(i, r, out);
            }
            case ACTING -> done(i, r, out);
            default -> { // it is back; one that comes by itself starts over
                if (r.clock()) to(i, State.WARNING, r.warn(), out);
                else to(i, State.READY, 0, out);
            }
        }
    }

    private void done(int i, ThingRule r, Out out) {
        if (r.rest() == ThingRule.ONCE) to(i, State.SPENT, 0, out);
        else to(i, State.RESTING, r.rest(), out);
    }

    private List<Body> taken(int i, ThingRule r, List<Body> all) {
        ArenaThing t = things.get(i);
        return switch (r.shape()) {
            case NONE -> List.of();
            case ROUND -> all.stream().filter(b -> !b.dug() && within(t, b) || r.by().equals(Set.of(Touch.RAMMED)) && b.id() == by[i]).toList(); // what is only rammed comes down on whoever did, however fast they were
            case UNDER -> all.stream().filter(b -> !b.dug() && off(t, b) <= t.reach() + b.wide() && b.y() <= t.y() + 3).toList();
            case LINE -> all.stream().filter(b -> !b.dug() && b.y() <= t.y() + 6 && along(t, b)).toList();
            case WHO -> all.stream().filter(b -> b.id() == by[i]).toList();
            case NEAREST -> all.stream().filter(b -> !b.dug() && off(t, b) <= BEES).min(Comparator.comparingDouble(b -> off(t, b))).stream().toList();
            case APEX -> all.stream().filter(b -> b.apex() && (r.zone() == ThingRule.Zone.HEAL || r.zone() == ThingRule.Zone.DRAIN || off(t, b) <= (t.kind() == ArenaThing.Kind.CRYSTAL ? FLASH : t.reach() + b.wide()))).toList();
            case DUG_IN -> all.stream().filter(b -> b.apex() && b.dug()).toList();
        };
    }

    /** Whether a zone is the whole arena's and not only its own spot's. */
    private static boolean everywhere(ThingRule.Zone z) { return z == ThingRule.Zone.FLOOD || z == ThingRule.Zone.DRAIN || z == ThingRule.Zone.LURE || z == ThingRule.Zone.HEAL; }

    /** Whether a height is one the thing takes hold at: a wind reaches far up, and the sails come down to the ground. */
    private static boolean level(ArenaThing t, double y) {
        double low = t.kind() == ArenaThing.Kind.WINDMILL ? t.reach() + 4 : 4;
        double high = ThingRule.of(t.kind()).zone() == ThingRule.Zone.LIFT || t.kind() == ArenaThing.Kind.AIR || t.kind() == ArenaThing.Kind.MAST ? 40 : 6;
        return y >= t.y() - low && y <= t.y() + high;
    }

    /** How near its middle somebody has to be to touch it. A mast's reach is how far it falls. */
    private static double grip(ArenaThing t) { return t.kind() == ArenaThing.Kind.MAST ? 1.5 : t.reach(); }

    private static double off(ArenaThing t, Body b) { return Math.hypot(b.x() - t.x(), b.z() - t.z()); }

    private static boolean within(ArenaThing t, Body b) { return off(t, b) <= grip(t) + b.wide() && level(t, b.y()); }

    /** Whether somebody is in the way of what goes along a thing's turn. A log on its ropes swings to both sides. */
    private static boolean along(ArenaThing t, Body b) {
        double a = Math.toRadians(t.turn()), dx = b.x() - t.x(), dz = b.z() - t.z(), far = -Math.sin(a) * dx + Math.cos(a) * dz, off = Math.abs(Math.cos(a) * dx + Math.sin(a) * dz);
        if (off > HALF_WIDE + b.wide()) return false;
        if (t.kind() == ArenaThing.Kind.LOG) return Math.abs(far) <= SWING + b.wide();
        return far >= -1 - b.wide() && far <= (t.kind() == ArenaThing.Kind.MAST ? t.reach() : LINE) + b.wide();
    }

    /** The way a thing throws or carries: flat and one block long. */
    public static double[] way(ArenaThing t) { return new double[]{-Math.sin(Math.toRadians(t.turn())), Math.cos(Math.toRadians(t.turn()))}; }

    /** Whether a thing hides somebody: those who crouch in it, and an apex always. */
    public static boolean hides(Body b) { return b.apex() || b.crouching(); }

    /** The thing nearest a spot that can be used now, such as for a companion that is sent to one, or -1. */
    public int nearest(double x, double z, double far, @Nullable Touch how) {
        int best = -1;
        double least = far;
        for (int i = 0; i < things.size(); i++) {
            ArenaThing t = things.get(i);
            double off = Math.hypot(x - t.x(), z - t.z());
            if (state[i] != State.READY || off > least || ThingRule.of(t.kind()).by().isEmpty() || how != null && !ThingRule.of(t.kind()).by().contains(how)) continue;
            best = i;
            least = off;
        }
        return best;
    }
}
