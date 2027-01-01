package dev.primordia.core.editor;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.OrganSeat;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The editor's no-clipping switch: keeps the part being edited out of the body and out of the other parts. A dragged part
 * goes where the mouse is if there is room, and else slides along what is in its way; one that is sized or turned goes as
 * far as it can. A part that already lies in something may stay there or come out, never go deeper, so nothing is ever
 * stuck. One of these serves one edit of one part: what the other parts are doing is looked at once. Pure maths, so it is
 * unit tested.
 */
public final class NoClip {
    private static final double PX = 1 / 16.0;
    /** How near the best spot a slide comes, in blocks. */
    private static final double FINE = PX / 8;
    /** The grid on which other clear spots round the mouse are looked for, and how far off, in blocks. */
    private static final double GRID = 1.5 * PX, FAR = 1.6;
    /** The most places looked at in one go, for each of the two ways of looking; what is left is for the next frame. */
    private final int slides, hops;
    /** And how long one go may take, in nanoseconds: a drag stays smooth on a slow computer, and gets there a few frames later. */
    private static final long GO = 6_000_000;
    private long began;

    private boolean spent(int from, int most) { return looked - from >= most || looked > from && System.nanoTime() - began > GO; }


    private final Genome g;
    private final PartLookup parts;
    private final CreatureRig rig;
    private final CreatureLook look;
    private final int part;
    private final PartSlot slot;
    private final boolean leg, arm, organ;
    /** The creature without the part's own copies: standing, then in each moment of a stride. */
    private final Clearance.Scene[] rest = new Clearance.Scene[1 + Clearance.WALK.size()];
    private final CreatureRig.Pose[] poses = new CreatureRig.Pose[rest.length];
    /** The legs and arms in each moment of a stride, where they pass a body that stands still: for a part that only rides along. */
    private final List<List<Clearance.Copy>> passing = new ArrayList<>();

    /** How deep the part lies in the body (0), its twin (1) and each other part (2 on), standing and walking. */
    private record Depth(double[] still, double[] walking) {}

    private PartPlacement now;
    private Depth nowDepth;
    private int looked;

    /** @param look the drawn look of {@code g}, whose parts and body this uses */
    public NoClip(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, int part) {
        this.g = g;
        this.parts = parts;
        this.rig = rig;
        this.look = look;
        this.part = part;
        this.now = g.parts().get(part);
        this.slot = parts.get(now.partId()).map(PartDefinition::slot).orElse(null);
        this.leg = slot != null && slot.is(PartSlot.LEG);
        this.arm = slot != null && slot.is(PartSlot.ARM);
        this.organ = look.organ(part);
        boolean slow = leg || arm || organ || slot != null && (slot.is(PartSlot.WING) || slot.is(PartSlot.BODY)); // many boxes, laid over the back, or looked at in each moment of a stride
        this.slides = slow ? 10 : 24;
        this.hops = slow ? 7 : 14;
        for (int k = 0; k < rest.length; k++) {
            poses[k] = rig.pose(motion(k), CreatureRig.FLAT, look.lift());
            rest[k] = Clearance.scene(g, parts, rig, look, motion(k));
            rest[k].copies.removeIf(c -> c.part == part || c.organ && look.grewOn(c.part) == part); // what grows on it goes with it
            if (k == 0) continue;
            Vec3 by = Clearance.back(poses[0]).sub(Clearance.back(poses[k]));
            List<Clearance.Copy> limbs = new ArrayList<>();
            for (Clearance.Copy c : rest[k].copies) if (c.limb() || c.organ) limbs.add(c.by(by));
            passing.add(limbs);
        }
        this.nowDepth = depth(now, null);
    }

    private static CreatureRig.Motion motion(int k) { return k == 0 ? Clearance.REST : Clearance.WALK.get(k - 1); }

    /** Where the part is now. */
    public PartPlacement now() { return now; }

    /** How many places have been looked at (tests). */
    int looked() { return looked; }

    /** Whether the part could be there without lying deeper in anything than a graze, or than it does now. */
    public boolean clear(PartPlacement p) {
        if (p.equals(now) && !homeless) return true;
        lastDepth = depth(p, nowDepth);
        last = p;
        return lastDepth != null;
    }

    private PartPlacement last;
    private Depth lastDepth;
    /** The part has only just been put on and has no place yet, so what it lies in where it is gives it no leave to lie in anything. */
    private boolean homeless;

    /** For a part that is new to the body: it goes only where it is quite clear. */
    public NoClip fresh() {
        homeless = true;
        nowDepth = new Depth(new double[nowDepth.still.length], new double[nowDepth.still.length]);
        return this;
    }

    /** Whether a new part has found no clear place so far. */
    public boolean homeless() { return homeless; }

    /** What is in the way of the last place asked for that wasn't clear. */
    public static final int NOTHING = -2, BODY = -1, TWIN = -3;
    private int against = NOTHING;

    /** What kept the part from where it was last asked to go: a part's index, {@link #BODY}, {@link #TWIN}, or {@link #NOTHING} if it went there. */
    public int against() { return against; }

    /** Asks for the place the player wants, and notes what is in the way there. */
    private boolean wanted(PartPlacement p) {
        blocked = NOTHING;
        boolean clear = clear(p);
        against = clear ? NOTHING : blocked;
        return clear;
    }

    private int blocked = NOTHING;

    /** The part has been put somewhere: from here on it may lie no deeper than there. */
    private PartPlacement put(PartPlacement p) {
        if (p == last ? lastDepth == null : !clear(p)) return now;
        if (p == last) nowDepth = lastDepth;
        homeless = false;
        return now = p;
    }

    /** How deep the part would lie, or null as soon as it is deeper somewhere than it may be. */
    private Depth depth(PartPlacement p, Depth most) {
        looked++;
        Genome h = GenomeEdits.setPart(g, part, p);
        int n = 2 + g.parts().size();
        Depth d = new Depth(new double[n], new double[n]);
        if (leg) {
            // A leg moved lifts the body, and the other legs with it: they are looked at anew, and the rest goes along with the back.
            CreatureRig r = new CreatureRig(h, parts);
            CreatureLook tried = look.tried(h, -1);
            tried.stand(parts, r);
            for (int k = 0; k < rest.length; k++) {
                CreatureRig.Pose pose = r.pose(motion(k), CreatureRig.FLAT, look.lift());
                Clearance.Scene all = Clearance.scene(h, parts, r, tried, pose, motion(k), Clearance.Scene.LEGS);
                List<Clearance.Copy> mine = new ArrayList<>(), others = new ArrayList<>();
                for (Clearance.Copy c : all.copies) (c.part == part ? mine : others).add(c);
                if (!into(d, most, k, all, mine, others, false)) return null;
                others.clear();
                for (Clearance.Copy c : rest[k].copies) if (!c.slot.is(PartSlot.LEG)) others.add(c);
                Vec3 by = Clearance.back(poses[k]).sub(Clearance.back(pose));
                List<Clearance.Copy> there = new ArrayList<>();
                for (Clearance.Copy c : mine) there.add(c.by(by));
                if (!into(d, most, k, rest[k], there, others, true)) return null;
            }
            return d;
        }
        CreatureLook[] atRest = new CreatureLook[1];
        for (int k = 0; k < (arm || organ ? rest.length : 1); k++) {
            Clearance.Scene own = Clearance.one(h, parts, rig, look, poses[k], motion(k), part, rest[k], atRest);
            if (!into(d, most, k, own, own.copies, rest[k].copies, false)) return null;
            if (!arm && !organ) for (List<Clearance.Copy> limbs : passing) if (!into(d, most, 1, own, own.copies, limbs, true)) return null;
        }
        return d;
    }

    /** Notes how deep copies of the part lie in the others, and, unless {@code apart}, in the body and each other. */
    private boolean into(Depth d, Depth most, int k, Clearance.Scene s, List<Clearance.Copy> mine, List<Clearance.Copy> others, boolean apart) {
        double[] to = k == 0 ? d.still : d.walking;
        for (int i = 0; i < mine.size(); i++) {
            Clearance.Copy a = mine.get(i);
            if (!apart) {
                to[0] = Math.max(to[0], s.sunk(a));
                if (over(to, 0, most, k, k == 0 ? Clearance.SUNK : Clearance.STRIDE)) return false;
                for (int j = i + 1; j < mine.size(); j++) if (Clearance.apart(a, mine.get(j))) {
                    to[1] = Math.max(to[1], s.crossed(a, mine.get(j)));
                    if (over(to, 1, most, k, Clearance.limit(a, mine.get(j), k > 0))) return false;
                }
            }
            for (Clearance.Copy b : others) {
                to[2 + b.part] = Math.max(to[2 + b.part], s.crossed(a, b));
                if (over(to, 2 + b.part, most, k, Clearance.limit(a, b, k > 0))) return false;
            }
        }
        return true;
    }

    private boolean over(double[] at, int i, Depth most, int k, double limit) {
        if (most == null || at[i] <= Math.max(limit, (k == 0 ? most.still : most.walking)[i] + 1e-6)) return false;
        blocked = i == 0 ? BODY : i == 1 ? TWIN : i - 2;
        return true;
    }

    // ---- dragging ---------------------------------------------------------------------------------------------------

    /** What a drag to a spot would do with the part. The two numbers are in blocks across the view, from where the drag began. */
    public interface Spot { PartPlacement at(double x, double y); }

    /** Where the mouse would have to be for the part to be where it is. */
    private double atX, atY, askedX = Double.NaN, askedY;
    /** Whether spots on the grid are clear, as far as that has been looked at. */
    private final Map<Long, Boolean> grid = new HashMap<>();
    /** The spots of the grid that are clear with hardly any room round them. */
    private final java.util.Set<Long> gaps = new java.util.HashSet<>();
    private boolean more;
    /** The last move left the part short of the mouse. */
    private boolean held;
    /** For how many frames the mouse has been where it is, and how many make a rest. */
    private int waited;
    private static final int REST = 5;

    /** Whether there is some room round a spot too, on two of its four sides at least. */
    private boolean roomy(double x, double y, Spot spot) {
        int n = 0;
        for (int k = 0; k < 4 && n < 2; k++) if (clear(spot.at(x + (k == 0 ? PX : k == 1 ? -PX : 0), y + (k == 2 ? PX : k == 3 ? -PX : 0)))) n++;
        return n >= 2;
    }

    /** Whether the last {@link #drag} ran out of time: asked again for the same spot, it goes on from there. */
    public boolean more() { return more; }

    /** How far one placement is from another on the body, in blocks. */
    private double far(PartPlacement a, PartPlacement b) {
        double turn = Math.abs(((b.angleDeg() - a.angleDeg()) % 360 + 540) % 360 - 180);
        return Math.hypot((a.seg() - b.seg()) * g.spineLength(), Math.toRadians(turn) * rig.radiusAt((a.seg() + b.seg()) / 2)) + a.offset().distanceTo(b.offset()) * (organ ? OrganSeat.REACH : 1);
    }

    /**
     * Moves the part toward the mouse at ({@code x}, {@code y}).
     *
     * @param snapped where the guides would put it, or null for no guides: if there is room there it goes there
     */
    public PartPlacement drag(double x, double y, Spot spot, PartPlacement snapped) {
        boolean same = x == askedX && y == askedY;
        if (same && !more) return now;
        if (!same) {
            again = 0;
            slid = false;
        }
        more = false;
        began = System.nanoTime();
        if (snapped != null && clear(snapped)) {
            held = false;
            against = NOTHING;
            atX = askedX = x;
            atY = askedY = y;
            return put(snapped);
        }
        askedX = x;
        askedY = y;
        waited = same ? waited + 1 : 0;
        PartPlacement here = spot.at(x, y);
        // A gap it only just fits in isn't jumped into while the mouse passes over it, only once it rests there.
        boolean fits = wanted(here), jump = fits && held && !leg && far(now, here) > 3 * PX;
        if (jump && waited < REST && !roomy(x, y, spot)) {
            fits = false;
            more = true;
        }
        held = !fits;
        if (fits) {
            atX = x;
            atY = y;
            return put(here);
        }
        if (leg) return along(here);
        if (!slid) slide(x, y, spot);
        // Past the middle of what is in the way there may be room on its other side.
        double left = far(now, here);
        double[] over = left < 3 * PX ? null : hop(x, y, here, 0.7 * left, spot);
        if (over == null && left >= 3 * PX && waited < REST) more = true; // looked at more closely once the mouse rests
        if (over != null) {
            atX = over[0];
            atY = over[1];
            put(spot.at(atX, atY));
            again = 0;
            slide(x, y, spot);
        }
        return now;
    }

    /** A leg only goes along the body: the nearest place on it that is clear, on whichever side of what is in the way. */
    private PartPlacement along(PartPlacement wish) {
        double step = PX / Math.max(0.3, g.spineLength()), best = Double.NaN;
        long at = Math.round(wish.seg() / step);
        int from = looked;
        search:
        for (int far = 0; far * step <= 1; far++) for (int way = 1; way >= -1; way -= 2) {
            double seg = clamp((at + way * far) * step), before = (at + way * (far - 1)) * step; // both ends of the body are looked at too
            if (far > 0 && (before <= 0 && way < 0 || before >= 1 && way > 0) || way < 0 && far == 0) continue;
            if (Math.abs(seg - wish.seg()) >= Math.abs(now.seg() - wish.seg())) break search;
            Boolean known = grid.get(at + way * far);
            if (known == null) {
                if (spent(from, hops)) {
                    more = true;
                    return now;
                }
                grid.put(at + way * far, known = clear(GenomeEdits.withSeg(wish, seg)));
            }
            if (known) {
                best = seg;
                break search;
            }
        }
        double clear = Double.isNaN(best) ? now.seg() : best, not = wish.seg();
        for (int k = 0; k < 6 && Math.abs(not - clear) > step / 8; k++) {
            double mid = (clear + not) / 2;
            if (clear(GenomeEdits.withSeg(wish, mid))) clear = mid;
            else not = mid;
        }
        return clear == now.seg() ? now : put(GenomeEdits.withSeg(wish, clear));
    }

    /** The step a slide that ran out of time goes on with, or 0. */
    private double again;
    /** It has slid as far toward the mouse as it can. */
    private boolean slid;

    /** From where the part is, as near the mouse as it gets without ever going away from it. */
    private void slide(double x, double y, Spot spot) {
        double step = again > 0 ? again : Math.hypot(x - atX, y - atY);
        again = 0;
        int from = looked;
        while (step >= FINE) {
            if (spent(from, slides)) {
                more = true;
                again = step;
                return;
            }
            double dx = x - atX, dy = y - atY, left = Math.hypot(dx, dy);
            if (left < FINE) break;
            step = Math.min(step, left);
            boolean went = false;
            for (int k = 0; k < 5 && !went; k++) {
                double turn = Math.toRadians(new double[]{0, 35, -35, 70, -70}[k]), go = step * Math.cos(turn);
                double c = Math.cos(turn) / left, s = Math.sin(turn) / left;
                double nx = atX + go * (dx * c - dy * s), ny = atY + go * (dx * s + dy * c);
                PartPlacement p = spot.at(nx, ny);
                if (!clear(p)) continue;
                put(p);
                atX = nx;
                atY = ny;
                went = true;
            }
            if (!went) step /= 2;
        }
        slid = true;
    }

    /** The nearest clear spot to the mouse on the grid that puts the part nearer than {@code within} to where it is wanted, or null. */
    private double[] hop(double x, double y, PartPlacement wish, double within, Spot spot) {
        double off = Math.min(FAR, Math.max(within, Math.hypot(x - atX, y - atY)));
        long cx = Math.round(x / GRID), cy = Math.round(y / GRID);
        int reach = (int) Math.ceil(off / GRID);
        List<long[]> order = new ArrayList<>();
        for (long i = cx - reach; i <= cx + reach; i++) for (long j = cy - reach; j <= cy + reach; j++)
            if (Math.hypot(i * GRID - x, j * GRID - y) < off) order.add(new long[]{i, j});
        order.sort(java.util.Comparator.comparingDouble(q -> Math.hypot(q[0] * GRID - x, q[1] * GRID - y)));
        int from = looked;
        double[] tight = null;
        for (long[] q : order) {
            long key = q[0] << 32 ^ q[1] & 0xFFFFFFFFL;
            Boolean known = grid.get(key);
            if (known != null && !known && !(tight == null && gaps.contains(key))) continue;
            PartPlacement p = spot.at(q[0] * GRID, q[1] * GRID);
            if (far(p, wish) >= within) continue;
            if (known == null && spent(from, hops)) {
                more = true;
                return null;
            }
            boolean clear = clear(p), roomy = clear && roomy(q[0] * GRID, q[1] * GRID, spot);
            grid.put(key, roomy);
            if (roomy) return new double[]{q[0] * GRID, q[1] * GRID};
            if (!clear) continue;
            gaps.add(key);
            if (tight == null) tight = new double[]{q[0] * GRID, q[1] * GRID};
        }
        // A gap it only just fits in will do, once the mouse rests.
        if (tight != null && waited < REST) more = true;
        return waited < REST ? null : tight != null ? tight : comb(x, y, wish, within, off, spot);
    }

    /** With the mouse at rest and nothing on the grid, the narrow gaps between its spots. */
    private double[] comb(double x, double y, PartPlacement wish, double within, double off, Spot spot) {
        double step = GRID / 2;
        long cx = Math.round(x / step), cy = Math.round(y / step);
        int reach = (int) Math.ceil(off / step), from = looked;
        List<long[]> order = new ArrayList<>();
        for (long i = cx - reach; i <= cx + reach; i++) for (long j = cy - reach; j <= cy + reach; j++)
            if (((i | j) & 1) != 0 && Math.hypot(i * step - x, j * step - y) < off) order.add(new long[]{i, j});
        order.sort(java.util.Comparator.comparingDouble(q -> Math.hypot(q[0] * step - x, q[1] * step - y)));
        for (long[] q : order) {
            long key = q[0] << 32 ^ q[1] & 0xFFFFFFFFL;
            if (shut.contains(key)) continue;
            PartPlacement p = spot.at(q[0] * step, q[1] * step);
            if (far(p, wish) >= within) continue;
            if (spent(from, hops)) {
                more = true;
                return null;
            }
            if (clear(p)) return new double[]{q[0] * step, q[1] * step};
            shut.add(key);
        }
        return null;
    }

    /** The spots between those of the grid that aren't clear. */
    private final java.util.Set<Long> shut = new java.util.HashSet<>();

    // ---- sizing, turning and sliders -----------------------------------------------------------------------------------

    /** As far as the part can go from what it is to {@code asked}: all the way if there is room there, whatever is between. */
    public PartPlacement toward(PartPlacement asked) {
        if (wanted(asked)) return put(asked);
        PartPlacement from = now;
        double lo = 0, hi = 1;
        for (int k = 15; k > 0; k--) {
            if (clear(between(from, asked, k / 16.0))) {
                lo = k / 16.0;
                break;
            }
            hi = k / 16.0;
        }
        for (int k = 0; k < 5; k++) {
            double mid = (lo + hi) / 2;
            if (clear(between(from, asked, mid))) lo = mid;
            else hi = mid;
        }
        return lo == 0 ? now : put(between(from, asked, lo));
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    /** Part of the way from one placement to another, the shorter way round the body. */
    static PartPlacement between(PartPlacement a, PartPlacement b, double t) {
        double turn = ((b.angleDeg() - a.angleDeg()) % 360 + 540) % 360 - 180;
        double angle = ((a.angleDeg() + turn * t) % 360 + 360) % 360;
        PartShape s = a.shape(), e = b.shape();
        Vec3 o = a.offset().scale(1 - t).add(b.offset().scale(t));
        PartPlacement p = new PartPlacement(b.partId(), mix(a.seg(), b.seg(), t), angle, b.offset(), mix(a.scale(), b.scale(), t), b.mirror(), e);
        if (!s.equals(e)) p = p.withShape(new PartShape(mix(s.length(), e.length(), t), mix(s.width(), e.width(), t), mix(s.bend(), e.bend(), t),
                mix(s.pitch(), e.pitch(), t), mix(s.yaw(), e.yaw(), t), mix(s.roll(), e.roll(), t)));
        return a.offset().equals(b.offset()) ? p : p.withOffset(o);
    }

    // ---- finding room --------------------------------------------------------------------------------------------------

    /** How far a part may be moved to find it room, along the body and round it, in blocks. */
    private static final double NEAR = 0.75;
    private static final int TRIES = 260;

    /** How much too deep the part lies in whatever it lies deepest in: 0 when it is clear of everything. */
    public double trouble(PartPlacement p) { return clearOf(p) ? 0 : excess(depth(p, null)); }

    private boolean clearOf(PartPlacement p) {
        int n = 2 + g.parts().size();
        return depth(p, new Depth(new double[n], new double[n])) != null;
    }

    private double excess(Depth d) {
        double most = 0;
        for (int i = 0; i < d.still.length; i++) {
            PartSlot other = i < 2 ? null : parts.get(g.parts().get(i - 2).partId()).map(PartDefinition::slot).orElse(null);
            boolean faces = other != null && face(other) && slot != null && face(slot);
            most = Math.max(most, Math.max(d.still[i] - (faces ? Clearance.FACE : i == 0 ? Clearance.SUNK : Clearance.GRAZE), d.walking[i] - (faces ? Clearance.FACE : Clearance.STRIDE)));
        }
        return Math.max(1e-6, most);
    }

    private static boolean face(PartSlot s) { return s.is(PartSlot.EYES) || s.is(PartSlot.MOUTH); }

    /**
     * Finds the part room: the nearest spot to {@code wish} where it is clear of everything, a little smaller if there is none at its
     * size, or else the best there is. It leaves a part that is clear where it is.
     */
    public PartPlacement settle(PartPlacement wish) {
        PartPlacement best = wish;
        double least = trouble(wish);
        if (least > 0 && slot != null) {
            int from = looked;
            search:
            for (double size : new double[]{1, 0.85, 0.7, 0.55}) {
                for (PartPlacement p : about(size == 1 ? wish : GenomeEdits.withScale(wish, wish.scale() * size))) {
                    if (looked - from > TRIES * (size == 1 ? 1 : 1.35)) break;
                    if (clearOf(p)) {
                        best = p;
                        least = 0;
                        break search;
                    }
                }
            }
            if (least > 0) { // no room anywhere near: at least out of the worst of it
                for (PartPlacement p : about(wish)) {
                    if (looked - from > 2 * TRIES) break;
                    double t = excess(depth(p, null));
                    if (t < least - 0.02) {
                        least = t;
                        best = p;
                    }
                }
            }
        }
        now = best;
        nowDepth = depth(best, null);
        homeless = false;
        return best;
    }

    /** The places round a placement that it could go to, the nearest first. */
    private List<PartPlacement> about(PartPlacement p) {
        record At(PartPlacement p, double far) {}
        List<At> all = new ArrayList<>();
        CreatureLook.Hold hold = hold();
        double len = Math.max(0.3, g.spineLength()), r = Math.max(0.15, rig.radiusAt(p.seg()));
        if (hold == CreatureLook.Hold.FIXED) return List.of(p);
        if (hold == CreatureLook.Hold.SOCKET) {
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
                if (slot.is(PartSlot.MOUTH) && i != 0) continue;
                double a = i * PX, b = j * PX;
                Vec3 by = slot.is(PartSlot.ARM) ? new Vec3(0, b, a) : new Vec3(a, b, 0);
                all.add(new At(PartDrag.withOffset(p, p.offset().add(by)), Math.hypot(a, b)));
            }
        } else {
            boolean middle = !p.mirror() && (p.angleDeg() == 0 || p.angleDeg() == 180);
            double side = p.angleDeg() > 180 ? -1 : 1, angle = p.angleDeg() > 180 ? 360 - p.angleDeg() : p.angleDeg();
            int round = middle || leg ? 0 : 9;
            for (int i = -(int) Math.ceil(NEAR / PX); i <= NEAR / PX; i++) {
                double seg = p.seg() + i * PX / len;
                if (seg < 0 || seg > 1) continue;
                for (int j = -round; j <= round; j++) {
                    double a = angle + 7.5 * j;
                    if (round > 0 && (a < 8 || a > 172)) continue;
                    double far = Math.hypot(i * PX, Math.toRadians(7.5 * j) * r);
                    // A part stays on the head, or off it, if it can.
                    if ((p.seg() >= 0.8) != (seg >= 0.8)) far += 0.35;
                    if (far > NEAR) continue;
                    all.add(new At(GenomeEdits.withAngle(GenomeEdits.withSeg(p, seg), side < 0 ? 360 - a : a), far));
                }
            }
        }
        all.sort(java.util.Comparator.comparingDouble(At::far));
        return all.stream().map(At::p).toList();
    }

    private CreatureLook.Hold hold;

    private CreatureLook.Hold hold() {
        if (hold == null) hold = PartDrag.hold(dev.primordia.core.anim.BodyMesher.built(g, parts, rig, rig.pose(Clearance.REST, CreatureRig.FLAT, look.lift()), Clearance.REST, 0,
                look.tried(g, part), dev.primordia.core.look.FaceInput.NONE), part);
        return hold;
    }

    // ---- a creature that has parts in each other already ------------------------------------------------------------------

    /** Which of two parts makes way: the ones that are easily moved first, and what the creature stands, eats and sees with last. */
    private static int gives(PartSlot s) {
        return switch (s.kind()) {
            case DETAIL -> 0;
            case FIN -> 1;
            case BODY -> 2;
            case WING -> 3;
            case ARM -> 4;
            case LEG -> 5;
            case EYES -> 6;
            case MOUTH -> 7;
        };
    }

    /**
     * The same creature with the parts that lie in something moved clear, each to the nearest room there is. What has no room anywhere near
     * comes out as far as it can. Only ever asked for by the player.
     */
    public static Genome untangle(Genome g, PartLookup parts, CreatureLook look) {
        java.util.Set<Long> gaveUp = new java.util.HashSet<>();
        for (int step = 0; step < 24; step++) {
            CreatureRig rig = new CreatureRig(g, parts);
            CreatureLook on = look.tried(g, -1);
            on.stand(parts, rig);
            Clearance.Clash worst = null;
            for (Clearance.Clash c : Clearance.clashes(g, parts, rig, on)) if (!gaveUp.contains(key(c))) {
                worst = c;
                break;
            }
            if (worst == null) return g;
            List<Integer> movers = new ArrayList<>();
            movers.add(worst.part());
            if (worst.other() >= 0 && worst.other() != worst.part()) movers.add(worst.other());
            Genome of = g;
            movers.sort(java.util.Comparator.comparingInt(i -> parts.get(of.parts().get(i).partId()).map(d -> gives(d.slot())).orElse(9)));
            boolean helped = false;
            for (int i : movers) {
                NoClip room = new NoClip(g, parts, rig, on, i);
                PartPlacement was = g.parts().get(i);
                double before = room.trouble(was);
                PartPlacement to = room.settle(was);
                if (to.equals(was) || room.trouble(to) > before - 0.02) continue;
                g = GenomeEdits.setPart(g, i, to);
                helped = true;
                break;
            }
            if (!helped) gaveUp.add(key(worst));
        }
        return g;
    }

    private static long key(Clearance.Clash c) { return (long) c.part() << 32 | c.other() + 1L; }
}
