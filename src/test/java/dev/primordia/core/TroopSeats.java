package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartSlot;
import java.util.*;

/**
 * For every troop of a land on every wild species of some worlds: whether each part of its line is one piece with the body, and
 * whether it hides an eye from ahead, from the side or from between the two. {@link #check} is what the tests ask;
 * {@code main} prints the table by part, with the worst cases.
 */
public final class TroopSeats {
    static double dist(Vec3 p, OrientedBox b) {
        Vec3 d = p.sub(b.center()); double s = 0;
        double[] l = {Math.abs(d.dot(b.ax())) - b.hx(), Math.abs(d.dot(b.ay())) - b.hy(), Math.abs(d.dot(b.az())) - b.hz()};
        for (double v : l) if (v > 0) s += v * v;
        return Math.sqrt(s);
    }
    static boolean hits(Vec3 o, Vec3 dir, OrientedBox b) {
        double t0 = 0.02, t1 = 50; Vec3 d = o.sub(b.center());
        Vec3[] ax = {b.ax(), b.ay(), b.az()}; double[] h = {b.hx(), b.hy(), b.hz()};
        for (int i = 0; i < 3; i++) {
            double e = d.dot(ax[i]), f = dir.dot(ax[i]);
            if (Math.abs(f) < 1e-9) { if (Math.abs(e) > h[i]) return false; continue; }
            double a = (-h[i] - e) / f, c = (h[i] - e) / f; if (a > c) { double x = a; a = c; c = x; }
            t0 = Math.max(t0, a); t1 = Math.min(t1, c); if (t0 > t1) return false;
        }
        return true;
    }
    static boolean near(OrientedBox a, OrientedBox b) { return near1(a, b) || near1(b, a); }
    static boolean near1(OrientedBox a, OrientedBox b) {
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) for (int k = -2; k <= 2; k++) {
            Vec3 p = a.center().add(a.ax().scale(a.hx() * i / 2.0)).add(a.ay().scale(a.hy() * j / 2.0)).add(a.az().scale(a.hz() * k / 2.0));
            if (dist(p, b) < 0.75 / 16) return true;
        }
        return false;
    }
    static String key(OrientedBox x) { return String.format("%.4f,%.4f,%.4f,%.4f,%.4f,%.4f", x.center().x(), x.center().y(), x.center().z(), x.hx(), x.hy(), x.hz()); }
    /** {parts looked at, parts with a piece that does not reach the body, parts that hide an eye} for a land's troops. */
    public static int[] check(String land, int worlds) {
        return run(land, worlds, false);
    }

    public static void main(String[] a) {
        run(a[0], Integer.parseInt(a[1]), true);
    }

    private static int[] run(String land, int worlds, boolean print) {
        var parts = TroopParts.with(RealParts.PARTS); var art = RealParts.art();
        Map<String, double[]> gap = new TreeMap<>(); Map<String, int[]> eye = new TreeMap<>(); List<String> worst = new ArrayList<>();
        int rows = WildSheet.BIOMES.length;
        for (int w = 1; w <= worlds; w++) for (int row = 0; row < rows; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(w * 77 + 5, row, i);
            for (Troop troop : Troop.all()) {
                if (!troop.lands().contains(land) || troop.tier() < 2) continue;
                TroopLook.Look of = TroopLook.of(g, troop, RealParts.PARTS);
                Genome b = of.genome(); CreatureRig rig = new CreatureRig(b, parts);
                CreatureLook look = CreatureLook.build(b, parts, rig, art, of.body().of(0x3C6FB5));
                CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
                CreatureLook.Mesh m = look.mesh(parts, rig, rig.pose(still, CreatureRig.FLAT), still, 0, null);
                List<OrientedBox> body = new ArrayList<>(), eyes = new ArrayList<>(); Map<String, List<OrientedBox>> worn = new LinkedHashMap<>();
                for (int k = 0; k < m.boxes().size(); k++) {
                    int o = m.owners().get(k); OrientedBox x = m.boxes().get(k);
                    if (o >= 0 && parts.get(b.parts().get(o).partId()).filter(d -> d.slot().is(PartSlot.EYES)).isPresent()) eyes.add(x);
                }
                // Hide round an eye is no eye: a patch on the cheek, a brow. What an iris or a pupil lies on is.
                List<OrientedBox> irises = eyes.stream().filter(dev.primordia.core.look.EyeSight::iris).toList();
                if (!irises.isEmpty()) eyes.removeIf(x -> irises.stream().noneMatch(p -> Math.abs(p.center().sub(x.center()).dot(x.ax())) <= x.hx() && Math.abs(p.center().sub(x.center()).dot(x.ay())) <= x.hy()));
                for (var pl : b.parts()) {
                    if (!TroopParts.is(pl.partId())) continue;
                    List<dev.primordia.core.genome.PartPlacement> rest = new ArrayList<>(b.parts()); rest.remove(pl);
                    Genome b2 = b.withParts(rest); CreatureRig rig2 = new CreatureRig(b2, parts);
                    Map<String, TroopBody.Fit> w2 = new LinkedHashMap<>(of.body().worn()); w2.remove(pl.partId());
                    TroopBody tb = of.body(); TroopBody tb2 = new TroopBody(tb.size(), tb.head(), tb.eyes(), tb.front(), tb.rear(), tb.level(), tb.droop(), w2, 0x3C6FB5);
                    CreatureLook.Mesh m2 = CreatureLook.build(b2, parts, rig2, art, tb2).mesh(parts, rig2, rig2.pose(still, CreatureRig.FLAT), still, 0, null);
                    Set<String> had = new HashSet<>();
                    for (OrientedBox x : m2.boxes()) had.add(key(x));
                    List<OrientedBox> mine = new ArrayList<>();
                    for (int k = 0; k < m.boxes().size(); k++) {
                        OrientedBox x = m.boxes().get(k); int o = m.owners().get(k);
                        if (had.contains(key(x)) || o < 0) continue;
                        String oid = b.parts().get(o).partId();
                        if (TroopParts.is(oid) || parts.get(oid).filter(d -> d.slot().is(PartSlot.MOUTH)).isPresent()) mine.add(x);
                    }
                    if (!mine.isEmpty()) worn.put(pl.partId().substring(TroopParts.PREFIX.length()), mine);
                    if (body.isEmpty()) { for (int k = 0; k < m2.boxes().size(); k++) { int o = m2.owners().get(k); if (o < 0 || !TroopParts.is(b2.parts().get(o).partId())) body.add(m2.boxes().get(k)); } }
                }
                if (body.isEmpty()) continue;
                Vec3 f = m.head().z(), r = m.head().x(), u = new Vec3(0, 1, 0);
                // which way is forward: away from the body's middle
                Vec3 mid = Vec3.ZERO; for (OrientedBox x : body) mid = mid.add(x.center().scale(1.0 / body.size()));
                if (m.head().o().sub(mid).dot(f) < 0) f = f.scale(-1);
                List<Vec3> views = new ArrayList<>();
                for (double yaw : new double[]{0, 45, -45, 90, -90}) for (double up : new double[]{0, 0.25})
                    views.add(f.scale(Math.cos(Math.toRadians(yaw))).add(r.scale(Math.sin(Math.toRadians(yaw)))).add(u.scale(up)).normalize());
                for (var e : worn.entrySet()) {
                    double d = Double.MAX_VALUE;
                    for (OrientedBox x : e.getValue()) for (int c = 0; c < 9; c++) {
                        Vec3 p = c == 8 ? x.center() : x.center().add(x.ax().scale(x.hx() * ((c & 1) * 2 - 1))).add(x.ay().scale(x.hy() * ((c >> 1 & 1) * 2 - 1))).add(x.az().scale(x.hz() * ((c >> 2) * 2 - 1)));
                        for (OrientedBox y : body) d = Math.min(d, dist(p, y));
                    }
                    double px = d * 16; double[] s = gap.computeIfAbsent(e.getKey(), z -> new double[3]); s[0]++; s[1] = Math.max(s[1], px);
                    // every box of the part must reach the body through boxes that touch
                    List<OrientedBox> mine = e.getValue(); boolean[] joinedUp = new boolean[mine.size()]; boolean more = true;
                    for (int q = 0; q < mine.size(); q++) for (OrientedBox y : body) if (near(mine.get(q), y)) { joinedUp[q] = true; break; }
                    while (more) { more = false; for (int q = 0; q < mine.size(); q++) if (!joinedUp[q]) for (int q2 = 0; q2 < mine.size(); q2++) if (joinedUp[q2] && near(mine.get(q), mine.get(q2))) { joinedUp[q] = true; more = true; break; } }
                    int loose = 0; for (boolean j : joinedUp) if (!j) loose++;
                    if (loose > 0) { s[2]++; px = 9 + loose; }
                    int hid = 0, all = 0;
                    for (OrientedBox ey : eyes) for (int vi = 0; vi < views.size(); vi++) {
                        Vec3 v = views.get(vi);
                        // an eye on the far side is not seen from here anyway
                        if (Math.abs(vi / 2 == 1 || vi / 2 == 3 ? 1 : 0) > 2) continue;
                        Vec3 side = ey.center().sub(m.head().o()); double sr = side.dot(r), vr = v.dot(r);
                        if (Math.abs(vr) > 0.3 && sr * vr < 0) continue;
                        all++; boolean h = false;
                        for (OrientedBox x : e.getValue()) if (hits(ey.center(), v, x)) { h = true; break; }
                        if (h) hid++;
                    }
                    int[] q = eye.computeIfAbsent(e.getKey(), z -> new int[4]); q[0]++; if (hid > 0) q[1]++; q[2] += hid; q[3] += all;
                    if ((px > 2 || hid > 0) && worst.size() < 40) worst.add(String.format("%s w%d r%d i%d %s gap %.1fpx hidden %d/%d eyes %d", e.getKey(), w * 77 + 5, row, i, troop.id(), px, hid, all, eyes.size()));
                }
            }
        }
        int n = 0, loose = 0, hidden = 0;
        for (String k : gap.keySet()) { n += (int) gap.get(k)[0]; loose += (int) gap.get(k)[2]; hidden += eye.get(k)[1]; }
        if (!print) return new int[]{n, loose, hidden};
        System.out.println("PART  troops  worstGapPx  looseTroops  | eyeHiddenTroops  hiddenRays/allRays");
        for (String k : gap.keySet()) System.out.printf("%-10s %5.0f %8.1f %6.0f | %5d %6d/%d%n", k, gap.get(k)[0], gap.get(k)[1], gap.get(k)[2], eye.get(k)[1], eye.get(k)[2], eye.get(k)[3]);
        worst.forEach(System.out::println);
        return new int[]{n, loose, hidden};
    }
}
