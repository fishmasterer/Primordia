package dev.primordia.core;

import dev.primordia.core.anim.EditorCamera;
import dev.primordia.core.anim.EditorPops;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.PracticeDummy;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.diorama.Diorama;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PairEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.PaintWash;
import dev.primordia.core.part.HomeBodies;

import java.util.List;

import static dev.primordia.core.CoreTests.check;

/** How the creature editor answers the hand: parts that spring out and drop off, paint that runs, a camera that settles, the dummy. */
final class EditorFeelTests {
    private EditorFeelTests() {}

    static void run() {
        partsSpringOut();
        partsDropOff();
        paintRuns();
        cameraSettles();
        cameraShows();
        dummyStandsForAZombie();
        penIsFurnished();
    }

    private static Genome body(String... ids) {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        for (String id : ids) g = GenomeEdits.addPart(g, EditorDragTests.parts.get("primordia:" + id).orElseThrow());
        return g;
    }

    private static double reach(List<OrientedBox> boxes) {
        double r = 0;
        for (OrientedBox b : boxes) r = Math.max(r, Math.max(b.hx(), Math.max(b.hy(), b.hz())));
        return r;
    }

    private static List<OrientedBox> own(EditorPops p, EditorDragTests.Shown s, int part) {
        var drawn = p.drawn(s.drawn());
        List<OrientedBox> out = new java.util.ArrayList<>();
        for (int i = 0; i < drawn.boxes().size(); i++) if (drawn.owners().get(i) == part) out.add(drawn.boxes().get(i));
        return out;
    }

    private static void partsSpringOut() {
        Genome a = body(), b = GenomeEdits.addPart(a, EditorDragTests.parts.get("primordia:detail_horns").orElseThrow());
        var before = EditorDragTests.Shown.of(a);
        var after = EditorDragTests.Shown.of(b);
        int horn = b.parts().size() - 1;
        double full = reach(after.of(horn));
        EditorPops p = new EditorPops();
        p.see(a, null);
        check("nothing springs out of a creature that was just opened", p.drawn(before.drawn()) == before.drawn());
        p.see(b, before.drawn());
        check("a new part starts at nothing", reach(own(p, after, horn)) < full * 0.05);
        check("with a puff in the creature's colours", !p.specks().isEmpty() && p.specks().stream().allMatch(s -> List.of(b.paint().base() & 0xFFFFFF, b.paint().accent() & 0xFFFFFF, b.paint().detail() & 0xFFFFFF).contains(s.rgb())));
        double most = 0;
        boolean others = true;
        for (int i = 0; i < 60; i++) {
            p.update(1 / 60.0);
            p.see(b, after.drawn());
            most = Math.max(most, reach(own(p, after, horn)));
            others &= p.drawn(after.drawn()).boxes().get(0).equals(after.drawn().boxes().get(0));
        }
        check("it goes a little too far and settles", most > full * 1.03 && most < full * 1.5 && p.drawn(after.drawn()) == after.drawn());
        check("the body doesn't move for it", others);
        check("the puff is gone", p.specks().isEmpty());

        // Moving, resizing, painting and splitting a pair put nothing on and take nothing off.
        Genome moved = GenomeEdits.setPart(b, horn, GenomeEdits.withScale(b.parts().get(horn), 1.3));
        Genome[] edits = {moved, GenomeEdits.withName(moved, "Other"), GenomeEdits.withPaint(moved, new Paint(0x112233, 0x445566, 0x778899, moved.paint().pattern()))};
        Genome was = b;
        for (Genome g : edits) {
            p.see(g, after.drawn());
            check("an edit that adds nothing pops nothing", p.specks().isEmpty() && p.drawn(after.drawn()) == after.drawn() && p.dropped().isEmpty());
            was = g;
        }
        for (int i = 0; i < was.parts().size(); i++) if (was.parts().get(i).mirror()) {
            p.see(PairEdits.splitPair(was, i), after.drawn());
            check("a pair split in two is still the same parts", p.dropped().isEmpty() && p.drawn(after.drawn()) == after.drawn());
            break;
        }
        // Another body bounces, and comes to rest.
        p.clear(a);
        Genome worn = HomeBodies.wear(a, "primordia:kit_home_runner", EditorDragTests.parts);
        var kit = EditorDragTests.Shown.of(worn);
        p.see(worn, before.drawn());
        p.update(0.05);
        check("another body bounces as a whole", !p.drawn(kit.drawn()).boxes().get(0).equals(kit.drawn().boxes().get(0)));
        p.update(1);
        check("and comes to rest", p.drawn(kit.drawn()) == kit.drawn());
    }

    private static void partsDropOff() {
        Genome a = body("detail_horns", "wing_feather");
        int wing = a.parts().size() - 1;
        var before = EditorDragTests.Shown.of(a);
        Genome b = GenomeEdits.removePart(a, wing);
        EditorPops p = new EditorPops();
        p.see(a, null);
        p.see(b, before.drawn());
        check("each wing of a pair falls by itself", p.dropped().size() == 2);
        check("from where it was", p.dropped().stream().mapToInt(d -> d.boxes().size()).sum() == before.of(wing).size());
        double low = 9, size = reach(p.dropped().get(0).boxes()), last = size;
        for (int i = 0; i < 42 && !p.dropped().isEmpty(); i++) {
            p.update(1 / 60.0);
            if (p.dropped().isEmpty()) break;
            for (OrientedBox o : p.dropped().get(0).boxes()) low = Math.min(low, o.center().y());
            last = reach(p.dropped().get(0).boxes());
        }
        check("down to the ground, not through it", low < 0.6 && low > -1.2);
        check("and shrinks away", last < size * 0.4);
        p.update(1);
        check("until it is gone", p.dropped().isEmpty());
        // Undo brings it back the way a new one comes.
        p.see(a, EditorDragTests.Shown.of(b).drawn());
        check("undo springs it out again", reach(own(p, before, wing)) < size * 0.05);
    }

    private static void paintRuns() {
        Genome a = body("detail_horns");
        for (Genome g : new Genome[]{a, HomeBodies.wear(a, "primordia:kit_home_runner", EditorDragTests.parts)}) {
            Genome b = GenomeEdits.withPaint(g, new Paint(0x20C040, 0xE0E020, 0x3030F0, g.paint().pattern()));
            var one = EditorDragTests.Shown.of(g);
            var two = EditorDragTests.Shown.of(b);
            check("the same body in other colours has the same skin to paint", one.atlas().w() == two.atlas().w() && one.atlas().h() == two.atlas().h());
            PaintWash w = new PaintWash(one.atlas(), two.atlas(), two.drawn().boxes(), two.drawn().boxes().get(0).center());
            check("it starts in the old colours", java.util.Arrays.equals(w.at(0).argb(), one.atlas().argb()));
            int first = 0, half = 0, of = 0;
            int[] early = w.at(PaintWash.SECONDS * 0.25).argb().clone(), late = w.at(PaintWash.SECONDS * 0.7).argb().clone();
            for (int i = 0; i < early.length; i++) if (one.atlas().argb()[i] != two.atlas().argb()[i]) {
                of++;
                if (early[i] == two.atlas().argb()[i]) first++;
                if (late[i] == two.atlas().argb()[i]) half++;
            }
            check("it covers more and more", of > 100 && first < half && half < of);
            check("and ends in the new ones", java.util.Arrays.equals(w.at(PaintWash.SECONDS).argb(), two.atlas().argb()));
        }
    }

    private static void cameraSettles() {
        double[] ran = new double[2];
        int k = 0;
        for (int rate : new int[]{30, 144}) {
            EditorCamera c = new EditorCamera();
            for (int i = 0; i < rate / 3; i++) { c.turn(120.0 / rate, 0); c.update(1.0 / rate, true, false); }
            double let = c.yaw();
            for (int i = 0; i < rate * 2; i++) c.update(1.0 / rate, false, false);
            ran[k] = c.yaw() - let;
            double at = c.yaw();
            c.update(1.0 / rate, false, false);
            check("let go, it runs on a little and stops", ran[k] > 5 && ran[k] < 45 && Math.abs(c.yaw() - at) < 1e-6);
            k++;
        }
        check("as far on a slow machine as on a fast one", Math.abs(ran[0] - ran[1]) < 4);
        EditorCamera c = new EditorCamera();
        for (int i = 0; i < 10; i++) { c.turn(5, 0); c.update(0.02, true, false); }
        for (int i = 0; i < 20; i++) c.update(0.02, true, false);
        double held = c.yaw();
        for (int i = 0; i < 20; i++) c.update(0.02, false, false);
        check("held still before letting go, it stays", Math.abs(c.yaw() - held) < 0.5);
        for (int i = 0; i < 100; i++) c.turn(0, 9);
        check("it never goes over the top", c.pitch() <= 80);

        c = new EditorCamera();
        double most = 0;
        for (int i = 0; i < 60 * 40; i++) {
            double was = c.yaw();
            c.update(1 / 60.0, false, false);
            check("the sway is slow", Math.abs(c.yaw() - was) * 60 < 6);
            most = Math.max(most, Math.abs(c.yaw() - EditorCamera.YAW));
        }
        check("left alone it sways, not far", most > 5 && most < 15);
        c.stir();
        for (int i = 0; i < 60 * 3; i++) { c.stir(); c.update(1 / 60.0, false, false); }
        check("touched, it comes back", Math.abs(c.yaw() - EditorCamera.YAW) < 0.2);
    }

    private static void cameraShows() {
        for (double x : new double[]{1, -1}) {
            EditorCamera c = new EditorCamera();
            Vec3 out = new Vec3(x, 0, 0);
            c.show(out);
            for (int i = 0; i < 120; i++) c.update(1 / 60.0, false, true);
            check("a part on the far side is turned into sight", c.viewer().dot(out) > 0.6);
            double yaw = c.yaw();
            c.show(out);
            c.update(0.1, false, true);
            check("one in sight already doesn't turn the view", Math.abs(c.yaw() - yaw) < 1e-6);
        }
    }

    private static void dummyStandsForAZombie() {
        double x = Diorama.DUMMY_X + 0.5, z = Diorama.DUMMY_Z + 0.5;
        check("a bite in the air reaches nothing", !PracticeDummy.reached(0, -3, 0, 0.7, x, z) && !PracticeDummy.reached(0, 2, Math.PI, 0.7, x, z));
        check("up close and facing it, it does", PracticeDummy.reached(0.4, 2, 0, 0.7, x, z));
        PracticeDummy d = new PracticeDummy();
        int landed = 0;
        for (int bite = 0; bite < 3; bite++) for (int i = 0; i < 30; i++) if (d.update(0.03, i < 8 ? i / 8.0 : 0, true, 0, 3)) landed++;
        check("one bite is one hit", landed == 3);
        check("it goes down after as many as a zombie", d.isDown() && d.lean() > 1);
        check("and isn't hit while down", !d.update(0.03, 0.5, true, 0, 3));
        for (int i = 0; i < 80; i++) d.update(0.03, 0, true, 0, 3);
        check("then gets up again", !d.isDown() && d.lean() == 0 && d.taken() == 0);
    }

    private static void penIsFurnished() {
        for (Setting s : Setting.values()) for (int seed = 0; seed < 12; seed++) {
            Diorama d = Diorama.of(s, "", 11, seed, true);
            check(s + ": a body comes in on clear ground", d.floor(0, 0) == 0 && d.floor(0.4, 1) == 0 && d.floor(-0.4, -1) == 0);
            check(s + ": the dummy stands ahead of it, and is in the way", d.dummy() != null && d.floor(Diorama.DUMMY_X + 0.5, Diorama.DUMMY_Z + 0.5) == 2);
            boolean one = false, two = false;
            for (int x = -6; x < 6; x++) for (int z = -6; z < 6; z++) {
                if (x == Diorama.DUMMY_X && z == Diorama.DUMMY_Z) continue;
                one |= d.floor(x + 0.5, z + 0.5) == 1;
                two |= d.floor(x + 0.5, z + 0.5) == 2;
            }
            check(s + ": there is a step and a ledge to jump to", one && two);
        }
        check("only the pen has them", Diorama.of(Setting.PLAINS, "", 11, 5).dummy() == null);
    }
}
