package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.look.Ramp;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;

/** The Tidepool look: colour ramps, the art rules the style guide says code should enforce, and the posed kit. */
final class LookTests {
    private LookTests() {}

    static final List<String> ART = LookPreview.ART_IDS;
    /** Bones each slot's art must have, besides socket. */
    static final Map<PartSlot, List<String>> REQUIRED = Map.of(
            PartSlot.EYES, List.of("eye"), PartSlot.MOUTH, List.of("jaw"), PartSlot.LEG, List.of("ik_upper", "ik_lower", "ik_foot"), PartSlot.DETAIL, List.of(),
            PartSlot.WING, List.of("wing_arm"), PartSlot.FIN, List.of(),
            PartSlot.ARM, List.of("ik_upper", "ik_lower", "hand"), PartSlot.BODY, List.of());
    /** Each art part's slot, from the preview's part list. */
    static PartSlot slot(String id) { return LookPreview.PARTS.get("primordia:" + id).orElseThrow().slot(); }
    // Teeth, pupils, mouth, claws; then the redesign's bone colours (horn root, ringed horn, nose), which keep horns,
    // antlers and spurs looking like bone on every paint.
    static final Set<Integer> FIXED = Set.of(0xF2EEE3, 0x1E1B26, 0xEDE3C8, 0x8E3B4A, 0x5A2133, 0xF0F0F0, 0xB8A784,
            0x8F8066, 0x6B5E4C, 0x2A262B);
    /** The ramps of bone, gum, nose, claw and venom, and the white of an eye that the finer parts are painted from (tools/art/redesign/sculpt.py and fine.py). */
    static final Set<Integer> FINE = Set.of(0xF3EAD0, 0xDDCFAC, 0xB8A784, 0x8F8066, 0x6B5E4C, 0xB85560, 0x8E3B4A, 0x5A2133, 0x2E101C,
            0x7A707C, 0x5E5662, 0x463F4A, 0x302B35, 0x221E26, 0x8A7E70, 0x685D52, 0x4A423C, 0x342E2B, 0x221E1D, 0x1C171B, 0xF1EADB, 0xB8B0A2, 0xD9F07A, 0xA9CF4A, 0x749E34, 0x2A2438, 0x3C3450);

    static void run() {
        FaceTests.run();
        twoMouths();
        seatedOnTheBack();
        paintPicker();
        ramps();
        artFollowsTheRules();
        finerParts();
        wildSizes();
        wildEyes();
        lookBuildsAndPoses();
        redesignedBodies();
        headPieces();
        mobPieces();
        LocomotionTests.run();
        headParts();
        firstPerson();
        quirks();
        sculptedParts();
        vertebraeShapeTheKit();
        mouthsAndEyesResize();
        extremeBends();
        tierFourWearsTierThree();
        alienHeadsMeetTheirNecks();
        wildLongnecksHoldTheirHeadsUp();
    }

    /**
     * Wild longnecks were drawn with their heads just in front of their chests: a spine turns only a quarter of its bends.
     * Theirs stand up by the whole bend, saved ones too, and come down to eat, sleep and bite. The same body in a
     * player's own design keeps its neck, and nothing but the neck and head moves.
     */
    static void wildLongnecksHoldTheirHeadsUp() {
        int plan = 0;
        while (!dev.primordia.core.wild.BodyPlan.ALL.get(plan).name().equals("longneck")) plan++;
        Map<String, PartDefinition> kits = new java.util.HashMap<>();
        Map<String, PartArt> arts = new java.util.HashMap<>();
        for (String id : dev.primordia.core.wild.WildDesigns.kitsOf(dev.primordia.core.wild.BodyPlan.ALL.get(plan))) {
            try (java.io.InputStream geo = LookTests.class.getResourceAsStream("/assets/primordia/parts/" + id.substring(id.indexOf(':') + 1) + "/geo.json")) {
                GeoModel model = GeoModel.parse(new String(geo.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                kits.put(id, new PartDefinition(id, PartSlot.BODY, 0, 0, new dev.primordia.core.part.Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.3));
                arts.put(id, new PartArt(id, model, new Img(model.textureWidth(), model.textureHeight()), null, null, PartAnim.NONE));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        }
        PartLookup parts = id -> kits.containsKey(id) ? java.util.Optional.of(kits.get(id)) : LookPreview.PARTS.get(id);
        ArtLookup art = ArtLookup.of(arts);
        List<PartDefinition> pool = List.of(LookPreview.PARTS.get("primordia:leg_stout").orElseThrow(),
                LookPreview.PARTS.get("primordia:mouth_grazer").orElseThrow(), LookPreview.PARTS.get("primordia:eyes_basic").orElseThrow());
        var still = new CreatureRig.Motion(0, 1, 0, 0);
        for (int seed = 0; seed < 12; seed++) {
            Genome wild = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(seed), plan, pool, List.of(), parts);
            Genome own = new Genome(wild.format(), wild.id(), wild.name(), new java.util.UUID(1, 2), wild.segments(), wild.spineLength(), wild.parts(),
                    wild.paint(), wild.generation(), 0, wild.build());
            String who = "longneck #" + seed + ": ";
            CreatureRig up = new CreatureRig(wild, parts), plain = new CreatureRig(own, parts);
            check(who + "a wild one has a long neck, a player's design in its body does not", up.longNeck() && !plain.longNeck());
            check(who + "its body stands as it did", up.bodyHeight() == plain.bodyHeight()
                    && up.pose(still, CreatureRig.FLAT).legs().equals(plain.pose(still, CreatureRig.FLAT).legs())
                    && up.pose(still, CreatureRig.FLAT).spine().subList(0, 7).equals(plain.pose(still, CreatureRig.FLAT).spine().subList(0, 7)));
            CreatureLook look = CreatureLook.build(wild, parts, up, art);
            var eat = still.withLife(new dev.primordia.core.anim.Life(0, 1, 0, 0, 0, 0, 1, 0, false));
            var sleep = still.withLife(new dev.primordia.core.anim.Life(0, 0, 0, 0, 1, 0, 1, 0, false));
            double raised = 0;
            for (var pose : List.of(Map.entry(still, 0.0), Map.entry(eat, 0.0), Map.entry(still, 0.5), Map.entry(sleep, 0.0))) {
                var mesh = look.mesh(parts, up, up.pose(pose.getKey(), CreatureRig.FLAT), pose.getKey(), pose.getValue(), FaceInput.NONE);
                check(who + "every piece touches the rest", apart(mesh.boxes().subList(0, look.bodyBoxes())) == null);
                double head = mesh.head().o().y(), back = up.bodyHeight() + wild.maxRadius();
                if (pose.getKey() == still && pose.getValue() == 0) {
                    raised = head;
                    check(who + "the head stands well over the back (" + head + " over " + back + ")", head > back + 0.35);
                } else check(who + "the head comes down to eat, bite and sleep (" + head + " from " + raised + ")", head < raised - 0.4);
                if (pose.getKey() == eat) check(who + "the head reaches the ground to eat (" + head + ")", head < 0.65 && head > 0);
            }
        }
    }

    /**
     * Sky's playtest: a plate train's head floated in front of its body. A sculpted neck was stretched as if it were
     * as long as the plain neck box, and ended at the plain head's back, so a short sculpted neck on a long spine
     * left a gap on both sides. Every sculpted alien body must hang together: each piece of its kit touches the rest.
     */
    static void alienHeadsMeetTheirNecks() {
        Map<String, PartDefinition> defs = new java.util.HashMap<>();
        Map<String, PartArt> arts = new java.util.HashMap<>();
        for (dev.primordia.core.wild.AlienBody b : dev.primordia.core.wild.AlienBody.ALL) {
            String id = "primordia:" + dev.primordia.core.look.BodyKit.PREFIX + b.name();
            try (java.io.InputStream geo = LookTests.class.getResourceAsStream("/assets/primordia/parts/" + dev.primordia.core.look.BodyKit.PREFIX + b.name() + "/geo.json")) {
                if (geo == null) continue;
                GeoModel model = GeoModel.parse(new String(geo.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                defs.put(id, new PartDefinition(id, PartSlot.BODY, 0, 0, new dev.primordia.core.part.Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.5));
                arts.put(id, new PartArt(id, model, new Img(model.textureWidth(), model.textureHeight()), null, null, PartAnim.NONE));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        }
        check("the sculpted alien bodies are found (" + defs.size() + ")", defs.size() >= 10);
        PartLookup parts = PartLookup.of(defs);
        ArtLookup art = ArtLookup.of(arts);
        for (dev.primordia.core.wild.AlienBody b : dev.primordia.core.wild.AlienBody.ALL) {
            if (!defs.containsKey("primordia:" + dev.primordia.core.look.BodyKit.PREFIX + b.name())) continue;
            for (int seed = 0; seed < 4; seed++) {
                Genome g = dev.primordia.core.wild.PlanetNatives.built(b, seed % 2 == 0, 0.6 + 0.3 * seed, new java.util.Random(seed), new java.util.Random(seed * 7L), parts);
                CreatureRig rig = new CreatureRig(g, parts);
                CreatureLook look = CreatureLook.build(g, parts, rig, art);
                var motion = new CreatureRig.Motion(0, 0, 0, 0);
                List<OrientedBox> kit = look.mesh(parts, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, FaceInput.NONE).boxes().subList(0, look.bodyBoxes());
                int[] apart = apart(kit);
                check(b.name() + " #" + seed + ": every piece of the sculpted body touches the rest" + (apart == null ? "" : " (piece " + apart[0] + " of " + kit.size() + " floats)"),
                        apart == null);
            }
        }
    }

    /** A piece not joined to the first through pieces that touch (within a pixel), or null if all are. */
    static int[] apart(List<OrientedBox> boxes) {
        boolean[] seen = new boolean[boxes.size()];
        java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>();
        if (boxes.isEmpty()) return null;
        seen[0] = true;
        todo.add(0);
        while (!todo.isEmpty()) {
            int i = todo.poll();
            for (int j = 0; j < boxes.size(); j++)
                if (!seen[j] && touch(boxes.get(i), boxes.get(j), 0.5 / 16)) {
                    seen[j] = true;
                    todo.add(j);
                }
        }
        for (int i = 0; i < seen.length; i++) if (!seen[i]) return new int[]{i};
        return null;
    }

    /** Whether two boxes, each grown by {@code slack}, overlap (separating axes). */
    static boolean touch(OrientedBox a, OrientedBox b, double slack) {
        Vec3[] as = {a.ax(), a.ay(), a.az()}, bs = {b.ax(), b.ay(), b.az()};
        List<Vec3> axes = new java.util.ArrayList<>(List.of(as));
        axes.addAll(List.of(bs));
        for (Vec3 u : as) for (Vec3 v : bs) {
            Vec3 c = u.cross(v);
            if (c.dot(c) > 1e-9) axes.add(c.scale(1 / Math.sqrt(c.dot(c))));
        }
        Vec3 d = b.center().sub(a.center());
        for (Vec3 n : axes) {
            double ra = Math.abs(a.ax().dot(n)) * a.hx() + Math.abs(a.ay().dot(n)) * a.hy() + Math.abs(a.az().dot(n)) * a.hz() + slack;
            double rb = Math.abs(b.ax().dot(n)) * b.hx() + Math.abs(b.ay().dot(n)) * b.hy() + Math.abs(b.az().dot(n)) * b.hz() + slack;
            if (Math.abs(d.dot(n)) > ra + rb) return false;
        }
        return true;
    }

    /**
     * Sky's crash (a rival city's citizen, "Druith"): tier IV parts have no art of their own and wear tier III's, whose
     * art names the tier III id. The look keyed its sheet by the placement's id but posed by the art's, found no
     * sheet and crashed the renderer. Every part served art named for another id (as a lower tier's art is) must
     * pose exactly as with its own art, in every motion.
     */
    static void tierFourWearsTierThree() {
        ArtLookup own = LookPreview.classpathArt();
        // The art a placement gets names a different part, as tier III's art does when a tier IV part wears it.
        ArtLookup borrowed = id -> own.get(id).map(a -> new PartArt(id + "_3", a.geo(), a.texture(), a.mask(), a.glow(), a.anim()));
        for (String id : ART) {
            Genome g = LookPreview.withPart(id, Paint.DEFAULT);
            boolean ok = true;
            String err = "";
            int mine = 0, worn = 0;
            try {
                CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
                CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, borrowed);
                for (CreatureRig.Motion m : List.of(new CreatureRig.Motion(0, 0, 0, 0), new CreatureRig.Motion(0.3, 2.5, 0.3, 1))) {
                    for (double attack : new double[]{0, 0.5}) {
                        look.mesh(LookPreview.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, attack, new FaceInput(0.3, -0.1, 7, false, false));
                    }
                }
                mine = mesh(g, own).size();
                worn = mesh(g, borrowed).size();
            } catch (RuntimeException e) {
                ok = false;
                err = " (" + e + ")";
            }
            check(id + ": poses with a lower tier's art" + err, ok);
            check(id + ": a lower tier's art draws every box its own does (" + worn + " vs " + mine + ")", ok && worn == mine);
        }
    }

    /**
     * Sky's bug: bending every vertebra all the way up or down broke the model and the head vanished. The spine then
     * heads straight up or down, where "flat forward" has no length; every box must still be whole, the head included.
     */
    static void extremeBends() {
        ArtLookup art = LookPreview.classpathArt();
        Genome base = LookPreview.starter(Paint.DEFAULT);
        for (double bend : new double[]{dev.primordia.core.genome.GenomeEdits.MAX_PITCH, -dev.primordia.core.genome.GenomeEdits.MAX_PITCH,
                0.9 * dev.primordia.core.genome.GenomeEdits.MAX_PITCH, -0.9 * dev.primordia.core.genome.GenomeEdits.MAX_PITCH}) {
            for (boolean headOnly : new boolean[]{false, true}) {
                List<dev.primordia.core.genome.SpineSegment> segs = new java.util.ArrayList<>();
                for (int i = 0; i < base.segments().size(); i++) {
                    var s = base.segments().get(i);
                    boolean bent = !headOnly || i == base.segments().size() - 1;
                    segs.add(new dev.primordia.core.genome.SpineSegment(s.t(), s.radius(), bent ? bend : s.pitchDeg()));
                }
                Genome g = base.withSegments(segs);
                CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
                CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
                String name = "bend " + bend + (headOnly ? " at the head" : " on every vertebra");
                for (CreatureRig.Motion m : List.of(new CreatureRig.Motion(0, 0, 0, 0), new CreatureRig.Motion(0.3, 2.5, 0.3, 1))) {
                    var pose = rig.pose(m, CreatureRig.FLAT);
                    var mesh = look.mesh(LookPreview.PARTS, rig, pose, m, 0.2, new FaceInput(0.3, -0.1, 7, false, false));
                    boolean ok = true;
                    for (OrientedBox b : mesh.boxes()) {
                        ok &= b.hx() > 0 && b.hy() > 0 && b.hz() > 0 && Double.isFinite(b.center().x() + b.center().y() + b.center().z());
                        ok &= Math.abs(Math.abs(b.ax().dot(b.ay().cross(b.az()))) - 1) < 1e-6;
                    }
                    check(name + ": every box is whole", ok);
                    var h = mesh.head();
                    check(name + ": the head has a proper frame", Math.abs(Math.abs(h.x().dot(h.y().cross(h.z()))) - 1) < 1e-6);
                }
            }
        }
    }

    /** Sky's bug: the size slider did nothing on mouths and eyes. Every mouth and eye grows at 150% and shrinks at 50%. */
    static void mouthsAndEyesResize() {
        ArtLookup art = LookPreview.classpathArt();
        for (String id : ART) {
            PartSlot sl = slot(id);
            if (!sl.is(PartSlot.MOUTH) && !sl.is(PartSlot.EYES)) continue;
            Genome g = LookPreview.withPart(id, Paint.DEFAULT);
            int last = g.parts().size() - 1;
            double[] vol = new double[3];
            double[] sizes = {0.5, 1.0, 1.5};
            for (int k = 0; k < 3; k++) {
                List<dev.primordia.core.genome.PartPlacement> ps = new java.util.ArrayList<>(g.parts());
                ps.set(last, dev.primordia.core.genome.GenomeEdits.withScale(ps.get(last), sizes[k]));
                for (OrientedBox b : mesh(g.withParts(ps), art)) vol[k] += b.hx() * b.hy() * b.hz();
            }
            check(id + ": size slider resizes it (" + String.format("%.5f < %.5f < %.5f", vol[0], vol[1], vol[2]) + ")",
                    vol[0] < vol[1] - 1e-7 && vol[1] < vol[2] - 1e-7);
        }
    }

    /**
     * The editor's Shape sliders reach the look: every part with art, stretched, thickened, turned and bent,
     * still poses well-formed boxes, and they differ from the unsculpted part (eyes excepted: they sit in the face).
     */
    static void sculptedParts() {
        ArtLookup art = LookPreview.classpathArt();
        var shape = new dev.primordia.core.genome.PartShape(1.5, 1.4, 0.6, 30, 20, -15);
        for (String id : ART) {
            Genome g = LookPreview.withPart(id, Paint.DEFAULT);
            int last = g.parts().size() - 1;
            List<dev.primordia.core.genome.PartPlacement> ps = new java.util.ArrayList<>(g.parts());
            ps.set(last, ps.get(last).withShape(shape));
            Genome sculpted = g.withParts(ps);
            var plain = mesh(g, art);
            var shaped = mesh(sculpted, art);
            boolean ok = true;
            for (OrientedBox b : shaped) {
                ok &= b.skin() != null && b.hx() > 0 && b.hy() > 0 && b.hz() > 0 && Double.isFinite(b.center().x() + b.center().y() + b.center().z());
                // A piece of a wing's skin is flat, and pulled out of square between its fingers.
                double square = Math.abs(b.ax().dot(b.ay().cross(b.az())));
                ok &= Math.abs(square - 1) < 1e-6 || id.startsWith("wing_") && b.hy() < 1e-2 && square > 0 && Math.abs(b.ay().length() - 1) < 1e-6;
            }
            check(id + ": sculpted, still well-formed", ok);
            if (slot(id).is(PartSlot.EYES)) continue;
            boolean changed = plain.size() != shaped.size();
            for (int i = 0; !changed && i < plain.size(); i++)
                changed = plain.get(i).center().sub(shaped.get(i).center()).length() > 1e-4
                        || Math.abs(plain.get(i).hx() - shaped.get(i).hx()) > 1e-6 || Math.abs(plain.get(i).hy() - shaped.get(i).hy()) > 1e-6;
            check(id + ": Shape sliders change how it looks", changed);
        }
    }

    /** Vertebra thickness at the ends reaches the kit: a fat head vertebra makes a bigger head; the starter is unchanged. */
    static void vertebraeShapeTheKit() {
        ArtLookup art = LookPreview.classpathArt();
        Genome g = LookPreview.starter(Paint.DEFAULT);
        Genome fat = dev.primordia.core.genome.GenomeEdits.sizeVertebra(g, g.segments().size() - 1, 0.4);
        int plain = CreatureLook.build(g, LookPreview.PARTS, new CreatureRig(g, LookPreview.PARTS), art).piece(CreatureLook.Kind.HEAD).h();
        int big = CreatureLook.build(fat, LookPreview.PARTS, new CreatureRig(fat, LookPreview.PARTS), art).piece(CreatureLook.Kind.HEAD).h();
        check("a thicker head vertebra makes a bigger head (" + plain + " -> " + big + " px)", big > plain);
        check("an unsculpted starter keeps its head size", CreatureLook.endFactor(0.274 / 0.376, 0.73) == 1);
    }

    private static List<OrientedBox> mesh(Genome g, ArtLookup art) {
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
        var motion = new CreatureRig.Motion(0.2, 1.0, 0, 0);
        var pose = rig.pose(motion, CreatureRig.FLAT);
        return look.mesh(LookPreview.PARTS, rig, pose, motion, 0, FaceInput.NONE).boxes();
    }

    /** A creature with a second mouth, such as a herd's alpha with a fossil one: its head shows the later, and no part of it is a plain box. */
    static void twoMouths() {
        for (String body : List.of("", "primordia:kit_home_woolly", "primordia:kit_home_grazer")) for (String second : List.of("mouth_basic", "mouth_spitter", "mouth_grazer")) {
            Genome g = starterOn(body);
            g = dev.primordia.core.genome.GenomeEdits.addPart(g, RealParts.PARTS.get("primordia:" + second).orElseThrow());
            BodyMesher.Built b = posed(g, 0, 0);
            check("two mouths: no plain box on " + body + " with " + second, b.boxes().stream().noneMatch(x -> x.skin() == null));
            check("two mouths: the later one shows on " + body + " with " + second, b.owners().contains(g.parts().size() - 1));
        }
    }

    /** What stands on a sculpted back or head goes with it: it once hopped between the boxes of the hide as the back bent, and a sail shook with every step. */
    static void seatedOnTheBack() {
        double worst = 0;
        String where = "";
        // Bodies and places on the back where it hopped by one to five pixels.
        Map<String, Double> places = Map.of("home_strider", 0.42, "home_grazer", 0.6, "strutter", 0.54, "home_woolly", 0.15, "home_moa", 0.8, "home_sabrecat", 0.7);
        for (var place : places.entrySet()) for (String part : List.of("detail_sail", "spikes_back")) for (java.util.UUID author : List.of(new java.util.UUID(1, 2), dev.primordia.core.wild.WildDesigns.WILD)) {
            Genome g = dev.primordia.core.genome.GenomeEdits.addPart(starterOn("primordia:kit_" + place.getKey()), RealParts.PARTS.get("primordia:" + part).orElseThrow());
            int at = g.parts().size() - 1;
            PartPlacement p = g.parts().get(at);
            g = dev.primordia.core.genome.GenomeEdits.setPart(g, at, new PartPlacement(p.partId(), place.getValue(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
            g = new Genome(g.format(), g.id(), g.name(), author, g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
            Vec3 before = null, last = null;
            for (int f = 0; f < 96; f++) {
                double phase = f / 96.0;
                CreatureRig.Motion m = new CreatureRig.Motion(phase, 100 + 0.6 * phase, 0.3 * Math.sin(2 * Math.PI * phase), 1);
                BodyMesher.Built b = BodyMesher.built(g, RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, FaceInput.NONE);
                Vec3 now = b.mesh().mounts().get(at).get(0).drawn();
                // How far it is from where it would be if it went on as it did.
                double hop = before == null ? 0 : now.sub(last.scale(2)).add(before).length() * 16;
                if (hop > worst) {
                    worst = hop;
                    where = part + " on " + place.getKey();
                }
                before = last;
                last = now;
            }
        }
        check("on the back: nothing hops in a walk, at most " + worst + " px, " + where, worst < 0.15);
    }

    private static Genome starterOn(String body) {
        Genome g = LookPreview.starter(new Paint(0x3A2A22, 0xC8A878, 0x3A2A28, "solid"));
        return body.isEmpty() ? g : dev.primordia.core.part.HomeBodies.wear(g, body, RealParts.PARTS);
    }

    private static BodyMesher.Built posed(Genome g, double phase, double moving) {
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
        CreatureRig.Motion m = new CreatureRig.Motion(phase, 1, 0, moving);
        return BodyMesher.built(g, RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, look, FaceInput.NONE);
    }

    static void ramps() {
        int[] r = Ramp.of(0x6B5A3E);
        check("ramp mid is the chosen colour when it needs no clamping", r[Ramp.MID] == 0x6B5A3E);
        check("ramp steps get darker from highlight to deep", lum(r[0]) > lum(r[1]) && lum(r[1]) > lum(r[2]) && lum(r[2]) > lum(r[3]) && lum(r[3]) > lum(r[4]));
        int[] white = Ramp.of(0xFFFFFF), black = Ramp.of(0x000000);
        check("pure white is pulled in so it still shades", lum(white[Ramp.MID]) < 0.9 * 255 && lum(white[Ramp.HIGHLIGHT]) > lum(white[Ramp.MID]));
        check("pure black is lifted so it still shades", lum(black[Ramp.MID]) > 40 && lum(black[Ramp.DEEP]) < lum(black[Ramp.MID]));
        check("greys snap to the nearest of five levels", Ramp.step(240) == 0 && Ramp.step(200) == 1 && Ramp.step(140) == 2 && Ramp.step(90) == 3 && Ramp.step(10) == 4);
        // Shadows of a green turn toward blue: their blue share grows.
        int[] g = Ramp.of(0x4C9A3A);
        check("shadows shift hue toward blue", share(g[Ramp.SHADOW], 0) > share(g[Ramp.MID], 0));
        check("lights shift hue toward yellow", share(g[Ramp.LIGHT], 2) > share(g[Ramp.MID], 2));
    }

    static double lum(int c) { return 0.3 * ((c >> 16) & 255) + 0.59 * ((c >> 8) & 255) + 0.11 * (c & 255); }

    /** Fraction of a channel (0 blue, 1 green, 2 red) in a colour. */
    static double share(int c, int ch) {
        int r = (c >> 16) & 255, gg = (c >> 8) & 255, b = c & 255;
        double sum = r + gg + b + 1e-9;
        return (ch == 0 ? b : ch == 1 ? gg : r) / sum;
    }

    static void artFollowsTheRules() {
        ArtLookup art = LookPreview.classpathArt();
        for (String id : ART) {
            PartArt a = art.get("primordia:" + id).orElse(null);
            check(id + ": art loads", a != null);
            if (a == null) continue;
            GeoModel geo = a.geo();
            var socket = geo.bone("socket");
            check(id + ": has a socket bone at the origin", socket.isPresent() && socket.get().pivot().length() < 1e-9);
            for (String b : REQUIRED.get(slot(id))) check(id + ": has bone " + b, geo.bone(b).isPresent());
            boolean fine = geo.bones().stream().flatMap(b -> b.cubes().stream()).anyMatch(c -> !c.px().equals(c.size()));
            boolean grid = true, uvInside = true, inflate = true;
            for (GeoModel.Bone b : geo.bones()) {
                for (GeoModel.Cube c : b.cubes()) {
                    // An eye's pupil and lashes are one plain colour each, and may be parts of a pixel big.
                    grid &= b.name().equals("pupil") || b.name().equals("lash") || whole(c.px().x()) && whole(c.px().y()) && whole(c.px().z());
                    // A finer part is built of turned pieces, which land between the lines.
                    grid &= fine || half(c.origin().x()) && half(c.origin().y()) && half(c.origin().z());
                    double i = c.inflate();
                    inflate &= i == 0 || i == 0.25 || i == 0.5 || Math.abs(i) == 0.01;
                    int bw = (int) (2 * c.px().z() + 2 * c.px().x()), bh = (int) (c.px().z() + c.px().y());
                    uvInside &= c.u() >= 0 && c.v() >= 0 && c.u() + bw <= geo.textureWidth() && c.v() + bh <= geo.textureHeight();
                }
            }
            check(id + ": cube sizes are whole pixels and origins on half pixels", grid);
            check(id + ": inflate only 0.25, 0.5 or +-0.01", inflate);
            check(id + ": every box-UV block fits the texture", uvInside);
            check(id + ": texture matches the geometry's texture size", a.texture().w() == geo.textureWidth() && a.texture().h() == geo.textureHeight());
            check(id + ": mask is the texture's size", a.mask().w() == a.texture().w() && a.mask().h() == a.texture().h());
            boolean alpha = true, greys = true, mask = true;
            int opaque = 0, glowing = 0;
            for (int y = 0; y < a.texture().h(); y++) {
                for (int x = 0; x < a.texture().w(); x++) {
                    int t = a.texture().get(x, y), al = Img.alpha(t);
                    alpha &= al == 0 || al == 255;
                    if (al == 0) continue;
                    opaque++;
                    int ch = a.channel(x, y);
                    mask &= ch >= 0;
                    int rgb = t & 0xFFFFFF;
                    if (ch == 3) greys &= FIXED.contains(rgb) || isGrey(rgb) || fine && FINE.contains(rgb);
                    else greys &= isGrey(rgb) && (fine || Ramp.GREYS[Ramp.step(rgb & 255)] == (rgb & 255));
                    int m = a.mask().get(x, y) & 0xFFFFFF;
                    mask &= m == 0xFF0000 || m == 0x00FF00 || m == 0x0000FF || m == 0 || fine && m == 0xFFFFFF;
                    if (a.glow() != null && Img.alpha(a.glow().get(x, y)) > 0) glowing++;
                }
            }
            check(id + ": texture alpha is only 0 or 255", alpha);
            check(id + ": texture uses the five greys or listed fixed colours", greys);
            check(id + ": every opaque pixel is masked red, green, blue or black (an iris white)", mask);
            // Glowing irises are most of a tiny eye sheet; on everything else glow stays a sparse accent.
            check(id + ": glow covers under 5% of opaque pixels (eyes: under half)", glowing <= opaque * (id.startsWith("eyes_") ? 0.5 : 0.05));
            if (a.glow() != null) check(id + ": glow matches the texture's size", a.glow().w() == a.texture().w() && a.glow().h() == a.texture().h());
        }
    }

    /** The parts drawn finer (tools/art/redesign/fine.py): their size in the world, their eyes, and joining one to another. */
    static void finerParts() {
        ArtLookup art = RealParts.art();
        // Small eyes made of moving pieces (LivingEye), picked by Sky on 27 Dec 2026.
        for (String id : List.of("eyes_basic", "eyes_slit", "eyes_cluster", "eyes_turret", "eyes_stalk",
                "eyes_almond", "eyes_dot", "eyes_orb", "eyes_beads", "eyes_lantern", "eyes_lidded", "eyes_glow", "eyes_goat", "eyes_doe", "eyes_owl", "eyes_gecko", "eyes_frog", "eyes_hawk", "eyes_masked", "eyes_cuttle")) {
            Genome with = LookPreview.starter(Paint.DEFAULT);
            with = with.withParts(with.parts().stream().map(p -> p.partId().contains(":eyes_") ? new PartPlacement("primordia:" + id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()) : p).toList());
            CreatureRig rig = new CreatureRig(with, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(with, RealParts.PARTS, rig, art);
            var still = new CreatureRig.Motion(0, 0, 0, 0);
            LivingSkin skin = LivingSkin.of(look, look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE));
            int blinks = 0, open = 0;
            Set<Long> ways = new java.util.HashSet<>();
            for (int i = 0; i < 1200; i++) { // a minute; the living eyes come after any beads
                var m = new CreatureRig.Motion(0, i / 20.0, 0, 0);
                var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0, FaceInput.NONE);
                List<Integer> pupils = new ArrayList<>();
                for (int k = 0; k < mesh.boxes().size(); k++) if (!skin.pupil(mesh.boxes().get(k)).isEmpty()) pupils.add(k);
                if (pupils.isEmpty()) blinks++; else open++;
                if (pupils.size() >= 2) ways.add(Math.round(100 * mesh.boxes().get(pupils.get(pupils.size() - 1)).center().sub(mesh.head().o()).dot(mesh.head().x())));
            }
            var rest = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE).boxes();
            check(id + " keeps its pupils far away", dev.primordia.core.anim.MeshLod.withoutSmall(rest).stream().filter(b -> !skin.pupil(b).isEmpty()).count() >= 2);
            check(id + " blinks now and then (" + blinks + " of 1200 frames)", blinks > 4 && blinks < 120);
            check(id + " looks about (" + ways.size() + " places)", ways.size() >= 3);
        }
        double alone = gaze(null);
        check("the eyes follow who comes close", gaze(new Vec3(1.2, 1, 2.5)) > alone + 0.005 && gaze(new Vec3(-1.2, 1, 2.5)) < alone - 0.005);
        check("but not who stands behind it or far off", Math.abs(gaze(new Vec3(1.2, 1, -3)) - alone) < 1e-6 && Math.abs(gaze(new Vec3(4, 1, 12)) - alone) < 1e-6);
        check("an iris stands out from an orange hide", PartArt.iris(0xA3542A, 4) != 0xB8742A && PartArt.iris(0xA3542A, 1) != 0xB8742A);
        PartArt fine = art.get("primordia:mouth_basic").orElseThrow(), joined = art.get("primordia:mouth_crusher").orElseThrow().joined(fine, "x_");
        check("a finer part joined to another keeps its own pixels", joined.geo().bone("x_socket").orElseThrow().cubes().get(0).px()
                .equals(fine.geo().bone("socket").orElseThrow().cubes().get(0).px()));
        for (String id : List.of("mouth_basic", "mouth_fangs", "mouth_grazer", "leg_fast", "leg_padded", "detail_horns", "brow_ridges", "back_ridge", "tail_blade",
                "mouth_crusher", "mouth_beak", "mouth_filter", "mouth_tusks", "mouth_spitter", "mouth_mandibles", "mouth_proboscis", "leg_stout", "leg_jumper",
                "leg_armored", "leg_strider", "leg_paddle", "leg_talon", "leg_insect", "detail_frill", "detail_crest", "detail_sail", "tail_fins", "arm_grasper"))
            for (int tier = 2; tier <= 3; tier++)
                check(id + " is as fine at level " + tier, art.get("primordia:" + id + "_" + tier).orElseThrow().geo().bones().stream()
                        .flatMap(b -> b.cubes().stream()).noneMatch(c -> c.px().equals(c.size()) && c.size().length() > 0));
    }

    /** How far to its right a creature's pupils sit on average over a minute, with something near it to look at or null. */
    private static double gaze(Vec3 watch) {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        LivingSkin skin = LivingSkin.of(look, look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE));
        double sum = 0;
        int all = 0;
        for (int i = 0; i < 600; i++) {
            var m = new CreatureRig.Motion(0, i / 10.0, 0, 0);
            var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0, FaceInput.NONE.watching(watch));
            for (OrientedBox b : mesh.boxes()) if (!skin.pupil(b).isEmpty()) {
                sum += b.center().sub(mesh.head().o()).dot(mesh.head().x());
                all++;
            }
        }
        return sum / all;
    }

    /** A wild species has eyes of its kind of animal, never another planet's; and the eyes a biome's fossils gained change nothing else of its animals. */
    static void wildEyes() {
        Set<String> late = Set.of("goat", "doe", "owl", "gecko", "frog", "hawk", "masked"), worn = new java.util.HashSet<>();
        boolean home = true, same = true;
        for (long world = 1; world <= 12; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(world, row, i);
            for (var p : g.parts()) if (p.partId().contains(":eyes_")) {
                worn.add(p.partId());
                home &= RealParts.PARTS.get(p.partId()).orElseThrow().unlock().type() != dev.primordia.core.progress.UnlockRule.Type.ALIEN;
            }
            String biome = WildSheet.BIOMES[row][1];
            List<PartDefinition> common = RealParts.ALL.values().stream().filter(d -> d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.STARTER).toList();
            Genome before = dev.primordia.core.wild.WildDesigns.generate(new java.util.Random(world * 31 + biome.hashCode() * 0x9E3779B97F4A7C15L + i),
                    dev.primordia.core.wild.BodyPlan.forSpecies(world, biome, i), common,
                    RealParts.natives(row).stream().filter(d -> !late.contains(d.id().replace("primordia:eyes_", ""))).toList(), RealParts.PARTS);
            same &= before.equals(g);
        }
        check("wild species wear many kinds of eyes (" + worn.size() + ")", worn.size() >= 10);
        check("no wild species of home has another planet's eyes", home);
        check("a biome's new eyes leave its species as they were", same);

        // One animal in a great many has another kind's eyes, and is the same animal otherwise.
        int born = 0, odd = 0;
        boolean homely = true, alone = true;
        Set<String> strange = new java.util.HashSet<>();
        for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Genome g = RealParts.species(3, row, i);
            if (g.parts().stream().noneMatch(p -> p.partId().contains(":eyes_"))) continue;
            for (long roll = 0; roll < 3000; roll++) {
                Genome one = dev.primordia.core.wild.WildDesigns.oddEyed(g, roll * 0x9E3779B97F4A7C15L + row * 31L + i, RealParts.PARTS);
                born++;
                if (one.equals(g)) continue;
                odd++;
                for (int k = 0; k < g.parts().size(); k++) {
                    String was = g.parts().get(k).partId(), is = one.parts().get(k).partId();
                    if (was.equals(is)) continue;
                    strange.add(is);
                    alone &= was.contains(":eyes_") && is.contains(":eyes_");
                    var how = RealParts.PARTS.get(is).orElseThrow().unlock().type();
                    homely &= how != dev.primordia.core.progress.UnlockRule.Type.ALIEN && how != dev.primordia.core.progress.UnlockRule.Type.MOB;
                }
                alone &= one.id().equals(g.id()) && one.parts().size() == g.parts().size() && dev.primordia.core.wild.WildDesigns.valid(one, RealParts.PARTS);
            }
        }
        double share = (double) born / Math.max(1, odd);
        check("about one wild animal in " + dev.primordia.core.wild.WildDesigns.ODD_EYED + " has another kind's eyes (one in " + Math.round(share) + ")",
                share > 0.8 * dev.primordia.core.wild.WildDesigns.ODD_EYED && share < 1.3 * dev.primordia.core.wild.WildDesigns.ODD_EYED);
        check("odd eyes are of many kinds (" + strange.size() + "), none a mob's own or another planet's", strange.size() >= 10 && homely);
        check("odd eyes change nothing else of the animal", alone);
    }

    /** Wild species' muzzles, legs and tails are sized to their bodies, and that changes no trait and breaks no limit. */
    static void wildSizes() {
        boolean same = true, valid = true, cowl = true, again = true;
        int changed = 0, seen = 0;
        for (long world = 1; world <= 12; world++) for (int row = 0; row < 8; row++) for (int i = 0; i < 6; i++) {
            Genome g = RealParts.species(world, row, i);
            if (g.parts().stream().noneMatch(p -> p.partId().contains(":kit_home_"))) continue;
            seen++;
            List<dev.primordia.core.genome.PartPlacement> plain = new java.util.ArrayList<>();
            for (var p : g.parts()) plain.add(p.withShape(p.partId().contains(":leg_") ? p.shape().withLength(1.05).withWidth(1) : p.shape()));
            Genome before = g.withParts(plain);
            Genome fitted = dev.primordia.core.wild.WildDesigns.fitted(before, "mammal", RealParts.PARTS);
            if (!fitted.equals(before)) changed++;
            same &= dev.primordia.core.part.StatCalculator.profile(fitted, RealParts.PARTS).stats()
                    .equals(dev.primordia.core.part.StatCalculator.profile(before, RealParts.PARTS).stats());
            valid &= dev.primordia.core.wild.WildDesigns.valid(g, RealParts.PARTS);
            cowl &= g.parts().stream().allMatch(p -> !p.partId().endsWith(":head_cowl") || p.seg() > 0.9);
            again &= g.equals(RealParts.species(world, row, i));
        }
        check("sizing changes no species' stats", same);
        check("most species are sized to their bodies (" + changed + " of " + seen + ")", seen > 100 && changed > seen * 0.8);
        check("sized species keep every limit", valid);
        check("a cowl of hair sits on the head", cowl);
        check("a species is the same every time", again);
    }

    static boolean whole(double v) { return Math.abs(v - Math.rint(v)) < 1e-9; }

    static boolean half(double v) { return whole(v * 2); }

    /** The parts of Minecraft's mobs are drawn wherever they are put, sit against the body, look the same at every tier and wake up in a fight. */
    static void mobPieces() {
        String off = "", still = "";
        for (String home : List.of("critter", "otter", "longneck", "moa")) for (String part : List.of("wither_heads", "blaze_rods", "blaze_rods_3", "mooshroom_caps", "guardian_spikes", "guardian_spikes_2",
                "creeper_pods", "creeper_pods_3", "ravager_horns", "ravager_horns_3", "squid_arms", "breeze_coil", "puffer_spines", "puffer_spines_2", "woolly_fleece", "shulker_lid", "shulker_lid_3", "strider_bristles", "hoglin_mane", "bee_stinger", "fox_brush", "phantom_wings", "phantom_wings_2")) {
            Genome base = starterOn("primordia:kit_home_" + home), g = dev.primordia.core.genome.GenomeEdits.addPart(base, RealParts.PARTS.get("primordia:" + part).orElseThrow());
            int at = g.parts().size() - 1;
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
            var motion = new CreatureRig.Motion(0.3, 0, 0, 0);
            var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, FaceInput.NONE);
            List<OrientedBox> own = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
            for (int i = 0; i < mesh.boxes().size(); i++) (mesh.owners().get(i) == at ? own : rest).add(mesh.boxes().get(i));
            double gap = 99, wide = 0;
            for (OrientedBox b : own) for (OrientedBox o : rest) gap = Math.min(gap, b.center().sub(o.center()).length());
            for (OrientedBox b : own) wide = Math.max(wide, Math.abs(b.center().x()));
            if (own.isEmpty() || gap > 0.6 || wide > 4) off += " " + part + " on " + home;
            var later = new CreatureRig.Motion(0.3, 0.7, 0, 0);
            var after = look.mesh(RealParts.PARTS, rig, rig.pose(later, CreatureRig.FLAT), later, 0, FaceInput.NONE);
            boolean moved = false;
            for (int i = 0; i < Math.min(after.boxes().size(), mesh.boxes().size()); i++) if (mesh.owners().get(i) == at) moved |= after.boxes().get(i).center().sub(mesh.boxes().get(i).center()).length() > 1e-4;
            if (!moved) still += " " + part + " on " + home;
        }
        check("the parts of Minecraft's mobs are drawn against the body, at every tier:" + off, off.isEmpty());
        check("they breathe or sway while their owner stands:" + still, still.isEmpty());
    }

    /** The head pieces sit on the head and are drawn on both sides, at every tier; and a swing leaves them as it found them. */
    static void headPieces() {
        String off = "", snaps = "";
        for (String home : List.of("critter", "otter", "woolly", "longneck", "moa")) for (String part : List.of("head_cowl", "head_casque", "head_jowls", "gill_slits", "horns_ram", "horns_ram_2", "horns_ram_3",
                "horns_goat", "warden_horns", "axolotl_gills", "warden_chest")) {
            Genome g = dev.primordia.core.genome.GenomeEdits.addPart(starterOn("primordia:kit_home_" + home), RealParts.PARTS.get("primordia:" + part).orElseThrow());
            int at = g.parts().size() - 1;
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
            var still = new CreatureRig.Motion(0.3, 0, 0, 0);
            var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE);
            List<OrientedBox> own = new java.util.ArrayList<>();
            for (int i = 0; i < mesh.boxes().size(); i++) if (mesh.owners().get(i) == at) own.add(mesh.boxes().get(i));
            double left = 0, right = 0, near = 99, head = mesh.headHalfW() + mesh.headHalfH() + mesh.headHalfL();
            for (OrientedBox b : own) {
                left = Math.min(left, b.center().x());
                right = Math.max(right, b.center().x());
                near = Math.min(near, b.center().sub(mesh.head().o()).length());
            }
            if (own.isEmpty() || Math.abs(left + right) > 0.02 || !part.equals("warden_chest") && near > head) off += " " + part + " on " + home;
            var after = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0.999, FaceInput.NONE).boxes();
            for (int i = 0; i < mesh.boxes().size() && after.size() == mesh.boxes().size(); i++)
                if (mesh.owners().get(i) == at && after.get(i).ay().sub(mesh.boxes().get(i).ay()).length() > 0.12) { snaps += " " + part + " on " + home; break; }
        }
        check("head pieces sit on the head, alike on both sides:" + off, off.isEmpty());
        check("no head piece snaps back when a swing ends:" + snaps, snaps.isEmpty());
    }

    static boolean isGrey(int rgb) { return ((rgb >> 16) & 255) == (rgb & 255) && ((rgb >> 8) & 255) == (rgb & 255); }

    /**
     * A redesigned body (horns, ear plates, back spikes, spurs, tail blade, keel, talon legs) and its body build: the
     * build changes the kit, the piece count stays near the design's budget, and far away the smallest pieces drop.
     */
    static void redesignedBodies() {
        ArtLookup art = LookPreview.classpathArt();
        Genome g = LookPreview.starter(Paint.DEFAULT);
        List<dev.primordia.core.genome.PartPlacement> parts = new java.util.ArrayList<>();
        for (var p : g.parts()) if (!p.partId().contains("leg")) parts.add(p);
        g = g.withParts(parts);
        for (String id : List.of("leg_talon", "leg_talon", "horns_ram", "ear_plates", "spikes_back", "shoulder_spurs", "tail_blade",
                "torso_keel", "brow_ridges", "eyes_slit"))
            g = dev.primordia.core.genome.GenomeEdits.addPart(g, LookPreview.PARTS.get("primordia:" + id).orElseThrow());
        Genome low = g.withBuild(new dev.primordia.core.genome.BodyBuild(0.7, 1.2, 0.85));
        CreatureLook plain = CreatureLook.build(g, LookPreview.PARTS, new CreatureRig(g, LookPreview.PARTS), art);
        CreatureLook built = CreatureLook.build(low, LookPreview.PARTS, new CreatureRig(low, LookPreview.PARTS), art);
        var chest = plain.piece(CreatureLook.Kind.CHEST);
        var lowChest = built.piece(CreatureLook.Kind.CHEST);
        check("a low build makes a wider, shallower chest (" + chest.w() + "x" + chest.h() + " -> " + lowChest.w() + "x" + lowChest.h() + ")",
                lowChest.w() > chest.w() && lowChest.h() < chest.h());
        check("a wide head build widens the head", built.piece(CreatureLook.Kind.HEAD).w() > plain.piece(CreatureLook.Kind.HEAD).w());
        CreatureRig rig = new CreatureRig(low, LookPreview.PARTS);
        var motion = new CreatureRig.Motion(0.2, 1.0, 0, 0);
        List<OrientedBox> boxes = built.mesh(LookPreview.PARTS, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, FaceInput.NONE).boxes();
        check("a dressed redesigned body stays within 195 pieces (" + boxes.size() + ")", boxes.size() > 60 && boxes.size() <= 195);
        // Legs grow out of the flank: on every home body the thigh starts inside the drawn hide, and front and hind thighs leave room between them.
        for (String home : List.of("stalker", "newt", "glypto", "critter", "tallneck", "grazer", "runner", "brute")) {
            Genome on = dev.primordia.core.part.HomeBodies.wear(LookPreview.starter(new Paint(0x8A6A48, 0xE0D0A8, 0x4A3428, "solid")), "primordia:kit_home_" + home, RealParts.PARTS);
            CreatureRig legs = new CreatureRig(on, RealParts.PARTS);
            CreatureLook look = CreatureLook.build(on, RealParts.PARTS, legs, RealParts.art());
            var still = new CreatureRig.Motion(0, 0, 0, 0);
            var mesh = look.mesh(RealParts.PARTS, legs, legs.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE);
            double flank = 0;
            for (OrientedBox b : mesh.boxes().subList(0, look.bodyBoxes())) for (int c = 0; c < 8; c++) flank = Math.max(flank, b.corner(c).x());
            int thighs = 0, out = 0, far = 0;
            for (int i = 0; i < mesh.boxes().size(); i++) {
                int owner = mesh.owners().get(i);
                if (owner < 0 || !on.parts().get(owner).partId().contains(":leg_")) continue;
                OrientedBox b = mesh.boxes().get(i);
                if (Math.abs(b.center().x()) > flank + 0.35 * legs.bodyHeight()) far++;
                if (b.center().y() < 0.5 * legs.bodyHeight()) continue; // from the knee down it goes to where its foot keeps clear of the others (FootLanes)
                thighs++;
                if (Math.abs(b.center().x()) > flank + 0.06) out++;
            }
            var walk = legs.pose(new CreatureRig.Motion(0, 0, 0, 1), CreatureRig.FLAT).legs();
            var stand = legs.pose(still, CreatureRig.FLAT).legs();
            double strideZ = 0, standZ = 0;
            for (int i = 0; i < stand.size(); i++) {
                strideZ += Math.abs(walk.get(i).foot().z() - walk.get(i).hip().z());
                standZ += Math.abs(stand.get(i).foot().z() - stand.get(i).hip().z());
            }
            check("standing still, " + home + " has its feet under its hips, not in mid-step", standZ < 0.5 * strideZ);
            check("legs grow out of the flank of " + home + ", not beside it (" + out + " of " + thighs + " pieces out)", thighs > 0 && out == 0);
            check("and the feet of " + home + " are nearly under it (" + far + " pieces too far out)", far == 0);
        }
        List<OrientedBox> far = dev.primordia.core.anim.MeshLod.withoutSmall(boxes);
        check("far away the smallest pieces drop (" + boxes.size() + " -> " + far.size() + ")", far.size() < boxes.size() * 0.9 && far.size() > boxes.size() / 2);
        check("far away the body kit stays", far.containsAll(boxes.subList(0, built.bodyBoxes())));
        check("the default build leaves older bodies as they were", g.build().isDefault());
    }

    static void lookBuildsAndPoses() {
        ArtLookup art = LookPreview.classpathArt();
        for (Paint paint : List.of(Paint.DEFAULT, new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"),
                new Paint(0x3B3550, 0x9E7BC9, 0x5CE1CF, "glow_spots"), new Paint(0xFFFFFF, 0x000000, 0xFF00FF, "spots"))) {
            Genome g = LookPreview.starter(paint);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
            String name = "look (" + paint.pattern() + ")";
            var pose = rig.pose(new CreatureRig.Motion(0.3, 2.5, 0.3, 1), CreatureRig.FLAT);
            List<OrientedBox> boxes = BodyMesher.build(g, LookPreview.PARTS, rig, pose, new CreatureRig.Motion(0.3, 2.5, 0.3, 1), 0.2, look,
                    new FaceInput(0.3, -0.1, 7, false, false));
            boolean ok = true, skinned = true, inAtlas = true;
            for (OrientedBox b : boxes) {
                ok &= b.hx() > 0 && b.hy() > 0 && b.hz() > 0 && Double.isFinite(b.center().x() + b.center().y() + b.center().z());
                ok &= Math.abs(Math.abs(b.ax().dot(b.ay().cross(b.az()))) - 1) < 1e-6; // orthonormal (mirrored parts are left-handed)
                skinned &= b.skin() != null;
                if (b.skin() != null) for (float f : b.skin().uv()) inAtlas &= f >= 0 && f <= Math.max(look.atlas().w(), look.atlas().h());
            }
            check(name + ": every box is well formed", ok);
            check(name + ": with art for every part, every box is textured", skinned);
            check(name + ": every face's texture sits inside the atlas", inAtlas);
            // Head size targets: head at least 0.6 of the chest's height and 25% of the body's length.
            var head = look.piece(CreatureLook.Kind.HEAD);
            var chest = look.piece(CreatureLook.Kind.CHEST);
            int bodyLen = look.pieces().stream().mapToInt(CreatureLook.Piece::d).sum();
            check(name + ": head is 0.6 to 1.2 of the chest height", head.h() >= 0.6 * chest.h() && head.h() <= 1.2 * chest.h());
            check(name + ": head is at least a fifth of the body length (snout adds the rest)", head.d() >= 0.2 * bodyLen);
            check(name + ": tail tapers", look.piece(CreatureLook.Kind.TAIL1).w() > look.piece(CreatureLook.Kind.TAIL2).w()
                    && look.piece(CreatureLook.Kind.TAIL2).w() > look.piece(CreatureLook.Kind.TAIL3).w());
            boolean pixelsFromRamps = true;
            for (int c : look.atlas().argb()) pixelsFromRamps &= Img.alpha(c) == 0 || Img.alpha(c) == 255;
            check(name + ": atlas alpha is only 0 or 255", pixelsFromRamps);
        }
        // Feet stand on the ground in a still pose.
        Genome g = LookPreview.starter(Paint.DEFAULT);
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
        var pose = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
        var mesh = look.mesh(LookPreview.PARTS, rig, pose, null, 0, FaceInput.NONE);
        double lowest = Double.MAX_VALUE;
        for (OrientedBox b : mesh.boxes()) for (int i = 0; i < 8; i++) lowest = Math.min(lowest, b.corner(i).y());
        check("feet touch the ground in the rest pose (lowest point " + lowest + ")", Math.abs(lowest) < 0.02);
        check("eyes, mouth and legs are drawn from their art", mesh.drawnPlacements().size() == g.parts().size());
        Vec3 headFront = mesh.head().o().add(mesh.head().z().scale(mesh.headHalfL()));
        check("the head is the front of the body", headFront.z() > pose.spine().get(pose.spine().size() - 1).z());
        check("the body kit comes first and is counted for the editor's picking",
                look.bodyBoxes() >= 7 && look.bodyBoxes() < mesh.boxes().size()
                        && mesh.boxes().subList(0, look.bodyBoxes()).stream().allMatch(b -> b.skin() != null));
        // Armour wraps the drawn body (0.25.6): every plate encloses a drawn box, helmet on the head, boots on the feet.
        var plates = dev.primordia.core.anim.BodyMesher.armour(rig, pose, mesh.boxes(), look.bodyBoxes());
        boolean wraps = !plates.isEmpty();
        for (var plate : plates) {
            boolean found = false;
            for (OrientedBox b : mesh.boxes())
                found |= b.center().distanceTo(plate.box().center()) < 1e-9 && plate.box().hx() > b.hx() && plate.box().hy() > b.hy();
            wraps &= found;
        }
        check("armour plates wrap boxes that are drawn", wraps);
        var slots = new java.util.HashSet<dev.primordia.core.anim.BodyMesher.ArmourSlot>();
        for (var plate : plates) slots.add(plate.slot());
        check("a legged body wears all four armour pieces: " + slots, slots.size() == 4);
        boolean helmOnHead = plates.stream().anyMatch(pl -> pl.slot() == dev.primordia.core.anim.BodyMesher.ArmourSlot.HEAD
                && pl.box().center().distanceTo(mesh.head().o()) < 1e-6);
        check("the helmet is on the drawn head", helmOnHead);
    }

    /** First person: every arm and mouth with art shows in the view, off the crosshair at rest, and strikes. */
    static void firstPerson() {
        try {
            for (PartSlot slot : List.of(PartSlot.ARM, PartSlot.MOUTH)) {
                List<String> ids = FirstPersonPreview.ids(slot);
                check("first person: there are " + slot.id() + " parts to show", ids.size() > 5);
                for (String id : ids) {
                    var worn = FirstPersonPreview.wear(id, slot, Paint.DEFAULT);
                    var arm = dev.primordia.core.look.FirstPersonLook.armOf(worn.look(), worn.parts());
                    check("first person " + id + ": the body shows it", slot.is(PartSlot.ARM) ? worn.part().equals(arm)
                            : arm == null && worn.part().equals(dev.primordia.core.look.FirstPersonLook.mouthOf(worn.look(), worn.parts())));
                    List<List<OrientedBox>> frames = new java.util.ArrayList<>();
                    for (double swing : new double[]{0, 0.35, 1})
                        frames.add(slot.is(PartSlot.ARM) ? dev.primordia.core.look.FirstPersonLook.arm(worn.look(), worn.part(), swing, 0)
                                : dev.primordia.core.look.FirstPersonLook.mouth(worn.look(), worn.part(), swing, 0));
                    boolean whole = true, seen = false, clear = true, moved = false, back = true;
                    double tan = Math.tan(Math.toRadians(35));
                    for (var f : frames) for (OrientedBox b : f) whole &= b.skin() != null && b.hx() > 0 && b.hy() > 0 && b.hz() > 0
                            && Double.isFinite(b.center().length()) && Math.abs(Math.abs(b.ax().dot(b.ay().cross(b.az()))) - 1) < 1e-6;
                    for (int i = 0; i < frames.get(0).size(); i++) {
                        Vec3 c = frames.get(0).get(i).center();
                        double x = c.x() / (-c.z() * tan), y = c.y() / (-c.z() * tan); // -1..1 up the view
                        if (c.z() < -0.1) {
                            seen |= Math.abs(x) < 1.7 && Math.abs(y) < 1;
                            clear &= Math.hypot(x, y) > 0.2;
                        }
                        moved |= c.distanceTo(frames.get(1).get(i).center()) > 0.05;
                        back &= c.distanceTo(frames.get(2).get(i).center()) < 0.02;
                    }
                    check("first person " + id + ": whole, textured boxes", whole);
                    check("first person " + id + ": in view", seen);
                    check("first person " + id + ": off the crosshair at rest", clear);
                    check("first person " + id + ": strikes and comes back to rest", moved && back);
                    handSize(id, frames.get(0), frames.get(1));
                    // A bite stays in its corner: further out, the neck shows as a long tube.
                    if (slot.is(PartSlot.MOUTH)) for (double swing = 0.05; swing < 1; swing += 0.05) {
                        double[] at = dev.primordia.core.look.FirstPersonLook.cover(FirstPersonPreview.boxes(worn, swing));
                        check("first person " + id + ": bites from its corner at " + swing + ": " + java.util.Arrays.toString(at), at[0] < 0.125 && at[1] < 0.5);
                    }
                }
            }
            // Crafted claws and jaws stand in for the part, so they are held to the same size.
            for (var d : WeaponSheet.DESIGNS) {
                var family = d.family();
                if (family != dev.primordia.core.weapon.Piece.Family.CLAW && family != dev.primordia.core.weapon.Piece.Family.JAW) continue;
                var worn = FirstPersonPreview.armed(d);
                handSize(d.code(), FirstPersonPreview.boxes(worn, 0), FirstPersonPreview.boxes(worn, 0.35));
            }
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** What you see of yourself takes up about as much of the view as Minecraft's own arm does. */
    private static void handSize(String id, List<OrientedBox> rest, List<OrientedBox> strike) {
        double[] own = dev.primordia.core.look.FirstPersonLook.cover(List.of(FirstPersonPreview.vanillaArm(0))),
                a = dev.primordia.core.look.FirstPersonLook.cover(rest), b = dev.primordia.core.look.FirstPersonLook.cover(strike);
        check("first person " + id + ": no bigger than Minecraft's arm at rest: " + java.util.Arrays.toString(a), a[0] < own[0] * 1.25 && a[1] < own[1] + 0.08 && a[2] < own[2] + 0.08);
        check("first person " + id + ": big enough to see: " + java.util.Arrays.toString(a), a[0] > own[0] * 0.4);
        check("first person " + id + ": stays small in a strike: " + java.util.Arrays.toString(b), b[0] < 0.125 && b[1] < 0.55 && b[2] < 0.62);
    }

    /** Every head and weapon part builds, poses at rest and mid-attack, is drawn from its art, and animates. */
    static void headParts() {
        ArtLookup art = LookPreview.classpathArt();
        for (String id : LookPreview.HEAD_PARTS) {
            Genome g = LookPreview.withPart(id, Paint.DEFAULT);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
            var motion = new CreatureRig.Motion(0.2, 1.0, 0, 0);
            var pose = rig.pose(motion, CreatureRig.FLAT);
            var rest = look.mesh(LookPreview.PARTS, rig, pose, motion, 0, FaceInput.NONE);
            var strike = look.mesh(LookPreview.PARTS, rig, pose, motion, 0.36, FaceInput.NONE);
            boolean ok = true;
            for (var m : List.of(rest, strike)) for (OrientedBox b : m.boxes()) {
                ok &= b.skin() != null && b.hx() > 0 && b.hy() > 0 && b.hz() > 0 && Double.isFinite(b.center().x() + b.center().y() + b.center().z());
                ok &= Math.abs(Math.abs(b.ax().dot(b.ay().cross(b.az()))) - 1) < 1e-6;
            }
            check(id + ": poses with well-formed, textured boxes", ok);
            check(id + ": drawn from its art", rest.drawnPlacements().size() == g.parts().size());
            boolean moved = false;
            for (int i = 0; i < Math.min(rest.boxes().size(), strike.boxes().size()); i++)
                moved |= rest.boxes().get(i).center().sub(strike.boxes().get(i).center()).length() > 1e-4;
            check(id + ": moves on an attack (jaw, flare, brace, arm or eyes)", moved || id.startsWith("eyes") || id.equals("detail_horns"));
        }
        PartArt fangs = art.get("primordia:mouth_fangs").orElseThrow();
        check("mouth clips load: bite and idle", fangs.anim().has("bite") && fangs.anim().has("idle"));
        check("bite opens the jaw (negative X) mid-swing", fangs.anim().clip("bite").sampleFraction(0.35).get("jaw").x() < -20);
        check("frill flare stands the fan up", art.get("primordia:detail_frill").orElseThrow().anim().clip("flare").sampleFraction(0.5).get("flare").x() < -30);
        double last = -2;
        boolean plays = false;
        for (int i = 0; i < 20 * 60; i++) { double b = Quirks.burst(9, i / 20.0, 5, 7, 0.9); plays |= b >= 0; last = b; }
        check("part idles play on a timer", plays);
    }

    static void quirks() {
        int blinks = 0, samples = 20 * 600;
        for (int i = 0; i < samples; i++) if (Quirks.blinking(42, i / 20.0)) blinks++;
        double frac = (double) blinks / samples;
        // 2 to 3 ticks every 4 to 12 seconds (plus some doubles): roughly 1% to 3% of the time.
        check("blinks take about 1-4% of the time (" + frac + ")", frac > 0.008 && frac < 0.04);
        check("blink timing is the same on every client", Quirks.blinking(42, 123.45) == Quirks.blinking(42, 123.45));
        double maxSniff = 0;
        for (int i = 0; i < samples; i++) maxSniff = Math.max(maxSniff, Quirks.sniff(42, i / 20.0));
        check("sniffs happen", maxSniff > 0.9);
    }

    /** The editor's paint picker: colour round trips, pattern stepping, recent colours and hex entry. */
    static void paintPicker() {
        for (int rgb : new int[]{0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0x6B5A3E, 0xC9A227, 0x7FB8A8, 0xA040C0}) {
            double[] hsv = dev.primordia.core.genome.PaintColours.toHsv(rgb);
            check("hsv round trip " + Integer.toHexString(rgb), dev.primordia.core.genome.PaintColours.fromHsv(hsv[0], hsv[1], hsv[2]) == rgb);
        }
        check("hue wraps", dev.primordia.core.genome.PaintColours.fromHsv(1.0, 1, 1) == 0xFF0000);
        check("patterns step and wrap", dev.primordia.core.genome.PaintColours.nextPattern("glow_spots", 1).equals("solid")
                && dev.primordia.core.genome.PaintColours.nextPattern("solid", -1).equals("glow_spots")
                && dev.primordia.core.genome.PaintColours.nextPattern("calm_spots", 1).equals("saddle")
                && dev.primordia.core.genome.PaintColours.nextPattern("unknown", 1).equals("gradient"));
        List<Integer> recent = List.of();
        for (int i = 0; i < 12; i++) recent = dev.primordia.core.genome.PaintColours.remember(recent, i);
        recent = dev.primordia.core.genome.PaintColours.remember(recent, 9);
        check("recent colours: newest first, no repeats, capped", recent.get(0) == 9 && recent.size() == 8
                && recent.stream().distinct().count() == 8);
        check("hex entry", dev.primordia.core.genome.PaintColours.parseHex("#c9a227") == 0xC9A227
                && dev.primordia.core.genome.PaintColours.parseHex("zzzzzz") == -1 && dev.primordia.core.genome.PaintColours.parseHex("abc") == -1);
    }
}
