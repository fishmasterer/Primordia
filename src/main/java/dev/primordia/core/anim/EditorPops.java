package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.BodyKit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * How parts come and go in the creature editor: a new one springs out of the body with a puff of the creature's own colours, one
 * taken off drops to the ground and shrinks away, and another body bounces as a whole. It finds out what changed by comparing the
 * draft with the one before, so undo, redo and pasted designs do the same. It only changes what is drawn; what the mouse takes
 * hold of is where the part really is.
 */
public final class EditorPops {
    static final double POP = 0.55, DROP = 0.75, WHOLE = 0.5, PUFF = 0.6;
    /** Several parts at once come one after the other, this far apart. */
    private static final double APART = 0.05;
    private static final int PUFFS = 11;

    /** A part that was taken off: what it looked like, on which creature. */
    public static final class Dropped {
        private final Genome of;
        private final List<OrientedBox> boxes;
        private final Vec3 middle, push;
        private double at;

        private Dropped(Genome of, List<OrientedBox> boxes, double at) {
            this.of = of;
            this.boxes = boxes;
            this.at = at;
            middle = middle(boxes);
            Vec3 out = new Vec3(middle.x(), 0, middle.z());
            push = out.length() < 0.05 ? new Vec3(0.5, 0, 0) : out.normalize().scale(0.9);
        }

        public Genome of() { return of; }

        /** Where it is now: up a little, over, down to the ground, and gone. */
        public List<OrientedBox> boxes() {
            if (at <= 0) return boxes;
            double low = Double.MAX_VALUE;
            for (OrientedBox b : boxes) low = Math.min(low, b.center().y());
            double fall = Math.max(-Math.max(0, low - 0.05), 1.6 * at - 9 * at * at), left = 1 - smooth((at / DROP - 0.55) / 0.45);
            Vec3 to = middle.add(push.scale(at)).add(new Vec3(0, fall, 0)), side = push.normalize().cross(Vec3.UP).normalize();
            double turn = -2.6 * at;
            List<OrientedBox> out = new ArrayList<>();
            for (OrientedBox b : boxes) out.add(new OrientedBox(to.add(about(b.center().sub(middle), side, turn).scale(left)), about(b.ax(), side, turn), about(b.ay(), side, turn),
                    about(b.az(), side, turn), b.hx() * left, b.hy() * left, b.hz() * left, b.paint(), b.skin()));
            return out;
        }
    }

    /** One soft speck: where, half its width in blocks, its colour and how much of it is left. */
    public record Speck(Vec3 at, double half, int rgb, double alpha) {}

    private record Puff(Vec3 from, Vec3 way, double half, int rgb, double[] at) {}

    private Genome seen;
    /** Which parts are springing out, and for how long; below 0 they wait their turn. */
    private final Map<Integer, Double> pops = new TreeMap<>();
    /** Those whose puff has yet to come. */
    private final java.util.Set<Integer> fresh = new java.util.HashSet<>();
    private final List<Dropped> dropped = new ArrayList<>();
    private final List<Puff> puffs = new ArrayList<>();
    private double whole = -1;

    /** What came and what went between two drafts: places in the second and in the first. */
    record Change(List<Integer> came, List<Integer> went, boolean body) {}

    static Change between(Genome a, Genome b) {
        Map<String, int[]> count = new HashMap<>(); // parts and copies before, then after
        for (PartPlacement p : a.parts()) { int[] n = count.computeIfAbsent(p.partId(), k -> new int[4]); n[0]++; n[1] += p.instances(); }
        for (PartPlacement p : b.parts()) { int[] n = count.computeIfAbsent(p.partId(), k -> new int[4]); n[2]++; n[3] += p.instances(); }
        List<Integer> came = new ArrayList<>(), went = new ArrayList<>();
        count.forEach((id, n) -> {
            if (BodyKit.is(id)) return;
            // A pair split into two parts, or two joined into a pair, is still the same parts.
            if (n[2] > n[0] && n[3] > n[1]) came.addAll(odd(b, a, id, n[2] - n[0]));
            if (n[2] < n[0] && n[3] < n[1]) went.addAll(odd(a, b, id, n[0] - n[2]));
        });
        java.util.Collections.sort(came);
        java.util.Collections.sort(went);
        return new Change(came, went, !Objects.equals(dev.primordia.core.part.HomeBodies.body(a), dev.primordia.core.part.HomeBodies.body(b)));
    }

    /** The parts of a kind in {@code g} that {@code other} has no match for, the last ones first. */
    private static List<Integer> odd(Genome g, Genome other, String id, int many) {
        List<Integer> all = new ArrayList<>(), out = new ArrayList<>();
        for (int i = g.parts().size() - 1; i >= 0; i--) if (g.parts().get(i).partId().equals(id)) all.add(i);
        for (int i : all) if (out.size() < many && !other.parts().contains(g.parts().get(i))) out.add(i);
        for (int i : all) if (out.size() < many && !out.contains(i)) out.add(i);
        return out;
    }

    /**
     * Looks at the draft as it is now. Call it every frame.
     *
     * @param last how the draft before was last drawn, or null
     */
    public void see(Genome draft, BodyMesher.Built last) {
        Genome was = seen;
        seen = draft;
        if (was == null || was == draft || was.parts().equals(draft.parts())) return;
        Change c = between(was, draft);
        if (c.came.isEmpty() && c.went.isEmpty() && !c.body) return;
        // Those still coming out keep on, under the place they have now.
        Map<Integer, Double> before = new TreeMap<>(pops);
        java.util.Set<Integer> waiting = new java.util.HashSet<>(fresh);
        pops.clear();
        fresh.clear();
        before.forEach((i, at) -> {
            int to = i < was.parts().size() ? draft.parts().indexOf(was.parts().get(i)) : -1;
            if (to < 0) return;
            pops.put(to, at);
            if (waiting.contains(i)) fresh.add(to);
        });
        if (c.body) whole = 0;
        double wait = 0;
        for (int i : c.came) {
            pops.put(i, -wait);
            fresh.add(i);
            wait = Math.min(0.4, wait + APART);
        }
        wait = 0;
        if (last != null) for (int i : c.went) {
            List<OrientedBox> own = new ArrayList<>();
            for (int k = 0; k < last.boxes().size() && k < last.owners().size(); k++) if (last.owners().get(k) == i) own.add(last.boxes().get(k));
            // Each of a pair falls to its own side.
            List<OrientedBox> left = own.stream().filter(b -> b.center().x() < -0.02).toList(), rest = own.stream().filter(b -> b.center().x() >= -0.02).toList();
            for (var side : List.of(left, rest)) if (!side.isEmpty()) dropped.add(new Dropped(was, side, -wait));
            wait = Math.min(0.4, wait + APART);
        }
    }

    /** Forgets what is under way: the draft was put on whole, not edited. */
    public void clear(Genome draft) {
        seen = draft;
        pops.clear();
        fresh.clear();
        dropped.clear();
        puffs.clear();
        whole = -1;
    }

    public void update(double dt) {
        pops.replaceAll((i, at) -> at + dt);
        pops.values().removeIf(at -> at >= POP);
        fresh.retainAll(pops.keySet());
        for (Dropped d : dropped) d.at += dt;
        dropped.removeIf(d -> d.at >= DROP);
        for (Puff p : puffs) p.at[0] += dt;
        puffs.removeIf(p -> p.at[0] >= PUFF);
        if (whole >= 0 && (whole += dt) >= WHOLE) whole = -1;
    }

    /** The draft as it is drawn, with what springs out as far as it has come. */
    public BodyMesher.Built drawn(BodyMesher.Built now) {
        if (pops.isEmpty() && whole < 0) return now;
        List<OrientedBox> out = new ArrayList<>(now.boxes());
        for (var e : pops.entrySet()) {
            double at = e.getValue();
            for (var copy : copies(now, e.getKey())) {
                Vec3 root = root(now, e.getKey(), copy), way = middle(boxesAt(now, copy)).sub(root);
                way = way.length() < 1e-3 ? Vec3.UP : way.normalize();
                if (at >= 0 && fresh.contains(e.getKey())) puff(root, way, boxesAt(now, copy));
                for (int i : copy) out.set(i, stretched(now.boxes().get(i), root, way, along(at / POP), across(at / POP)));
            }
            if (at >= 0) fresh.remove(e.getKey());
        }
        if (whole >= 0) {
            double k = 0.16 * Math.exp(-5 * whole / WHOLE) * Math.sin(whole / WHOLE * 13);
            out.replaceAll(b -> stretched(b, Vec3.ZERO, Vec3.UP, 1 - k, 1 + k * 0.6));
        }
        return new BodyMesher.Built(out, now.owners(), now.mesh());
    }

    /** What is falling off. */
    public List<Dropped> dropped() { return dropped; }

    /** The puffs in the air. */
    public List<Speck> specks() {
        List<Speck> out = new ArrayList<>();
        for (Puff p : puffs) {
            double t = p.at[0] / PUFF, gone = 1 - Math.pow(1 - t, 3);
            out.add(new Speck(p.from.add(p.way.scale(gone)).add(new Vec3(0, 0.12 * t * t, 0)), p.half * (0.5 + 0.9 * gone), p.rgb, (1 - t) * (1 - t) * 0.85));
        }
        return out;
    }

    private void puff(Vec3 root, Vec3 way, List<OrientedBox> part) {
        double size = 0;
        for (OrientedBox b : part) size = Math.max(size, b.center().distanceTo(root));
        size = Math.max(0.12, Math.min(0.6, size));
        int[] rgb = seen == null ? new int[]{0xFFFFFF} : new int[]{seen.paint().base(), seen.paint().accent(), seen.paint().base(), seen.paint().detail()};
        Vec3 a = way.cross(Math.abs(way.y()) > 0.9 ? new Vec3(1, 0, 0) : Vec3.UP).normalize(), b = way.cross(a);
        for (int i = 0; i < PUFFS; i++) {
            double turn = i * 2.399, far = size * (0.7 + 0.5 * ((i * 0.618) % 1));
            Vec3 out = a.scale(Math.cos(turn)).add(b.scale(Math.sin(turn))).add(way.scale(0.25 + 0.5 * ((i * 0.377) % 1)));
            puffs.add(new Puff(root, out.scale(far), 0.05 + 0.09 * size, rgb[i % rgb.length] & 0xFFFFFF, new double[]{0}));
        }
    }

    // ---- maths ----------------------------------------------------------------------------------------------------

    /** How long a part is on its way out, from 0 to a little too long to right. */
    static double along(double t) { return t <= 0 ? 0 : t >= 1 ? 1 : 1 - Math.exp(-6.5 * t) * Math.cos(9.5 * t); }

    /** How wide: thin while it is too long, fat while it is too short. */
    static double across(double t) { return t <= 0 ? 0 : t >= 1 ? 1 : smooth(t / 0.22) * (1 - (along(t) - 1) * 0.55); }

    /** A box stretched about a point: {@code along} one way and {@code across} the others. */
    static OrientedBox stretched(OrientedBox b, Vec3 about, Vec3 way, double along, double across) {
        Vec3 d = b.center().sub(about);
        double up = d.dot(way);
        Vec3 at = about.add(way.scale(up * along)).add(d.sub(way.scale(up)).scale(across));
        return new OrientedBox(at, b.ax(), b.ay(), b.az(), b.hx() * mix(b.ax(), way, along, across), b.hy() * mix(b.ay(), way, along, across), b.hz() * mix(b.az(), way, along, across), b.paint(), b.skin());
    }

    private static double mix(Vec3 axis, Vec3 way, double along, double across) {
        double k = axis.dot(way);
        return across + (along - across) * k * k;
    }

    /** Which boxes each copy of a part is drawn with. */
    private static List<List<Integer>> copies(BodyMesher.Built now, int part) {
        List<Integer> left = new ArrayList<>(), right = new ArrayList<>();
        for (int i = 0; i < now.owners().size() && i < now.boxes().size(); i++) if (now.owners().get(i) == part) (now.boxes().get(i).center().x() < -0.02 ? left : right).add(i);
        List<List<Integer>> out = new ArrayList<>(List.of(left, right));
        out.removeIf(List::isEmpty);
        return out;
    }

    private static List<OrientedBox> boxesAt(BodyMesher.Built now, List<Integer> at) { return at.stream().map(now.boxes()::get).toList(); }

    /** Where a copy grows from: its mount, or the end of it nearest the body's middle line. */
    private static Vec3 root(BodyMesher.Built now, int part, List<Integer> copy) {
        Vec3 mid = middle(boxesAt(now, copy)), best = null;
        if (now.mesh() != null) for (var m : now.mesh().mounts().getOrDefault(part, List.of()))
            if (best == null || m.drawn().distanceTo(mid) < best.distanceTo(mid)) best = m.drawn();
        if (best != null) return best;
        for (int i : copy) {
            Vec3 c = now.boxes().get(i).center();
            if (best == null || Math.abs(c.x()) < Math.abs(best.x())) best = c;
        }
        return best;
    }

    static Vec3 middle(List<OrientedBox> boxes) {
        Vec3 sum = Vec3.ZERO;
        for (OrientedBox b : boxes) sum = sum.add(b.center().scale(1.0 / boxes.size()));
        return sum;
    }

    /** A direction turned about an axis. */
    private static Vec3 about(Vec3 v, Vec3 axis, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
