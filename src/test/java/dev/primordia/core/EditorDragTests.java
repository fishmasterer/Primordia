package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.EditorGeometry;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.BodyKit;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;

/**
 * Sky's playtest: parts in the creature editor couldn't be dragged, resized or turned. Most boxes of a part were taken for
 * another part's, the redesigned art lost the bones that Size used to grow, and a sculpted body pins the eyes and mouth.
 * So: on the plain body and every home body, each part's own boxes pick that part, and a drag, a resize and a turn
 * all show on screen.
 */
final class EditorDragTests {
    private EditorDragTests() {}

    private static final List<String> WORN = List.of("leg_stout", "mouth_basic", "eyes_basic", "arm_claw", "detail_horns", "spikes_back", "wing_feather",
            "fin_side", "tail_fins");
    /** A body whose shoulders are drawn, worn by the peoples of other planets (the species maker edits them). */
    private static final String WITH_SHOULDERS = "primordia:kit_ape";

    static PartLookup parts;
    private static ArtLookup art;

    static ArtLookup art() { return art; }

    /** One creature as the editor draws it. */
    record Shown(Genome g, List<Vec3> spine, BodyMesher.Built drawn, int body, Img atlas) {
        static Shown of(Genome g) {
            CreatureRig rig = new CreatureRig(g, parts);
            CreatureLook look = CreatureLook.build(g, parts, rig, art);
            var motion = new CreatureRig.Motion(0, 0, 0, 0);
            var pose = rig.pose(motion, CreatureRig.FLAT);
            var drawn = BodyMesher.built(g, parts, rig, pose, motion, 0, look, FaceInput.NONE);
            return new Shown(g, pose.spine(), drawn, look.bodyBoxes(), look.atlas());
        }

        List<OrientedBox> of(int part) {
            List<OrientedBox> out = new ArrayList<>();
            for (int i = 0; i < drawn.boxes().size(); i++) if (drawn.owners().get(i) == part) out.add(drawn.boxes().get(i));
            return out;
        }

        Shown with(int part, PartPlacement p) { return of(GenomeEdits.setPart(g, part, p)); }

        /** The part dragged to a mouse ray that points along {@code dir} through {@code through}. */
        Shown drag(int part, Vec3 through, Vec3 dir, boolean oneSide) {
            PartPlacement p = g.parts().get(part);
            return with(part, PartDrag.to(drawn, body, spine, part, p, slot(p), kit() != null, through.sub(dir.scale(20)), dir, oneSide));
        }

        String kit() { return g.parts().stream().map(PartPlacement::partId).filter(BodyKit::is).findFirst().orElse(null); }

        int find(String id) {
            for (int i = 0; i < g.parts().size(); i++) if (g.parts().get(i).partId().equals("primordia:" + id)) return i;
            throw new AssertionError(id);
        }
    }

    private static PartSlot slot(PartPlacement p) { return parts.get(p.partId()).orElseThrow().slot(); }

    static void run() {
        load();
        List<String> bodies = new ArrayList<>();
        bodies.add(null);
        bodies.addAll(HomeBodies.ALL);
        bodies.add(WITH_SHOULDERS);
        for (String kit : bodies) {
            Shown s = Shown.of(creature(kit));
            String on = kit == null ? "the plain body" : kit.substring(kit.indexOf(':') + 1);
            picks(s, on);
            resizes(s, on);
            turns(s, on);
            drags(s, on);
        }
        clearSkinIsPassedThrough();
        everyPartCanBePointedAt();
        speciesFacesStay();
        homeBodyFollowsTheSpine();
    }

    static void load() {
        Map<String, PartDefinition> defs = new HashMap<>();
        Map<String, PartArt> arts = new HashMap<>();
        List<String> kits = new ArrayList<>(HomeBodies.ALL);
        kits.add(WITH_SHOULDERS);
        for (String id : kits) {
            try (var geo = EditorDragTests.class.getResourceAsStream("/assets/primordia/parts/" + id.substring(id.indexOf(':') + 1) + "/geo.json")) {
                GeoModel m = GeoModel.parse(new String(geo.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                defs.put(id, new PartDefinition(id, PartSlot.BODY, 0, 0, new Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.3));
                arts.put(id, new PartArt(id, m, new Img(m.textureWidth(), m.textureHeight()), null, null, PartAnim.NONE));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        }
        PartLookup worn = PartLookup.of(defs);
        parts = id -> worn.get(id).or(() -> LookPreview.PARTS.get(id)).or(() -> Optional.ofNullable(RealParts.ALL.get(id)));
        ArtLookup plain = LookPreview.classpathArt(), organ = LookPreview.classpathArt(List.of("spark_gland"));
        art = id -> Optional.ofNullable(arts.get(id)).or(() -> plain.get(id)).or(() -> organ.get(id));
    }

    private static Genome creature(String kit) {
        Genome g = LookPreview.starter(Paint.DEFAULT).withParts(List.of());
        for (String id : WORN) g = GenomeEdits.addPart(g, parts.get("primordia:" + id).orElseThrow());
        if (kit == null) return g;
        if (HomeBodies.isHome(kit)) return HomeBodies.wear(g, kit, parts);
        List<PartPlacement> ps = new ArrayList<>(g.parts());
        ps.add(new PartPlacement(kit, 0.5, 0, Vec3.ZERO, 1, false));
        return g.withParts(ps);
    }

    /** Growing a part changes exactly the boxes said to be its own; the body's are nobody's. */
    private static void picks(Shown s, String on) {
        check(on + ": every box has an owner", s.drawn.owners().size() == s.drawn.boxes().size()
                && s.drawn.owners().subList(0, s.body).stream().allMatch(o -> o == -1));
        for (String id : WORN) {
            int i = s.find(id);
            if (id.startsWith("leg")) { // without its legs the whole body lies lower
                check(on + ": the legs have boxes of their own", !s.of(i).isEmpty());
                continue;
            }
            if (s.of(i).isEmpty()) continue; // a head with a mouth of its own
            Shown big = s.with(i, GenomeEdits.withScale(PartDrag.inHand(s.g.parts().get(i), slot(s.g.parts().get(i)), s.kit() != null), 1.5));
            boolean eyes = id.startsWith("eyes");
            boolean own = big.drawn.boxes().size() == s.drawn.boxes().size();
            if (eyes) { // a big eye can stand on a pad of hide that a small one doesn't need: all the rest stays as it was
                List<OrientedBox> before = others(s, i), after = others(big, i);
                own = before.size() == after.size() && !s.of(i).isEmpty();
                for (int k = 0; own && k < before.size(); k++) own = before.get(k).center().distanceTo(after.get(k).center()) < 1e-7 && before.get(k).hx() == after.get(k).hx();
            } else for (int k = 0; own && k < s.drawn.boxes().size(); k++) {
                OrientedBox was = s.drawn.boxes().get(k), now = big.drawn.boxes().get(k);
                boolean same = was.center().distanceTo(now.center()) < 1e-7 && was.hx() == now.hx() && was.hy() == now.hy() && was.hz() == now.hz();
                own = same == (s.drawn.owners().get(k) != i);
            }
            check(on + ": the boxes that grow with " + id + " are the ones a click picks it by", own);
            check(on + ": a click on " + id + " picks it", PartDrag.ownerOf(new EditorGeometry.Hit(s.drawn.owners().indexOf(i), 1, Vec3.ZERO), s.drawn) == i);
        }
    }

    private static List<OrientedBox> others(Shown s, int part) {
        List<OrientedBox> all = new ArrayList<>();
        for (int k = 0; k < s.drawn.boxes().size(); k++) if (s.drawn.owners().get(k) != part) all.add(s.drawn.boxes().get(k));
        return all;
    }

    private static void resizes(Shown s, String on) {
        for (String id : WORN) {
            int i = s.find(id);
            if (s.of(i).isEmpty()) continue;
            PartPlacement p = PartDrag.inHand(s.g.parts().get(i), slot(s.g.parts().get(i)), s.kit() != null);
            double asIs = volume(s.of(i)), taken = volume(s.with(i, p).of(i));
            double small = volume(s.with(i, GenomeEdits.withScale(p, 0.5)).of(i)), big = volume(s.with(i, GenomeEdits.withScale(p, 1.5)).of(i));
            check(on + ": Size shrinks and grows " + id, small < taken - 1e-7 && taken < big - 1e-7);
            check(on + ": taking " + id + " in hand doesn't make it jump", Math.abs(taken - asIs) < 1e-6);
        }
    }

    private static void turns(Shown s, String on) {
        for (String id : WORN) {
            int i = s.find(id);
            PartPlacement p = s.g.parts().get(i);
            if (s.of(i).isEmpty() || slot(p).is(PartSlot.LEG) || slot(p).is(PartSlot.ARM)) continue;
            OrientedBox was = s.of(i).get(0);
            for (var turned : List.of(p.shape().withPitch(30), p.shape().withYaw(30), p.shape().withRoll(30))) {
                OrientedBox now = s.with(i, p.withShape(turned)).of(i).get(0);
                check(on + ": " + id + " turns", was.ax().distanceTo(now.ax()) + was.ay().distanceTo(now.ay()) + was.az().distanceTo(now.az()) > 0.1);
            }
        }
    }

    private static void drags(Shown s, String on) {
        Vec3 down = new Vec3(0, -1, 0), fromRight = new Vec3(-1, 0, 0);
        // Along the back, seen from above; along the side, seen from the right.
        for (String id : List.of("spikes_back", "wing_feather", "fin_side", "leg_stout", "arm_claw", "detail_horns")) {
            int i = s.find(id);
            boolean top = id.equals("spikes_back") || id.equals("detail_horns");
            for (double at : new double[]{0.35, 0.6}) {
                Vec3 through = new BodyMesher.Spine(s.spine).pointAt(at);
                Shown now = s.drag(i, through, top ? down : fromRight, false);
                var mounts = PartDrag.mounts(now.drawn, i);
                double off = Double.MAX_VALUE;
                for (var m : mounts) off = Math.min(off, Math.abs(m.drawn().z() - through.z()));
                check(on + ": " + id + " dragged to " + at + " along the body lands under the mouse (" + String.format("%.3f", off) + " off)", off < 0.12);
            }
        }
        // From the front the head hides the body behind it: a leg still goes to the body, not onto the head.
        Vec3 chest = new BodyMesher.Spine(s.spine).pointAt(0.6), in = s.drawn.mesh().head().z().scale(-1);
        List<OrientedBox> headless = new ArrayList<>(s.drawn.boxes().subList(0, s.body));
        headless.subList(s.drawn.mesh().headFrom(), s.drawn.mesh().headTo()).clear();
        var behind = EditorGeometry.raycast(chest.sub(in.scale(20)), in, headless);
        if (behind != null) check(on + ": a head in the way doesn't catch a leg", Math.abs(s.drag(s.find("leg_stout"), chest, in, false).g.parts()
                .get(s.find("leg_stout")).seg() - EditorGeometry.surfaceAt(behind.point(), s.spine).seg()) < 1e-9);
        // Eyes over the face, from the front, and round to the side of the head.
        int eyes = s.find("eyes_basic");
        CreatureLook.Mesh mesh = s.drawn.mesh();
        var head = mesh.head();
        Vec3 back = head.z().scale(-1), left = head.x().scale(-1);
        for (double[] at : new double[][]{{0.5, 0.35}, {0.35, -0.1}, {0.2, 0.1}}) {
            Vec3 through = head.o().add(head.x().scale(at[0] * mesh.headHalfW())).add(head.y().scale(at[1] * mesh.headHalfH()));
            Shown now = s.drag(eyes, through, back, false);
            // A narrow skull isn't under the ray everywhere: there the eye keeps to its edge.
            boolean over = EditorGeometry.raycast(through.sub(back.scale(20)), back, s.drawn.boxes().subList(mesh.headFrom(), mesh.headTo())) != null;
            double off = near(now, eyes, through, back);
            check(on + ": an eye goes where it is dragged on the face (" + String.format("%.3f", off) + " off" + (over ? "" : ", past the edge") + ")", off < (over ? 0.07 : 0.2)); // on a small head a pair near the middle moves apart until neither lies over the other
            check(on + ": and its pair stays a pair", PartDrag.mounts(now.drawn, eyes).size() >= 2 && now.g.parts().get(eyes).mirror());
            check(on + ": a moved eye can be saved", now.g.parts().get(eyes).offset().length() <= dev.primordia.core.part.GenomeValidator.MAX_OFFSET);
        }
        Vec3 cheek = head.o().add(head.y().scale(0.2 * mesh.headHalfH()));
        check(on + ": an eye can sit on the side of the head", near(s.drag(eyes, cheek, left, false), eyes, cheek, left) < 0.05);
        check(on + ": Alt leaves one eye", PartDrag.mounts(s.drag(eyes, cheek, left, true).drawn, eyes).stream().allMatch(m -> m.side() > 0));

        int mouth = s.find("mouth_basic");
        if (!s.of(mouth).isEmpty()) {
            Shown up = s.drag(mouth, head.o().add(head.y().scale(0.3 * mesh.headHalfH())), back, false);
            Shown low = s.drag(mouth, head.o().sub(head.y().scale(0.3 * mesh.headHalfH())), back, false);
            check(on + ": the mouth slides up and down the face", up.of(mouth).get(0).center().sub(low.of(mouth).get(0).center()).dot(head.y()) > 0.3 * mesh.headHalfH());
        }
        int tail = s.find("tail_fins");
        check(on + ": a tail's end stays on the tail", PartDrag.hold(s.drawn, tail) == CreatureLook.Hold.FIXED
                && s.drag(tail, s.spine.get(2), down, false).g.equals(s.g));
    }

    /** How far the nearest copy of a part is mounted from a ray. */
    private static double near(Shown s, int part, Vec3 through, Vec3 dir) {
        double best = Double.MAX_VALUE;
        for (var m : PartDrag.mounts(s.drawn, part)) {
            Vec3 d = m.drawn().sub(through);
            best = Math.min(best, d.sub(dir.scale(d.dot(dir))).length());
        }
        return best;
    }

    /** A plane painted on its left half only: a click on the right half goes to the box behind it. */
    private static void clearSkinIsPassedThrough() {
        Img atlas = new Img(16, 16);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 8; x++) atlas.set(x, y, 0xFF808080);
        Vec3 x = new Vec3(1, 0, 0), y = Vec3.UP, z = new Vec3(0, 0, 1), in = new Vec3(0, 0, -1);
        OrientedBox sail = OrientedBox.skinned(Vec3.ZERO, x, y, z, 0.5, 0.5, 0, dev.primordia.core.look.Skin.box(0, 0, 16, 16, 0, false));
        OrientedBox back = new OrientedBox(new Vec3(0, 0, -1), x, y, z, 0.5, 0.5, 0.1, OrientedBox.Paint.BASE);
        var boxes = List.of(sail, back);
        // The north face runs from the creature's right to its left: +x is u = 0.
        check("a click on the painted half takes the sail", EditorGeometry.raycastSeen(new Vec3(0.25, 0, 5), in, boxes, atlas).box() == 0);
        check("a click on its clear half takes what is behind", EditorGeometry.raycastSeen(new Vec3(-0.25, 0, 5), in, boxes, atlas).box() == 1);
        check("where the plain ray would take the sail", EditorGeometry.raycast(new Vec3(-0.25, 0, 5), in, boxes).box() == 0);
        check("and with nothing behind it, nothing", EditorGeometry.raycastSeen(new Vec3(-0.25, 0, 5), in, List.of(sail), atlas) == null);
        // A hollow box: through the clear front onto the inside of its painted back.
        OrientedBox hollow = OrientedBox.skinned(Vec3.ZERO, x, y, z, 0.25, 0.25, 0.25, dev.primordia.core.look.Skin.box(0, 0, 4, 4, 4, false));
        Img far = new Img(16, 16);
        for (int v = 4; v < 8; v++) for (int u = 12; u < 16; u++) far.set(u, v, 0xFF808080);
        var hit = EditorGeometry.raycastSeen(new Vec3(0, 0, 5), in, List.of(hollow), far);
        check("the inside of a far face shows through a clear near one", hit != null && Math.abs(hit.point().z() + 0.25) < 1e-6);
    }

    /** From some side, every part is what a click on it finds, and its two copies are told apart by their side. */
    private static void everyPartCanBePointedAt() {
        // With an insect's wings too: their blades are cut out of a plane, where the other parts here are solid.
        Shown s = Shown.of(GenomeEdits.addPart(creature(null), parts.get("primordia:wing_insect").orElseThrow()));
        Set<Integer> found = new java.util.HashSet<>();
        int solid = 0, seen = 0;
        for (int turn = 0; turn < 8; turn++) {
            double a = Math.PI * turn / 4;
            Vec3 in = new Vec3(Math.cos(a) * 0.9, -0.43, Math.sin(a) * 0.9).normalize(), right = in.cross(Vec3.UP).normalize(), up = right.cross(in);
            for (double u = -1.5; u <= 1.5; u += 0.03) for (double v = -1.5; v <= 1.5; v += 0.03) {
                Vec3 from = new Vec3(0, 0.5, 0).add(right.scale(u)).add(up.scale(v)).sub(in.scale(20));
                var box = EditorGeometry.raycast(from, in, s.drawn.boxes());
                var hit = EditorGeometry.raycastSeen(from, in, s.drawn.boxes(), s.atlas);
                boolean part = box != null && PartDrag.ownerOf(box, s.drawn) >= 0;
                if (part) solid++;
                if (hit == null) continue;
                int owner = PartDrag.ownerOf(hit, s.drawn);
                if (owner >= 0) found.add(owner);
                if (owner >= 0 && part) seen++; // a part seen through a gap in the coat over it is not one that takes too much
            }
        }
        for (String id : WORN) check(id + " can be pointed at", found.contains(s.find(id)));
        check("parts take no more of the screen than they are painted on (" + seen + " of " + solid + " spots)", seen < solid);
        for (String id : List.of("leg_stout", "wing_feather", "arm_claw", "eyes_basic")) for (String kit : new String[]{null, "primordia:kit_home_woolly"}) {
            Shown on = Shown.of(creature(kit));
            int i = on.find(id), copies = on.g.parts().get(i).instances();
            double[] x = new double[2];
            int[] n = new int[2];
            for (int k = 0; k < on.drawn.boxes().size(); k++) {
                if (on.drawn.owners().get(k) != i) continue;
                int c = PartDrag.copyOf(on.drawn, k, copies);
                x[c] += on.drawn.boxes().get(k).center().x();
                n[c]++;
            }
            check(id + ": a pair's two copies are one on each side", copies == 2 && n[0] == n[1] && n[0] > 0 && x[0] * x[1] < 0);
        }
    }

    /** A species' own eye and mouth sizes still don't show on a sculpted head: only what a player sets does. */
    private static void speciesFacesStay() {
        Shown s = Shown.of(creature("primordia:kit_home_woolly"));
        for (String id : List.of("eyes_basic", "mouth_basic")) {
            int i = s.find(id);
            Shown other = s.with(i, GenomeEdits.withScale(s.g.parts().get(i), 0.75));
            check("a wild species' " + id + " still fits the skull", Math.abs(volume(other.of(i)) - volume(s.of(i))) < 1e-9);
        }
    }

    private static void homeBodyFollowsTheSpine() {
        Genome g = creature("primordia:kit_home_woolly");
        check("a body worn at its spine's size stays as it is", HomeBodies.refit(g).equals(g));
        Genome thick = HomeBodies.refit(GenomeEdits.reshape(g, g.spineLength(), g.maxRadius() * 1.3));
        check("thickening the spine thickens the home body", volume(body(Shown.of(thick))) > volume(body(Shown.of(g))) * 1.2);
        Genome plain = creature(null);
        check("a plain body has nothing to refit", HomeBodies.refit(plain) == plain);
    }

    private static List<OrientedBox> body(Shown s) { return s.drawn.boxes().subList(0, s.body); }

    private static double volume(List<OrientedBox> boxes) {
        double v = 0;
        for (OrientedBox b : boxes) v += b.hx() * b.hy() * b.hz();
        return v;
    }
}
