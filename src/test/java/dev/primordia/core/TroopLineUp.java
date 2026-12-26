package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * Every line of a land's troops, youngest to oldest, on one ground at their true size beside each other: {@code TroopLineUp
 * out.png land yaw blocks world:row:index [last troop of the only line to show]}. The first troop stands at both ends. {@code TroopLineUp measure land} prints how big
 * they are drawn over many species, and how far their parts reach.
 */
public final class TroopLineUp {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);

    /** The boxes of a troop at its true size, each with whether its line's own parts made it, and its atlas. */
    private record Stood(List<OrientedBox> boxes, List<Boolean> worn, List<String> ids, CreatureLook look, double size) {
        double[] reach(boolean parts, int axis) {
            double lo = 9, hi = -9;
            for (int i = 0; i < boxes.size(); i++) if (parts || !worn.get(i)) for (int k = 0; k < 8; k++) {
                Vec3 p = boxes.get(i).corner(k);
                double v = axis == 0 ? p.x() : axis == 1 ? p.y() : p.z();
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            return new double[]{lo, hi};
        }

        double top(String part) {
            double hi = 0;
            for (int i = 0; i < boxes.size(); i++) if (ids.get(i).contains(part)) for (int k = 0; k < 8; k++) hi = Math.max(hi, boxes.get(i).corner(k).y());
            return hi;
        }
    }

    private static Stood stand(Genome species, Troop t) {
        TroopLook.Look of = TroopLook.of(species, t, RealParts.PARTS);
        CreatureRig rig = new CreatureRig(of.genome(), PARTS);
        CreatureLook look = CreatureLook.build(of.genome(), PARTS, rig, RealParts.art(), of.body().of(0x3C6FB5));
        CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
        CreatureLook.Mesh m = look.mesh(PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE);
        double s = of.body().size();
        List<OrientedBox> out = new ArrayList<>();
        List<Boolean> worn = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < m.boxes().size(); i++) {
            OrientedBox b = m.boxes().get(i);
            int own = i < m.owners().size() ? m.owners().get(i) : -1;
            String id = own < 0 ? "" : of.genome().parts().get(own).partId();
            out.add(new OrientedBox(b.center().scale(s), b.ax(), b.ay(), b.az(), b.hx() * s, b.hy() * s, b.hz() * s, b.paint(), b.skin()));
            ids.add(id);
            worn.add(TroopParts.is(id));
        }
        return new Stood(out, worn, ids, look, s);
    }

    private static List<List<Troop>> lines(String land) {
        List<List<Troop>> out = new ArrayList<>();
        for (Troop t : Troop.all()) if (t.lands().contains(land) && t.next().isEmpty()) {
            List<Troop> line = new ArrayList<>(List.of(t));
            while (!line.get(0).first()) line.add(0, line.get(0).from().get(0));
            out.add(line);
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("measure")) {
            measure(a[1]);
            return;
        }
        String[] s = a[4].split(":");
        Genome g = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
        Troop levy = Troop.all().stream().filter(t -> t.lands().contains(a[1]) && t.first() && !t.elite()).findFirst().orElseThrow();
        List<List<Troop>> lines = lines(a[1]).stream().filter(l -> a.length < 6 || l.get(l.size() - 1).id().equals(a[5])).toList();
        double yaw = Double.parseDouble(a[2]), wide = Double.parseDouble(a[3]);
        int w = 2000, h = (int) (w / wide * 4.5);
        LookPreview r = new LookPreview(w, h * lines.size());
        for (int row = 0; row < lines.size(); row++) {
            List<Troop> line = new ArrayList<>(lines.get(row));
            if (line.get(0) != levy) line.add(0, levy);
            line.add(levy);
            // From so far off that all are seen at one size.
            LookPreview.Cam o = LookPreview.Cam.orbit(new Vec3(0, 2, 0), 180, 4, 60, 0, row * h, w, h), c = new LookPreview.Cam(o.eye(), o.right(), o.up(), o.fwd(), w / wide * 60, 0, row * h, w, h);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            for (int x = -16; x < 16; x++) for (int z = -5; z < 3; z++)
                r.quad(c, new Vec3[]{new Vec3(x, 0, z), new Vec3(x + 1, 0, z), new Vec3(x + 1, 0, z + 1), new Vec3(x, 0, z + 1)}, null, null, (x + z & 1) == 0 ? 0xD9C88C : 0xD2C084, 1, false);
            double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
            List<List<OrientedBox>> turned = new ArrayList<>();
            List<double[]> span = new ArrayList<>();
            List<Stood> stood = line.stream().map(t -> stand(g, t)).toList();
            double all = 0;
            for (Stood t : stood) {
                List<OrientedBox> boxes = t.boxes.stream().map(b -> new OrientedBox(turn(b.center(), sin, cos), turn(b.ax(), sin, cos), turn(b.ay(), sin, cos), turn(b.az(), sin, cos), b.hx(), b.hy(), b.hz(), b.paint(), b.skin())).toList();
                double[] x = new Stood(boxes, t.worn, t.ids, t.look, t.size).reach(true, 0);
                turned.add(boxes);
                span.add(x);
                all += x[1] - x[0];
            }
            double gap = 0.12, at = -(all + gap * (line.size() - 1)) / 2;
            for (int i = 0; i < line.size(); i++) {
                Vec3 to = new Vec3(at - span.get(i)[0], 0, 0);
                for (OrientedBox b : turned.get(i)) r.box(c, new OrientedBox(b.center().add(to), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin()), stood.get(i).look.atlas(), 0x888888, false);
                at += span.get(i)[1] - span.get(i)[0] + gap;
            }
        }
        r.save(a[0]);
    }

    private static Vec3 turn(Vec3 v, double sin, double cos) {
        return new Vec3(v.x() * cos + v.z() * sin, v.y(), v.z() * cos - v.x() * sin);
    }

    private static void measure(String land) {
        System.out.printf("%-14s %s%n", "", "median and 95th of 40: body wide, body tall, all wide, all tall, back horns over the back / shoulder height, club top / shoulder height");
        for (Troop t : Troop.all()) if (t.lands().contains(land)) {
            List<double[]> of = new ArrayList<>();
            for (int w = 1; w <= 10; w++) for (int i = 0; i < 4; i++) {
                Stood s = stand(RealParts.species(w, 2, i), t);
                CreatureRig rig = new CreatureRig(TroopLook.of(RealParts.species(w, 2, i), t, RealParts.PARTS).genome(), PARTS);
                double shoulder = (rig.spinePoint(0.62).y() + rig.radiusAt(0.62)) * s.size;
                double[] x = s.reach(false, 0), y = s.reach(false, 1), ax = s.reach(true, 0), ay = s.reach(true, 1);
                of.add(new double[]{x[1] - x[0], y[1], ax[1] - ax[0], ay[1], (s.top("mantle") - shoulder) / shoulder, s.top("troop_club") / shoulder});
            }
            StringBuilder b = new StringBuilder(String.format("%-14s", t.id()));
            for (int k = 0; k < 6; k++) {
                int at = k;
                double[] v = of.stream().mapToDouble(o -> o[at]).sorted().toArray();
                b.append(String.format("  %.2f %.2f", Math.max(0, v[v.length / 2]), Math.max(0, v[v.length * 95 / 100])));
            }
            System.out.println(b);
        }
    }
}
