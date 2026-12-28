package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.part.HomeBodies;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;

/**
 * Eyes of every kind in every number and place a player can put them (Sky, 27 Dec 2026: "have you tested whether it works with
 * all eyes and 3 eyes or multiple eyes and any variation"), on the plain head and on every sculpted one.
 */
final class EyePlacesTests {
    private EyePlacesTests() {}

    private static final List<String> KINDS = List.of("basic", "slit", "cluster", "turret", "stalk", "compound", "glow");
    private static final ArtLookup ART = RealParts.art(); // read once: it reads every picture
    private static final double PX = 1 / 16.0;

    private static PartPlacement eye(String kind, double seg, double angle, Vec3 offset, double scale, boolean pair, PartShape shape) {
        return new PartPlacement("primordia:eyes_" + kind, seg, angle, offset, scale, pair, shape);
    }

    private static PartPlacement pair(String kind, double x, double y, double z) { return eye(kind, 0.95, 40, new Vec3(x, y, z), 1, true, null); }

    private static PartPlacement one(String kind, double y) { return eye(kind, 0.95, 0, new Vec3(0, y, 0), 1, false, null); }

    static Map<String, List<PartPlacement>> cases() {
        Map<String, List<PartPlacement>> all = new LinkedHashMap<>();
        for (String k : KINDS) {
            all.put("one " + k, List.of(one(k, 1e-4)));
            all.put("three " + k, List.of(pair(k, 0, 0, 0), one(k, 0.1)));
            all.put(k + " on the sides", List.of(pair(k, 0.3, 0, -0.3)));
            all.put(k + " on the back of the head", List.of(pair(k, 0, 0.1, -0.8)));
            all.put(k + " on the body", List.of(eye(k, 0.5, 60, Vec3.ZERO, 1, true, null), eye(k, 0.3, 0, Vec3.ZERO, 1, false, null)));
        }
        all.put("one on the right", List.of(eye("basic", 0.95, 40, PartPlacement.IN_HAND, 1, false, null)));
        all.put("eight", List.of(pair("basic", 0, 0, 0), pair("basic", 0.1, 0.2, 0), pair("slit", 0.3, 0, -0.3), pair("turret", -0.05, 0.3, -0.1)));
        for (double size : new double[]{0.5, 1.5}) all.put("size " + size, List.of(eye("basic", 0.95, 40, PartPlacement.IN_HAND, size, true, null), eye("slit", 0.95, 0, PartPlacement.IN_HAND, size, false, null)));
        for (PartShape s : List.of(new PartShape(1, 1, 0, 20, 30, 40), new PartShape(1, 1, 0, -45, -45, 0), new PartShape(1, 1.4, 0, 0, 0, 0), new PartShape(0.6, 1, 0, 0, 0, 0), new PartShape(1, 0.6, 0, 0, 0, 0)))
            all.put("shape " + s, List.of(eye("basic", 0.95, 40, PartPlacement.IN_HAND, 1, true, s), eye("cluster", 0.95, 40, new Vec3(0.2, 0.1, -0.2), 1, true, s)));
        return all;
    }

    static void run() {
        List<String> heads = new ArrayList<>(HomeBodies.ALL);
        heads.add(0, null);
        for (String head : heads) for (var c : cases().entrySet()) places((head == null ? "plain head" : head) + ", " + c.getKey(), genome(head, c.getValue()));
        for (String head : new String[]{null, "primordia:kit_home_critter"}) {
            together(head);
            middle(head);
        }
        // Plant eaters have the second pupil of a painted sheet, and the glowing eyes' sheet has no second one.
        for (var food : List.of("mouth_grazer", "mouth_fangs", "mouth_basic")) {
            Genome g = genome(null, List.of(pair("glow", 0, 0, 0)));
            g = g.withParts(g.parts().stream().map(p -> p.partId().contains(":mouth_") ? new PartPlacement("primordia:" + food, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()) : p).toList());
            Shown s = new Shown(g);
            check("glowing eyes have pupils with " + food, s.pupils(s.at(0)).size() == 2);
        }
        hollows();
        lidless();
        flatFaces();
        // Bodies from other planets, whose faces are painted on a mask before the skull: the monkey's eyes sat under it and looked shut.
        for (String id : RealParts.ALL.keySet()) {
            if (!id.contains(":kit_") || id.contains("kit_home_") || id.contains("kit_apex_")) continue;
            Genome g = genome(id, List.of(eye("basic", 0.95, 40, Vec3.ZERO, 1, true, null)));
            Shown s = new Shown(g);
            BodyMesher.Built b = s.at(0);
            if (b.mesh().drawnPlacements().isEmpty()) continue;
            int hidden = 0;
            List<Integer> pupils = s.pupils(b);
            for (int i : pupils) {
                OrientedBox p = b.boxes().get(i);
                for (int k = b.mesh().headFrom(); k < b.mesh().headTo(); k++) if (before(b.boxes().get(k), p)) hidden++;
            }
            check(id + ": its eyes look out of its face (" + pupils.size() + " pupils, " + hidden + " hidden)", !pupils.isEmpty() && hidden == 0);
        }
    }

    /** Fish, insects and soft creatures have no lids: they never blink. Everything else does. */
    private static void lidless() {
        for (String id : List.of("kit_home_ant", "kit_home_beetle", "kit_home_skitter", "kit_harvester", "kit_glider", "kit_lurer", "kit_jetter", "kit_drifter", "kit_home_newt", "kit_monkey")) {
            Shown s = new Shown(genome("primordia:" + id, List.of(eye("basic", 0.95, 40, Vec3.ZERO, 1, true, null))));
            int shut = 0;
            for (int i = 0; i < 1200; i++) if (s.pupils(s.at(i / 20.0)).isEmpty()) shut++;
            boolean blinks = id.equals("kit_home_newt") || id.equals("kit_monkey");
            check(id + (blinks ? ": blinks" : ": never blinks") + " (" + shut + " frames shut)", blinks == shut > 0);
        }
    }

    /** From the front, an ape's eyes look out over whatever mouth it has. */
    private static void flatFaces() {
        for (String kit : List.of("primordia:kit_home_ape", "primordia:kit_home_walker")) for (String mouth : List.of("mouth_basic", "mouth_grazer", "mouth_fangs", "mouth_tusks", "mouth_crusher")) {
            Genome g = genome(kit, List.of(eye("basic", 0.95, 40, Vec3.ZERO, 1, true, null)));
            g = g.withParts(g.parts().stream().map(p -> p.partId().contains(":mouth_") ? new PartPlacement("primordia:" + mouth, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()) : p).toList());
            Shown s = new Shown(g);
            BodyMesher.Built b = s.at(0);
            int hidden = 0;
            List<Integer> pupils = s.pupils(b);
            for (int i : pupils) {
                Vec3 eye = b.boxes().get(i).center(), ahead = b.mesh().head().z();
                boolean over = false;
                for (double d = 1; d < 24 && !over; d += 0.25) for (int k = 0; k < b.boxes().size() && !over; k++) {
                    if (b.owners().get(k).equals(b.owners().get(i))) continue;
                    OrientedBox x = b.boxes().get(k);
                    Vec3 r = eye.add(ahead.scale(d * PX)).sub(x.center());
                    over = Math.abs(r.dot(x.ax())) < x.hx() && Math.abs(r.dot(x.ay())) < x.hy() && Math.abs(r.dot(x.az())) < x.hz();
                }
                if (over) hidden++;
            }
            check(kit + " looks out over its " + mouth + " (" + hidden + " of " + pupils.size() + " hidden)", pupils.size() == 2 && hidden == 0);
        }
    }

    /** Whether a box of the head lies on or just before a pupil. */
    private static boolean before(OrientedBox head, OrientedBox pupil) {
        for (double d = 0; d < 0.8 * PX; d += 0.05 * PX) {
            Vec3 r = pupil.center().add(pupil.az().scale(pupil.hz() + d)).sub(head.center());
            if (Math.abs(r.dot(head.ax())) < head.hx() + 0.03 * PX && Math.abs(r.dot(head.ay())) < head.hy() + 0.03 * PX && Math.abs(r.dot(head.az())) < head.hz() + 0.03 * PX) return true;
        }
        return false;
    }

    private static Genome genome(String head, List<PartPlacement> eyes) {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        if (head != null) g = HomeBodies.wear(g, head, RealParts.PARTS);
        List<PartPlacement> parts = new ArrayList<>(g.parts().stream().filter(p -> !p.partId().contains(":eyes_")).toList());
        parts.addAll(eyes);
        return g.withParts(parts);
    }

    private static final class Shown {
        final Genome g;
        final CreatureRig rig;
        final CreatureLook look;
        final LivingSkin skin;

        Shown(Genome g) {
            this.g = g;
            rig = new CreatureRig(g, RealParts.PARTS);
            look = CreatureLook.build(g, RealParts.PARTS, rig, ART);
            skin = LivingSkin.of(look, at(0).mesh());
        }

        BodyMesher.Built at(double t) {
            var m = new CreatureRig.Motion(0, t, 0, 0);
            return BodyMesher.built(g, RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, FaceInput.NONE);
        }

        List<Integer> pupils(BodyMesher.Built b) {
            List<Integer> all = new ArrayList<>();
            for (int i = 0; i < b.boxes().size(); i++) if (!skin.pupil(b.boxes().get(i)).isEmpty()) all.add(i);
            return all;
        }
    }

    /** Every eye is drawn from its art, can see out, and sits on the creature. */
    private static void places(String name, Genome g) {
        Shown s = new Shown(g);
        BodyMesher.Built b = s.at(0);
        Set<Integer> seeing = new HashSet<>();
        int sunk = 0, loose = 0;
        for (int i : s.pupils(b)) {
            OrientedBox pupil = b.boxes().get(i);
            seeing.add(b.owners().get(i));
            Vec3 before = pupil.center().add(pupil.az().scale(pupil.hz() + 0.002));
            // An eye on the head stands clear of the head (its neck may lie over the back of it); small beads may tuck under a brow.
            boolean onHead = g.parts().get(b.owners().get(i)).seg() >= 0.8, bead = pupil.hz() > 0.1 * PX && !g.parts().get(b.owners().get(i)).partId().contains("glow"),
                    stalk = g.parts().get(b.owners().get(i)).partId().contains("stalk"); // long enough to reach a big ear
            double near = Double.MAX_VALUE;
            for (int k = 0; k < s.look.bodyBoxes(); k++) {
                OrientedBox body = b.boxes().get(k);
                boolean mine = !onHead || k >= b.mesh().headFrom() && k < b.mesh().headTo();
                if (Math.min(body.hx(), Math.min(body.hy(), body.hz())) < 0.005) continue; // hair and quills
                Vec3 d = before.sub(body.center());
                double x = Math.abs(d.dot(body.ax())) - body.hx(), y = Math.abs(d.dot(body.ay())) - body.hy(), z = Math.abs(d.dot(body.az())) - body.hz();
                double away = new Vec3(Math.max(0, x), Math.max(0, y), Math.max(0, z)).length();
                if (away == 0 && mine && !bead && !stalk) sunk++;
                near = Math.min(near, away);
            }
            if (near > 9 * PX && !stalk) loose++;
        }
        // Far away the smallest pieces go, but an eye keeps all of its own: the stalk went and left the pupil in the air (Sky, 28 Dec 2026).
        Set<OrientedBox> far = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        far.addAll(dev.primordia.core.anim.MeshLod.withoutSmall(b.boxes()));
        int gone = 0;
        for (int i = 0; i < b.boxes().size(); i++) if (b.owners().get(i) >= 0 && g.parts().get(b.owners().get(i)).partId().contains(":eyes_") && !far.contains(b.boxes().get(i))) gone++;
        check(name + ": whole from far away (" + gone + " pieces gone)", gone == 0);
        for (int i = 0; i < g.parts().size(); i++) {
            if (!g.parts().get(i).partId().contains(":eyes_")) continue;
            check(name + ": drawn from its art, with a pupil", b.mesh().drawnPlacements().contains(i)
                    && (seeing.contains(i) || g.parts().get(i).partId().contains("compound"))); // a fly's has no pupil
        }
        check(name + ": no pupil is inside the body (" + sunk + ")", sunk == 0);
        check(name + ": no eye floats (" + loose + ")", loose == 0);
        check(name + ": nothing is out of shape", b.boxes().stream().allMatch(x -> Double.isFinite(x.center().length()) && x.hx() > 0 && x.hy() > 0 && x.hz() > 0));
    }

    /** Eyes of all kinds on one creature, on the head and on the body, blink at the same time: in fine steps, for a lid is all the way down only for a moment. */
    private static void together(String head) {
        Shown s = new Shown(genome(head, List.of(pair("basic", 0, 0, 0), pair("slit", 0.3, 0, -0.3), one("turret", 0.1), pair("stalk", 0, 0.3, -0.2),
                eye("glow", 0.5, 60, Vec3.ZERO, 1, true, null), eye("cluster", 0.3, 0, Vec3.ZERO, 1, false, null))));
        int all = s.pupils(s.at(0)).size(), blinks = 0, alone = 0;
        boolean closing = false, shut = false;
        for (int i = 0; i < 2500; i++) {
            int n = s.pupils(s.at(i / 100.0)).size();
            if (n < all - 2) { // more than the painted pair, which half closes on a sniff too
                closing = true;
                shut |= n == 0;
            } else if (closing) {
                if (shut) blinks++; else alone++;
                closing = shut = false;
            }
        }
        check(head + ": eyes of all kinds blink together (" + blinks + " times, " + alone + " times only some)", blinks > 1 && alone == 0);
    }

    /** One eye in the middle is one, and a pair dragged there becomes one instead of two on the same spot. */
    private static void middle(String head) {
        Shown one = new Shown(genome(head, List.of(one("basic", 1e-4))));
        List<Integer> pupil = one.pupils(one.at(0));
        var b = one.at(0);
        check(head + ": one eye in the middle is one", pupil.size() == 1);
        for (int kind = 0; kind < 2; kind++) {
            String k = kind == 0 ? "basic" : "compound";
            boolean met = false;
            for (int i = 0; i <= 60; i++) { // dragged inward step by step, no two of them ever overlap
                Shown s = new Shown(genome(head, List.of(pair(k, -0.01 * i, 0.12, 0))));
                var drawn = s.at(0);
                List<CreatureLook.Mount> at = drawn.mesh().mounts().get(s.g.parts().size() - 1);
                long eyes = drawn.owners().stream().filter(o -> o == s.g.parts().size() - 1).count();
                if (at.get(0).drawn().distanceTo(at.get(1).drawn()) < 1e-9) met = true;
                else check(head + ": a pair of " + k + " eyes doesn't overlap at " + i, at.get(0).drawn().distanceTo(at.get(1).drawn()) > 1.5 * PX);
                check(head + ": a pair of " + k + " eyes has eyes at " + i, eyes > 0);
            }
            check(head + ": a pair of " + k + " eyes dragged to the middle meets as one", met);
        }
    }

    /** A sculpted head's dark eye hollow is filled with hide where the eye has gone from it. */
    private static void hollows() {
        for (String head : List.of("primordia:kit_home_critter", "primordia:kit_home_stalker", "primordia:kit_home_grazer")) {
            Shown in = new Shown(genome(head, List.of(eye("basic", 0.95, 40, Vec3.ZERO, 1, true, null)))), out = new Shown(genome(head, List.of(pair("basic", 0.3, 0, -0.3)))),
                    half = new Shown(genome(head, List.of(eye("basic", 0.95, 40, PartPlacement.IN_HAND, 1, false, null))));
            int[] changed = new int[2];
            for (int k = 0; k < 2; k++) {
                var a = in.at(0).boxes();
                var b = (k == 0 ? out : half).at(0).boxes();
                for (int i = 0; i < in.look.bodyBoxes(); i++) if (!java.util.Arrays.equals(a.get(i).skin().uv(), b.get(i).skin().uv())) changed[k]++;
            }
            check(head + ": both hollows are filled when the eyes move away: " + changed[0], changed[0] == 2);
            check(head + ": one is when one eye is left: " + changed[1], changed[1] == 1);
        }
    }
}
