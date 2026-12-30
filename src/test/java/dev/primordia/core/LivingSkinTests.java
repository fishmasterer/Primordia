package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.Quirks;

import java.io.IOException;
import java.util.List;

/**
 * Shading where parts meet and the light in creatures' eyes: run with {@code ./gradlew livingSkinTests}. With a path as its argument
 * it draws bodies before and after instead.
 */
public final class LivingSkinTests {
    private static final CreatureRig.Motion STILL = new CreatureRig.Motion(0, 0, 0, 0);
    private static final dev.primordia.core.look.ArtLookup ART = LookPreview.classpathArt(java.util.stream.Stream.concat(LookPreview.ART_IDS.stream(),
            dev.primordia.core.part.HomeBodies.ALL.stream().map(k -> k.substring(k.indexOf(':') + 1))).toList());
    /** The preview's parts, and the home bodies. */
    private static final dev.primordia.core.part.PartLookup PARTS = id -> dev.primordia.core.part.HomeBodies.isHome(id)
            ? java.util.Optional.of(new dev.primordia.core.part.PartDefinition(id, dev.primordia.core.part.PartSlot.BODY, 0, 0,
                    new dev.primordia.core.part.Stats(0, 0, 0, 0, 0, 0), java.util.Set.of(), 0.5))
            : LookPreview.PARTS.get(id);
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    /** A design's look and what the world makes of it. */
    private record Made(Genome genome, CreatureRig rig, CreatureLook look, LivingSkin skin) {
        static Made of(Genome g) {
            CreatureRig rig = new CreatureRig(g, PARTS);
            CreatureLook look = CreatureLook.build(g, PARTS, rig, ART);
            Made m = new Made(g, rig, look, null);
            return new Made(g, rig, look, LivingSkin.of(look, m.mesh(FaceInput.NONE)));
        }

        CreatureLook.Mesh mesh(FaceInput face) { return look.mesh(PARTS, rig, rig.pose(STILL, CreatureRig.FLAT), STILL, 0, face); }
    }

    private static int sum(int c) { return (c >> 16 & 255) + (c >> 8 & 255) + (c & 255); }

    /** Legs nobody has sized look able to carry their body, a strider's stay slender, and more Width never makes them thinner. */
    private static void legs() throws IOException {
        for (String kit : List.of("primordia:kit_home_brute", "primordia:kit_home_sabrecat", "primordia:kit_home_stalker")) {
            double stout = shin(kit, "leg_stout", 1), strider = shin(kit, "leg_strider", 1);
            check(kit + ": a stout shin is thick enough for the body: " + stout, stout > 0.2);
            check(kit + ": a strider's shin is slender: " + strider + " by " + stout, strider < 0.75 * stout);
            double wide = shin(kit, "leg_stout", 1.4);
            check(kit + ": legs made wider are never thinner: " + wide / stout, wide > 0.99 * stout);
        }
    }

    /** How thick a creature's shins are, of its body's width. */
    private static double shin(String kit, String leg, double width) throws IOException {
        var legs = RealParts.PARTS.get("primordia:" + leg).orElseThrow();
        Genome plain = LookPreview.starter(Paint.DEFAULT);
        Genome g = dev.primordia.core.part.HomeBodies.wear(plain.withParts(plain.parts().stream().map(p -> !p.partId().contains("leg_") ? p
                : new dev.primordia.core.genome.PartPlacement(legs.id(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape().withWidth(width))).toList()), kit, RealParts.PARTS);
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT, look.lift()), still, 0, FaceInput.NONE);
        double low = 1e9, high = -1e9, thick = 0;
        List<OrientedBox> own = new java.util.ArrayList<>();
        for (int i = 0; i < mesh.owners().size(); i++) {
            int w = mesh.owners().get(i);
            if (w >= 0 && g.parts().get(w).partId().equals(legs.id())) own.add(mesh.boxes().get(i));
        }
        for (OrientedBox b : own) {
            low = Math.min(low, b.center().y());
            high = Math.max(high, b.center().y());
        }
        for (OrientedBox b : own) { // the shaft that crosses a third of the way up
            double off = b.center().y() - (low + (high - low) * 0.35);
            if (Math.abs(b.ay().y()) > 0.6 && Math.abs(off) < b.hy() * Math.abs(b.ay().y()) && b.hy() > 0.12) thick = Math.max(thick, 2 * Math.sqrt(b.hx() * b.hz()));
        }
        return thick / (2 * g.maxRadius());
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            preview(args[0]);
            return;
        }
        legs();
        // Every home body has two eyes: not one more, turned sideways between its face and its mouth.
        for (String kit : dev.primordia.core.part.HomeBodies.ALL) {
            Genome g = dev.primordia.core.part.HomeBodies.wear(LookPreview.starter(Paint.DEFAULT), kit, PARTS);
            Made m = Made.of(g);
            var mesh = m.mesh(FaceInput.NONE);
            for (OrientedBox b : mesh.boxes()) if (b.skin() != null) for (int f = 0; f < 6; f++) {
                int[] c = OrientedBox.FACES.get(f);
                double thin = Math.min(b.corner(c[0]).distanceTo(b.corner(c[1])), b.corner(c[1]).distanceTo(b.corner(c[2])));
                if (b.skin().bare(f)) check(kit + ": only a fin's rim has no picture", thin < 1 / 16.0);
            }
            check(kit + " is worn", mesh.drawnPlacements().contains(g.parts().size() - 1) || g.parts().get(0).partId().equals(kit));
            List<OrientedBox> eyes = mesh.boxes().stream().filter(b -> !m.skin.pupil(b).isEmpty()).toList();
            check(kit + ": two eyes: " + eyes.size(), eyes.size() == 2);
            if (eyes.size() != 2) continue;
            var head = mesh.head();
            double one = eyes.get(0).center().sub(head.o()).dot(head.x()), other = eyes.get(1).center().sub(head.o()).dot(head.x());
            check(kit + ": one eye on each side, facing alike", Math.abs(one + other) < 1e-6 && Math.abs(one) > 0.01
                    && Math.abs(eyes.get(0).az().dot(head.z()) - eyes.get(1).az().dot(head.z())) < 1e-6);
        }
        for (Genome g : List.of(LookPreview.starter(Paint.DEFAULT), LookPreview.grazer(Paint.DEFAULT), LookPreview.withPart("arm_claw", Paint.DEFAULT), LookPreview.withPart("eyes_stalk", Paint.DEFAULT))) {
            Made m = Made.of(g);
            Img was = m.look.atlas(), is = m.skin.atlas();
            int all = 0, darker = 0, lighter = 0, cleared = 0, deepest = 0;
            for (int i = 0; i < was.argb().length; i++) {
                int a = was.argb()[i], b = is.argb()[i];
                if (Img.alpha(a) != Img.alpha(b)) cleared++;
                if (Img.alpha(a) < 128) continue;
                all++;
                if (sum(b) < sum(a)) darker++;
                if (sum(b) > sum(a)) lighter++;
                if (sum(a) > 200) deepest = Math.max(deepest, 100 - 100 * sum(b) / sum(a));
            }
            check(g.name() + ": some of the hide is shaded, and most isn't: " + darker + " of " + all, darker > all / 50 && darker < all / 2);
            check(g.name() + ": nothing gets lighter or changes shape", lighter == 0 && cleared == 0);
            check(g.name() + ": the last row is white", is.h() == was.h() + 1 && is.get(0, was.h()) == 0xFFFFFFFF);
            List<OrientedBox> eyes = m.mesh(FaceInput.NONE).boxes().stream().filter(b -> !m.skin.pupil(b).isEmpty()).toList();
            check(g.name() + ": both open eyes have a pupil: " + eyes.size(), eyes.size() == 2);
            for (OrientedBox b : eyes) for (LivingSkin.Spot s : m.skin.pupil(b)) check(g.name() + ": a pupil is on its eye", Math.abs(s.x()) < 1 && Math.abs(s.y()) < 1);
            check(g.name() + ": a closed eye has none",
                    m.mesh(new FaceInput(0, 0, 0, false, false, Quirks.Eye.CLOSED)).boxes().stream().allMatch(b -> m.skin.pupil(b).isEmpty()));
            warPaint(g, m);
            if (eyes.isEmpty()) continue;
            var pupil = m.skin.pupil(eyes.get(0));
            LivingSkin.Spot right = LivingSkin.glint(pupil, 1, 0.2), left = LivingSkin.glint(pupil, -1, 0.2);
            check(g.name() + ": the highlight goes to the side the light is on", right.x() > left.x());
            // Two eyes that look out to two sides still catch the light alike: on the same side and as high up.
            var mesh = m.mesh(FaceInput.NONE);
            for (Vec3 way : List.of(new Vec3(1, 1, 0.3), new Vec3(-1, 0.4, 1), new Vec3(0.2, 1, -1))) {
                var lit = m.skin.glints(mesh.boxes(), way);
                check(g.name() + ": every open eye has a highlight", lit.size() == eyes.size());
                Vec3 across = mesh.head().x();
                for (var a : lit) for (var b : lit) if (a.eye().hx() == b.eye().hx()) check(g.name() + ": the eyes catch the light alike",
                        Math.abs(a.at().y() - b.at().y()) < 1e-6 && Math.abs(a.at().x() * Math.signum(a.eye().ax().dot(across)) - b.at().x() * Math.signum(b.eye().ax().dot(across))) < 0.3);
            }
        }
        coat();
        System.out.println("Living skin tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Every creature is painted in clean steps of its own colours, whatever colour was picked: an orange doesn't turn red, nor a yellow brown. */
    private static void coat() {
        for (int rgb : new int[]{0xE08030, 0xF0C030, 0x80FF20, 0x3F5560, 0xC03030, 0x8040C0, 0x20A0A0, 0xF070B0}) {
            String name = Integer.toHexString(rgb);
            Genome g = dev.primordia.core.part.HomeBodies.wear(LookPreview.starter(new Paint(rgb, 0xE8E0D0, 0x302020, "calm")), "kit_home_stalker", PARTS);
            Img sheet = Made.of(g).look.atlas();
            java.util.Map<Integer, Integer> many = new java.util.HashMap<>();
            for (int c : sheet.argb()) if (Img.alpha(c) > 128 && java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null)[1] > 0.3) many.merge(c & 0xFFFFFF, 1, Integer::sum);
            int most = many.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).orElseThrow().getKey();
            float turn = Math.abs(hue(most) - hue(rgb));
            check(name + " stays its own colour: " + Integer.toHexString(most), Math.min(turn, 1 - turn) < 0.05);
            Img again = Made.of(g).look.atlas();
            check(name + " is painted alike each time", java.util.Arrays.equals(sheet.argb(), again.argb()));
        }
    }

    private static float hue(int rgb) { return java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null)[0]; }

    /** Trained kin's war paint lies on the sides of a box that is drawn, and inside its edges. */
    private static void warPaint(Genome g, Made m) {
        var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
        var motion = new dev.primordia.core.anim.CreatureRig.Motion(0, 0, 0, 0);
        var pose = rig.pose(motion, dev.primordia.core.anim.CreatureRig.FLAT);
        List<OrientedBox> drawn = m.look.mesh(LookPreview.PARTS, rig, pose, motion, 0, FaceInput.NONE).boxes();
        int body = m.look.bodyBoxes();
        check(g.name() + ": kin of tier 1 wear no war paint", dev.primordia.core.anim.TrainingMarks.warPaint(1, pose, drawn, body).isEmpty());
        var bands = dev.primordia.core.anim.TrainingMarks.warPaint(2, pose, drawn, body);
        check(g.name() + ": two bands on each cheek", bands.size() == 4);
        for (var band : bands) check(g.name() + ": war paint lies flat on the body", drawn.subList(0, body).stream().anyMatch(b -> {
            Vec3 d = band.box().center().sub(b.center());
            return band.box().hx() == 0 && Math.abs(Math.abs(d.dot(b.ax())) - b.hx()) < 0.01
                    && Math.abs(d.dot(b.ay())) + band.box().hy() <= b.hy() + 1e-6 && Math.abs(d.dot(b.az())) + band.box().hz() <= b.hz() + 1e-6;
        }));
    }

    private static void preview(String path) throws IOException {
        Paint tan = new Paint(0xD98A55, 0xF0D9A8, 0x8A3B2B, "solid");
        List<Genome> all = List.of(LookPreview.starter(tan), LookPreview.grazer(tan), LookPreview.withPart("arm_claw", tan), LookPreview.withPart("body_plates", tan));
        LookPreview r = new LookPreview(480 * all.size(), 960);
        for (int i = 0; i < all.size(); i++) {
            long began = System.nanoTime();
            Made m = Made.of(all.get(i));
            long made = System.nanoTime();
            var rest = m.mesh(FaceInput.NONE);
            for (int k = 0; k < 20; k++) LivingSkin.of(m.look, rest);
            System.out.println(all.get(i).name() + ": look and skin " + (made - began) / 1000 + " us, skin alone " + (System.nanoTime() - made) / 20_000 + " us");
            for (int after = 0; after < 2; after++) {
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.55, 0.1), 205, 14, 4.2, 480 * i, 480 * after, 480, 480);
                r.clear(0x9CC4F0, 0xDCE8D0, c);
                r.ground(c);
                for (OrientedBox b : rest.boxes()) {
                    r.box(c, b, after == 0 ? m.look.atlas() : m.skin.atlas(), 0xFFFFFF, false);
                    var pupil = m.skin.pupil(b);
                    if (after == 0 || pupil.isEmpty()) continue;
                    var s = LivingSkin.glint(pupil, new Vec3(1, 1, 0.3).dot(b.ax()), new Vec3(1, 1, 0.3).dot(b.ay()));
                    Vec3 o = b.center().add(b.az().scale(b.hz() + 0.002)).add(b.ax().scale(s.x() * b.hx())).add(b.ay().scale(s.y() * b.hy()));
                    r.box(c, new OrientedBox(o, b.ax(), b.ay(), b.az(), s.halfX() * b.hx(), s.halfY() * b.hy(), 0.001, OrientedBox.Paint.WHITE), null, 0xFFFFFF, false);
                }
            }
        }
        r.save(path);
    }
}
